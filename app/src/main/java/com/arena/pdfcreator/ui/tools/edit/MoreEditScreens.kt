package com.arena.pdfcreator.ui.tools.edit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.viewModelScope
import com.arena.pdfcreator.core.pdf.PdfOperationResult
import com.arena.pdfcreator.domain.DocumentRepository
import com.arena.pdfcreator.file.FileStore
import com.arena.pdfcreator.pdf.EditEngine
import com.arena.pdfcreator.pdf.EditOperation
import com.arena.pdfcreator.pdf.PageNormalizer
import com.arena.pdfcreator.pdf.PageOpsEngine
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

// ------------------------------------------------------------------ header/footer

@HiltViewModel
class HeaderFooterViewModel @Inject constructor(
    fileStore: FileStore,
    repository: DocumentRepository,
    private val engine: EditEngine
) : SinglePdfToolViewModel(fileStore, repository) {
    private val _header = MutableStateFlow("")
    val header: StateFlow<String> = _header
    private val _footer = MutableStateFlow("")
    val footer: StateFlow<String> = _footer
    private val _size = MutableStateFlow(9f)
    val size: StateFlow<Float> = _size

    fun setHeader(v: String) { _header.value = v }
    fun setFooter(v: String) { _footer.value = v }
    fun setSize(v: Float) { _size.value = v }

    fun apply() {
        val input = _input.value ?: return
        val op = EditOperation.HeaderFooter(_header.value, _footer.value, _size.value)
        runTool(
            toolId = "header_footer",
            summary = input.displayName,
            block = {
                val output = fileStore.newDocumentPath("${input.displayName.substringBeforeLast('.')}_header")
                engine.apply(EditEngine.Request(input.local, output, listOf(op)), progressListener, cancellation)
            },
            onSuccess = { result ->
                val (published, id) = publish(result.primary, "header_footer")
                ToolResult(listOf(published.absolutePath), result.pageCount, result.originalSizeBytes, published.length(), id)
            }
        )
    }
}

