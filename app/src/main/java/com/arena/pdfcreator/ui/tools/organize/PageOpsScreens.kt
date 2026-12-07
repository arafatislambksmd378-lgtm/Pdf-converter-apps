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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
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
import com.arena.pdfcreator.pdf.OutputNaming
import com.arena.pdfcreator.pdf.PageOpsEngine
import com.arena.pdfcreator.pdf.PdfToImagesEngine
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** Shared page thumbnail grid with selection. */
data class PageSelectionState(
    val selected: Set<Int> = emptySet(),
    val order: List<Int> = emptyList(),
    val thumbs: Map<Int, android.graphics.Bitmap> = emptyMap()
)

@HiltViewModel
class PageOpsViewModel @Inject constructor(
    fileStore: FileStore,
    repository: DocumentRepository,
    private val engine: PageOpsEngine,
    private val renderer: PdfToImagesEngine
) : SinglePdfToolViewModel(fileStore, repository) {

    private val _selection = MutableStateFlow(PageSelectionState())
    val selection: StateFlow<PageSelectionState> = _selection

    private val _rangeSpec = MutableStateFlow("")
    val rangeSpec: StateFlow<String> = _rangeSpec

    private val _blankCount = MutableStateFlow(1)
    val blankCount: StateFlow<Int> = _blankCount

    fun setRangeSpec(spec: String) { _rangeSpec.value = spec }
    fun setBlankCount(count: Int) { _blankCount.value = count.coerceIn(1, 50) }

    override fun onDocumentReady(input: PdfInput) {
        viewModelScope.launch {
            val pages = (0 until minOf(input.pageCount, 60)).toList()
            val thumbs = withContext(Dispatchers.IO) {
                pages.mapNotNull { index ->
                    renderer.renderPageBitmap(input.local, index, 140)?.let { index to it }
                }.toMap()
            }
            _selection.value = PageSelectionState(
                selected = emptySet(),
                order = (0 until input.pageCount).toList(),
                thumbs = thumbs
            )
        }
    }

    fun toggle(index: Int) = _selection.update {
        val set = it.selected.toMutableSet()
        if (!set.add(index)) set.remove(index)
        it.copy(selected = set)
    }

    fun selectAll() = _selection.update {
        it.copy(selected = (0 until (_input.value?.pageCount ?: 0)).toSet())
    }

    fun clearSelection() = _selection.update { it.copy(selected = emptySet()) }

    fun movePage(from: Int, to: Int) = _selection.update {
        if (from !in it.order.indices || to !in it.order.indices) return@update it
        val list = it.order.toMutableList()
        val item = list.removeAt(from)
        list.add(to, item)
        it.copy(order = list)
    }

    fun resetOrder() = _selection.update {
        it.copy(order = (0 until (_input.value?.pageCount ?: 0)).toList())
    }

    fun run(op: PageOpsEngine.Op) {
        val input = _input.value ?: return
        val selected = _selection.value
        val pages = when (op) {
            PageOpsEngine.Op.REORDER -> selected.order
            PageOpsEngine.Op.ROTATE -> if (selected.selected.isEmpty()) {
                (0 until input.pageCount).toList()
            } else {
                selected.selected.sorted()
            }
            PageOpsEngine.Op.INSERT_BLANK -> emptyList()
            else -> selected.selected.sorted()
        }
        if (op != PageOpsEngine.Op.REORDER && op != PageOpsEngine.Op.ROTATE &&
            op != PageOpsEngine.Op.INSERT_BLANK && pages.isEmpty()
        ) return

        val suffix = when (op) {
            PageOpsEngine.Op.REMOVE -> "removed"
            PageOpsEngine.Op.REORDER -> "organized"
            PageOpsEngine.Op.EXTRACT -> "extracted"
            PageOpsEngine.Op.ROTATE -> "rotated"
            PageOpsEngine.Op.DUPLICATE -> "duplicated"
            PageOpsEngine.Op.INSERT_BLANK -> "with_blanks"
            PageOpsEngine.Op.INSERT_FROM_PDF -> "merged"
        }

        runTool(
            toolId = op.name.lowercase(),
            summary = input.displayName,
            block = {
                val output = fileStore.newDocumentPath("${input.displayName.substringBeforeLast('.')}_$suffix")
                engine.execute(
                    PageOpsEngine.Request(
                        input = input.local,
                        outputFile = output,
                        op = op,
                        pages = pages,
                        blankCount = _blankCount.value
                    ),
                    progressListener,
                    cancellation
                )
            },
            onSuccess = { result: PdfOperationResult ->
                val (published, id) = publish(result.primary, op.name.lowercase())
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

    fun normalizeToA4() {
        val input = _input.value ?: return
        runTool(
            toolId = "page_size",
            summary = input.displayName,
            block = {
                val output = fileStore.newDocumentPath("${input.displayName.substringBeforeLast('.')}_a4")
                com.arena.pdfcreator.pdf.PageNormalizer.toA4(input.local, output)
            },
            onSuccess = { result ->
                val (published, id) = publish(result.primary, "page_size")
                ToolResult(listOf(published.absolutePath), result.pageCount, result.originalSizeBytes, published.length(), id)
            }
        )
    }

    fun extractRange() {
        val input = _input.value ?: return
        val pages = runCatching { PageRange.parse(_rangeSpec.value, input.pageCount) }.getOrDefault(emptyList())
        if (pages.isEmpty()) return
        runTool(
            toolId = "extract",
            summary = input.displayName,
            block = {
                val output = fileStore.newDocumentPath("${input.displayName.substringBeforeLast('.')}_pages")
                engine.execute(
                    PageOpsEngine.Request(input.local, output, PageOpsEngine.Op.EXTRACT, pages = pages),
                    progressListener,
                    cancellation
                )
            },
            onSuccess = { result: PdfOperationResult ->
                val (published, id) = publish(result.primary, "extract")
                ToolResult(listOf(published.absolutePath), result.pageCount, result.originalSizeBytes, published.length(), id)
            }
        )
    }
}

@Composable
fun OrganizePagesScreen(
    strings: AppStrings,
    onBack: () -> Unit,
    onHome: () -> Unit,
    viewModel: PageOpsViewModel = hiltViewModel()
) {
    val input by viewModel.input.collectAsState()
    val selection by viewModel.selection.collectAsState()
    val tool by viewModel.state.collectAsState()
    val range by viewModel.rangeSpec.collectAsState()
    val pick = rememberPdfPicker(viewModel::select)

    ToolScreenLayout(
        title = "Organize Pages",
        strings = strings,
        onBack = onBack,
        onHome = onHome,
        actionLabel = "Save reordered PDF",
        actionEnabled = input != null && !tool.busy,
        onAction = { viewModel.run(PageOpsEngine.Op.REORDER) }
    ) {
        PdfPickerCard(input, strings, pick, viewModel::clearInput)
        if (input != null) {
            Text(
                "${strings.selectPages} (${selection.selected.size}/${input!!.pageCount})",
                style = PdfType.cardTitle,
                color = MaterialTheme.colorScheme.onBackground
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton("All", viewModel::selectAll, Modifier.weight(1f))
                SecondaryButton("None", viewModel::clearSelection, Modifier.weight(1f))
                SecondaryButton("Reset order", viewModel::resetOrder, Modifier.weight(1f))
            }
            PageGrid(
                pageCount = input!!.pageCount,
                thumbs = selection.thumbs,
                labels = selection.order.map { it + 1 }.take(input!!.pageCount),
                selected = selection.selected
            ) { index -> viewModel.toggle(selection.order.getOrElse(index) { index }) }

            AppCard(modifier = Modifier.fillMaxWidth()) {
                Column {
                    Text("Selection actions", style = PdfType.cardTitle)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        SecondaryButton(strings.extractSelected, { viewModel.run(PageOpsEngine.Op.EXTRACT) }, Modifier.weight(1f))
                        SecondaryButton("Duplicate", { viewModel.run(PageOpsEngine.Op.DUPLICATE) }, Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(8.dp))
                    SecondaryButton(strings.remove, { viewModel.run(PageOpsEngine.Op.REMOVE) }, Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = range,
                        onValueChange = viewModel::setRangeSpec,
                        label = { Text("Extract range, e.g. 1-3,7") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(6.dp))
                    SecondaryButton("Extract range", viewModel::extractRange, Modifier.fillMaxWidth())
                }
            }
            InfoNote("Reordering writes a new document. Removing or extracting never alters the source file.")
        }
    }
    ToolFeedback(tool, strings, viewModel::clearError, viewModel::cancel)
}

@Composable
fun RotatePagesScreen(
    strings: AppStrings,
    onBack: () -> Unit,
    onHome: () -> Unit,
    viewModel: PageOpsViewModel = hiltViewModel()
) {
    val input by viewModel.input.collectAsState()
    val selection by viewModel.selection.collectAsState()
    val tool by viewModel.state.collectAsState()
    val pick = rememberPdfPicker(viewModel::select)

    ToolScreenLayout(
        title = "Rotate Pages",
        strings = strings,
        onBack = onBack,
        onHome = onHome,
        actionLabel = "Rotate 90° clockwise",
        actionEnabled = input != null && !tool.busy,
        onAction = { viewModel.run(PageOpsEngine.Op.ROTATE) }
    ) {
        PdfPickerCard(input, strings, pick, viewModel::clearInput)
        if (input != null) {
            Text("Select pages, or rotate all when none is selected", style = PdfType.caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton("All", viewModel::selectAll, Modifier.weight(1f))
                SecondaryButton("None", viewModel::clearSelection, Modifier.weight(1f))
            }
            PageGrid(
                pageCount = input!!.pageCount,
                thumbs = selection.thumbs,
                labels = (1..input!!.pageCount).toList(),
                selected = selection.selected
            ) { index -> viewModel.toggle(index) }
            SecondaryButton("Rotate counter-clockwise", {
                viewModel.run(PageOpsEngine.Op.ROTATE)
            }, Modifier.fillMaxWidth())
        }
        InfoNote("Rotation is written into each page's rotation attribute, so no pixels are re-encoded.")
    }
    ToolFeedback(tool, strings, viewModel::clearError, viewModel::cancel)
}

@Composable
fun InsertPagesScreen(
    strings: AppStrings,
    onBack: () -> Unit,
    onHome: () -> Unit,
    viewModel: PageOpsViewModel = hiltViewModel()
) {
    val input by viewModel.input.collectAsState()
    val tool by viewModel.state.collectAsState()
    val blankCount by viewModel.blankCount.collectAsState()
    val pick = rememberPdfPicker(viewModel::select)

    ToolScreenLayout(
        title = "Insert Blank Pages",
        strings = strings,
        onBack = onBack,
        onHome = onHome,
        actionLabel = "Insert pages",
        actionEnabled = input != null && !tool.busy,
        onAction = { viewModel.run(PageOpsEngine.Op.INSERT_BLANK) }
    ) {
        PdfPickerCard(input, strings, pick, viewModel::clearInput)
        AppCard(modifier = Modifier.fillMaxWidth()) {
            Column {
                Text("Blank pages: $blankCount", style = PdfType.cardTitle)
                androidx.compose.material3.Slider(
                    value = blankCount.toFloat(),
                    onValueChange = { viewModel.setBlankCount(it.toInt()) },
                    valueRange = 1f..20f
                )
                Text("They are appended at the end of the document.", style = PdfType.caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        InfoNote("Blank pages use the size of the current last page.")
    }
    ToolFeedback(tool, strings, viewModel::clearError, viewModel::cancel)
}

@Composable
fun DuplicatePagesScreen(
    strings: AppStrings,
    onBack: () -> Unit,
    onHome: () -> Unit,
    viewModel: PageOpsViewModel = hiltViewModel()
) {
    val input by viewModel.input.collectAsState()
    val selection by viewModel.selection.collectAsState()
    val tool by viewModel.state.collectAsState()
    val pick = rememberPdfPicker(viewModel::select)
    ToolScreenLayout(
        title = "Duplicate Pages",
        strings = strings,
        onBack = onBack,
        onHome = onHome,
        actionLabel = "Duplicate selected",
        actionEnabled = input != null && selection.selected.isNotEmpty() && !tool.busy,
        onAction = { viewModel.run(PageOpsEngine.Op.DUPLICATE) }
    ) {
        PdfPickerCard(input, strings, pick, viewModel::clearInput)
        if (input != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton("All", viewModel::selectAll, Modifier.weight(1f))
                SecondaryButton("None", viewModel::clearSelection, Modifier.weight(1f))
            }
            PageGrid(
                pageCount = input!!.pageCount,
                thumbs = selection.thumbs,
                labels = (1..input!!.pageCount).toList(),
                selected = selection.selected
            ) { index -> viewModel.toggle(index) }
        }
    }
    ToolFeedback(tool, strings, viewModel::clearError, viewModel::cancel)
}

@Composable
fun PageSizeScreen(
    strings: AppStrings,
    onBack: () -> Unit,
    onHome: () -> Unit,
    viewModel: PageOpsViewModel = hiltViewModel()
) {
    val input by viewModel.input.collectAsState()
    val tool by viewModel.state.collectAsState()
    val pick = rememberPdfPicker(viewModel::select)
    ToolScreenLayout(
        title = "Page Size Adjustment",
        strings = strings,
        onBack = onBack,
        onHome = onHome,
        actionLabel = "Normalize to A4",
        actionEnabled = input != null && !tool.busy,
        onAction = viewModel::normalizeToA4
    ) {
        PdfPickerCard(input, strings, pick, viewModel::clearInput)
        InfoNote("Rewrites every page onto an A4 media box while keeping its content intact. Content is clipped, never resampled.")
    }
    ToolFeedback(tool, strings, viewModel::clearError, viewModel::cancel)
}

@Composable
private fun PageGrid(
    pageCount: Int,
    thumbs: Map<Int, android.graphics.Bitmap>,
    labels: List<Int>,
    selected: Set<Int>,
    onToggle: (Int) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val rows = (0 until pageCount).chunked(4)
        rows.take(12).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { index ->
                    val isSelected = selected.contains(index)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(0.72f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                                else MaterialTheme.colorScheme.surfaceVariant
                            )
                            .clickable { onToggle(index) },
                        contentAlignment = Alignment.Center
                    ) {
                        val thumb = thumbs[index]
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
                            color = Color.White,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .background(if (isSelected) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.35f))
                                .padding(1.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        if (pageCount > 48) {
            Text("Showing the first 48 pages", style = PdfType.caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

