package com.arena.pdfcreator.ui.tools

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.viewModelScope
import com.arena.pdfcreator.core.pdf.PdfInfo
import com.arena.pdfcreator.datastore.SettingsRepository
import com.arena.pdfcreator.domain.DocumentRepository
import com.arena.pdfcreator.file.FileStore
import com.arena.pdfcreator.pdf.PdfIo
import com.arena.pdfcreator.ui.designsystem.AppCard
import com.arena.pdfcreator.ui.designsystem.PrimaryButton
import com.arena.pdfcreator.ui.designsystem.ProgressDialog
import com.arena.pdfcreator.ui.designsystem.ScreenHeader
import com.arena.pdfcreator.ui.designsystem.SecondaryButton
import com.arena.pdfcreator.ui.filemanager.formatSize
import com.arena.pdfcreator.ui.i18n.AppStrings
import com.arena.pdfcreator.ui.theme.LocalPdfColors
import com.arena.pdfcreator.ui.theme.PdfType
import com.arena.pdfcreator.ui.theme.ScreenPadding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** A PDF chosen in a tool. [local] is an app owned working copy. */
data class PdfInput(
    val local: File,
    val displayName: String,
    val pageCount: Int,
    val sizeBytes: Long,
    val uri: Uri? = null,
    val info: PdfInfo? = null
)

/**
 * Base view model for every single-PDF tool: handles picking, validation,
 * progress and results. Subclasses only implement [execute].
 */
abstract class SinglePdfToolViewModel(
    fileStore: FileStore,
    repository: DocumentRepository
) : BaseToolViewModel(fileStore, repository) {

    protected val _input = MutableStateFlow<PdfInput?>(null)
    val input: StateFlow<PdfInput?> = _input

    private val _pickError = MutableStateFlow<String?>(null)
    val pickError: StateFlow<String?> = _pickError

    fun clearPickError() {
        _pickError.value = null
    }

    fun select(uri: Uri) {
        viewModelScope.launch {
            _state.update { it.copy(busy = true, progressMessage = "Reading document") }
            try {
                val file = withContext(Dispatchers.IO) {
                    when (val result = fileStore.cachePdf(uri)) {
                        is com.arena.pdfcreator.core.AppResult.Success -> result.value
                        is com.arena.pdfcreator.core.AppResult.Failure -> throw ToolFailure(result.error)
                    }
                }
                val info = withContext(Dispatchers.IO) {
                    when (val result = PdfIo.info(file)) {
                        is com.arena.pdfcreator.core.AppResult.Success -> result.value
                        is com.arena.pdfcreator.core.AppResult.Failure -> throw ToolFailure(result.error)
                    }
                }
                val name = fileStore.displayName(uri) ?: file.name
                _input.value = PdfInput(
                    local = file,
                    displayName = name,
                    pageCount = info.pageCount,
                    sizeBytes = file.length(),
                    uri = uri,
                    info = info
                )
                _state.update { it.copy(busy = false, progressMessage = null) }
                onDocumentReady(_input.value!!)
            } catch (e: ToolFailure) {
                _state.update { it.copy(busy = false, progressMessage = null) }
                _pickError.value = e.error.code.name
            } catch (e: Exception) {
                _state.update { it.copy(busy = false, progressMessage = null) }
                _pickError.value = e.message ?: "Cannot open document"
            }
        }
    }

    fun useLocalFile(file: File, displayName: String = file.name) {
        viewModelScope.launch {
            val info = withContext(Dispatchers.IO) {
                (PdfIo.info(file) as? com.arena.pdfcreator.core.AppResult.Success)?.value
            } ?: run {
                _pickError.value = "Cannot open document"
                return@launch
            }
            _input.value = PdfInput(file, displayName, info.pageCount, file.length(), info = info)
            onDocumentReady(_input.value!!)
        }
    }

    open fun clearInput() {
        _input.value = null
    }

    protected open fun onDocumentReady(input: PdfInput) = Unit

    /** Runs the tool against the selected input and publishes the result. */
    protected fun runOnInput(
        toolId: String,
        outputName: (PdfInput) -> String = { "${it.displayName.substringBeforeLast('.')}_$toolId" },
        registerAs: String = toolId,
        block: suspend (PdfInput) -> com.arena.pdfcreator.core.pdf.PdfOperationResult
    ) {
        val current = _input.value ?: return
        runTool(
            toolId = toolId,
            summary = current.displayName,
            block = {
                block(current)
            },
            onSuccess = { result ->
                val published = mutableListOf<File>()
                var primaryId: Long? = null
                result.outputFiles.forEachIndexed { index, file ->
                    if (file.extension.lowercase() == "pdf") {
                        val (saved, id) = publish(file, registerAs)
                        if (index == 0) primaryId = id
                        published.add(saved)
                    } else {
                        published.add(file)
                    }
                }
                ToolResult(
                    files = published.map { it.absolutePath },
                    pageCount = result.pageCount,
                    originalBytes = result.originalSizeBytes,
                    outputBytes = published.sumOf { it.length() },
                    primaryDocumentId = primaryId,
                    summary = published.joinToString(", ") { it.name },
                    directory = published.firstOrNull()?.parent
                )
            }
        )
    }
}

