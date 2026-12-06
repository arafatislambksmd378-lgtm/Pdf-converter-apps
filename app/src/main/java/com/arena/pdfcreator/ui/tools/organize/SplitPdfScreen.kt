package com.arena.pdfcreator.ui.tools.organize

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.viewModelScope
import com.arena.pdfcreator.core.pdf.PageRange
import com.arena.pdfcreator.core.pdf.PdfOperationResult
import com.arena.pdfcreator.domain.DocumentRepository
import com.arena.pdfcreator.file.FileStore
import com.arena.pdfcreator.pdf.PdfToImagesEngine
import com.arena.pdfcreator.pdf.SplitPdfEngine
import com.arena.pdfcreator.ui.designsystem.AppCard
import com.arena.pdfcreator.ui.i18n.AppStrings
import com.arena.pdfcreator.ui.theme.LocalPdfColors
import com.arena.pdfcreator.ui.theme.PdfType
import com.arena.pdfcreator.ui.tools.InfoNote
import com.arena.pdfcreator.ui.tools.PdfPickerCard
import com.arena.pdfcreator.ui.tools.PdfInput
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

data class SplitState(
    val mode: SplitPdfEngine.Mode = SplitPdfEngine.Mode.EVERY_PAGE,
    val rangeSpec: String = "",
    val selectedPages: Set<Int> = emptySet(),
    val equalParts: Int = 2,
    val thumbs: Map<Int, android.graphics.Bitmap> = emptyMap()
) {
    val description: String
        get() = when (mode) {
            SplitPdfEngine.Mode.EVERY_PAGE -> "One file per page"
            SplitPdfEngine.Mode.EVERY_N -> if (selectedPages.isEmpty()) "Fixed size chunks" else "Fixed size chunks"
            else -> ""
        }
}

@HiltViewModel
class SplitPdfViewModel @Inject constructor(
    fileStore: FileStore,
    repository: DocumentRepository,
    private val engine: SplitPdfEngine,
    private val renderer: PdfToImagesEngine
) : SinglePdfToolViewModel(fileStore, repository) {

    private val _split = MutableStateFlow(SplitState())
    val split: StateFlow<SplitState> = _split

    override fun onDocumentReady(input: PdfInput) {
        viewModelScope.launch {
            val pages = if (input.pageCount <= 40) (0 until input.pageCount).toList() else (0 until 40).toList()
            val thumbs = withContext(Dispatchers.IO) {
                pages.mapNotNull { index ->
                    renderer.renderPageBitmap(input.local, index, 150)?.let { index to it }
                }.toMap()
            }
            _split.update { it.copy(thumbs = thumbs) }
        }
    }

    fun setMode(mode: SplitPdfEngine.Mode) = _split.update { it.copy(mode = mode) }
    fun setRange(spec: String) = _split.update { it.copy(rangeSpec = spec) }
    fun setEqualParts(parts: Int) = _split.update { it.copy(equalParts = parts.coerceIn(2, 20)) }
    fun togglePage(index: Int) = _split.update {
        val set = it.selectedPages.toMutableSet()
        if (!set.add(index)) set.remove(index)
        it.copy(selectedPages = set)
    }
    fun selectAll() = _split.update { it.copy(selectedPages = (0 until (_input.value?.pageCount ?: 0)).toSet()) }
    fun clearSelection() = _split.update { it.copy(selectedPages = emptySet()) }

    fun splitPdf() {
        val input = _input.value ?: return
        val snapshot = _split.value
        if (snapshot.mode == SplitPdfEngine.Mode.AFTER_SELECTED || snapshot.mode == SplitPdfEngine.Mode.EXTRACT_SELECTED) {
            if (snapshot.selectedPages.isEmpty()) return
        }
        runTool(
            toolId = "split",
            summary = input.displayName,
            block = {
                val dir = fileStore.workDir("split")
                engine.split(
                    SplitPdfEngine.Request(
                        input = input.local,
                        outputDir = dir,
                        mode = snapshot.mode,
                        pageCount = input.pageCount,
                        chunkSize = when (snapshot.mode) {
                            SplitPdfEngine.Mode.EVERY_N -> 2
                            else -> 1
                        },
                        equalParts = snapshot.equalParts,
                        selectedPages = snapshot.selectedPages.toList(),
                        rangeSpec = snapshot.rangeSpec
                    ),
                    progressListener,
                    cancellation
                )
            },
            onSuccess = { result: PdfOperationResult ->
                val published = result.outputFiles.map { file ->
                    val (saved, _) = publish(file, "split")
                    saved
                }
                withContext(Dispatchers.Main) { _split.update { it.copy(thumbs = emptyMap()) } }
                ToolResult(
                    files = published.map { it.absolutePath },
                    pageCount = result.pageCount,
                    originalBytes = result.originalSizeBytes,
                    outputBytes = published.sumOf { it.length() },
                    summary = "${published.size} files"
                )
            }
        )
    }
}

