package com.arena.pdfcreator.ui.tools.advanced

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.viewModelScope
import com.arena.pdfcreator.core.pdf.PdfOperationResult
import com.arena.pdfcreator.domain.DocumentRepository
import com.arena.pdfcreator.file.FileStore
import com.arena.pdfcreator.pdf.BookmarkEngine
import com.arena.pdfcreator.pdf.OverlayEngine
import com.arena.pdfcreator.pdf.PdfInspector
import com.arena.pdfcreator.ui.designsystem.AppCard
import com.arena.pdfcreator.ui.designsystem.SecondaryButton
import com.arena.pdfcreator.ui.i18n.AppStrings
import com.arena.pdfcreator.ui.theme.PdfType
import com.arena.pdfcreator.ui.tools.InfoNote
import com.arena.pdfcreator.ui.tools.PdfInput
import com.arena.pdfcreator.ui.tools.PdfPickerCard
import com.arena.pdfcreator.ui.tools.SinglePdfToolViewModel
import com.arena.pdfcreator.ui.tools.ToolFeedback
import com.arena.pdfcreator.ui.tools.ToolResult
import com.arena.pdfcreator.ui.tools.ToolScreenLayout
import com.arena.pdfcreator.ui.tools.rememberPdfPicker
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

// --------------------------------------------------------------------- bookmarks

data class BookmarkEntry(val title: String, val pageIndex: Int)

@HiltViewModel
class BookmarksViewModel @Inject constructor(
    fileStore: FileStore,
    repository: DocumentRepository,
    private val engine: BookmarkEngine
) : SinglePdfToolViewModel(fileStore, repository) {

    private val _entries = MutableStateFlow<List<BookmarkEntry>>(emptyList())
    val entries: StateFlow<List<BookmarkEntry>> = _entries

    override fun onDocumentReady(input: PdfInput) {
        _entries.value = (0 until input.pageCount).map { index ->
            BookmarkEntry(title = "Page ${index + 1}", pageIndex = index)
        }
    }

    fun rename(index: Int, title: String) = _entries.update { list ->
        list.toMutableList().also { if (index in it.indices) it[index] = it[index].copy(title = title) }
    }

    fun addEntry(title: String, page: Int) = _entries.update {
        it + BookmarkEntry(title.ifBlank { "Page ${page + 1}" }, page.coerceAtLeast(0))
    }

    fun save() {
        val input = _input.value ?: return
        val entries = _entries.value.filter { it.title.isNotBlank() }
        if (entries.isEmpty()) return
        runTool(
            toolId = "bookmarks",
            summary = input.displayName,
            block = {
                val output = fileStore.newDocumentPath("${input.displayName.substringBeforeLast('.')}_bookmarks")
                engine.writeBookmarks(input.local, output, entries.map { it.title to it.pageIndex })
            },
            onSuccess = { result: PdfOperationResult ->
                val (published, id) = publish(result.primary, "bookmarks")
                ToolResult(listOf(published.absolutePath), result.pageCount, result.originalSizeBytes, published.length(), id)
            }
        )
    }
}

