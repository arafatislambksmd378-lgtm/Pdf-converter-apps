package com.arena.pdfcreator.ui.tools.create

import android.net.Uri
import androidx.lifecycle.viewModelScope
import com.arena.pdfcreator.core.AppError
import com.arena.pdfcreator.core.AppErrorCode
import com.arena.pdfcreator.core.AppResult
import com.arena.pdfcreator.core.image.ImageAlignment
import com.arena.pdfcreator.core.image.ImageFitMode
import com.arena.pdfcreator.core.image.ImageSource
import com.arena.pdfcreator.core.image.ImageThumbnails
import com.arena.pdfcreator.core.image.ImageToPdfOptions
import com.arena.pdfcreator.core.pdf.Orientation
import com.arena.pdfcreator.core.pdf.PageSizeMm
import com.arena.pdfcreator.core.pdf.PdfOperationResult
import com.arena.pdfcreator.datastore.SettingsRepository
import com.arena.pdfcreator.domain.DocumentRepository
import com.arena.pdfcreator.file.FileStore
import com.arena.pdfcreator.pdf.ImageCodec
import com.arena.pdfcreator.pdf.ImageToPdfEngine
import com.arena.pdfcreator.pdf.PdfIo
import com.arena.pdfcreator.ui.tools.BaseToolViewModel
import com.arena.pdfcreator.ui.tools.ToolResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.coroutineContext
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject

private val selectedImageIdCounter = AtomicLong(1L)
private fun nextSelectedImageId(): Long = selectedImageIdCounter.getAndIncrement()

/**
 * One image in the batch.
 *
 * [id] is a stable identity for Compose list keys: it survives rotation and
 * reordering (both are `copy` operations) and is unique even when the same file
 * is added twice, which a path-based key cannot guarantee.
 */
data class SelectedImage(
    val source: ImageSource,
    val uri: Uri? = null,
    val rotation: Int = 0,
    val id: Long = nextSelectedImageId()
)

data class ImagesToPdfState(
    val images: List<SelectedImage> = emptyList(),
    val options: ImageToPdfOptions = ImageToPdfOptions(),
    val importing: Boolean = false,
    val importedCount: Int = 0,
    /** Total images in the running import, 0 when idle. */
    val importTotal: Int = 0,
    val importMessage: String? = null,
    val totalBytes: Long = 0
)