@Composable
fun SplitPdfScreen(
    strings: AppStrings,
    onBack: () -> Unit,
    onHome: () -> Unit,
    bottomBar: @Composable () -> Unit,
    viewModel: SplitPdfViewModel = hiltViewModel()
) {
    val input by viewModel.input.collectAsState()
    val state by viewModel.split.collectAsState()
    val tool by viewModel.state.collectAsState()
    val pick = rememberPdfPicker(viewModel::select)

    ToolScreenLayout(
        title = "Split PDF",
        strings = strings,
        onBack = onBack,
        onHome = onHome,
        bottomBar = bottomBar,
        actionLabel = strings.splitPdf,
        actionEnabled = input != null && !tool.busy,
        onAction = viewModel::splitPdf
    ) {
        PdfPickerCard(input, strings, pick, viewModel::clearInput)

        if (input != null) {
            AppCard(modifier = Modifier.fillMaxWidth()) {
                Column {
                    Text(strings.splitOptions, style = PdfType.cardTitle)
                    Spacer(Modifier.height(6.dp))
                    listOf(
                        SplitPdfEngine.Mode.EVERY_PAGE to strings.splitEveryPage,
                        SplitPdfEngine.Mode.AFTER_SELECTED to strings.splitAfterSelected,
                        SplitPdfEngine.Mode.CUSTOM_RANGES to strings.customPageRange,
                        SplitPdfEngine.Mode.EVERY_N to strings.splitEvery2,
                        SplitPdfEngine.Mode.EXTRACT_SELECTED to strings.extractSelected,
                        SplitPdfEngine.Mode.EXTRACT_ODD to strings.extractOdd,
                        SplitPdfEngine.Mode.EXTRACT_EVEN to strings.extractEven,
                        SplitPdfEngine.Mode.EQUAL_PARTS to strings.splitEqualParts
                    ).forEach { (mode, label) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { viewModel.setMode(mode) }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = state.mode == mode, onClick = { viewModel.setMode(mode) })
                            Text(label, style = PdfType.body, color = MaterialTheme.colorScheme.onBackground)
                        }
                    }
                    when (state.mode) {
                        SplitPdfEngine.Mode.CUSTOM_RANGES -> OutlinedTextField(
                            value = state.rangeSpec,
                            onValueChange = viewModel::setRange,
                            label = { Text("Ranges, e.g. 1-3,5,8-9") },
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                        )
                        SplitPdfEngine.Mode.EQUAL_PARTS -> Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                        ) {
                            Text("Parts: ${state.equalParts}", style = PdfType.label)
                            Spacer(Modifier.weight(1f))
                            Text(
                                "−",
                                style = PdfType.title,
                                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable {
                                    viewModel.setEqualParts(state.equalParts - 1)
                                }.padding(horizontal = 12.dp)
                            )
                            Text(
                                "+",
                                style = PdfType.title,
                                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable {
                                    viewModel.setEqualParts(state.equalParts + 1)
                                }.padding(horizontal = 12.dp)
                            )
                        }
                        else -> Unit
                    }
                }
            }

            if (state.mode == SplitPdfEngine.Mode.AFTER_SELECTED || state.mode == SplitPdfEngine.Mode.EXTRACT_SELECTED) {
                AppCard(modifier = Modifier.fillMaxWidth()) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Text("${strings.selectPages} (${state.selectedPages.size})", style = PdfType.cardTitle, modifier = Modifier.weight(1f))
                            Text(strings.allFiles, style = PdfType.caption, color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.clickable { viewModel.selectAll() }.padding(6.dp))
                            Text(strings.cancel, style = PdfType.caption, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.clickable { viewModel.clearSelection() }.padding(6.dp))
                        }
                        Spacer(Modifier.height(8.dp))
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(4),
                            modifier = Modifier.fillMaxWidth().height(260.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val total = input?.pageCount ?: 0
                            items((0 until total).toList()) { index ->
                                val selected = state.selectedPages.contains(index)
                                Box(
                                    modifier = Modifier
                                        .aspectRatio(0.72f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(
                                            if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                                            else MaterialTheme.colorScheme.surfaceVariant
                                        )
                                        .clickable { viewModel.togglePage(index) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    val thumb = state.thumbs[index]
                                    if (thumb != null) {
                                        androidx.compose.foundation.Image(
                                            bitmap = thumb.asImageBitmap(),
                                            contentDescription = "Page ${index + 1}",
                                            modifier = Modifier.fillMaxWidth(),
                                            contentScale = androidx.compose.ui.layout.ContentScale.Fit
                                        )
                                    } else {
                                        Text("${index + 1}", style = PdfType.caption)
                                    }
                                    Text(
                                        "${index + 1}",
                                        style = PdfType.caption.copy(fontSize = 10.sp),
                                        color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .fillMaxWidth()
                                            .background(
                                                if (selected) MaterialTheme.colorScheme.primary
                                                else Color.Black.copy(alpha = 0.35f)
                                            )
                                            .padding(1.dp),
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                    )
                                }
                            }
                        }
                    }
                }
            }
            InfoNote("Each part is written as a separate PDF. Nothing is overwritten.")
        }
    }

    ToolFeedback(tool, strings, viewModel::clearError, viewModel::cancel)
}
