package com.arena.pdfcreator.ui.tools.create

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.lifecycle.viewModelScope as vmScope
import com.arena.pdfcreator.core.pdf.PageSizeMm
import com.arena.pdfcreator.core.pdf.PdfOperationResult
import com.arena.pdfcreator.domain.DocumentRepository
import com.arena.pdfcreator.file.FileStore
import com.arena.pdfcreator.pdf.Latin1
import com.arena.pdfcreator.pdf.PdfIo
import com.arena.pdfcreator.ui.designsystem.AppCard
import com.arena.pdfcreator.ui.designsystem.SecondaryButton
import com.arena.pdfcreator.ui.i18n.AppStrings
import com.arena.pdfcreator.ui.theme.PdfType
import com.arena.pdfcreator.ui.tools.InfoNote
import com.arena.pdfcreator.ui.tools.SinglePdfToolViewModel
import com.arena.pdfcreator.ui.tools.ToolFeedback
import com.arena.pdfcreator.ui.tools.ToolResult
import com.arena.pdfcreator.ui.tools.ToolScreenLayout
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import javax.inject.Inject

data class TextToPdfState(
    val text: String = "",
    val pageSize: PageSizeMm = PageSizeMm.A4,
    val fontSize: Float = 11f,
    val importedName: String? = null
)

@HiltViewModel
class TextToPdfViewModel @Inject constructor(
    fileStore: FileStore,
    repository: DocumentRepository
) : SinglePdfToolViewModel(fileStore, repository) {

    private val _editor = MutableStateFlow(TextToPdfState())
    val editor: StateFlow<TextToPdfState> = _editor

    fun setText(value: String) = _editor.update { it.copy(text = value) }
    fun setPageSize(size: PageSizeMm) = _editor.update { it.copy(pageSize = size) }
    fun setFontSize(size: Float) = _editor.update { it.copy(fontSize = size) }

    fun importText(uri: Uri) {
        viewModelScope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    fileStore.importUri(uri).let { result ->
                        (result as? com.arena.pdfcreator.core.AppResult.Success)?.value?.readText() ?: ""
                    }
                }.getOrDefault("")
            }
            if (text.isNotBlank()) {
                _editor.update { it.copy(text = text.take(200_000), importedName = fileStore.displayName(uri)) }
            }
        }
    }

    fun createPdf() {
        val snapshot = _editor.value
        if (snapshot.text.isBlank()) return
        runTool(
            toolId = "text_to_pdf",
            summary = "text document",
            block = {
                val output = fileStore.newDocumentPath("Text_${System.currentTimeMillis()}")
                writeTextPdf(snapshot, output)
            },
            onSuccess = { result: PdfOperationResult ->
                val (published, id) = publish(result.primary, "text_to_pdf")
                ToolResult(
                    files = listOf(published.absolutePath),
                    pageCount = result.pageCount,
                    originalBytes = 0,
                    outputBytes = published.length(),
                    primaryDocumentId = id
                )
            }
        )
    }

    private fun writeTextPdf(state: TextToPdfState, output: java.io.File): PdfOperationResult {
        val doc = PDDocument()
        try {
            val base = when (state.pageSize) {
                PageSizeMm.LETTER -> PDRectangle.LETTER
                PageSizeMm.LEGAL -> PDRectangle.LEGAL
                PageSizeMm.A5 -> PDRectangle.A5
                PageSizeMm.A3 -> PDRectangle.A3
                else -> PDRectangle.A4
            }
            val font = PDType1Font.HELVETICA
            val margin = 56f
            val leading = state.fontSize * 1.45f
            val maxWidth = base.width - margin * 2

            fun wrap(line: String): List<String> {
                if (line.isEmpty()) return listOf("")
                val out = mutableListOf<String>()
                val words = line.split(' ')
                var current = StringBuilder()
                for (word in words) {
                    val candidate = if (current.isEmpty()) word else "$current $word"
                    val width = runCatching { font.getStringWidth(Latin1.sanitize(candidate)) / 1000f * state.fontSize }.getOrDefault(0f)
                    if (width > maxWidth && current.isNotEmpty()) {
                        out.add(current.toString())
                        current = StringBuilder(word)
                    } else {
                        current = StringBuilder(candidate)
                    }
                }
                if (current.isNotEmpty()) out.add(current.toString())
                return out
            }

            val lines = state.text.split('\n').flatMap { wrap(it) }
            var page = PDPage(base)
            doc.addPage(page)
            var content = PDPageContentStream(doc, page)
            var y = base.height - margin
            lines.forEach { line ->
                if (y < margin) {
                    content.close()
                    page = PDPage(base)
                    doc.addPage(page)
                    content = PDPageContentStream(doc, page)
                    y = base.height - margin
                }
                content.beginText()
                content.setFont(font, state.fontSize)
                content.newLineAtOffset(margin, y)
                content.showText(Latin1.sanitize(line))
                content.endText()
                y -= leading
            }
            content.close()
            PdfIo.saveTo(doc, output)
            return PdfOperationResult(listOf(output), doc.numberOfPages, 0, output.length())
        } finally {
            runCatching { doc.close() }
        }
    }
}

@Composable
fun TextToPdfScreen(
    strings: AppStrings,
    onBack: () -> Unit,
    onHome: () -> Unit,
    bottomBar: @Composable () -> Unit,
    viewModel: TextToPdfViewModel = hiltViewModel()
) {
    val state by viewModel.editor.collectAsState()
    val tool by viewModel.state.collectAsState()
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.importText(uri)
    }

    ToolScreenLayout(
        title = "Text to PDF",
        strings = strings,
        onBack = onBack,
        onHome = onHome,
        bottomBar = bottomBar,
        actionLabel = strings.createPdf,
        actionEnabled = state.text.isNotBlank() && !tool.busy,
        onAction = viewModel::createPdf
    ) {
        AppCard(modifier = Modifier.fillMaxWidth()) {
            Column {
                Text("Document text", style = PdfType.cardTitle)
                OutlinedTextField(
                    value = state.text,
                    onValueChange = viewModel::setText,
                    modifier = Modifier.fillMaxWidth().height(220.dp),
                    placeholder = { Text("Type or paste text here") }
                )
                state.importedName?.let {
                    Text("Imported from $it", style = PdfType.caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(8.dp))
                SecondaryButton("Import .txt file", {
                    importLauncher.launch(arrayOf("text/plain"))
                }, Modifier.fillMaxWidth(), icon = Icons.Filled.Folder)
            }
        }
        AppCard(modifier = Modifier.fillMaxWidth()) {
            Column {
                Text("Layout", style = PdfType.cardTitle)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(PageSizeMm.A4, PageSizeMm.LETTER, PageSizeMm.A5).forEach { size ->
                        val selected = state.pageSize == size
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                                .clickable { viewModel.setPageSize(size) }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Text(
                                size.label,
                                style = PdfType.caption,
                                color = if (selected) androidx.compose.ui.graphics.Color.White else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
                Text("Font size: ${state.fontSize.toInt()}", style = PdfType.caption)
                androidx.compose.material3.Slider(
                    value = state.fontSize,
                    onValueChange = { viewModel.setFontSize(it) },
                    valueRange = 8f..24f
                )
            }
        }
        InfoNote("Uses the built-in PDF base-14 fonts, so the text is real, searchable and selectable — no network or font download required.")
    }
    ToolFeedback(tool, strings, viewModel::clearError, viewModel::cancel)
}