@HiltViewModel
class ImagesToPdfViewModel @Inject constructor(
    fileStore: FileStore,
    repository: DocumentRepository,
    private val engine: ImageToPdfEngine,
    private val settingsRepository: SettingsRepository
) : BaseToolViewModel(fileStore, repository) {

    private val _images = MutableStateFlow(ImagesToPdfState())
    val imagesState: StateFlow<ImagesToPdfState> = _images

    private var importJob: Job? = null

    /**
     * How many imported images are merged into the state in one update. Large
     * batches publish in small groups: the grid stays responsive and the progress
     * counter is accurate, without a recomposition per file.
     */
    private val importFlushBatch = 8

    init {
        viewModelScope.launch {
            settingsRepository.settings.collect { settings ->
                _images.update { current ->
                    current.copy(
                        options = current.options.copy(
                            pageSize = PageSizeMm.fromLabel(settings.defaultPageSize) ?: PageSizeMm.A4,
                            dpi = settings.defaultDpi,
                            marginMm = settings.defaultMarginMm.toFloat()
                        )
                    )
                }
            }
        }
    }

    /**
     * Adds every picked image. There is deliberately **no count limit**: the only
     * boundaries are the ones the device enforces (free storage, and the
     * per-image lossless decode budget reported by the engine).
     */
    fun addUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        importJob = viewModelScope.launch { importAll(uris) }
    }

    /** Adds every image inside a folder the user granted through SAF. */
    fun addFolder(treeUri: Uri) {
        importJob = viewModelScope.launch {
            _images.update { it.copy(importing = true, importMessage = "Scanning folder") }
            val found = withContext(Dispatchers.IO) { fileStore.listImagesInTree(treeUri) }
            if (found.isEmpty()) {
                _images.update { it.copy(importing = false, importMessage = null) }
                _state.update {
                    it.copy(error = AppError(AppErrorCode.UNSUPPORTED_FORMAT, "No readable images were found in that folder"))
                }
                return@launch
            }
            importAll(found)
        }
    }

    /** Stops a running import; images already imported stay in the batch. */
    fun cancelImport() {
        importJob?.cancel()
        importJob = null
        _images.update { it.copy(importing = false, importMessage = null) }
    }

    private suspend fun importAll(uris: List<Uri>) {
        _images.update {
            it.copy(importing = true, importedCount = 0, importTotal = uris.size, importMessage = "Reading image 1 of ${uris.size}")
        }
        var skipped = 0
        var firstError: AppError? = null
        val pending = mutableListOf<SelectedImage>()
        var pendingBytes = 0L

        uris.forEachIndexed { position, uri ->
            coroutineContext.ensureActive()
            when (val imported = withContext(Dispatchers.IO) { importOne(uri) }) {
                is AppResult.Success -> {
                    pending += imported.value
                    pendingBytes += imported.value.source.sizeBytes
                }
                is AppResult.Failure -> {
                    skipped++
                    if (firstError == null) firstError = imported.error
                }
            }
            val isLast = position == uris.lastIndex
            if (pending.size >= importFlushBatch || isLast) {
                val batch = pending.toList()
                val bytes = pendingBytes
                pending.clear()
                pendingBytes = 0L
                _images.update { state ->
                    val merged = state.images + batch
                    state.copy(
                        images = merged,
                        totalBytes = state.totalBytes + bytes,
                        importedCount = position + 1,
                        importTotal = uris.size,
                        importing = !isLast,
                        importMessage = if (isLast) null else "Imported ${merged.size} of ${uris.size}"
                    )
                }
            } else {
                _images.update {
                    it.copy(importedCount = position + 1, importMessage = "Reading image ${position + 1} of ${uris.size}")
                }
            }
        }

        _images.update { it.copy(importing = false, importTotal = 0) }
        firstError?.let { error ->
            _state.update { it.copy(error = if (skipped == 1) error else error.copy(detail = "$skipped files could not be imported. ${error.detail ?: ""}".trim())) }
        }
    }

    /** Copies one picked image into app storage and reads its real dimensions. */
    private fun importOne(uri: Uri): AppResult<SelectedImage> {
        val name = fileStore.displayName(uri) ?: "image"
        return when (val cached = fileStore.cacheImageFor(uri)) {
            is AppResult.Success -> {
                val file = cached.value
                val dims = runCatching { ImageCodec.dimensions(file) }.getOrNull()
                if (dims == null) {
                    fileStore.deleteImportedImage(file)
                    AppResult.Failure(AppError(AppErrorCode.UNSUPPORTED_FORMAT, name))
                } else {
                    AppResult.Success(
                        SelectedImage(
                            source = ImageSource(
                                file = file,
                                displayName = name,
                                mimeType = dims.mime,
                                width = dims.width,
                                height = dims.height,
                                sizeBytes = file.length()
                            ),
                            uri = uri
                        )
                    )
                }
            }
            is AppResult.Failure -> cached
        }
    }

    fun addLocalFile(file: File, displayName: String = file.name) {
        viewModelScope.launch {
            val dims = withContext(Dispatchers.IO) { runCatching { ImageCodec.dimensions(file) }.getOrNull() } ?: return@launch
            _images.update {
                val merged = it.images + SelectedImage(
                    ImageSource(file, displayName, dims.mime, dims.width, dims.height, file.length())
                )
                it.copy(images = merged, totalBytes = merged.sumOf { image -> image.source.sizeBytes })
            }
        }
    }

    /** Removes an image and deletes the app-owned copy it was imported into. */
    fun remove(index: Int) {
        val removed = _images.value.images.getOrNull(index) ?: return
        _images.update { state ->
            val list = state.images.toMutableList().also { if (index in it.indices) it.removeAt(index) }
            state.copy(images = list, totalBytes = list.sumOf { it.source.sizeBytes })
        }
        releaseImage(removed.source.file)
    }

    fun rotate(index: Int, degrees: Int) = _images.update { state ->
        val list = state.images.toMutableList()
        if (index in list.indices) {
            val item = list[index]
            list[index] = item.copy(rotation = ((item.rotation + degrees) % 360 + 360) % 360)
        }
        state.copy(images = list)
    }

    /** The reorder a drag applies on release, and the arrow buttons apply per tap. */
    fun move(from: Int, to: Int) = _images.update { state ->
        val reordered = reorderImages(state.images, from, to)
        if (reordered === state.images) state else state.copy(images = reordered)
    }

    /** Empties the batch and returns the imported copies to free storage. */
    fun clear() {
        val files = _images.value.images.map { it.source.file }
        _images.update { it.copy(images = emptyList(), totalBytes = 0, importedCount = 0, importTotal = 0, importMessage = null) }
        files.forEach { releaseImage(it) }
    }

    private fun releaseImage(file: File) {
        viewModelScope.launch(Dispatchers.IO) {
            ImageThumbnails.evict(file)
            fileStore.deleteImportedImage(file)
        }
    }

    fun updateOptions(transform: (ImageToPdfOptions) -> ImageToPdfOptions) =
        _images.update { it.copy(options = transform(it.options)) }

    fun setPageSize(size: PageSizeMm) = updateOptions { it.copy(pageSize = size) }
    fun setOrientation(orientation: Orientation) = updateOptions { it.copy(orientation = orientation) }
    fun setDpi(dpi: Int) = updateOptions { it.copy(dpi = dpi) }
    fun setMargin(mm: Float) = updateOptions { it.copy(marginMm = mm) }
    fun setFitMode(mode: ImageFitMode) = updateOptions { it.copy(fitMode = mode) }
    fun setAlignment(alignment: ImageAlignment) = updateOptions { it.copy(alignment = alignment) }
    fun setOneImagePerPage(one: Boolean) = updateOptions { it.copy(oneImagePerPage = one, imagesPerPage = if (one) 1 else maxOf(2, it.imagesPerPage)) }
    fun setImagesPerPage(count: Int) = updateOptions { it.copy(oneImagePerPage = false, imagesPerPage = count.coerceIn(2, 9)) }
    fun setCustomSize(widthMm: Float?, heightMm: Float?) = updateOptions { it.copy(customPageWidthMm = widthMm, customPageHeightMm = heightMm) }
    fun setBackground(argb: Int) = updateOptions { it.copy(backgroundColorArgb = argb) }

    fun createPdf(baseName: String, onDone: (Long) -> Unit) {
        val snapshot = _images.value
        if (snapshot.images.isEmpty() || snapshot.importing) return
        val options = snapshot.options.copy(
            oneImagePerPage = snapshot.options.oneImagePerPage || snapshot.options.imagesPerPage <= 1
        )
        runTool(
            toolId = "images_to_pdf",
            summary = "${snapshot.images.size} images",
            block = {
                val output = fileStore.newDocumentPath(
                    baseName.ifBlank { "Images_${System.currentTimeMillis()}" }
                )
                // Honest storage guard: the export needs room for the PDF itself plus
                // PDFBox scratch space. A reading of 0 means "unknown" and is ignored.
                val free = PdfIo.freeSpaceBytes(output.parentFile ?: fileStore.documentsDir)
                val needed = (snapshot.totalBytes / 2 + 64L * 1024 * 1024)
                if (free in 1 until needed) {
                    throw com.arena.pdfcreator.pdf.PdfFileException(
                        AppErrorCode.INSUFFICIENT_STORAGE,
                        "This batch needs roughly ${needed / (1024 * 1024)} MB of free space, only ${free / (1024 * 1024)} MB is available"
                    )
                }
                engine.create(
                    ImageToPdfEngine.Request(
                        images = snapshot.images.map {
                            it.source.copy(rotationDegrees = it.rotation)
                        },
                        options = options,
                        outputFile = output
                    ),
                    progressListener,
                    cancellation
                )
            },
            onSuccess = { result: PdfOperationResult ->
                val (published, id) = publish(result.primary, "images_to_pdf")
                withContext(Dispatchers.Main) { onDone(id) }
                ToolResult(
                    files = listOf(published.absolutePath),
                    pageCount = result.pageCount,
                    originalBytes = result.originalSizeBytes,
                    outputBytes = published.length(),
                    primaryDocumentId = id,
                    summary = "${result.pageCount} pages from ${snapshot.images.size} images"
                )
            }
        )
    }

    override fun keepHistory(): Boolean = true
}

/**
 * The list move a drag-and-drop reorder performs: the item at [from] ends up at
 * [to] and everything between shifts by one slot. Out-of-range or same-slot moves
 * return the list unchanged (identity, so no recomposition is triggered) instead of
 * throwing.
 *
 * Pure, so the ordering contract behind the grid gesture can be pinned by an
 * ordinary JVM test — see `ImageReorderTest`.
 */
internal fun <T> reorderImages(items: List<T>, from: Int, to: Int): List<T> {
    if (from == to) return items
    if (from !in items.indices || to !in items.indices) return items
    val list = items.toMutableList()
    list.add(to, list.removeAt(from))
    return list
}
