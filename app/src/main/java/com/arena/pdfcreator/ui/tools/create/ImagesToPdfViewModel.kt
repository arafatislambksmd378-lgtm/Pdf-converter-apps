package com.arena.pdfcreator.ui.tools.create

import android.net.Uri
import androidx.lifecycle.viewModelScope
import com.arena.pdfcreator.core.image.ImageSource
import com.arena.pdfcreator.core.image.ImageToPdfOptions
import com.arena.pdfcreator.core.pdf.Orientation
import com.arena.pdfcreator.core.pdf.PageSizeMm
import com.arena.pdfcreator.core.image.ImageFitMode
import com.arena.pdfcreator.core.image.ImageAlignment
import com.arena.pdfcreator.core.pdf.PdfOperationResult
import com.arena.pdfcreator.datastore.SettingsRepository
import com.arena.pdfcreator.domain.DocumentRepository
import com.arena.pdfcreator.file.FileStore
import com.arena.pdfcreator.pdf.ImageCodec
import com.arena.pdfcreator.pdf.ImageToPdfEngine
import com.arena.pdfcreator.ui.tools.BaseToolViewModel
import com.arena.pdfcreator.ui.tools.ToolResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class SelectedImage(
    val source: ImageSource,
    val uri: Uri? = null,
    val rotation: Int = 0
)

data class ImagesToPdfState(
    val images: List<SelectedImage> = emptyList(),
    val options: ImageToPdfOptions = ImageToPdfOptions(),
    val importing: Boolean = false,
    val importedCount: Int = 0,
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

    fun addUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _images.update { it.copy(importing = true, importedCount = 0) }
            val added = withContext(Dispatchers.IO) {
                uris.mapNotNull { uri ->
                    val name = fileStore.displayName(uri) ?: "image"
                    when (val result = fileStore.cacheImageFor(uri)) {
                        is com.arena.pdfcreator.core.AppResult.Success -> {
                            val file = result.value
                            val dims = runCatching { ImageCodec.dimensions(file) }.getOrNull() ?: return@mapNotNull null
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
                        }
                        is com.arena.pdfcreator.core.AppResult.Failure -> null
                    }
                }
            }
            _images.update { current ->
                val merged = current.images + added
                current.copy(
                    images = merged,
                    importing = false,
                    importedCount = added.size,
                    totalBytes = merged.sumOf { it.source.sizeBytes }
                )
            }
        }
    }

    fun addLocalFile(file: java.io.File, displayName: String = file.name) {
        viewModelScope.launch {
            val dims = withContext(Dispatchers.IO) { runCatching { ImageCodec.dimensions(file) }.getOrNull() } ?: return@launch
            _images.update {
                it.copy(
                    images = it.images + SelectedImage(
                        ImageSource(file, displayName, dims.mime, dims.width, dims.height, file.length())
                    ),
                    totalBytes = it.images.sumOf { i -> i.source.sizeBytes } + file.length()
                )
            }
        }
    }

    fun remove(index: Int) = _images.update { state ->
        val list = state.images.toMutableList().also { if (index in it.indices) it.removeAt(index) }
        state.copy(images = list, totalBytes = list.sumOf { it.source.sizeBytes })
    }

    fun rotate(index: Int, degrees: Int) = _images.update { state ->
        val list = state.images.toMutableList()
        if (index in list.indices) {
            val item = list[index]
            list[index] = item.copy(rotation = ((item.rotation + degrees) % 360 + 360) % 360)
        }
        state.copy(images = list)
    }

    fun move(from: Int, to: Int) = _images.update { state ->
        if (from !in state.images.indices || to !in state.images.indices) return@update state
        val list = state.images.toMutableList()
        val item = list.removeAt(from)
        list.add(to, item)
        state.copy(images = list)
    }

    fun clear() = _images.update { it.copy(images = emptyList(), totalBytes = 0) }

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
        if (snapshot.images.isEmpty()) return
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
                    summary = "${result.pageCount} pages"
                )
            }
        )
    }

    override fun keepHistory(): Boolean = true
}