@Composable
fun HeaderFooterScreen(strings: AppStrings, onBack: () -> Unit, onHome: () -> Unit, viewModel: HeaderFooterViewModel = hiltViewModel()) {
    val input by viewModel.input.collectAsState()
    val header by viewModel.header.collectAsState()
    val footer by viewModel.footer.collectAsState()
    val size by viewModel.size.collectAsState()
    val tool by viewModel.state.collectAsState()
    val pick = rememberPdfPicker(viewModel::select)
    ToolScreenLayout("Header & Footer", strings, onBack, onHome, actionLabel = "Apply",
        actionEnabled = input != null && (header.isNotBlank() || footer.isNotBlank()) && !tool.busy,
        onAction = viewModel::apply) {
        PdfPickerCard(input, strings, pick, viewModel::clearInput)
        AppCard(modifier = Modifier.fillMaxWidth()) {
            Column {
                OutlinedTextField(header, viewModel::setHeader, label = { Text("Header text") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(footer, viewModel::setFooter, label = { Text("Footer text") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Text("Font size: ${size.toInt()}", style = PdfType.caption)
                Slider(value = size, onValueChange = viewModel::setSize, valueRange = 7f..18f)
            }
        }
        InfoNote("Header and footer text is drawn on every page of the new document, centred.")
    }
    ToolFeedback(tool, strings, viewModel::clearError, viewModel::cancel)
}

// ------------------------------------------------------------------ crop

@HiltViewModel
class CropViewModel @Inject constructor(
    fileStore: FileStore,
    repository: DocumentRepository
) : SinglePdfToolViewModel(fileStore, repository) {
    private val _margin = MutableStateFlow(24f)
    val margin: StateFlow<Float> = _margin
    fun setMargin(v: Float) { _margin.value = v }

    fun apply() {
        val input = _input.value ?: return
        val m = _margin.value
        runTool(
            toolId = "crop",
            summary = input.displayName,
            block = {
                val output = fileStore.newDocumentPath("${input.displayName.substringBeforeLast('.')}_cropped")
                PageNormalizer.crop(input.local, output, m, m, m, m)
            },
            onSuccess = { result ->
                val (published, id) = publish(result.primary, "crop")
                ToolResult(listOf(published.absolutePath), result.pageCount, result.originalSizeBytes, published.length(), id)
            }
        )
    }
}

@Composable
fun CropScreen(strings: AppStrings, onBack: () -> Unit, onHome: () -> Unit, viewModel: CropViewModel = hiltViewModel()) {
    val input by viewModel.input.collectAsState()
    val margin by viewModel.margin.collectAsState()
    val tool by viewModel.state.collectAsState()
    val pick = rememberPdfPicker(viewModel::select)
    ToolScreenLayout("Crop PDF", strings, onBack, onHome, actionLabel = "Crop pages",
        actionEnabled = input != null && !tool.busy, onAction = viewModel::apply) {
        PdfPickerCard(input, strings, pick, viewModel::clearInput)
        AppCard(modifier = Modifier.fillMaxWidth()) {
            Column {
                Text("Crop ${margin.toInt()} pt from each edge", style = PdfType.cardTitle)
                Slider(value = margin, onValueChange = viewModel::setMargin, valueRange = 0f..120f)
                Text("Cropping changes the visible area (CropBox). Content is retained and can be restored by a later crop.", style = PdfType.caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    ToolFeedback(tool, strings, viewModel::clearError, viewModel::cancel)
}

// ------------------------------------------------------------------ add text / image

@HiltViewModel
class AddTextViewModel @Inject constructor(
    fileStore: FileStore,
    repository: DocumentRepository,
    private val engine: EditEngine
) : SinglePdfToolViewModel(fileStore, repository) {
    private val _text = MutableStateFlow("")
    val text: StateFlow<String> = _text
    private val _page = MutableStateFlow(0)
    val page: StateFlow<Int> = _page
    private val _x = MutableStateFlow(72f)
    val x: StateFlow<Float> = _x
    private val _y = MutableStateFlow(700f)
    val y: StateFlow<Float> = _y
    private val _size = MutableStateFlow(16f)
    val size: StateFlow<Float> = _size

    fun setText(v: String) { _text.value = v }
    fun setPage(v: Int) { _page.value = v }
    fun setX(v: Float) { _x.value = v }
    fun setY(v: Float) { _y.value = v }
    fun setSize(v: Float) { _size.value = v }

    fun apply() {
        val input = _input.value ?: return
        val op = EditOperation.Text(_page.value, _text.value, _x.value, _y.value, _size.value)
        runTool(
            toolId = "add_text",
            summary = input.displayName,
            block = {
                val output = fileStore.newDocumentPath("${input.displayName.substringBeforeLast('.')}_text")
                engine.apply(EditEngine.Request(input.local, output, listOf(op)), progressListener, cancellation)
            },
            onSuccess = { result ->
                val (published, id) = publish(result.primary, "add_text")
                ToolResult(listOf(published.absolutePath), result.pageCount, result.originalSizeBytes, published.length(), id)
            }
        )
    }
}

@Composable
fun AddTextScreen(strings: AppStrings, onBack: () -> Unit, onHome: () -> Unit, viewModel: AddTextViewModel = hiltViewModel()) {
    val input by viewModel.input.collectAsState()
    val text by viewModel.text.collectAsState()
    val page by viewModel.page.collectAsState()
    val x by viewModel.x.collectAsState()
    val y by viewModel.y.collectAsState()
    val size by viewModel.size.collectAsState()
    val tool by viewModel.state.collectAsState()
    val pick = rememberPdfPicker(viewModel::select)
    ToolScreenLayout("Add Text", strings, onBack, onHome, actionLabel = "Add text",
        actionEnabled = input != null && text.isNotBlank() && !tool.busy, onAction = viewModel::apply) {
        PdfPickerCard(input, strings, pick, viewModel::clearInput)
        AppCard(modifier = Modifier.fillMaxWidth()) {
            Column {
                OutlinedTextField(text, viewModel::setText, label = { Text("Text") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    LabeledSlider("X: ${x.toInt()}", x, 0f, 600f) { viewModel.setX(it) }
                    LabeledSlider("Y: ${y.toInt()}", y, 0f, 820f) { viewModel.setY(it) }
                }
                LabeledSlider("Size: ${size.toInt()}", size, 8f, 48f) { viewModel.setSize(it) }
                Text("Page ${page + 1}", style = PdfType.caption)
                Slider(
                    value = page.toFloat(),
                    onValueChange = { viewModel.setPage(it.toInt()) },
                    valueRange = 0f..((input?.pageCount ?: 1) - 1).coerceAtLeast(1).toFloat(),
                    steps = 0
                )
            }
        }
    }
    ToolFeedback(tool, strings, viewModel::clearError, viewModel::cancel)
}

@Composable
private fun LabeledSlider(label: String, value: Float, from: Float, to: Float, onChange: (Float) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(label, style = PdfType.caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Slider(value = value.coerceIn(from, to), onValueChange = onChange, valueRange = from..to)
    }
}

@HiltViewModel
class AddImageViewModel @Inject constructor(
    fileStore: FileStore,
    repository: DocumentRepository,
    private val engine: EditEngine
) : SinglePdfToolViewModel(fileStore, repository) {
    private val _image = MutableStateFlow<java.io.File?>(null)
    val image: StateFlow<java.io.File?> = _image
    private val _page = MutableStateFlow(0)
    val page: StateFlow<Int> = _page
    private val _width = MutableStateFlow(200f)
    val width: StateFlow<Float> = _width

    fun setImage(uri: android.net.Uri) {
        viewModelScope.launch {
            val file = withContext(Dispatchers.IO) {
                (fileStore.cacheImageFor(uri) as? com.arena.pdfcreator.core.AppResult.Success)?.value
            }
            _image.value = file
        }
    }
    fun setPage(v: Int) { _page.value = v }
    fun setWidth(v: Float) { _width.value = v }

    fun apply() {
        val input = _input.value ?: return
        val imageFile = _image.value ?: return
        runTool(
            toolId = "add_image",
            summary = input.displayName,
            block = {
                val dims = com.arena.pdfcreator.pdf.ImageCodec.dimensions(imageFile)
                val w = _width.value
                val h = w * dims.height / dims.width
                val op = EditOperation.Image(_page.value, imageFile, 72f, 600f - h, w, h)
                val output = fileStore.newDocumentPath("${input.displayName.substringBeforeLast('.')}_image")
                engine.apply(EditEngine.Request(input.local, output, listOf(op)), progressListener, cancellation)
            },
            onSuccess = { result ->
                val (published, id) = publish(result.primary, "add_image")
                ToolResult(listOf(published.absolutePath), result.pageCount, result.originalSizeBytes, published.length(), id)
            }
        )
    }
}

@Composable
fun AddImageScreen(strings: AppStrings, onBack: () -> Unit, onHome: () -> Unit, viewModel: AddImageViewModel = hiltViewModel()) {
    val input by viewModel.input.collectAsState()
    val image by viewModel.image.collectAsState()
    val width by viewModel.width.collectAsState()
    val page by viewModel.page.collectAsState()
    val tool by viewModel.state.collectAsState()
    val pick = rememberPdfPicker(viewModel::select)
    val imagePicker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()
    ) { uri -> if (uri != null) viewModel.setImage(uri) }

    ToolScreenLayout("Add Image", strings, onBack, onHome, actionLabel = "Place image",
        actionEnabled = input != null && image != null && !tool.busy, onAction = viewModel::apply) {
        PdfPickerCard(input, strings, pick, viewModel::clearInput)
        AppCard(modifier = Modifier.fillMaxWidth(), onClick = {
            imagePicker.launch(
                androidx.activity.result.PickVisualMediaRequest(
                    androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly
                )
            )
        }) {
            Column {
                Text(if (image == null) "Pick an image to place" else image!!.name, style = PdfType.cardTitle)
                Text("Inserted into the page without resampling", style = PdfType.caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        AppCard(modifier = Modifier.fillMaxWidth()) {
            Column {
                LabeledSlider("Width: ${width.toInt()} pt", width, 40f, 500f) { viewModel.setWidth(it) }
                Text("Page ${page + 1}", style = PdfType.caption)
                Slider(
                    value = page.toFloat(),
                    onValueChange = { viewModel.setPage(it.toInt()) },
                    valueRange = 0f..((input?.pageCount ?: 1) - 1).coerceAtLeast(1).toFloat()
                )
            }
        }
    }
    ToolFeedback(tool, strings, viewModel::clearError, viewModel::cancel)
}
