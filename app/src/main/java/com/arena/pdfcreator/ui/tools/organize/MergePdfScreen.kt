package com.arena.pdfcreator.ui.tools.organize

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewModelScope
import androidx.hilt.navigation.compose.hiltViewModel
import com.arena.pdfcreator.core.pdf.PdfOperationResult
import com.arena.pdfcreator.datastore.SettingsRepository
import com.arena.pdfcreator.domain.DocumentRepository
import com.arena.pdfcreator.file.FileStore
import com.arena.pdfcreator.pdf.MergePdfEngine
import com.arena.pdfcreator.pdf.OutputNaming
import com.arena.pdfcreator.pdf.PdfIo
import com.arena.pdfcreator.ui.designsystem.AppCard
import com.arena.pdfcreator.ui.designsystem.SecondaryButton
import com.arena.pdfcreator.ui.i18n.AppStrings
import com.arena.pdfcreator.ui.theme.LocalPdfColors
import com.arena.pdfcreator.ui.theme.PdfType
import com.arena.pdfcreator.ui.tools.BaseToolViewModel
import com.arena.pdfcreator.ui.tools.InfoNote
import com.arena.pdfcreator.ui.tools.PdfInput
import com.arena.pdfcreator.ui.tools.ToolFeedback
import com.arena.pdfcreator.ui.tools.ToolResult
import com.arena.pdfcreator.ui.tools.ToolScreenLayout
import com.arena.pdfcreator.ui.tools.rememberMultiplePdfPicker
import com.arena.pdfcreator.ui.tools.shareFile
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

data class MergeState(
    val files: List<PdfInput> = emptyList(),
    val createBookmarks: Boolean = false,
    val loading: Boolean = false
) {
    val totalPages: Int get() = files.sumOf { it.pageCount }
    val totalBytes: Long get() = files.sumOf { it.sizeBytes }
}