@Composable
fun ToolScreenLayout(
    title: String,
    strings: AppStrings,
    onBack: () -> Unit,
    onHome: () -> Unit,
    bottomBar: (@Composable () -> Unit)? = null,
    actionLabel: String? = null,
    actionEnabled: Boolean = true,
    onAction: (() -> Unit)? = null,
    actionIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    content: @Composable () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(title = title, onBack = onBack, onHome = onHome)
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = ScreenPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            content()
            Spacer(Modifier.height(8.dp))
        }
        if (actionLabel != null && onAction != null) {
            Column(modifier = Modifier.padding(horizontal = ScreenPadding, vertical = 10.dp)) {
                PrimaryButton(text = actionLabel, onClick = onAction, enabled = actionEnabled, icon = actionIcon)
            }
        }
        bottomBar?.invoke()
    }
}

@Composable
fun PdfPickerCard(
    input: PdfInput?,
    strings: AppStrings,
    onPick: () -> Unit,
    onClear: () -> Unit,
    label: String = strings.selectPdf
) {
    val colors = LocalPdfColors.current
    if (input == null) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))
                .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f), RoundedCornerShape(18.dp))
                .clickable { onPick() }
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(Icons.Filled.FileUpload, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(38.dp))
            Spacer(Modifier.height(10.dp))
            Text(label, style = PdfType.label, color = MaterialTheme.colorScheme.onBackground)
            Text("Stored on this device only", style = PdfType.caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    } else {
        AppCard(modifier = Modifier.fillMaxWidth(), onClick = onPick) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFFFFEEEC)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.Description, contentDescription = null, tint = Color(0xFFE23B2E))
                }
                Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(input.displayName, style = PdfType.label, color = MaterialTheme.colorScheme.onBackground, maxLines = 1)
                    Text(
                        "${formatSize(input.sizeBytes)} · ${input.pageCount} ${strings.pages}",
                        style = PdfType.caption,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onClear) {
                    Icon(Icons.Filled.Close, contentDescription = strings.remove, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
fun rememberPdfPicker(onPicked: (Uri) -> Unit): () -> Unit {
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? -> if (uri != null) onPicked(uri) }
    return { launcher.launch(arrayOf("application/pdf")) }
}

@Composable
fun rememberMultiplePdfPicker(onPicked: (List<Uri>) -> Unit): () -> Unit {
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> -> if (uris.isNotEmpty()) onPicked(uris) }
    return { launcher.launch(arrayOf("application/pdf")) }
}

@Composable
fun ToolFeedback(
    state: ToolUiState,
    strings: AppStrings,
    onDismissError: () -> Unit,
    onCancel: () -> Unit,
    onOpenResult: ((String) -> Unit)? = null,
    successMessage: String = strings.success
) {
    if (state.busy) {
        ProgressDialog(
            title = strings.processing,
            progress = state.progress,
            message = state.progressMessage ?: strings.processingMessage,
            onCancel = onCancel
        )
    }
    state.error?.let { error ->
        AlertDialog(
            onDismissRequest = onDismissError,
            title = { Text(strings.failed) },
            text = { Text(errorMessage(error.code.name, error.detail)) },
            confirmButton = { TextButton(onClick = onDismissError) { Text(strings.done) } }
        )
    }
    state.result?.let { result ->
        ResultDialog(result = result, strings = strings, message = successMessage)
    }
}

