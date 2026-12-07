package com.arena.pdfcreator.ui.tools.convert

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.viewModelScope
import com.arena.pdfcreator.core.pdf.PageRange
import com.arena.pdfcreator.core.pdf.PdfOperationResult
import com.arena.pdfcreator.domain.DocumentRepository
import com.arena.pdfcreator.file.FileStore
import com.arena.pdfcreator.pdf.ExtractEngine
import com.arena.pdfcreator.pdf.PdfToImagesEngine
import com.arena.pdfcreator.ui.designsystem.AppCard
import com.arena.pdfcreator.ui.i18n.AppStrings
import com.arena.pdfcreator.ui.theme.PdfType
import com.arena.pdfcreator.ui.tools.InfoNote
import com.arena.pdfcreator.ui.tools.PdfPickerCard
import com.arena.pdfcreator.ui.tools.SinglePdfToolViewModel
import com.arena.pdfcreator.ui.tools.ToolFeedback
import com.arena.pdfcreator.ui.tools.ToolResult
import com.arena.pdfcreator.ui.tools.ToolScreenLayout
import com.arena.pdfcreator.ui.tools.rememberPdfPicker
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

// ---------------------------------------------------------------- PDF to images

data class ToImagesState(
    val format: PdfToImagesEngine.Format = PdfToImagesEngine.Format.JPG,
    val dpi: Int = 150,
    val quality: Int = 92,
    val pageSpec: String = "",
    val useAll: Boolean = true
)

@HiltViewModel
class PdfToImagesViewModel @Inject constructor(
    fileStore: FileStore,
    repository: DocumentRepository,
    private val engine: PdfToImagesEngine
) : SinglePdfToolViewModel(fileStore, repository) {

    private val _convert = MutableStateFlow(ToImagesState())
    val convert: StateFlow<ToImagesState> = _convert

    fun setFormat(format: PdfToImagesEngine.Format) = _convert.update { it.copy(format = format) }
    fun setDpi(dpi: Int) = _convert.update { it.copy(dpi = dpi) }
    fun setQuality(quality: Int) = _convert.update { it.copy(quality = quality) }
    fun setPageSpec(spec: String) = _convert.update { it.copy(pageSpec = spec, useAll = false) }
    fun setUseAll(all: Boolean) = _convert.update { it.copy(useAll = all) }

    fun convert() {
        val input = _input.value ?: return
        val snapshot = _convert.value
        val pages = if (snapshot.useAll) {
            PageRange.all(input.pageCount)
        } else {
            runCatching { PageRange.parse(snapshot.pageSpec, input.pageCount) }.getOrDefault(emptyList())
        }
        if (pages.isEmpty()) return
        runTool(
            toolId = "pdf_to_images",
            summary = input.displayName,
            block = {
                val dir = fileStore.newExportDir(input.displayName.substringBeforeLast('.'))
                engine.convert(
                    PdfToImagesEngine.Request(
                        input = input.local,
                        outputDir = dir,
                        format = snapshot.format,
                        dpi = snapshot.dpi,
                        quality = snapshot.quality,
                        pages = pages,
                        baseName = input.displayName.substringBeforeLast('.')
                    ),
                    progressListener,
                    cancellation
                )
            },
            onSuccess = { result: PdfOperationResult ->
                ToolResult(
                    files = result.outputFiles.map { it.absolutePath },
                    pageCount = result.pageCount,
                    originalBytes = result.originalSizeBytes,
                    outputBytes = result.outputFiles.sumOf { it.length() },
                    summary = "${result.outputFiles.size} images",
                    directory = result.outputFiles.firstOrNull()?.parent
                )
            }
        )
    }
}

