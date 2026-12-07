package com.arena.pdfcreator.ui.tools.security

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.viewModelScope
import com.arena.pdfcreator.core.pdf.PdfOperationResult
import com.arena.pdfcreator.domain.DocumentRepository
import com.arena.pdfcreator.file.FileStore
import com.arena.pdfcreator.pdf.SecurityEngine
import com.arena.pdfcreator.ui.designsystem.AppCard
import com.arena.pdfcreator.ui.designsystem.LabeledValue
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
import kotlinx.coroutines.flow.update
import javax.inject.Inject

data class ProtectState(
    val password: String = "",
    val confirm: String = "",
    val allowPrinting: Boolean = true,
    val allowCopying: Boolean = false,
    val allowEditing: Boolean = false,
    val keyLength: Int = 128,
    val showPassword: Boolean = false
) {
    val valid: Boolean get() = password.length >= 4 && password == confirm
}

@HiltViewModel
class ProtectPdfViewModel @Inject constructor(
    fileStore: FileStore,
    repository: DocumentRepository,
    private val engine: SecurityEngine
) : SinglePdfToolViewModel(fileStore, repository) {

    private val _protect = MutableStateFlow(ProtectState())
    val protect: StateFlow<ProtectState> = _protect

    fun setPassword(value: String) = _protect.update { it.copy(password = value) }
    fun setConfirm(value: String) = _protect.update { it.copy(confirm = value) }
    fun setAllowPrinting(value: Boolean) = _protect.update { it.copy(allowPrinting = value) }
    fun setAllowCopying(value: Boolean) = _protect.update { it.copy(allowCopying = value) }
    fun setAllowEditing(value: Boolean) = _protect.update { it.copy(allowEditing = value) }
    fun toggleVisible() = _protect.update { it.copy(showPassword = !it.showPassword) }

    fun protectPdf() {
        val input = _input.value ?: return
        val snapshot = _protect.value
        if (!snapshot.valid) return
        runTool(
            toolId = "protect",
            summary = input.displayName,
            block = {
                val output = fileStore.newDocumentPath("${input.displayName.substringBeforeLast('.')}_protected")
                engine.protect(
                    SecurityEngine.ProtectRequest(
                        input.local,
                        output,
                        SecurityEngine.ProtectOptions(
                            userPassword = snapshot.password,
                            allowPrinting = snapshot.allowPrinting,
                            allowCopying = snapshot.allowCopying,
                            allowEditing = snapshot.allowEditing,
                            encryptionKeyLength = snapshot.keyLength
                        )
                    ),
                    "",
                    progressListener
                )
            },
            onSuccess = { result: PdfOperationResult ->
                val (published, id) = publish(result.primary, "protect")
                ToolResult(
                    files = listOf(published.absolutePath),
                    pageCount = result.pageCount,
                    originalBytes = result.originalSizeBytes,
                    outputBytes = published.length(),
                    primaryDocumentId = id,
                    summary = "encrypted"
                )
            }
        )
    }
}

@Composable
fun ProtectPdfScreen(
    strings: AppStrings,
    onBack: () -> Unit,
    onHome: () -> Unit,
    viewModel: ProtectPdfViewModel = hiltViewModel()
) {
    val input by viewModel.input.collectAsState()
    val state by viewModel.protect.collectAsState()
    val tool by viewModel.state.collectAsState()
    val pick = rememberPdfPicker(viewModel::select)

    ToolScreenLayout(
        title = "Protect PDF",
        strings = strings,
        onBack = onBack,
        onHome = onHome,
        actionLabel = strings.protectPdf,
        actionEnabled = input != null && state.valid && !tool.busy,
        onAction = viewModel::protectPdf
    ) {
        PdfPickerCard(input, strings, pick, viewModel::clearInput)
        AppCard(modifier = Modifier.fillMaxWidth()) {
            Column {
                Text(strings.password, style = PdfType.cardTitle)
                Spacer(Modifier.height(8.dp))
                PasswordField(
                    value = state.password,
                    label = strings.password,
                    visible = state.showPassword,
                    onValueChange = viewModel::setPassword,
                    onToggle = viewModel::toggleVisible
                )
                Spacer(Modifier.height(8.dp))
                PasswordField(
                    value = state.confirm,
                    label = strings.confirmPassword,
                    visible = state.showPassword,
                    onValueChange = viewModel::setConfirm,
                    onToggle = viewModel::toggleVisible
                )
                if (state.password.isNotEmpty() && state.password != state.confirm) {
                    Text("Passwords do not match", style = PdfType.caption, color = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.height(10.dp))
                PermissionRow(strings.allowPrinting, state.allowPrinting, viewModel::setAllowPrinting)
                PermissionRow(strings.allowCopying, state.allowCopying, viewModel::setAllowCopying)
                PermissionRow(strings.allowEditing, state.allowEditing, viewModel::setAllowEditing)
            }
        }
        InfoNote("An opening password is required to open the file at all. Permission flags additionally restrict printing, copying and editing in compliant readers. Passwords are never stored or logged.")
    }
    ToolFeedback(tool, strings, viewModel::clearError, viewModel::cancel)
}

@Composable
private fun PermissionRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Text(label, style = PdfType.body, color = MaterialTheme.colorScheme.onBackground)
    }
}