@Composable
fun ResultDialog(result: ToolResult, strings: AppStrings, message: String) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = { },
        icon = { Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = LocalPdfColors.current.success, modifier = Modifier.size(38.dp)) },
        title = { Text(message, style = PdfType.title) },
        text = {
            Column {
                Text(
                    "${result.files.size} ${if (result.files.size == 1) "file" else "files"} · ${formatSize(result.outputBytes)}",
                    style = PdfType.caption,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                result.files.take(6).forEach { path ->
                    Text("•  ${File(path).name}", style = PdfType.caption, color = MaterialTheme.colorScheme.onBackground)
                }
                if (result.files.size > 6) {
                    Text("+ ${result.files.size - 6} more", style = PdfType.caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val first = result.files.firstOrNull() ?: return@TextButton
                shareFile(context, File(first))
            }) {
                Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(strings.share)
            }
        },
        dismissButton = {
            TextButton(onClick = {
                result.files.firstOrNull()?.let { path ->
                    openFile(context, File(path))
                }
            }) {
                Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(strings.open)
            }
        }
    )
}

fun shareFile(context: android.content.Context, file: File) {
    if (!file.exists()) return
    val mime = when (file.extension.lowercase()) {
        "pdf" -> "application/pdf"
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "webp" -> "image/webp"
        "txt" -> "text/plain"
        "zip" -> "application/zip"
        else -> "*/*"
    }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = mime
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, "Share"))
}

fun openFile(context: android.content.Context, file: File) {
    if (!file.exists()) return
    val mime = when (file.extension.lowercase()) {
        "pdf" -> "application/pdf"
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "webp" -> "image/webp"
        "txt" -> "text/plain"
        else -> "*/*"
    }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, mime)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching { context.startActivity(intent) }
}

private fun errorMessage(code: String, detail: String?): String {
    val base = when (code) {
        "ENCRYPTED_PDF" -> "This PDF is password protected. Use Unlock PDF first."
        "WRONG_PASSWORD" -> "The password is incorrect."
        "INVALID_PDF" -> "The file is not a valid PDF or is corrupted."
        "FILE_NOT_FOUND" -> "The file could not be found."
        "FILE_NOT_READABLE" -> "The file cannot be read. Try picking it again."
        "OUTPUT_WRITE_FAILED" -> "Could not write the output file."
        "OUT_OF_MEMORY" -> "The document is too large for available memory."
        "INSUFFICIENT_STORAGE" -> "Not enough free storage on this device. Delete a few files and try again."
        "NO_PAGES_SELECTED" -> "Select at least one page."
        "UNSUPPORTED_FORMAT" -> "This format is not supported."
        "NOT_SUPPORTED" -> "This operation is not supported for this document."
        "CANCELLED" -> "Operation cancelled."
        else -> "Something went wrong while processing the document."
    }
    return if (detail.isNullOrBlank()) base else "$base\n\n$detail"
}

/** Shared settings holder for tools that need the user's defaults. */
class ToolDefaults(
    val pageSize: String = "A4",
    val dpi: Int = 150,
    val marginMm: Int = 0
) {
    companion object {
        fun from(settings: com.arena.pdfcreator.datastore.AppSettings) =
            ToolDefaults(settings.defaultPageSize, settings.defaultDpi, settings.defaultMarginMm)
    }
}

@Composable
fun InfoNote(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text, style = PdfType.caption.copy(fontSize = 11.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun BigValue(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(value, style = PdfType.title.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.onBackground)
        Text(label, style = PdfType.caption.copy(fontSize = 11.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun ActionRow(
    primaryLabel: String,
    onPrimary: () -> Unit,
    secondaryLabel: String,
    onSecondary: () -> Unit,
    primaryEnabled: Boolean = true
) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        SecondaryButton(secondaryLabel, onSecondary, Modifier.weight(1f))
        Box(modifier = Modifier.weight(1f)) {
            PrimaryButton(primaryLabel, onPrimary, enabled = primaryEnabled)
        }
    }
}