@HiltViewModel
class MergePdfViewModel @Inject constructor(
    fileStore: FileStore,
    repository: DocumentRepository,
    private val engine: MergePdfEngine
) : BaseToolViewModel(fileStore, repository) {

    private val _merge = MutableStateFlow(MergeState())
    val merge: StateFlow<MergeState> = _merge

    fun addUris(uris: List<Uri>) {
        viewModelScope.launch {
            _merge.update { it.copy(loading = true) }
            val added = withContext(Dispatchers.IO) {
                uris.mapNotNull { uri ->
                    val file = when (val r = fileStore.cachePdf(uri)) {
                        is com.arena.pdfcreator.core.AppResult.Success -> r.value
                        else -> return@mapNotNull null
                    }
                    val info = (PdfIo.info(file) as? com.arena.pdfcreator.core.AppResult.Success)?.value
                        ?: return@mapNotNull null
                    PdfInput(
                        local = file,
                        displayName = fileStore.displayName(uri) ?: file.name,
                        pageCount = info.pageCount,
                        sizeBytes = file.length(),
                        uri = uri,
                        info = info
                    )
                }
            }
            _merge.update { it.copy(files = it.files + added, loading = false) }
        }
    }

    fun addLocal(file: File) {
        viewModelScope.launch {
            val info = withContext(Dispatchers.IO) {
                (PdfIo.info(file) as? com.arena.pdfcreator.core.AppResult.Success)?.value
            } ?: return@launch
            _merge.update {
                it.copy(files = it.files + PdfInput(file, file.name, info.pageCount, file.length(), info = info))
            }
        }
    }

    fun remove(index: Int) = _merge.update { state ->
        state.copy(files = state.files.toMutableList().also { if (index in it.indices) it.removeAt(index) })
    }

    fun move(from: Int, to: Int) = _merge.update { state ->
        if (from !in state.files.indices || to !in state.files.indices) return@update state
        val list = state.files.toMutableList()
        val item = list.removeAt(from)
        list.add(to, item)
        state.copy(files = list)
    }

    fun setBookmarks(enabled: Boolean) = _merge.update { it.copy(createBookmarks = enabled) }

    fun mergePdfs() {
        val snapshot = _merge.value
        if (snapshot.files.size < 2) return
        runTool(
            toolId = "merge",
            summary = "${snapshot.files.size} documents",
            block = {
                val output = fileStore.newDocumentPath("Merged_${System.currentTimeMillis()}")
                engine.merge(
                    MergePdfEngine.Request(
                        inputs = snapshot.files.map { it.local },
                        outputFile = output,
                        createBookmarks = snapshot.createBookmarks
                    ),
                    progressListener,
                    cancellation
                )
            },
            onSuccess = { result: PdfOperationResult ->
                val (published, id) = publish(result.primary, "merge")
                withContext(Dispatchers.Main) { _merge.update { it.copy(files = emptyList()) } }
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
}

@Composable
fun MergePdfScreen(
    strings: AppStrings,
    onBack: () -> Unit,
    onHome: () -> Unit,
    bottomBar: @Composable () -> Unit,
    viewModel: MergePdfViewModel = hiltViewModel()
) {
    val state by viewModel.merge.collectAsState()
    val tool by viewModel.state.collectAsState()
    val pick = rememberMultiplePdfPicker { viewModel.addUris(it) }
    val colors = LocalPdfColors.current

    ToolScreenLayout(
        title = "Merge PDF",
        strings = strings,
        onBack = onBack,
        onHome = onHome,
        bottomBar = bottomBar,
        actionLabel = strings.mergePdf,
        actionEnabled = state.files.size >= 2 && !tool.busy,
        onAction = viewModel::mergePdfs,
        actionIcon = Icons.Filled.Add
    ) {
        AppCard(modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(strings.totalPages, style = PdfType.caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        state.totalPages.toString(),
                        style = PdfType.title.copy(fontSize = 22.sp),
                        color = LocalPdfColors.current.success
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("${state.files.size} files", style = PdfType.caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        com.arena.pdfcreator.ui.filemanager.formatSize(state.totalBytes),
                        style = PdfType.label,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
            }
        }

        if (state.files.isEmpty()) {
            com.arena.pdfcreator.ui.designsystem.EmptyState(
                icon = Icons.Filled.Description,
                title = "No PDFs selected",
                message = "Add two or more PDF files. They are merged locally, in the order you choose."
            )
            SecondaryButton(strings.addPdf, pick, Modifier.fillMaxWidth(), icon = Icons.Filled.Add)
        } else {
            state.files.forEachIndexed { index, item ->
                AppCard(modifier = Modifier.fillMaxWidth(), padding = 12) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFFFFEEEC)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.Description, contentDescription = null, tint = Color(0xFFE23B2E), modifier = Modifier.size(20.dp))
                        }
                        Column(modifier = Modifier.weight(1f).padding(start = 10.dp)) {
                            Text(item.displayName, style = PdfType.label, maxLines = 1, color = MaterialTheme.colorScheme.onBackground)
                            Text(
                                "${item.pageCount} ${strings.pages} · ${com.arena.pdfcreator.ui.filemanager.formatSize(item.sizeBytes)}",
                                style = PdfType.caption,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { viewModel.move(index, index - 1) }, enabled = index > 0, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.Filled.ArrowUpward, contentDescription = "Up", modifier = Modifier.size(16.dp))
                        }
                        IconButton(onClick = { viewModel.move(index, index + 1) }, enabled = index < state.files.lastIndex, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.Filled.ArrowDownward, contentDescription = "Down", modifier = Modifier.size(16.dp))
                        }
                        IconButton(onClick = { viewModel.remove(index) }, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.Filled.Close, contentDescription = strings.remove, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
            SecondaryButton(strings.addPdf, pick, Modifier.fillMaxWidth(), icon = Icons.Filled.Add)

            AppCard(modifier = Modifier.fillMaxWidth(), padding = 10) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = state.createBookmarks, onCheckedChange = viewModel::setBookmarks)
                    Text(strings.createBookmarks, style = PdfType.label, color = MaterialTheme.colorScheme.onBackground)
                }
            }
        }
        InfoNote("Pages keep their original content and quality. The source files are never modified.")
    }

    ToolFeedback(tool, strings, viewModel::clearError, viewModel::cancel)
}
