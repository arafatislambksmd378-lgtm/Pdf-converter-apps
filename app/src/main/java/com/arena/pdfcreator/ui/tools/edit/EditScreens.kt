package com.arena.pdfcreator.ui.tools.edit

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Opacity
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.viewModelScope
import com.arena.pdfcreator.core.pdf.PdfOperationResult
import com.arena.pdfcreator.domain.DocumentRepository
import com.arena.pdfcreator.file.FileStore
import com.arena.pdfcreator.pdf.EditEngine
import com.arena.pdfcreator.pdf.EditOperation
import com.arena.pdfcreator.pdf.PageOpsEngine
import com.arena.pdfcreator.pdf.PdfIo
import com.arena.pdfcreator.ui.designsystem.AppCard
import com.arena.pdfcreator.ui.designsystem.EmptyState
import com.arena.pdfcreator.ui.designsystem.ScreenHeader
import com.arena.pdfcreator.ui.i18n.AppStrings
import com.arena.pdfcreator.ui.navigation.Routes
import com.arena.pdfcreator.ui.theme.PdfType
import com.arena.pdfcreator.ui.theme.ScreenPadding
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
import java.io.File
import javax.inject.Inject

// ------------------------------------------------------------------ hub screen

@Composable
fun EditPdfScreen(
    strings: AppStrings,
    onBack: () -> Unit,
    onHome: () -> Unit,
    bottomBar: @Composable () -> Unit,
    onOpenWorkspace: (Long) -> Unit,
    onOpenTool: (String) -> Unit,
    viewModel: EditHubViewModel = hiltViewModel()
) {
    val documents by viewModel.documents.collectAsState()
    val pick = rememberPdfPicker { uri ->
        viewModel.importAndOpen(uri) { docId -> onOpenWorkspace(docId) }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(title = "Edit PDF", onBack = onBack, onHome = onHome)
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = ScreenPadding)
                .verticalScrollCompat(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ToolEditorPicker(strings, pick)

            Text(strings.editTools, style = PdfType.cardTitle, color = MaterialTheme.colorScheme.onBackground)
            val tools = listOf(
                Triple(strings.addText, Icons.Filled.TextFields, Routes.AddText),
                Triple(strings.addImage, Icons.Filled.Image, Routes.AddImage),
                Triple(strings.watermark, Icons.Filled.Opacity, Routes.Watermark),
                Triple(strings.signPdf, Icons.Filled.Draw, Routes.SignPdf),
                Triple(strings.pageNumbers, Icons.Filled.FormatListNumbered, Routes.PageNumbers),
                Triple(strings.redact, Icons.Filled.AutoFixHigh, Routes.Redact),
                Triple("Header/Footer", Icons.Filled.Description, Routes.HeaderFooter),
                Triple("Organize", Icons.Filled.Add, Routes.PageOrganizer),
                Triple("Rotate", Icons.Filled.Add, Routes.RotatePages),
                Triple("Crop", Icons.Filled.Add, Routes.Crop)
            )
            tools.chunked(3).forEach { rowItems ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    rowItems.forEach { (label, icon, route) ->
                        EditorToolTile(label, icon, Modifier.weight(1f)) { onOpenTool(route) }
                    }
                    repeat(3 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                }
            }

            if (documents.isNotEmpty()) {
                Text("Your documents", style = PdfType.cardTitle, color = MaterialTheme.colorScheme.onBackground)
                documents.take(6).forEach { doc ->
                    AppCard(modifier = Modifier.fillMaxWidth(), padding = 12, onClick = { onOpenWorkspace(doc.id) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFFFFEEEC)),
                                contentAlignment = Alignment.Center
                            ) { Text("PDF", style = PdfType.caption.copy(fontSize = 9.sp), color = Color(0xFFE23B2E)) }
                            Column(modifier = Modifier.weight(1f).padding(start = 10.dp)) {
                                Text(doc.displayName, style = PdfType.label, maxLines = 1)
                                Text("${doc.pageCount} pages", style = PdfType.caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
        }
        bottomBar()
    }
}

@Composable
private fun ToolEditorPicker(strings: AppStrings, onPick: () -> Unit) {
    AppCard(modifier = Modifier.fillMaxWidth(), onClick = onPick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(42.dp).clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                androidx.compose.material3.Icon(Icons.Filled.Add, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }
            Column(modifier = Modifier.padding(start = 12.dp)) {
                Text("Open a PDF to edit", style = PdfType.label)
                Text("Pick a document from this device", style = PdfType.caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun EditorToolTile(label: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier = modifier
            .height(84.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
            .clickable { onClick() }
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        androidx.compose.material3.Icon(icon, contentDescription = label, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
        Spacer(Modifier.height(6.dp))
        Text(label, style = PdfType.caption.copy(fontSize = 11.sp), maxLines = 1)
    }
}

@HiltViewModel
class EditHubViewModel @Inject constructor(
    private val repository: DocumentRepository,
    private val fileStore: FileStore
) : androidx.lifecycle.ViewModel() {
    val documents = repository.observeAll()

    fun importAndOpen(uri: android.net.Uri, onReady: (Long) -> Unit) {
        viewModelScope.launch {
            val file = withContext(Dispatchers.IO) {
                (fileStore.cachePdf(uri) as? com.arena.pdfcreator.core.AppResult.Success)?.value
            } ?: return@launch
            val id = repository.registerFile(file, source = "imported", originTool = "edit")
            onReady(id)
        }
    }
}

// ------------------------------------------------------------- workspace

@HiltViewModel
class EditWorkspaceViewModel @Inject constructor(
    fileStore: FileStore,
    repository: DocumentRepository,
    private val editEngine: EditEngine,
    private val pageOps: PageOpsEngine
) : SinglePdfToolViewModel(fileStore, repository) {

    private val _operations = MutableStateFlow<List<EditOperation>>(emptyList())
    val operations: StateFlow<List<EditOperation>> = _operations

    private val _redo = MutableStateFlow<List<EditOperation>>(emptyList())
    val redoStack: StateFlow<List<EditOperation>> = _redo

    fun loadDocument(id: Long) {
        viewModelScope.launch {
            val entity = repository.documentById(id) ?: return@launch
            useLocalFile(File(entity.uri), entity.displayName)
        }
    }

    fun add(op: EditOperation) = _operations.update { it + op }
    fun undo() = _operations.update { current ->
        if (current.isEmpty()) current else {
            _redo.value = _redo.value + current.last()
            current.dropLast(1)
        }
    }
    fun redo() {
        val last = _redo.value.lastOrNull() ?: return
        _redo.value = _redo.value.dropLast(1)
        _operations.update { it + last }
    }

    fun save() {
        val input = _input.value ?: return
        val ops = _operations.value
        if (ops.isEmpty()) return
        runTool(
            toolId = "edit",
            summary = input.displayName,
            block = {
                val output = fileStore.newDocumentPath("${input.displayName.substringBeforeLast('.')}_edited")
                editEngine.apply(EditEngine.Request(input.local, output, ops), progressListener, cancellation)
            },
            onSuccess = { result: PdfOperationResult ->
                val (published, id) = publish(result.primary, "edit")
                withContext(Dispatchers.Main) { _operations.update { emptyList() } }
                ToolResult(
                    files = listOf(published.absolutePath),
                    pageCount = result.pageCount,
                    originalBytes = result.originalSizeBytes,
                    outputBytes = published.length(),
                    primaryDocumentId = id,
                    summary = "${ops.size} edits"
                )
            }
        )
    }

    fun rotateAll(degrees: Int) {
        val input = _input.value ?: return
        runTool(
            toolId = "rotate",
            summary = input.displayName,
            block = {
                val output = fileStore.newDocumentPath("${input.displayName.substringBeforeLast('.')}_rotated")
                pageOps.execute(
                    PageOpsEngine.Request(input.local, output, PageOpsEngine.Op.ROTATE, rotateDegrees = degrees),
                    progressListener,
                    cancellation
                )
            },
            onSuccess = { result: PdfOperationResult ->
                val (published, id) = publish(result.primary, "rotate")
                ToolResult(
                    files = listOf(published.absolutePath),
                    pageCount = result.pageCount,
                    originalBytes = result.originalSizeBytes,
                    outputBytes = published.length(),
                    primaryDocumentId = id
                )
            }
        )
    }
}

@Composable
fun EditWorkspaceScreen(
    documentId: Long,
    strings: AppStrings,
    onBack: () -> Unit,
    onHome: () -> Unit,
    viewModel: EditWorkspaceViewModel = hiltViewModel()
) {
    val input by viewModel.input.collectAsState()
    val operations by viewModel.operations.collectAsState()
    val tool by viewModel.state.collectAsState()

    androidx.compose.runtime.LaunchedEffect(documentId) { viewModel.loadDocument(documentId) }

    ToolScreenLayout(
        title = input?.displayName ?: "Edit PDF",
        strings = strings,
        onBack = onBack,
        onHome = onHome,
        actionLabel = "Save PDF",
        actionEnabled = input != null && operations.isNotEmpty() && !tool.busy,
        onAction = viewModel::save
    ) {
        if (input == null) {
            EmptyState(icon = Icons.Filled.Description, title = strings.processing, message = strings.processingMessage)
            return@ToolScreenLayout
        }
        AppCard(modifier = Modifier.fillMaxWidth()) {
            Column {
                Text("Pending edits: ${operations.size}", style = PdfType.cardTitle)
                operations.takeLast(6).reversed().forEach { op ->
                    Text(
                        "• " + op::class.simpleName + (if (op.pageIndex >= 0) " · page ${op.pageIndex + 1}" else " · all pages"),
                        style = PdfType.caption,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.material3.OutlinedButton(onClick = viewModel::undo, enabled = operations.isNotEmpty()) { Text("Undo") }
                    androidx.compose.material3.OutlinedButton(onClick = viewModel::redo) { Text("Redo") }
                }
            }
        }
        AppCard(modifier = Modifier.fillMaxWidth()) {
            Column {
                Text("Quick actions", style = PdfType.cardTitle)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.material3.OutlinedButton(onClick = { viewModel.rotateAll(90) }) { Text("Rotate 90°") }
                    androidx.compose.material3.OutlinedButton(onClick = { viewModel.rotateAll(-90) }) { Text("Rotate -90°") }
                }
                Spacer(Modifier.height(8.dp))
                Text("Add elements from the editor tools on the Edit PDF screen, or add a text box below.", style = PdfType.caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        AddTextQuickBox(onAdd = { text, size ->
            viewModel.add(EditOperation.Text(0, text, 60f, 400f, size))
        })
        InfoNote("All edits are applied to a copy. Your original document stays unchanged.")
    }
    ToolFeedback(tool, strings, viewModel::clearError, viewModel::cancel)
}

@Composable
private fun AddTextQuickBox(onAdd: (String, Float) -> Unit) {
    var text by remember { mutableStateOf("") }
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column {
            Text("Quick text on page 1", style = PdfType.cardTitle)
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("Text") },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            androidx.compose.material3.Button(
                onClick = { if (text.isNotBlank()) { onAdd(text, 16f); text = "" } },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Add text") }
        }
    }
}

@Composable
private fun Modifier.verticalScrollCompat(): Modifier =
    this.then(Modifier.verticalScroll(rememberScrollState()))

// ---------------------------------------------------------------- watermark etc.

@HiltViewModel
class WatermarkViewModel @Inject constructor(
    fileStore: FileStore,
    repository: DocumentRepository,
    private val engine: EditEngine
) : SinglePdfToolViewModel(fileStore, repository) {
    private val _text = MutableStateFlow("CONFIDENTIAL")
    val text: StateFlow<String> = _text
    private val _size = MutableStateFlow(60f)
    val size: StateFlow<Float> = _size
    private val _opacity = MutableStateFlow(0.2f)
    val opacity: StateFlow<Float> = _opacity
    fun setText(v: String) { _text.value = v }
    fun setSize(v: Float) { _size.value = v }
    fun setOpacity(v: Float) { _opacity.value = v }

    fun apply() {
        val input = _input.value ?: return
        val op = EditOperation.WatermarkText(_text.value, _size.value, opacity = _opacity.value)
        runTool(
            toolId = "watermark",
            summary = input.displayName,
            block = {
                val output = fileStore.newDocumentPath("${input.displayName.substringBeforeLast('.')}_watermark")
                engine.apply(EditEngine.Request(input.local, output, listOf(op)), progressListener, cancellation)
            },
            onSuccess = { result ->
                val (published, id) = publish(result.primary, "watermark")
                ToolResult(listOf(published.absolutePath), result.pageCount, result.originalSizeBytes, published.length(), id)
            }
        )
    }
}

@Composable
fun WatermarkScreen(strings: AppStrings, onBack: () -> Unit, onHome: () -> Unit, viewModel: WatermarkViewModel = hiltViewModel()) {
    val input by viewModel.input.collectAsState()
    val text by viewModel.text.collectAsState()
    val size by viewModel.size.collectAsState()
    val opacity by viewModel.opacity.collectAsState()
    val tool by viewModel.state.collectAsState()
    val pick = rememberPdfPicker(viewModel::select)
    ToolScreenLayout("Watermark", strings, onBack, onHome, actionLabel = "Apply watermark",
        actionEnabled = input != null && text.isNotBlank() && !tool.busy, onAction = viewModel::apply) {
        PdfPickerCard(input, strings, pick, viewModel::clearInput)
        AppCard(modifier = Modifier.fillMaxWidth()) {
            Column {
                OutlinedTextField(value = text, onValueChange = viewModel::setText, label = { Text("Watermark text") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Text("Font size: ${size.toInt()}", style = PdfType.caption)
                androidx.compose.material3.Slider(value = size, onValueChange = viewModel::setSize, valueRange = 16f..120f)
                Text("Opacity: ${(opacity * 100).toInt()}%", style = PdfType.caption)
                androidx.compose.material3.Slider(value = opacity, onValueChange = viewModel::setOpacity, valueRange = 0.05f..1f)
            }
        }
        InfoNote("The watermark is written into the page content of every page in the output copy.")
    }
    ToolFeedback(tool, strings, viewModel::clearError, viewModel::cancel)
}

@HiltViewModel
class PageNumbersViewModel @Inject constructor(
    fileStore: FileStore,
    repository: DocumentRepository,
    private val engine: EditEngine
) : SinglePdfToolViewModel(fileStore, repository) {
    private val _start = MutableStateFlow(1)
    val start: StateFlow<Int> = _start
    private val _format = MutableStateFlow("%d / {total}")
    val format: StateFlow<String> = _format
    private val _skipFirst = MutableStateFlow(false)
    val skipFirst: StateFlow<Boolean> = _skipFirst
    fun setStart(v: Int) { _start.value = v.coerceAtLeast(1) }
    fun setFormat(v: String) { _format.value = v }
    fun setSkipFirst(v: Boolean) { _skipFirst.value = v }

    fun apply() {
        val input = _input.value ?: return
        val template = _format.value
        val op = EditOperation.PageNumbers(startNumber = _start.value, skipFirstPage = _skipFirst.value)
        runTool(
            toolId = "page_numbers",
            summary = input.displayName,
            block = {
                val output = fileStore.newDocumentPath("${input.displayName.substringBeforeLast('.')}_numbered")
                engine.applyNumbered(EditEngine.Request(input.local, output, emptyList()), op, template)
            },
            onSuccess = { result ->
                val (published, id) = publish(result.primary, "page_numbers")
                ToolResult(listOf(published.absolutePath), result.pageCount, result.originalSizeBytes, published.length(), id)
            }
        )
    }
}

@Composable
fun PageNumbersScreen(strings: AppStrings, onBack: () -> Unit, onHome: () -> Unit, viewModel: PageNumbersViewModel = hiltViewModel()) {
    val input by viewModel.input.collectAsState()
    val start by viewModel.start.collectAsState()
    val format by viewModel.format.collectAsState()
    val skipFirst by viewModel.skipFirst.collectAsState()
    val tool by viewModel.state.collectAsState()
    val pick = rememberPdfPicker(viewModel::select)
    ToolScreenLayout("Page Numbers", strings, onBack, onHome, actionLabel = "Add page numbers",
        actionEnabled = input != null && !tool.busy, onAction = viewModel::apply) {
        PdfPickerCard(input, strings, pick, viewModel::clearInput)
        AppCard(modifier = Modifier.fillMaxWidth()) {
            Column {
                OutlinedTextField(value = format, onValueChange = viewModel::setFormat, label = { Text("Format, e.g. %d / {total}") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Text("Start at: $start", style = PdfType.caption)
                androidx.compose.material3.Slider(value = start.toFloat(), onValueChange = { viewModel.setStart(it.toInt()) }, valueRange = 1f..20f)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.Checkbox(checked = skipFirst, onCheckedChange = viewModel::setSkipFirst)
                    Text("Skip the first page", style = PdfType.body)
                }
            }
        }
    }
    ToolFeedback(tool, strings, viewModel::clearError, viewModel::cancel)
}

@HiltViewModel
class RedactViewModel @Inject constructor(
    fileStore: FileStore,
    repository: DocumentRepository,
    private val engine: EditEngine
) : SinglePdfToolViewModel(fileStore, repository) {
    private val _page = MutableStateFlow(0)
    val page: StateFlow<Int> = _page
    private val _rects = MutableStateFlow<List<FloatArray>>(emptyList())
    val rects: StateFlow<List<FloatArray>> = _rects
    fun setPage(index: Int) { _page.value = index; _rects.value = emptyList() }
    fun addRect(x: Float, y: Float, w: Float, h: Float) = _rects.update { it + floatArrayOf(x, y, w, h) }
    fun clearRects() { _rects.value = emptyList() }

    fun apply() {
        val input = _input.value ?: return
        val ops = _rects.value.map { EditOperation.Redaction(_page.value, it[0], it[1], it[2], it[3]) }
        if (ops.isEmpty()) return
        runTool(
            toolId = "redact",
            summary = input.displayName,
            block = {
                val output = fileStore.newDocumentPath("${input.displayName.substringBeforeLast('.')}_redacted")
                engine.apply(EditEngine.Request(input.local, output, ops), progressListener, cancellation)
            },
            onSuccess = { result ->
                val (published, id) = publish(result.primary, "redact")
                _rects.value = emptyList()
                ToolResult(listOf(published.absolutePath), result.pageCount, result.originalSizeBytes, published.length(), id)
            }
        )
    }
}

@Composable
fun RedactScreen(strings: AppStrings, onBack: () -> Unit, onHome: () -> Unit, viewModel: RedactViewModel = hiltViewModel()) {
    val input by viewModel.input.collectAsState()
    val page by viewModel.page.collectAsState()
    val rects by viewModel.rects.collectAsState()
    val tool by viewModel.state.collectAsState()
    val pick = rememberPdfPicker(viewModel::select)
    ToolScreenLayout("Redact PDF", strings, onBack, onHome, actionLabel = "Apply redaction",
        actionEnabled = input != null && rects.isNotEmpty() && !tool.busy, onAction = viewModel::apply) {
        PdfPickerCard(input, strings, pick, viewModel::clearInput)
        AppCard(modifier = Modifier.fillMaxWidth()) {
            Column {
                Text("Marked areas: ${rects.size}", style = PdfType.cardTitle)
                Text(
                    "Each marked box removes the underlying text and graphics from the page content stream, then covers the area in solid black. Removed content cannot be copied or extracted from the output.",
                    style = PdfType.caption,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.material3.OutlinedButton(onClick = {
                        viewModel.addRect(72f, 600f, 320f, 60f)
                    }) { Text("Add box (top)") }
                    androidx.compose.material3.OutlinedButton(onClick = {
                        viewModel.addRect(72f, 300f, 320f, 60f)
                    }) { Text("Add box (mid)") }
                }
                Spacer(Modifier.height(6.dp))
                Text("Page: ${page + 1}", style = PdfType.caption)
                if (input != null) {
                    androidx.compose.material3.OutlinedButton(onClick = {
                        viewModel.setPage((page + 1) % input!!.pageCount)
                    }) { Text("Next page") }
                }
                androidx.compose.material3.TextButton(onClick = viewModel::clearRects) { Text("Clear marks") }
            }
        }
        InfoNote("Redaction is destructive by design. Always keep your original file if you may need the removed content later.")
    }
    ToolFeedback(tool, strings, viewModel::clearError, viewModel::cancel)
}

@HiltViewModel
class SignPdfViewModel @Inject constructor(
    fileStore: FileStore,
    repository: DocumentRepository,
    private val engine: EditEngine
) : SinglePdfToolViewModel(fileStore, repository) {
    private val _strokes = MutableStateFlow<List<List<Pair<Float, Float>>>>(emptyList())
    val strokes: StateFlow<List<List<Pair<Float, Float>>>> = _strokes
    private var currentStroke: MutableList<Pair<Float, Float>>? = null

    fun startStroke(x: Float, y: Float) {
        currentStroke = mutableListOf(x to y)
    }
    fun extendStroke(x: Float, y: Float) {
        currentStroke?.add(x to y)
    }
    fun endStroke() {
        val stroke = currentStroke ?: return
        if (stroke.size > 1) _strokes.update { it + listOf(stroke.toList()) }
        currentStroke = null
    }
    fun clear() { _strokes.value = emptyList() }

    fun apply() {
        val input = _input.value ?: return
        val strokes = _strokes.value
        if (strokes.isEmpty()) return
        val op = EditOperation.Signature(0, strokes, 72f, 80f, 300f, 120f)
        runTool(
            toolId = "sign",
            summary = input.displayName,
            block = {
                val output = fileStore.newDocumentPath("${input.displayName.substringBeforeLast('.')}_signed")
                engine.apply(EditEngine.Request(input.local, output, listOf(op)), progressListener, cancellation)
            },
            onSuccess = { result ->
                val (published, id) = publish(result.primary, "sign")
                _strokes.value = emptyList()
                ToolResult(listOf(published.absolutePath), result.pageCount, result.originalSizeBytes, published.length(), id)
            }
        )
    }
}

@Composable
fun SignPdfScreen(strings: AppStrings, onBack: () -> Unit, onHome: () -> Unit, viewModel: SignPdfViewModel = hiltViewModel()) {
    val input by viewModel.input.collectAsState()
    val strokes by viewModel.strokes.collectAsState()
    val tool by viewModel.state.collectAsState()
    val pick = rememberPdfPicker(viewModel::select)
    ToolScreenLayout("Sign PDF", strings, onBack, onHome, actionLabel = "Sign document",
        actionEnabled = input != null && strokes.isNotEmpty() && !tool.busy, onAction = viewModel::apply) {
        PdfPickerCard(input, strings, pick, viewModel::clearInput)
        SignaturePad(
            strokes = strokes,
            onStart = viewModel::startStroke,
            onExtend = viewModel::extendStroke,
            onEnd = viewModel::endStroke
        )
        androidx.compose.material3.TextButton(onClick = viewModel::clear) { Text("Clear signature") }
        InfoNote("Your drawn signature is embedded as vector line work on page 1 of the output copy. It stays on your device.")
    }
    ToolFeedback(tool, strings, viewModel::clearError, viewModel::cancel)
}
