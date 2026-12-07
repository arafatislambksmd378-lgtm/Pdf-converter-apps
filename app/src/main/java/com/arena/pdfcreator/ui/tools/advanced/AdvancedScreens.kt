package com.arena.pdfcreator.ui.tools.advanced

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.arena.pdfcreator.core.pdf.PdfOperationResult
import com.arena.pdfcreator.domain.DocumentRepository
import com.arena.pdfcreator.file.FileStore
import com.arena.pdfcreator.pdf.ExtractEngine
import com.arena.pdfcreator.pdf.PdfInspector
import com.arena.pdfcreator.pdf.SecurityEngine
import com.arena.pdfcreator.ui.designsystem.AppCard
import com.arena.pdfcreator.ui.designsystem.LabeledValue
import com.arena.pdfcreator.ui.designsystem.SecondaryButton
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

@HiltViewModel
class PdfInfoViewModel @Inject constructor(
    fileStore: FileStore,
    repository: DocumentRepository,
    private val inspector: PdfInspector
) : SinglePdfToolViewModel(fileStore, repository) {

    private val _report = MutableStateFlow<PdfInspector.Report?>(null)
    val report: StateFlow<PdfInspector.Report?> = _report

    private val _problems = MutableStateFlow<List<String>>(emptyList())
    val problems: StateFlow<List<String>> = _problems

    override fun onDocumentReady(input: com.arena.pdfcreator.ui.tools.PdfInput) {
        _report.value = runCatching { inspector.inspect(input.local) }.getOrNull()
        _problems.value = runCatching { inspector.validate(input.local) }.getOrDefault(emptyList())
    }

    fun revalidate() {
        val input = _input.value ?: return
        _problems.value = runCatching { inspector.validate(input.local) }.getOrDefault(emptyList())
    }
}

