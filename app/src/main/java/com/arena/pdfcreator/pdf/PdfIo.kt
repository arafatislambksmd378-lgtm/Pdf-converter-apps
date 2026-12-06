package com.arena.pdfcreator.pdf

import com.arena.pdfcreator.core.AppError
import com.arena.pdfcreator.core.AppErrorCode
import com.arena.pdfcreator.core.AppResult
import com.arena.pdfcreator.core.pdf.PageSizePt
import com.arena.pdfcreator.core.pdf.PdfInfo
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

/**
 * Low level helpers around PDFBox-Android. All access happens on disk, never in
 * a network call, and never mutates the source document.
 */
object PdfIo {

    /** Magic bytes of a PDF header ("%PDF-"). */
    fun looksLikePdf(file: File): Boolean {
        if (!file.isFile || file.length() < 5) return false
        return try {
            RandomAccessFile(file, "r").use { raf ->
                val buf = ByteArray(5)
                val read = raf.read(buf)
                read == 5 && String(buf, Charsets.US_ASCII) == "%PDF-"
            }
        } catch (e: IOException) {
            false
        }
    }

    fun open(file: File, password: String = ""): PDDocument {
        if (!file.exists()) throw PdfFileException(AppErrorCode.FILE_NOT_FOUND, file.name)
        if (!file.canRead()) throw PdfFileException(AppErrorCode.FILE_NOT_READABLE, file.name)
        if (!looksLikePdf(file)) throw PdfFileException(AppErrorCode.INVALID_PDF, file.name)
        return PDDocument.load(file, password)
    }

    fun openSafely(file: File, password: String = ""): AppResult<PDDocument> = try {
        AppResult.Success(open(file, password))
    } catch (e: InvalidPasswordException) {
        AppResult.Failure(
            AppError(
                if (password.isEmpty()) AppErrorCode.ENCRYPTED_PDF else AppErrorCode.WRONG_PASSWORD,
                e.message, e
            )
        )
    } catch (e: PdfFileException) {
        AppResult.Failure(AppError(e.code, e.message, e))
    } catch (e: OutOfMemoryError) {
        AppResult.Failure(AppError(AppErrorCode.OUT_OF_MEMORY, e.message, e))
    } catch (e: Exception) {
        AppResult.Failure(AppError(AppErrorCode.INVALID_PDF, e.message, e))
    }

    fun info(file: File, password: String = ""): AppResult<PdfInfo> {
        val opened = openSafely(file, password)
        return when (opened) {
            is AppResult.Failure -> opened
            is AppResult.Success -> {
                val doc = opened.value
                try {
                    val meta = doc.documentInformation
                    val sizes = doc.pages.map {
                        PageSizePt(it.mediaBox.width, it.mediaBox.height)
                    }
                    AppResult.Success(
                        PdfInfo(
                            file = file,
                            pageCount = doc.numberOfPages,
                            isEncrypted = doc.isEncrypted,
                            title = meta?.title?.takeIf { it.isNotBlank() },
                            author = meta?.author?.takeIf { it.isNotBlank() },
                            subject = meta?.subject?.takeIf { it.isNotBlank() },
                            creator = meta?.creator?.takeIf { it.isNotBlank() },
                            producer = meta?.producer?.takeIf { it.isNotBlank() },
                            pdfVersion = "${doc.version}.0",
                            pageSizes = sizes,
                            fileSizeBytes = file.length()
                        )
                    )
                } catch (e: Exception) {
                    AppResult.Failure(AppError(AppErrorCode.INVALID_PDF, e.message, e))
                } finally {
                    runCatching { doc.close() }
                }
            }
        }
    }

    fun pageCount(file: File): Int = open(file).use { it.numberOfPages }

    /** Saves to a brand new file, never overwriting an existing source. */
    fun saveTo(doc: PDDocument, output: File) {
        output.parentFile?.mkdirs()
        val tmp = File(output.parentFile, "${output.name}.tmp")
        doc.save(tmp)
        if (output.exists()) output.delete()
        if (!tmp.renameTo(output)) {
            tmp.copyTo(output, overwrite = true)
            tmp.delete()
        }
        if (!output.exists() || output.length() == 0L) {
            throw PdfFileException(AppErrorCode.OUTPUT_WRITE_FAILED, output.name)
        }
    }

    /**
     * Returns a page sized copy. Never mutates the passed page.
     */
    fun pageSize(page: PDPage): PageSizePt =
        PageSizePt(page.mediaBox.width, page.mediaBox.height)

    fun rotatePage(page: PDPage, degrees: Int) {
        val current = page.rotation
        val next = ((current + degrees) % 360 + 360) % 360
        page.rotation = next
    }
}

class PdfFileException(val code: AppErrorCode, override val message: String) : IOException(message)

/** Unique output naming that never collides with an existing user file. */
object OutputNaming {
    fun uniqueFile(dir: File, baseName: String, extension: String = "pdf"): File {
        val safeBase = baseName.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().ifBlank { "document" }
        var candidate = File(dir, "$safeBase.$extension")
        var i = 1
        while (candidate.exists()) {
            candidate = File(dir, "$safeBase ($i).$extension")
            i++
        }
        return candidate
    }

    fun uniqueDir(parent: File, baseName: String): File {
        var candidate = File(parent, baseName)
        var i = 1
        while (candidate.exists()) {
            candidate = File(parent, "$baseName ($i)")
            i++
        }
        candidate.mkdirs()
        return candidate
    }
}
