package com.arena.pdfcreator.file

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.arena.pdfcreator.core.AppError
import com.arena.pdfcreator.core.AppErrorCode
import com.arena.pdfcreator.core.AppResult
import com.arena.pdfcreator.pdf.ImageCodec
import com.arena.pdfcreator.pdf.OutputNaming
import com.arena.pdfcreator.pdf.PdfIo
import java.io.File
import java.io.IOException

/** Where generated documents live. Everything is app private by default. */
enum class StorageArea {
    /** External app files dir, visible through SAF / share sheet. */
    DOCUMENTS,

    /** Cache, safe to purge. */
    TEMP
}

class FileStore(private val context: Context) {

    val documentsDir: File by lazy {
        File(context.getExternalFilesDir(null) ?: context.filesDir, "PDFCreator").apply { mkdirs() }
    }

    val tempRoot: File by lazy {
        File(context.cacheDir, "work").apply { mkdirs() }
    }

    val imagesDir: File by lazy { File(documentsDir, "Images").apply { mkdirs() } }
    val exportsDir: File by lazy { File(documentsDir, "Exports").apply { mkdirs() } }
    val importsDir: File by lazy { File(context.filesDir, "imports").apply { mkdirs() } }

    /**
     * Directory for PDFBox scratch files (stream buffers that spill out of RAM).
     * Registered with [com.arena.pdfcreator.pdf.PdfIo] at application start.
     */
    val scratchDir: File by lazy { File(context.cacheDir, "scratch").apply { mkdirs() } }

    /**
     * Refuse to copy an import when the device is clearly out of space, so the
     * user gets an actionable error instead of a half-written file or a crash.
     * A reading of 0 means "the platform did not answer" and is never treated as
     * full.
     */
    private val minFreeBytesForImport = 64L * 1024 * 1024

    fun freeSpaceBytes(dir: File = documentsDir): Long = PdfIo.freeSpaceBytes(dir)

    fun area(area: StorageArea): File = when (area) {
        StorageArea.DOCUMENTS -> documentsDir
        StorageArea.TEMP -> tempRoot
    }

    fun workDir(prefix: String): File = OutputNaming.uniqueDir(tempRoot, prefix)

    fun newDocumentPath(baseName: String, extension: String = "pdf"): File =
        OutputNaming.uniqueFile(documentsDir, baseName, extension)

    fun newExportDir(baseName: String): File = OutputNaming.uniqueDir(exportsDir, baseName)