@Composable
fun PdfToImagesScreen(
    strings: AppStrings,
    onBack: () -> Unit,
    onHome: () -> Unit,
    bottomBar: @Composable () -> Unit,
    viewModel: PdfToImagesViewModel = hiltViewModel()
) {
    val input by viewModel.input.collectAsState()
    val state by viewModel.convert.collectAsState()
    val tool by viewModel.state.collectAsState()
    val pick = rememberPdfPicker(viewModel::select)

    ToolScreenLayout(
        title = "PDF to Images",
        strings = strings,
        onBack = onBack,
        onHome = onHome,
        bottomBar = bottomBar,
        actionLabel = strings.convert,
        actionEnabled = input != null && !tool.busy,
        onAction = viewModel::convert
    ) {
        PdfPickerCard(input, strings, pick, viewModel::clearInput)

        AppCard(modifier = Modifier.fillMaxWidth()) {
            Column {
                Text(strings.imageFormat, style = PdfType.cardTitle)
                Spacer(Modifier.height(6.dp))
                PdfToImagesEngine.Format.entries.forEach { format ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = state.format == format, onClick = { viewModel.setFormat(format) })
                        Text(format.name, style = PdfType.body)
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text("DPI: ${state.dpi}", style = PdfType.caption)
                Slider(
                    value = state.dpi.toFloat(),
                    onValueChange = { viewModel.setDpi(it.toInt()) },
                    valueRange = 72f..600f,
                    steps = 5
                )
                if (state.format != PdfToImagesEngine.Format.PNG) {
                    Text("${strings.quality}: ${state.quality}", style = PdfType.caption)
                    Slider(
                        value = state.quality.toFloat(),
                        onValueChange = { viewModel.setQuality(it.toInt()) },
                        valueRange = 40f..100f
                    )
                }
            }
        }

        AppCard(modifier = Modifier.fillMaxWidth()) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = state.useAll, onClick = { viewModel.setUseAll(true) })
                    Text("All pages", style = PdfType.body)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = !state.useAll, onClick = { viewModel.setUseAll(false) })
                    Text("Page range", style = PdfType.body)
                }
                if (!state.useAll) {
                    OutlinedTextField(
                        value = state.pageSpec,
                        onValueChange = viewModel::setPageSpec,
                        label = { Text("e.g. 1-3,5,8") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
        InfoNote("Images are rendered from the real PDF page content at the chosen DPI and saved to the app's Exports folder.")
    }

    ToolFeedback(tool, strings, viewModel::clearError, viewModel::cancel)
}

// ---------------------------------------------------------------- PDF to text

@HiltViewModel
class PdfToTextViewModel @Inject constructor(
    fileStore: FileStore,
    repository: DocumentRepository,
    private val engine: ExtractEngine
) : SinglePdfToolViewModel(fileStore, repository) {

    fun convert() {
        val input = _input.value ?: return
        runTool(
            toolId = "pdf_to_text",
            summary = input.displayName,
            block = {
                val output = fileStore.newDocumentPath(input.displayName.substringBeforeLast('.'), "txt")
                engine.toText(ExtractEngine.TextRequest(input.local, output))
            },
            onSuccess = { result: PdfOperationResult ->
                ToolResult(
                    files = listOf(result.primary.absolutePath),
                    pageCount = result.pageCount,
                    originalBytes = result.originalSizeBytes,
                    outputBytes = result.primary.length(),
                    summary = "text extracted"
                )
            }
        )
    }
}

@Composable
fun PdfToTextScreen(
    strings: AppStrings,
    onBack: () -> Unit,
    onHome: () -> Unit,
    bottomBar: @Composable () -> Unit,
    viewModel: PdfToTextViewModel = hiltViewModel()
) {
    val input by viewModel.input.collectAsState()
    val tool by viewModel.state.collectAsState()
    val pick = rememberPdfPicker(viewModel::select)
    ToolScreenLayout(
        title = "PDF to Text",
        strings = strings,
        onBack = onBack,
        onHome = onHome,
        bottomBar = bottomBar,
        actionLabel = "Extract text",
        actionEnabled = input != null && !tool.busy,
        onAction = viewModel::convert
    ) {
        PdfPickerCard(input, strings, pick, viewModel::clearInput)
        InfoNote("Text is extracted from the document's existing text layer, entirely on this device. Scanned PDFs with no text layer cannot yield text: OCR (optical character recognition) is not available in this build because no offline OCR engine with a redistributable Bengali model is bundled. Nothing is ever sent to a server.")
    }
    ToolFeedback(tool, strings, viewModel::clearError, viewModel::cancel)
}

// ---------------------------------------------------------------- extract images

@HiltViewModel
class ExtractImagesViewModel @Inject constructor(
    fileStore: FileStore,
    repository: DocumentRepository,
    private val engine: ExtractEngine
) : SinglePdfToolViewModel(fileStore, repository) {

    fun extract() {
        val input = _input.value ?: return
        runTool(
            toolId = "extract_images",
            summary = input.displayName,
            block = {
                val dir = fileStore.newExportDir(input.displayName.substringBeforeLast('.'))
                engine.extractImages(
                    ExtractEngine.ImageRequest(input.local, dir, input.displayName.substringBeforeLast('.')),
                    progressListener,
                    cancellation
                )
            },
            onSuccess = { result: PdfOperationResult ->
                ToolResult(
                    files = result.outputFiles.map { it.absolutePath },
                    pageCount = result.pageCount,
                    originalBytes = result.originalSizeBytes,
                    outputBytes = result.outputFiles.sumOf { it.length() },
                    summary = "${result.outputFiles.size} images",
                    directory = result.outputFiles.firstOrNull()?.parent
                )
            }
        )
    }
}

@Composable
fun ExtractImagesScreen(
    strings: AppStrings,
    onBack: () -> Unit,
    onHome: () -> Unit,
    bottomBar: @Composable () -> Unit,
    viewModel: ExtractImagesViewModel = hiltViewModel()
) {
    val input by viewModel.input.collectAsState()
    val tool by viewModel.state.collectAsState()
    val pick = rememberPdfPicker(viewModel::select)
    ToolScreenLayout(
        title = "Extract Images",
        strings = strings,
        onBack = onBack,
        onHome = onHome,
        bottomBar = bottomBar,
        actionLabel = "Extract images",
        actionEnabled = input != null && !tool.busy,
        onAction = viewModel::extract
    ) {
        PdfPickerCard(input, strings, pick, viewModel::clearInput)
        InfoNote("Embedded images are exported using their original encoded stream when the format allows it, so JPEG images keep their original quality.")
    }
    ToolFeedback(tool, strings, viewModel::clearError, viewModel::cancel)
}