@Composable
fun PasswordField(
    value: String,
    label: String,
    visible: Boolean,
    onValueChange: (String) -> Unit,
    onToggle: () -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            IconButton(onClick = onToggle) {
                Icon(
                    if (visible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                    contentDescription = if (visible) "Hide password" else "Show password"
                )
            }
        },
        modifier = Modifier.fillMaxWidth()
    )
}

// ------------------------------------------------------------------- unlock

@HiltViewModel
class UnlockPdfViewModel @Inject constructor(
    fileStore: FileStore,
    repository: DocumentRepository,
    private val engine: SecurityEngine
) : SinglePdfToolViewModel(fileStore, repository) {

    private val _password = MutableStateFlow("")
    val password: StateFlow<String> = _password

    fun setPassword(value: String) {
        _password.value = value
    }

    fun unlockPdf() {
        val input = _input.value ?: return
        runTool(
            toolId = "unlock",
            summary = input.displayName,
            block = {
                val output = fileStore.newDocumentPath("${input.displayName.substringBeforeLast('.')}_unlocked")
                engine.unlock(input.local, output, _password.value.takeIf { it.isNotBlank() } ?: "", progressListener)
            },
            onSuccess = { result: PdfOperationResult ->
                val (published, id) = publish(result.primary, "unlock")
                ToolResult(
                    files = listOf(published.absolutePath),
                    pageCount = result.pageCount,
                    originalBytes = result.originalSizeBytes,
                    outputBytes = published.length(),
                    primaryDocumentId = id,
                    summary = "decrypted"
                )
            }
        )
    }
}

@Composable
fun UnlockPdfScreen(
    strings: AppStrings,
    onBack: () -> Unit,
    onHome: () -> Unit,
    viewModel: UnlockPdfViewModel = hiltViewModel()
) {
    val input by viewModel.input.collectAsState()
    val password by viewModel.password.collectAsState()
    val tool by viewModel.state.collectAsState()
    val pick = rememberPdfPicker(viewModel::select)
    var visible by remember { mutableStateOf(false) }

    ToolScreenLayout(
        title = strings.unlockPdf,
        strings = strings,
        onBack = onBack,
        onHome = onHome,
        actionLabel = strings.unlockPdf,
        actionEnabled = input != null && password.isNotBlank() && !tool.busy,
        onAction = viewModel::unlockPdf
    ) {
        PdfPickerCard(input, strings, pick, viewModel::clearInput)
        AppCard(modifier = Modifier.fillMaxWidth()) {
            Column {
                Text(strings.enterPassword, style = PdfType.cardTitle)
                Spacer(Modifier.height(8.dp))
                PasswordField(password, strings.password, visible, viewModel::setPassword) { visible = !visible }
            }
        }
        InfoNote("Only use the password for documents you own or are authorised to open. The decrypted copy is a new file; the original stays untouched.")
    }
    ToolFeedback(tool, strings, viewModel::clearError, viewModel::cancel)
}

// ------------------------------------------------------------------- metadata