@Composable
fun BookmarksScreen(strings: AppStrings, onBack: () -> Unit, onHome: () -> Unit, viewModel: BookmarksViewModel = hiltViewModel()) {
    val input by viewModel.input.collectAsState()
    val entries by viewModel.entries.collectAsState()
    val tool by viewModel.state.collectAsState()
    val pick = rememberPdfPicker(viewModel::select)
    var newTitle by remember { mutableStateOf("") }
    var newPage by remember { mutableStateOf("1") }

    ToolScreenLayout(
        title = "PDF Bookmarks",
        strings = strings,
        onBack = onBack,
        onHome = onHome,
        actionLabel = "Write bookmarks",
        actionEnabled = input != null && entries.isNotEmpty() && !tool.busy,
        onAction = viewModel::save
    ) {
        PdfPickerCard(input, strings, pick, viewModel::clearInput)
        if (input != null) {
            AppCard(modifier = Modifier.fillMaxWidth()) {
                Column {
                    Text("Outline entries (${entries.size})", style = PdfType.cardTitle)
                    Text(
                        "Rename the entries below. Each bookmark jumps to its page in the outline panel of any PDF reader.",
                        style = PdfType.caption,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    entries.take(12).forEachIndexed { index, entry ->
                        OutlinedTextField(
                            value = entry.title,
                            onValueChange = { viewModel.rename(index, it) },
                            label = { Text("Bookmark for page ${entry.pageIndex + 1}") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)
                        )
                    }
                    if (entries.size > 12) {
                        Text("Showing the first 12 pages", style = PdfType.caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            AppCard(modifier = Modifier.fillMaxWidth()) {
                Column {
                    Text("Add a custom bookmark", style = PdfType.cardTitle)
                    OutlinedTextField(value = newTitle, onValueChange = { newTitle = it }, label = { Text("Title") }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = newPage,
                        onValueChange = { newPage = it.filter(Char::isDigit) },
                        label = { Text("Page number") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(6.dp))
                    SecondaryButton("Add bookmark", {
                        val page = newPage.toIntOrNull()?.minus(1) ?: 0
                        viewModel.addEntry(newTitle, page)
                        newTitle = ""
                    }, Modifier.fillMaxWidth())
                }
            }
        }
    }
    ToolFeedback(tool, strings, viewModel::clearError, viewModel::cancel)
}

// --------------------------------------------------------------------- compare

@HiltViewModel
class CompareViewModel @Inject constructor(
    fileStore: FileStore,
    repository: DocumentRepository,
    private val inspector: PdfInspector
) : SinglePdfToolViewModel(fileStore, repository) {

    private val _second = MutableStateFlow<PdfInput?>(null)
    val second: StateFlow<PdfInput?> = _second

    private val _differences = MutableStateFlow<List<String>>(emptyList())
    val differences: StateFlow<List<String>> = _differences

    fun selectSecond(uri: Uri) {
        viewModelScope.launch {
            val file = (fileStore.cachePdf(uri) as? com.arena.pdfcreator.core.AppResult.Success)?.value ?: return@launch
            val info = (com.arena.pdfcreator.pdf.PdfIo.info(file) as? com.arena.pdfcreator.core.AppResult.Success)?.value ?: return@launch
            _second.value = PdfInput(file, fileStore.displayName(uri) ?: file.name, info.pageCount, file.length(), uri, info)
            compare()
        }
    }

    fun compare() {
        val a = _input.value ?: return
        val b = _second.value ?: return
        _differences.value = runCatching { inspector.compare(a.local, b.local) }.getOrDefault(listOf("Could not compare"))
    }
}

@Composable
fun CompareScreen(strings: AppStrings, onBack: () -> Unit, onHome: () -> Unit, viewModel: CompareViewModel = hiltViewModel()) {
    val first by viewModel.input.collectAsState()
    val second by viewModel.second.collectAsState()
    val differences by viewModel.differences.collectAsState()
    val pickFirst = rememberPdfPicker(viewModel::select)
    val pickSecond = rememberPdfPicker(viewModel::selectSecond)

    ToolScreenLayout(
        title = "Compare PDFs",
        strings = strings,
        onBack = onBack,
        onHome = onHome,
        actionLabel = "Compare",
        actionEnabled = first != null && second != null,
        onAction = viewModel::compare
    ) {
        PdfPickerCard(first, strings, pickFirst, viewModel::clearInput, label = "Select the first PDF")
        PdfPickerCard(second, strings, pickSecond, { viewModel.selectSecond(Uri.EMPTY) }, label = "Select the second PDF")
        AppCard(modifier = Modifier.fillMaxWidth()) {
            Column {
                Text("Comparison", style = PdfType.cardTitle)
                if (differences.isEmpty()) {
                    Text("Select both documents to compare their structure.", style = PdfType.caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    differences.forEach {
                        Text("• $it", style = PdfType.caption, color = MaterialTheme.colorScheme.onBackground)
                    }
                }
            }
        }
        InfoNote("Compares page count, page geometry and document metadata. A pixel-level content diff is not part of this build.")
    }
}

// --------------------------------------------------------------------- form fill

@HiltViewModel
class FormFillViewModel @Inject constructor(
    fileStore: FileStore,
    repository: DocumentRepository
) : SinglePdfToolViewModel(fileStore, repository) {

    private val _fields = MutableStateFlow<List<Pair<String, String>>>(emptyList())
    val fields: StateFlow<List<Pair<String, String>>> = _fields

    override fun onDocumentReady(input: PdfInput) {
        viewModelScope.launch {
            val names = com.arena.pdfcreator.pdf.FormEngine().fieldNames(input.local)
            _fields.value = names.map { it to "" }
        }
    }

    fun setValue(index: Int, value: String) = _fields.update { list ->
        list.toMutableList().also { if (index in it.indices) it[index] = it[index].first to value }
    }

    fun fill() {
        val input = _input.value ?: return
        val values = _fields.value.filter { it.second.isNotBlank() }.toMap()
        if (values.isEmpty()) return
        runTool(
            toolId = "form_fill",
            summary = input.displayName,
            block = {
                val output = fileStore.newDocumentPath("${input.displayName.substringBeforeLast('.')}_filled")
                com.arena.pdfcreator.pdf.FormEngine().fill(input.local, output, values)
            },
            onSuccess = { result ->
                val (published, id) = publish(result.primary, "form_fill")
                ToolResult(listOf(published.absolutePath), result.pageCount, result.originalSizeBytes, published.length(), id)
            }
        )
    }
}

@Composable
fun FormFillScreen(strings: AppStrings, onBack: () -> Unit, onHome: () -> Unit, viewModel: FormFillViewModel = hiltViewModel()) {
    val input by viewModel.input.collectAsState()
    val fields by viewModel.fields.collectAsState()
    val tool by viewModel.state.collectAsState()
    val pick = rememberPdfPicker(viewModel::select)
    ToolScreenLayout(
        title = "Form Filling",
        strings = strings,
        onBack = onBack,
        onHome = onHome,
        actionLabel = "Fill and save",
        actionEnabled = input != null && fields.any { it.second.isNotBlank() } && !tool.busy,
        onAction = viewModel::fill
    ) {
        PdfPickerCard(input, strings, pick, viewModel::clearInput)
        if (input != null) {
            if (fields.isEmpty()) {
                AppCard(modifier = Modifier.fillMaxWidth()) {
                    Text("This document has no interactive form fields.", style = PdfType.body)
                }
            } else {
                AppCard(modifier = Modifier.fillMaxWidth()) {
                    Column {
                        Text("Fields (${fields.size})", style = PdfType.cardTitle)
                        fields.forEachIndexed { index, (name, value) ->
                            OutlinedTextField(
                                value = value,
                                onValueChange = { viewModel.setValue(index, it) },
                                label = { Text(name) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)
                            )
                        }
                    }
                }
            }
        }
    }
    ToolFeedback(tool, strings, viewModel::clearError, viewModel::cancel)
}

// --------------------------------------------------------------------- overlay

data class OverlayState(val first: PdfInput? = null, val second: PdfInput? = null)

@HiltViewModel
class OverlayViewModel @Inject constructor(
    fileStore: FileStore,
    repository: DocumentRepository,
    private val engine: OverlayEngine
) : SinglePdfToolViewModel(fileStore, repository) {
    private val _second = MutableStateFlow<PdfInput?>(null)
    val second: StateFlow<PdfInput?> = _second

    fun selectSecond(uri: Uri) {
        viewModelScope.launch {
            val file = (fileStore.cachePdf(uri) as? com.arena.pdfcreator.core.AppResult.Success)?.value ?: return@launch
            val info = (com.arena.pdfcreator.pdf.PdfIo.info(file) as? com.arena.pdfcreator.core.AppResult.Success)?.value ?: return@launch
            _second.value = PdfInput(file, fileStore.displayName(uri) ?: file.name, info.pageCount, file.length(), uri, info)
        }
    }

    fun overlay() {
        val base = _input.value ?: return
        val top = _second.value ?: return
        runTool(
            toolId = "overlay",
            summary = "overlay",
            block = {
                val output = fileStore.newDocumentPath("${base.displayName.substringBeforeLast('.')}_overlay")
                engine.overlay(base.local, top.local, output, progressListener, cancellation)
            },
            onSuccess = { result ->
                val (published, id) = publish(result.primary, "overlay")
                ToolResult(listOf(published.absolutePath), result.pageCount, result.originalSizeBytes, published.length(), id)
            }
        )
    }
}

@Composable
fun OverlayScreen(strings: AppStrings, onBack: () -> Unit, onHome: () -> Unit, viewModel: OverlayViewModel = hiltViewModel()) {
    val first by viewModel.input.collectAsState()
    val second by viewModel.second.collectAsState()
    val tool by viewModel.state.collectAsState()
    val pickFirst = rememberPdfPicker(viewModel::select)
    val pickSecond = rememberPdfPicker(viewModel::selectSecond)
    ToolScreenLayout(
        title = "Overlay PDFs",
        strings = strings,
        onBack = onBack,
        onHome = onHome,
        actionLabel = "Overlay documents",
        actionEnabled = first != null && second != null && !tool.busy,
        onAction = viewModel::overlay
    ) {
        PdfPickerCard(first, strings, pickFirst, viewModel::clearInput, label = "Base document")
        PdfPickerCard(second, strings, pickSecond, { viewModel.selectSecond(Uri.EMPTY) }, label = "Overlay document")
        InfoNote("Pages of the overlay document are drawn on top of the base document page by page, preserving both contents.")
    }
    ToolFeedback(tool, strings, viewModel::clearError, viewModel::cancel)
}