    /**
     * Copies a content:// document into app cache so engines get a real [File].
     * The original user file is never modified or deleted.
     */
    fun importUri(uri: Uri, dir: File = importsDir, maxBytes: Long = 3L * 1024 * 1024 * 1024): AppResult<File> {
        return try {
            val free = freeSpaceBytes(dir)
            if (free in 1 until minFreeBytesForImport) {
                return AppResult.Failure(
                    AppError(
                        AppErrorCode.INSUFFICIENT_STORAGE,
                        "Only ${free / (1024 * 1024)} MB of free storage left"
                    )
                )
            }
            val name = displayName(uri) ?: "import_${System.currentTimeMillis()}"
            val target = OutputNaming.uniqueFile(dir, name.substringBeforeLast('.'), name.substringAfterLast('.', "bin"))
            context.contentResolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        total += read
                        if (total > maxBytes) throw IOException("File too large")
                        out.write(buffer, 0, read)
                    }
                }
            } ?: return AppResult.Failure(AppError(AppErrorCode.FILE_NOT_READABLE, uri.toString()))
            if (target.length() == 0L) {
                target.delete()
                AppResult.Failure(AppError(AppErrorCode.FILE_NOT_READABLE, name))
            } else {
                AppResult.Success(target)
            }
        } catch (e: SecurityException) {
            AppResult.Failure(AppError(AppErrorCode.FILE_NOT_READABLE, e.message, e))
        } catch (e: IOException) {
            AppResult.Failure(AppError(AppErrorCode.FILE_NOT_READABLE, e.message, e))
        } catch (e: Exception) {
            AppResult.Failure(AppError(AppErrorCode.UNKNOWN, e.message, e))
        }
    }

    /**
     * Lists image documents inside a SAF tree the user granted, sorted by name so
     * the resulting PDF order is predictable. This is the path for genuinely large
     * batches: the system photo picker is capped by the platform, a folder is not.
     *
     * Directories are walked depth-first; unreadable entries are skipped rather
     * than failing the whole import.
     */
    fun listImagesInTree(treeUri: Uri, maxCount: Int = Int.MAX_VALUE): List<Uri> {
        val root = runCatching {
            androidx.documentfile.provider.DocumentFile.fromTreeUri(context, treeUri)
        }.getOrNull() ?: return emptyList()
        val found = mutableListOf<Pair<String, Uri>>()

        fun walk(dir: androidx.documentfile.provider.DocumentFile, depth: Int) {
            if (depth > 6 || found.size >= maxCount) return
            val children = runCatching { dir.listFiles() }.getOrNull() ?: return
            children.forEach { child ->
                if (found.size >= maxCount) return@forEach
                when {
                    child.isDirectory -> walk(child, depth + 1)
                    child.isFile && child.type?.startsWith("image/") == true ->
                        found.add((child.name ?: "") to child.uri)
                }
            }
        }

        walk(root, 0)
        return found.sortedBy { it.first.lowercase() }.map { it.second }
    }

    fun displayName(uri: Uri): String? {
        if (uri.scheme == "file") return uri.lastPathSegment
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (index >= 0) cursor.getString(index) else null
                    } else null
                }
        } catch (e: Exception) {
            null
        }
    }

    fun sizeOf(uri: Uri): Long = try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (index >= 0 && !cursor.isNull(index)) cursor.getLong(index) else 0L
            } else 0L
        } ?: 0L
    } catch (e: Exception) {
        0L
    }

    /** Persists a generated PDF by copying it to the durable documents folder. */
    fun publish(file: File, displayName: String = file.name): AppResult<File> {
        return try {
            if (file.parentFile?.canonicalPath == documentsDir.canonicalPath) {
                return AppResult.Success(file)
            }
            val target = OutputNaming.uniqueFile(documentsDir, displayName.substringBeforeLast('.'), file.extension.ifBlank { "pdf" })
            file.copyTo(target, overwrite = true)
            if (!target.exists() || target.length() == 0L) {
                AppResult.Failure(AppError(AppErrorCode.OUTPUT_WRITE_FAILED, target.name))
            } else {
                AppResult.Success(target)
            }
        } catch (e: IOException) {
            AppResult.Failure(AppError(AppErrorCode.OUTPUT_WRITE_FAILED, e.message, e))
        }
    }

    /** Copies a produced file into the folder the user chose through SAF. */
    fun writeToTree(uri: Uri, source: File, mime: String = "application/pdf"): AppResult<Uri> {
        return try {
            val tree = androidx.documentfile.provider.DocumentFile.fromTreeUri(context, uri)
                ?: return AppResult.Failure(AppError(AppErrorCode.OUTPUT_WRITE_FAILED, "Invalid folder"))
            val created = tree.createFile(mime, source.nameWithoutExtension)
                ?: return AppResult.Failure(AppError(AppErrorCode.OUTPUT_WRITE_FAILED, "Cannot create file"))
            context.contentResolver.openOutputStream(created.uri)?.use { out ->
                source.inputStream().use { it.copyTo(out) }
            } ?: return AppResult.Failure(AppError(AppErrorCode.OUTPUT_WRITE_FAILED, "Cannot open stream"))
            AppResult.Success(created.uri)
        } catch (e: Exception) {
            AppResult.Failure(AppError(AppErrorCode.OUTPUT_WRITE_FAILED, e.message, e))
        }
    }

    fun cacheImageFor(uri: Uri, maxBytes: Long = 512L * 1024 * 1024): AppResult<File> {
        val result = importUri(uri, imagesDir, maxBytes)
        return when (result) {
            is AppResult.Failure -> result
            is AppResult.Success -> {
                val mime = ImageCodec.sniffMime(result.value)
                if (!ImageCodec.isSupported(mime)) {
                    result.value.delete()
                    AppResult.Failure(AppError(AppErrorCode.UNSUPPORTED_FORMAT, result.value.name))
                } else {
                    AppResult.Success(result.value)
                }
            }
        }
    }

    fun cachePdf(uri: Uri): AppResult<File> {
        val result = importUri(uri, importsDir)
        return when (result) {
            is AppResult.Failure -> result
            is AppResult.Success -> {
                if (!PdfIo.looksLikePdf(result.value)) {
                    result.value.delete()
                    AppResult.Failure(AppError(AppErrorCode.INVALID_PDF, result.value.name))
                } else {
                    AppResult.Success(result.value)
                }
            }
        }
    }

    fun clearTemp() {
        tempRoot.listFiles()?.forEach { runCatching { it.deleteRecursively() } }
    }

    /**
     * Deletes an image copy the app created in [imagesDir] (for example when the
     * user removes a thumbnail or clears the batch). Files that were not created
     * by an import — user files handed to the engine directly — are never touched.
     *
     * Without this, every image ever selected stays on disk forever, which is how
     * a 500-image workflow fills up a 64 GB phone.
     */
    fun deleteImportedImage(file: File): Boolean = runCatching {
        val parent = file.parentFile?.canonicalPath ?: return@runCatching false
        val owned = parent == imagesDir.canonicalPath || parent == importsDir.canonicalPath ||
            parent.startsWith(tempRoot.canonicalPath + File.separator)
        if (owned && file.isFile) file.delete() else false
    }.getOrDefault(false)

    /**
     * Removes work files older than [maxAgeMillis]: interrupted scratch files,
     * PDFBox spill files and image copies left behind by a previous session.
     * Runs on a background thread at application start so temporary files cannot
     * accumulate across installs of the same document.
     */
    fun clearStaleWorkFiles(maxAgeMillis: Long = 6L * 60 * 60 * 1000) {
        val cutoff = System.currentTimeMillis() - maxAgeMillis
        runCatching {
            listOf(tempRoot, scratchDir, imagesDir, importsDir).forEach { root ->
                root.listFiles()?.forEach { file ->
                    if (file.lastModified() >= cutoff) return@forEach
                    if (file.isDirectory) runCatching { file.deleteRecursively() }
                    else runCatching { file.delete() }
                }
            }
        }
    }

    fun cacheSizeBytes(): Long = runCatching {
        tempRoot.walkTopDown().filter { it.isFile }.sumOf { it.length() } +
            File(context.cacheDir, "thumbs").let { if (it.exists()) it.walkTopDown().filter { f -> f.isFile }.sumOf { f -> f.length() } else 0L }
    }.getOrDefault(0L)

    fun importUriForPreview(uri: Uri): File? = importUri(uri, tempRoot).let {
        (it as? AppResult.Success)?.value
    }
}
