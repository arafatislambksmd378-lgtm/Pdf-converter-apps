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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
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
import com.arena.pdfcreator.pdf.PageThumbnails
import com.arena.pdfcreator.ui.designsystem.AppCard
import com.arena.pdfcreator.ui.designsystem.SecondaryButton
import com.arena.pdfcreator.ui.designsystem.rememberPageThumbnail
import com.arena.pdfcreator.ui.i18n.AppStrings
import com.arena.pdfcreator.ui.theme.PdfType
import com.arena.pdfcreator.ui.theme.ScreenPadding
import com.arena.pdfcreator.ui.tools.InfoNote
import com.arena.pdfcreator.ui.tools.PdfInput
import com.arena.pdfcreator.ui.tools.PdfPickerCard
import com.arena.pdfcreator.ui.tools.SinglePdfToolViewModel
import com.arena.pdfcreator.ui.tools.ToolFeedback
import com.arena.pdfcreator.ui.tools.ToolResult
import com.arena.pdfcreator.ui.tools.ToolScreenLayout
import com.arena.pdfcreator.ui.tools.rememberGridDragState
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
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Shared page thumbnail grid with selection. */
/**
 * What the page grids edit: which original pages are selected, and the order they
 * will be written in.
 *
 * Thumbnails deliberately do not live here. Keeping one bitmap per page in
 * ViewModel state grows with the document — a 200 page file would hold 200 renders
 * for the lifetime of the screen. Previews come from the bounded
 * [PageThumbnails] cache instead, and only for cells the grid actually composes.
 */
data class PageSelectionState(
    val selected: Set<Int> = emptySet(),
    val order: List<Int> = emptyList()
)

@HiltViewModel
class PageOpsViewModel @Inject constructor(
    fileStore: FileStore,
    repository: DocumentRepository,
    private val engine: PageOpsEngine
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
        // Every page of the document is addressable, with no cap: nothing is
        // rendered here, so opening a 500 page file costs a list of indices.
        _selection.value = PageSelectionState(
            selected = emptySet(),
            order = (0 until input.pageCount).toList()
        )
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
                file = input!!.local,
                pages = selection.order,
                selected = selection.selected,
                onToggle = { pageIndex -> viewModel.toggle(pageIndex) },
                // Long-press drag reordering: the saved PDF follows this order.
                onMove = { from, to -> viewModel.movePage(from, to) }
            )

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
                file = input!!.local,
                pages = selection.order,
                selected = selection.selected,
                onToggle = { pageIndex -> viewModel.toggle(pageIndex) }
            )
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
                file = input!!.local,
                pages = selection.order,
                selected = selection.selected,
                onToggle = { pageIndex -> viewModel.toggle(pageIndex) }
            )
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

/**
 * Four-column grid of page thumbnails.
 *
 * Two things this replaces:
 *
 *  * a hard cap (the first 48 pages of a document were shown, the rest
 *    unreachable) — every page is now a cell of a lazy grid that scrolls on its
 *    own inside the screen's scroll container, and
 *  * eager rendering of every thumbnail into ViewModel state — each cell renders
 *    through the bounded [PageThumbnails] cache at the size it is displayed at,
 *    only while it is composed.
 *
 * [pages] is the display order of original page indices; the badge shows the
 * position in that order, so a reorder is visible before it is saved. When
 * [onMove] is given, cells can be dragged to a new position.
 */
@Composable
private fun PageGrid(
    file: File?,
    pages: List<Int>,
    selected: Set<Int>,
    onToggle: (Int) -> Unit,
    onMove: ((Int, Int) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    if (file == null || pages.isEmpty()) return
    val columns = 4
    val spacing = 8.dp
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    // Render previews at the size they are shown at, never larger.
    val cellWidthPx = with(density) {
        ((configuration.screenWidthDp.dp - ScreenPadding * 2 - spacing * (columns - 1)) / columns).toPx()
    }.roundToInt().coerceIn(96, PageThumbnails.MAX_PREVIEW_WIDTH_PX)
    val rows = ceil(pages.size / columns.toFloat()).toInt().coerceAtLeast(1)
    val rowHeightDp = with(density) { (cellWidthPx / 0.72f).toDp() } + spacing
    // Bounded height: a lazy grid needs a definite height inside a scrolling
    // parent, and the grid scrolls internally once it is taller than this.
    val gridHeight = (rowHeightDp * rows).coerceIn(240.dp, 560.dp)

    val gridState = rememberLazyGridState()
    val drag = if (onMove != null) {
        rememberGridDragState(
            gridState = gridState,
            itemCount = pages.size,
            onMove = onMove,
            columns = columns,
            headerItems = 0,
            spacing = spacing
        )
    } else {
        null
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        state = gridState,
        modifier = modifier
            .fillMaxWidth()
            .height(gridHeight)
            .testTag("page_ops_grid"),
        horizontalArrangement = Arrangement.spacedBy(spacing),
        verticalArrangement = Arrangement.spacedBy(spacing)
    ) {
        itemsIndexed(pages, key = { _, pageIndex -> pageIndex }) { position, pageIndex ->
            val isSelected = selected.contains(pageIndex)
            val isDragging = drag?.isDragging(position) == true
            val preview = rememberPageThumbnail(file, pageIndex, cellWidthPx)
            Box(
                modifier = Modifier
                    .aspectRatio(0.72f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        when {
                            isDragging -> MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
                            isSelected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                            else -> MaterialTheme.colorScheme.surfaceVariant
                        }
                    )
                    .clickable { onToggle(pageIndex) }
                    .testTag("page_tile_$pageIndex")
                    .then(drag?.itemModifier(position) ?: Modifier),
                contentAlignment = Alignment.Center
            ) {
                if (preview != null) {
                    androidx.compose.foundation.Image(
                        bitmap = preview.asImageBitmap(),
                        contentDescription = "Page ${pageIndex + 1}",
                        modifier = Modifier.fillMaxWidth(),
                        contentScale = androidx.compose.ui.layout.ContentScale.Fit
                    )
                } else {
                    Text("${pageIndex + 1}", style = PdfType.caption)
                }
                Text(
                    "${position + 1}",
                    style = PdfType.caption.copy(fontSize = 10.sp),
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(
                            if (isSelected) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.35f)
                        )
                        .padding(1.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }
        }
    }
}