@HiltViewModel
class MetadataViewModel @Inject constructor(
    fileStore: FileStore,
    repository: DocumentRepository,
    private val engine: SecurityEngine
) : SinglePdfToolViewModel(fileStore, repository) {

    private val _metadata = MutableStateFlow(SecurityEngine.Metadata())
    val metadata: StateFlow<SecurityEngine.Metadata> = _metadata

    fun update(transform: (SecurityEngine.Metadata) -> SecurityEngine.Metadata) = _metadata.update(transform)

    fun save() {
        val input = _input.value ?: return
        runTool(
            toolId = "metadata",
            summary = input.displayName,
            block = {
                val output = fileStore.newDocumentPath("${input.displayName.substringBeforeLast('.')}_metadata")
                engine.writeMetadata(input.local, output, _metadata.value)
            },
            onSuccess = { result: PdfOperationResult ->
                val (published, id) = publish(result.primary, "metadata")
                ToolResult(
                    files = listOf(published.absolutePath),
                    pageCount = result.pageCount,
                    originalBytes = result.originalSizeBytes,
                    outputBytes = published.length(),
                    primaryDocumentId = id,
                    summary = "metadata written"
                )
            }
        )
    }

    fun removeMetadata() {
        val input = _input.value ?: return
        runTool(
            toolId = "remove_metadata",
            summary = input.displayName,
            block = {
                val output = fileStore.newDocumentPath("${input.displayName.substringBeforeLast('.')}_clean")
                engine.removeMetadata(input.local, output)
            },
            onSuccess = { result: PdfOperationResult ->
                val (published, id) = publish(result.primary, "remove_metadata")
                ToolResult(
                    files = listOf(published.absolutePath),
                    pageCount = result.pageCount,
                    originalBytes = result.originalSizeBytes,
                    outputBytes = published.length(),
                    primaryDocumentId = id,
                    summary = "metadata removed"
                )
            }
        )
    }
}

@Composable
fun MetadataScreen(
    strings: AppStrings,
    onBack: () -> Unit,
    onHome: () -> Unit,
    viewModel: MetadataViewModel = hiltViewModel()
) {
    val input by viewModel.input.collectAsState()
    val metadata by viewModel.metadata.collectAsState()
    val tool by viewModel.state.collectAsState()
    val pick = rememberPdfPicker(viewModel::select)

    ToolScreenLayout(
        title = strings.metadata,
        strings = strings,
        onBack = onBack,
        onHome = onHome,
        actionLabel = strings.save,
        actionEnabled = input != null && !tool.busy,
        onAction = viewModel::save
    ) {
        PdfPickerCard(input, strings, pick, viewModel::clearInput)
        input?.info?.let { info ->
            AppCard(modifier = Modifier.fillMaxWidth()) {
                Column {
                    Text("Current", style = PdfType.cardTitle)
                    LabeledValue(strings.title, info.title ?: "—")
                    LabeledValue(strings.author, info.author ?: "—")
                    LabeledValue(strings.subject, info.subject ?: "—")
                    LabeledValue("Producer", info.producer ?: "—")
                    LabeledValue("PDF version", info.pdfVersion)
                }
            }
        }
        AppCard(modifier = Modifier.fillMaxWidth()) {
            Column {
                OutlinedTextField(
                    value = metadata.title,
                    onValueChange = { v -> viewModel.update { it.copy(title = v) } },
                    label = { Text(strings.title) },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = metadata.author,
                    onValueChange = { v -> viewModel.update { it.copy(author = v) } },
                    label = { Text(strings.author) },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = metadata.subject,
                    onValueChange = { v -> viewModel.update { it.copy(subject = v) } },
                    label = { Text(strings.subject) },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = metadata.keywords,
                    onValueChange = { v -> viewModel.update { it.copy(keywords = v) } },
                    label = { Text(strings.keywords) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        androidx.compose.material3.OutlinedButton(
            onClick = viewModel::removeMetadata,
            modifier = Modifier.fillMaxWidth(),
            enabled = input != null && !tool.busy,
            shape = RoundedCornerShape(14.dp)
        ) { Text(strings.remove) }
    }
    ToolFeedback(tool, strings, viewModel::clearError, viewModel::cancel)
}