@Composable
fun PdfInfoScreen(
    strings: AppStrings,
    onBack: () -> Unit,
    onHome: () -> Unit,
    viewModel: PdfInfoViewModel = hiltViewModel()
) {
    val input by viewModel.input.collectAsState()
    val report by viewModel.report.collectAsState()
    val problems by viewModel.problems.collectAsState()
    val pick = rememberPdfPicker(viewModel::select)

    ToolScreenLayout(
        title = "PDF Information",
        strings = strings,
        onBack = onBack,
        onHome = onHome,
        actionLabel = "Re-validate structure",
        actionEnabled = input != null,
        onAction = viewModel::revalidate
    ) {
        PdfPickerCard(input, strings, pick, viewModel::clearInput)
        report?.let { r ->
            AppCard(modifier = Modifier.fillMaxWidth()) {
                Column {
                    Text("Document", style = PdfType.cardTitle)
                    LabeledValue(strings.pageCount, r.info.pageCount.toString())
                    LabeledValue(strings.fileSize, com.arena.pdfcreator.ui.filemanager.formatSize(r.info.fileSizeBytes))
                    LabeledValue("PDF version", r.info.pdfVersion)
                    LabeledValue("Encrypted", if (r.isEncrypted) "Yes" else "No")
                    LabeledValue("Has forms", if (r.hasForms) "Yes" else "No")
                    LabeledValue("Has attachments", if (r.hasAttachments) "Yes" else "No")
                    LabeledValue("Widget annotations", r.signatureCount.toString())
                    LabeledValue(strings.title, r.info.title ?: "—")
                    LabeledValue(strings.author, r.info.author ?: "—")
                    LabeledValue("Producer", r.info.producer ?: "—")
                }
            }
            AppCard(modifier = Modifier.fillMaxWidth()) {
                Column {
                    Text("Pages", style = PdfType.cardTitle)
                    r.pageBoxes.take(20).forEach { box ->
                        LabeledValue(
                            "Page ${box.index + 1}",
                            String.format("%.0f × %.0f pt%s", box.widthPt, box.heightPt, if (box.rotation != 0) " · ${box.rotation}°" else "")
                        )
                    }
                    if (r.pageBoxes.size > 20) {
                        Text("+ ${r.pageBoxes.size - 20} more pages", style = PdfType.caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        AppCard(modifier = Modifier.fillMaxWidth()) {
            Column {
                Text("Validation", style = PdfType.cardTitle)
                if (problems.isEmpty()) {
                    Text("Structure is readable, no problems detected.", style = PdfType.caption, color = MaterialTheme.colorScheme.primary)
                } else {
                    problems.forEach {
                        Text("• $it", style = PdfType.caption, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

@HiltViewModel
class LinearizeViewModel @Inject constructor(
    fileStore: FileStore,
    repository: DocumentRepository,
    private val inspector: PdfInspector
) : SinglePdfToolViewModel(fileStore, repository) {
    fun linearize() {
        val input = _input.value ?: return
        runTool(
            toolId = "linearize",
            summary = input.displayName,
            block = {
                val output = fileStore.newDocumentPath("${input.displayName.substringBeforeLast('.')}_linearized")
                inspector.linearize(input.local, output)
            },
            onSuccess = { result ->
                val (published, id) = publish(result.primary, "linearize")
                ToolResult(listOf(published.absolutePath), result.pageCount, result.originalSizeBytes, published.length(), id)
            }
        )
    }
}

@Composable
fun LinearizeScreen(strings: AppStrings, onBack: () -> Unit, onHome: () -> Unit, viewModel: LinearizeViewModel = hiltViewModel()) {
    val input by viewModel.input.collectAsState()
    val tool by viewModel.state.collectAsState()
    val pick = rememberPdfPicker(viewModel::select)
    ToolScreenLayout("Linearize PDF", strings, onBack, onHome, actionLabel = "Rewrite document", actionEnabled = input != null && !tool.busy, onAction = viewModel::linearize) {
        PdfPickerCard(input, strings, pick, viewModel::clearInput)
        InfoNote("Rewrites the file with object streams and a compact cross-reference table so readers can stream pages faster.")
    }
    ToolFeedback(tool, strings, viewModel::clearError, viewModel::cancel)
}

@HiltViewModel
class FlattenViewModel @Inject constructor(
    fileStore: FileStore,
    repository: DocumentRepository,
    private val engine: ExtractEngine
) : SinglePdfToolViewModel(fileStore, repository) {
    fun flatten() {
        val input = _input.value ?: return
        runTool(
            toolId = "flatten",
            summary = input.displayName,
            block = {
                val output = fileStore.newDocumentPath("${input.displayName.substringBeforeLast('.')}_flattened")
                engine.flatten(input.local, output)
            },
            onSuccess = { result ->
                val (published, id) = publish(result.primary, "flatten")
                ToolResult(listOf(published.absolutePath), result.pageCount, result.originalSizeBytes, published.length(), id)
            }
        )
    }
}

@Composable
fun FlattenScreen(strings: AppStrings, onBack: () -> Unit, onHome: () -> Unit, viewModel: FlattenViewModel = hiltViewModel()) {
    val input by viewModel.input.collectAsState()
    val tool by viewModel.state.collectAsState()
    val pick = rememberPdfPicker(viewModel::select)
    ToolScreenLayout("Flatten PDF", strings, onBack, onHome, actionLabel = "Flatten form fields", actionEnabled = input != null && !tool.busy, onAction = viewModel::flatten) {
        PdfPickerCard(input, strings, pick, viewModel::clearInput)
        InfoNote("Interactive AcroForm fields become static page content. The edited content is no longer editable.")
    }
    ToolFeedback(tool, strings, viewModel::clearError, viewModel::cancel)
}

@HiltViewModel
class RemoveMetadataViewModel @Inject constructor(
    fileStore: FileStore,
    repository: DocumentRepository,
    private val engine: SecurityEngine
) : SinglePdfToolViewModel(fileStore, repository) {
    fun remove() {
        val input = _input.value ?: return
        runTool(
            toolId = "remove_metadata",
            summary = input.displayName,
            block = {
                val output = fileStore.newDocumentPath("${input.displayName.substringBeforeLast('.')}_clean")
                engine.removeMetadata(input.local, output)
            },
            onSuccess = { result ->
                val (published, id) = publish(result.primary, "remove_metadata")
                ToolResult(listOf(published.absolutePath), result.pageCount, result.originalSizeBytes, published.length(), id)
            }
        )
    }
}

@Composable
fun RemoveMetadataScreen(strings: AppStrings, onBack: () -> Unit, onHome: () -> Unit, viewModel: RemoveMetadataViewModel = hiltViewModel()) {
    val input by viewModel.input.collectAsState()
    val tool by viewModel.state.collectAsState()
    val pick = rememberPdfPicker(viewModel::select)
    ToolScreenLayout("Remove Metadata", strings, onBack, onHome, actionLabel = "Remove metadata", actionEnabled = input != null && !tool.busy, onAction = viewModel::remove) {
        PdfPickerCard(input, strings, pick, viewModel::clearInput)
        InfoNote("Clears title, author, subject and producer, and drops the XMP metadata stream. Visible page content is untouched.")
    }
    ToolFeedback(tool, strings, viewModel::clearError, viewModel::cancel)
}

@Composable
fun GenericToolScreen(title: String, strings: AppStrings, onBack: () -> Unit, onHome: () -> Unit, message: String) {
    ToolScreenLayout(title = title, strings = strings, onBack = onBack, onHome = onHome) {
        AppCard(modifier = Modifier.fillMaxWidth()) {
            Column {
                Text(title, style = PdfType.cardTitle)
                Spacer(Modifier.height(6.dp))
                Text(message, style = PdfType.caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
