package com.arena.pdfcreator.ui.tools.organize

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.viewModelScope
import com.arena.pdfcreator.core.AppError
import com.arena.pdfcreator.core.AppErrorCode
import com.arena.pdfcreator.core.pdf.PageSizePt
import com.arena.pdfcreator.core.pdf.PdfOperationResult
import com.arena.pdfcreator.domain.DocumentRepository
import com.arena.pdfcreator.file.FileStore
import com.arena.pdfcreator.pdf.PageManagerEngine
import com.arena.pdfcreator.pdf.PagePlanEntry
import com.arena.pdfcreator.pdf.PdfIo
import com.arena.pdfcreator.ui.designsystem.AppCard
import com.arena.pdfcreator.ui.designsystem.PrimaryButton
import com.arena.pdfcreator.ui.designsystem.ScreenHeader
import com.arena.pdfcreator.ui.designsystem.SecondaryButton
import com.arena.pdfcreator.ui.designsystem.rememberPageThumbnail
import com.arena.pdfcreator.ui.i18n.AppStrings
import com.arena.pdfcreator.ui.theme.LocalPdfColors
import com.arena.pdfcreator.ui.theme.PdfType
import com.arena.pdfcreator.ui.theme.ScreenPadding
import com.arena.pdfcreator.ui.tools.InfoNote
import com.arena.pdfcreator.ui.tools.PdfInput
import com.arena.pdfcreator.ui.tools.PdfPickerCard
import com.arena.pdfcreator.ui.tools.SinglePdfToolViewModel
import com.arena.pdfcreator.ui.tools.ToolFeedback
import com.arena.pdfcreator.ui.tools.ToolResult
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
import kotlin.math.roundToInt

private const val POINTS_PER_MM = 72f / 25.4f

/** One cell of the editable page plan. */
data class ManagedPage(
    val id: Long,
    val entry: PagePlanEntry,
    val title: String,
    val originalNumber: Int?,
    val widthPt: Float,
    val heightPt: Float,
    /** File and index the preview is rendered from; null for a blank page. */
    val thumbnailFile: File?,
    val thumbnailIndex: Int
) {
    val isBlank: Boolean get() = entry is PagePlanEntry.Blank
    val sizeLabel: String
        get() = "${(widthPt / POINTS_PER_MM).roundToInt()}×${(heightPt / POINTS_PER_MM).roundToInt()} mm"
}

data class ManagePagesUiState(
    val pages: List<ManagedPage> = emptyList(),
    val selected: Set<Long> = emptySet(),
    /** Index the next insert goes to: 0 = before the first page, size = at the end. */
    val insertIndex: Int = 0,
    val originalCount: Int = 0,
    val deletedCount: Int = 0,
    val insertedCount: Int = 0
) {
    val selectedPositions: List<Int>
        get() = pages.withIndex().filter { it.value.id in selected }.map { it.index + 1 }
}

/** A second PDF picked as the source of pages to insert. */
data class InsertSource(
    val file: File,
    val displayName: String,
    val pageCount: Int,
    val pageSizes: List<PageSizePt>
)

@HiltViewModel
class ManagePagesViewModel @Inject constructor(
    fileStore: FileStore,
    repository: DocumentRepository,
    private val engine: PageManagerEngine
) : SinglePdfToolViewModel(fileStore, repository) {

    private val _plan = MutableStateFlow(ManagePagesUiState())
    val plan: StateFlow<ManagePagesUiState> = _plan

    private val _insertSource = MutableStateFlow<InsertSource?>(null)
    val insertSource: StateFlow<InsertSource?> = _insertSource

    override fun onDocumentReady(input: PdfInput) {
        _plan.value = ManagePagePlan.initial(
            pageCount = input.pageCount,
            sizes = input.info?.pageSizes ?: emptyList(),
            thumbnailFile = input.local
        )
        _insertSource.value = null
    }

    override fun clearInput() {
        super.clearInput()
        _plan.value = ManagePagesUiState()
        _insertSource.value = null
    }

    // ------------------------------------------------------------- selection

    fun toggle(id: Long) = _plan.update { ManagePagePlan.toggle(it, id) }

    fun selectAll() = _plan.update { ManagePagePlan.selectAll(it) }

    fun clearSelection() = _plan.update { ManagePagePlan.clearSelection(it) }

    fun setInsertIndex(index: Int) = _plan.update { ManagePagePlan.setInsertIndex(it, index) }

    /** Moves the insert position right after the last selected page, if any. */
    fun insertAfterSelection() = _plan.update { ManagePagePlan.insertAfterSelection(it) }

    // ------------------------------------------------------------- reordering

    fun move(from: Int, to: Int) = _plan.update { ManagePagePlan.move(it, from, to) }

    fun moveBy(index: Int, delta: Int) = _plan.update { ManagePagePlan.moveBy(it, index, delta) }

    /** Back to the document as it was picked: original order, no inserts, no deletes. */
    fun resetOrder() {
        val input = _input.value ?: return
        onDocumentReady(input)
    }

    // ------------------------------------------------------------- deleting

    /** Deletes the selected pages from the plan. Returns how many were removed. */
    fun deleteSelected(): Int = deleteIds(_plan.value.selected)

    /** Deletes exactly one page, whatever else is selected. */
    fun deletePage(id: Long): Int = deleteIds(setOf(id))

    /**
     * Deletes pages by their **current** 1-based positions (what the user sees),
     * parsed from a range spec such as `2-5,8`. Returns how many were removed.
     */
    fun deleteRange(spec: String): Int {
        val deletion = ManagePagePlan.deleteRange(_plan.value, spec)
        _plan.value = deletion.state
        return deletion.removed
    }

    private fun deleteIds(ids: Set<Long>): Int {
        val deletion = ManagePagePlan.delete(_plan.value, ids)
        _plan.value = deletion.state
        return deletion.removed
    }

    // ------------------------------------------------------------- inserting

    /** Inserts [count] blank pages at the current insert position. */
    fun insertBlank(count: Int) {
        _plan.update { ManagePagePlan.insertBlank(it, count) }
    }

    /** Imports a second PDF so its pages can be inserted. */
    fun pickInsertSource(uri: Uri) {
        viewModelScope.launch {
            _state.update { it.copy(busy = true, progressMessage = "Reading source document") }
            try {
                val source = withContext(Dispatchers.IO) {
                    when (val cached = fileStore.cachePdf(uri)) {
                        is com.arena.pdfcreator.core.AppResult.Success -> {
                            val info = PdfIo.info(cached.value)
                            if (info is com.arena.pdfcreator.core.AppResult.Success) {
                                InsertSource(
                                    file = cached.value,
                                    displayName = fileStore.displayName(uri) ?: cached.value.name,
                                    pageCount = info.value.pageCount,
                                    pageSizes = info.value.pageSizes
                                )
                            } else null
                        }
                        is com.arena.pdfcreator.core.AppResult.Failure -> null
                    }
                }
                _state.update { it.copy(busy = false, progressMessage = null) }
                if (source == null) {
                    _state.update {
                        it.copy(error = AppError(AppErrorCode.INVALID_PDF, "That document could not be read"))
                    }
                } else {
                    _insertSource.value = source
                }
            } catch (e: Exception) {
                _state.update { it.copy(busy = false, progressMessage = null) }
                _state.update { it.copy(error = AppError(AppErrorCode.INVALID_PDF, e.message)) }
            }
        }
    }

    fun clearInsertSource() {
        _insertSource.value = null
    }

    /** Inserts the chosen pages of the second PDF at the current insert position. */
    fun insertFromSource(pageIndices: List<Int>) {
        val source = _insertSource.value ?: return
        if (pageIndices.isEmpty()) return
        _plan.update { ManagePagePlan.insertFromSource(it, source, pageIndices) }
    }

    // ------------------------------------------------------------- saving

    /**
     * Writes the plan to a **new** PDF. The document the user picked is never
     * modified or replaced: [FileStore.publish] always creates a unique file in
     * the app library.
     */
    fun save() {
        val input = _input.value ?: return
        val state = _plan.value
        if (state.pages.isEmpty()) return
        runTool(
            toolId = "manage_pages",
            summary = input.displayName,
            block = {
                val output = fileStore.newDocumentPath(
                    "${input.displayName.substringBeforeLast('.')}_pages"
                )
                engine.apply(
                    PageManagerEngine.Request(
                        input = input.local,
                        plan = ManagePagePlan.entriesOf(state),
                        outputFile = output
                    ),
                    progressListener,
                    cancellation
                )
            },
            onSuccess = { result: PdfOperationResult ->
                val (published, id) = publish(result.primary, "manage_pages")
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
fun ManagePagesScreen(
    strings: AppStrings,
    onBack: () -> Unit,
    onHome: () -> Unit,
    viewModel: ManagePagesViewModel = hiltViewModel()
) {
    val input by viewModel.input.collectAsState()
    val plan by viewModel.plan.collectAsState()
    val tool by viewModel.state.collectAsState()
    val insertSource by viewModel.insertSource.collectAsState()
    val pick = rememberPdfPicker(viewModel::select)
    val pickInsertSource = rememberPdfPicker(viewModel::pickInsertSource)

    val gridState = rememberLazyGridState()
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val spacing = 10.dp
    val cellWidthPx = with(density) {
        ((configuration.screenWidthDp.dp - ScreenPadding * 2 - spacing) / 2f).toPx()
    }.roundToInt().coerceIn(160, 640)
    val cellWidthDp = (cellWidthPx / density.density).dp

    var showDeleteConfirm by remember { mutableStateOf(false) }
    var pendingDeleteId by remember { mutableStateOf<Long?>(null) }
    var showRangeDialog by remember { mutableStateOf(false) }
    var showBlankDialog by remember { mutableStateOf(false) }
    var showSaveConfirm by remember { mutableStateOf(false) }
    var rangeSpec by rememberSaveable { mutableStateOf("") }
    var blankCount by rememberSaveable { mutableIntStateOf(1) }
    var insertSelection by remember { mutableStateOf<Set<Int>>(emptySet()) }

    // Full-width items rendered before the first page card.
    val headerItems = if (input == null) 1 else 3
    val drag = rememberGridDragState(
        gridState = gridState,
        itemCount = plan.pages.size,
        onMove = viewModel::move,
        columns = 2,
        headerItems = headerItems,
        spacing = spacing,
        fallbackCellWidth = cellWidthDp,
        fallbackCellHeight = cellWidthDp * 1.4f + 64.dp
    )

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(title = "Manage PDF Pages", onBack = onBack, onHome = onHome)
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            state = gridState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = ScreenPadding)
                .testTag("manage_pages_grid"),
            contentPadding = PaddingValues(top = 2.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(spacing),
            verticalArrangement = Arrangement.spacedBy(spacing)
        ) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "picker") {
                PdfPickerCard(input, strings, pick, viewModel::clearInput)
            }

            val document = input
            if (document != null) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "toolbar") {
                    ManageToolbar(
                        plan = plan,
                        document = document,
                        onAll = viewModel::selectAll,
                        onNone = viewModel::clearSelection,
                        onDeleteSelected = { showDeleteConfirm = true },
                        onDeleteRange = { showRangeDialog = true },
                        onInsertBlank = { showBlankDialog = true },
                        onInsertFromPdf = { pickInsertSource() },
                        onReset = viewModel::resetOrder
                    )
                }
                item(span = { GridItemSpan(maxLineSpan) }, key = "insert_position") {
                    InsertPositionCard(
                        plan = plan,
                        onSetIndex = viewModel::setInsertIndex,
                        onStep = { delta -> viewModel.setInsertIndex(plan.insertIndex + delta) },
                        onAfterSelection = viewModel::insertAfterSelection
                    )
                }
                itemsIndexed(plan.pages, key = { _, page -> page.id }) { index, page ->
                    val isDragging = drag.isDragging(index)
                    Box(
                        modifier = Modifier
                            .testTag("page_tile_$index")
                            .then(drag.itemModifier(index))
                    ) {
                        PageCard(
                            page = page,
                            position = index + 1,
                            previewWidthPx = cellWidthPx,
                            isSelected = page.id in plan.selected,
                            isDragging = isDragging,
                            dropPosition = if (isDragging) drag.dropPosition() else null,
                            onToggle = { viewModel.toggle(page.id) },
                            onDelete = { pendingDeleteId = page.id },
                            onMoveEarlier = { viewModel.moveBy(index, -1) },
                            onMoveLater = { viewModel.moveBy(index, 1) }
                        )
                    }
                }
            }

            item(span = { GridItemSpan(maxLineSpan) }, key = "note") {
                InfoNote(
                    "Saving writes a new PDF; the document you picked is never modified. " +
                        "Untouched pages keep their original content, size, orientation, images, " +
                        "text and vector graphics — nothing is recompressed or rasterized. " +
                        "Metadata and bookmarks are carried over; bookmarks that pointed at a " +
                        "deleted page are dropped."
                )
            }
        }

        Column(modifier = Modifier.padding(horizontal = ScreenPadding, vertical = 10.dp)) {
            PrimaryButton(
                text = if (plan.pages.isEmpty()) "Save PDF" else "Save ${plan.pages.size}-page PDF",
                enabled = input != null && plan.pages.isNotEmpty() && !tool.busy,
                testTag = "save_pages",
                onClick = { showSaveConfirm = true }
            )
        }
    }

    if (showDeleteConfirm) {
        val positions = plan.selectedPositions
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(if (positions.size == 1) "Delete 1 page?" else "Delete ${positions.size} pages?") },
            text = {
                Text(
                    if (positions.isEmpty()) "Select at least one page first."
                    else "Pages ${positions.joinToString(", ")} will be removed. " +
                        "The remaining ${plan.pages.size - positions.size} pages keep their order and content."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        viewModel.deleteSelected()
                    }
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") } }
        )
    }

    val singleDeleteId = pendingDeleteId
    if (singleDeleteId != null) {
        val position = plan.pages.indexOfFirst { it.id == singleDeleteId } + 1
        AlertDialog(
            onDismissRequest = { pendingDeleteId = null },
            title = { Text("Delete page $position?") },
            text = {
                Text(
                    "Page $position is removed from the plan. The other " +
                        "${(plan.pages.size - 1).coerceAtLeast(0)} pages keep their order and content."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDeleteId = null
                        viewModel.deletePage(singleDeleteId)
                    }
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { pendingDeleteId = null }) { Text("Cancel") } }
        )
    }

    if (showRangeDialog) {
        AlertDialog(
            onDismissRequest = { showRangeDialog = false },
            title = { Text("Delete a page range") },
            text = {
                Column {
                    Text(
                        "Current page numbers, for example 2-5,8",
                        style = PdfType.caption,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = rangeSpec,
                        onValueChange = { rangeSpec = it },
                        label = { Text("Pages") },
                        modifier = Modifier.fillMaxWidth().testTag("range_spec")
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showRangeDialog = false
                        val removed = viewModel.deleteRange(rangeSpec)
                        if (removed == 0) rangeSpec = ""
                    }
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { showRangeDialog = false }) { Text("Cancel") } }
        )
    }

    if (showBlankDialog) {
        AlertDialog(
            onDismissRequest = { showBlankDialog = false },
            title = { Text("Insert blank pages") },
            text = {
                Column {
                    Text(
                        "${blankCount} ${if (blankCount == 1) "page" else "pages"} at position ${plan.insertIndex + 1}",
                        style = PdfType.label
                    )
                    Slider(
                        value = blankCount.toFloat(),
                        onValueChange = { blankCount = it.toInt().coerceIn(1, 50) },
                        valueRange = 1f..20f
                    )
                    Text(
                        "Blank pages use the size of the page they are inserted next to.",
                        style = PdfType.caption,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showBlankDialog = false
                        viewModel.insertBlank(blankCount)
                    }
                ) { Text("Insert") }
            },
            dismissButton = { TextButton(onClick = { showBlankDialog = false }) { Text("Cancel") } }
        )
    }

    if (showSaveConfirm) {
        AlertDialog(
            onDismissRequest = { showSaveConfirm = false },
            title = { Text("Save as a new PDF?") },
            text = {
                Text(
                    "The result has ${plan.pages.size} page(s)" +
                        (if (plan.deletedCount > 0) ", ${plan.deletedCount} deleted" else "") +
                        (if (plan.insertedCount > 0) ", ${plan.insertedCount} inserted" else "") +
                        ".\n\nIt is saved as a new file. Your original document stays exactly as it is."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showSaveConfirm = false
                        viewModel.save()
                    }
                ) { Text("Save new PDF") }
            },
            dismissButton = { TextButton(onClick = { showSaveConfirm = false }) { Text("Cancel") } }
        )
    }

    val source = insertSource
    if (source != null) {
        InsertFromPdfDialog(
            source = source,
            selection = insertSelection,
            onToggle = { index ->
                insertSelection = if (index in insertSelection) insertSelection - index else insertSelection + index
            },
            onSelectAll = { insertSelection = (0 until source.pageCount).toSet() },
            onDismiss = {
                viewModel.clearInsertSource()
                insertSelection = emptySet()
            },
            onInsert = {
                viewModel.insertFromSource(insertSelection.toList())
                viewModel.clearInsertSource()
                insertSelection = emptySet()
            }
        )
    }

    ToolFeedback(tool, strings, viewModel::clearError, viewModel::cancel)
}

@Composable
private fun ManageToolbar(
    plan: ManagePagesUiState,
    document: PdfInput,
    onAll: () -> Unit,
    onNone: () -> Unit,
    onDeleteSelected: () -> Unit,
    onDeleteRange: () -> Unit,
    onInsertBlank: () -> Unit,
    onInsertFromPdf: () -> Unit,
    onReset: () -> Unit
) {
    AppCard(modifier = Modifier.fillMaxWidth().testTag("manage_toolbar"), padding = 12) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(document.displayName, style = PdfType.cardTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${plan.pages.size} of ${plan.originalCount} pages · ${plan.selected.size} selected",
                        style = PdfType.caption,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                SmallAction("All", onAll)
                Spacer(Modifier.width(4.dp))
                SmallAction("None", onNone)
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                ToolbarAction(Icons.Filled.Delete, "Delete", onDeleteSelected, Modifier.weight(1f), plan.selected.isNotEmpty())
                ToolbarAction(Icons.Filled.Description, "Range", onDeleteRange, Modifier.weight(1f))
                ToolbarAction(Icons.Filled.Add, "Blank", onInsertBlank, Modifier.weight(1f))
                ToolbarAction(Icons.Filled.Description, "From PDF", onInsertFromPdf, Modifier.weight(1f))
                ToolbarAction(Icons.Filled.DragIndicator, "Reset", onReset, Modifier.weight(1f))
            }
            if (plan.deletedCount > 0 || plan.insertedCount > 0) {
                Spacer(Modifier.height(6.dp))
                Text(
                    buildString {
                        append("Pending changes: ")
                        if (plan.deletedCount > 0) append("${plan.deletedCount} deleted ")
                        if (plan.insertedCount > 0) append("${plan.insertedCount} inserted ")
                        append("— nothing is written until you save")
                    },
                    style = PdfType.caption.copy(fontSize = 11.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SmallAction(label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.testTag("select_$label")) {
        Text(label, style = PdfType.caption)
    }
}

@Composable
private fun ToolbarAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled) { onClick() }
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
            modifier = Modifier.size(18.dp)
        )
        Text(
            label,
            style = PdfType.caption.copy(fontSize = 10.sp),
            color = if (enabled) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
            maxLines = 1
        )
    }
}

@Composable
private fun InsertPositionCard(
    plan: ManagePagesUiState,
    onSetIndex: (Int) -> Unit,
    onStep: (Int) -> Unit,
    onAfterSelection: () -> Unit
) {
    AppCard(modifier = Modifier.fillMaxWidth(), padding = 12) {
        Column {
            Text("Insert position", style = PdfType.cardTitle)
            Text(
                "New pages go in at position ${plan.insertIndex + 1} of ${plan.pages.size + 1}",
                style = PdfType.caption,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                SecondaryButton("Start", { onSetIndex(0) }, Modifier.weight(1f))
                Spacer(Modifier.width(6.dp))
                IconButton(onClick = { onStep(-1) }, modifier = Modifier.testTag("insert_position_minus")) {
                    Icon(Icons.Filled.Remove, contentDescription = "Earlier")
                }
                Text(
                    "${plan.insertIndex + 1}",
                    style = PdfType.label,
                    modifier = Modifier.width(34.dp),
                    textAlign = TextAlign.Center
                )
                IconButton(onClick = { onStep(1) }, modifier = Modifier.testTag("insert_position_plus")) {
                    Icon(Icons.Filled.Add, contentDescription = "Later")
                }
                Spacer(Modifier.width(6.dp))
                SecondaryButton("End", { onSetIndex(plan.pages.size) }, Modifier.weight(1f))
            }
            if (plan.selected.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                SecondaryButton(
                    "After the selected page",
                    onAfterSelection,
                    Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun PageCard(
    page: ManagedPage,
    position: Int,
    previewWidthPx: Int,
    isSelected: Boolean,
    isDragging: Boolean,
    dropPosition: Int?,
    onToggle: () -> Unit,
    onDelete: () -> Unit,
    onMoveEarlier: () -> Unit,
    onMoveLater: () -> Unit
) {
    val colors = LocalPdfColors.current
    val highlight = isSelected || isDragging
    val preview = page.thumbnailFile?.let { file ->
        rememberPageThumbnail(file, page.thumbnailIndex, previewWidthPx)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.cardBackground)
            .border(
                width = if (highlight) 2.dp else 1.dp,
                color = if (highlight) MaterialTheme.colorScheme.primary else colors.border,
                shape = RoundedCornerShape(14.dp)
            )
            .clickable { onToggle() }
            .testTag("page_card_$position")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.78f)
                .background(Color(0xFFF4F6FA))
                .padding(6.dp),
            contentAlignment = Alignment.Center
        ) {
            if (preview != null) {
                androidx.compose.foundation.Image(
                    bitmap = preview.asImageBitmap(),
                    contentDescription = "Page $position",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Filled.Description,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.size(26.dp)
                    )
                    Text(
                        if (page.isBlank) "Blank page" else "No preview",
                        style = PdfType.caption.copy(fontSize = 10.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (highlight) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 7.dp, vertical = 2.dp)
            ) {
                Text(
                    text = (dropPosition ?: position).toString(),
                    style = PdfType.caption.copy(fontSize = 10.sp),
                    color = Color.White
                )
            }
            if (isSelected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .size(20.dp)
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.Check, contentDescription = "Selected", tint = Color.White, modifier = Modifier.size(13.dp))
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = page.title,
                    style = PdfType.caption.copy(fontSize = 11.sp),
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (page.originalNumber != null) "Original page ${page.originalNumber} · ${page.sizeLabel}"
                    else page.sizeLabel,
                    style = PdfType.caption.copy(fontSize = 10.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 2.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            PageAction("page_earlier_$position", Icons.Filled.KeyboardArrowLeft, "Move earlier", onMoveEarlier)
            PageAction("page_handle_$position", Icons.Filled.DragIndicator, "Drag to reorder", {}, false)
            PageAction("page_later_$position", Icons.Filled.KeyboardArrowRight, "Move later", onMoveLater)
            PageAction(
                tag = "page_delete_$position",
                icon = Icons.Filled.Delete,
                description = "Delete page",
                onClick = onDelete,
                tint = MaterialTheme.colorScheme.error
            )
        }
    }
}

@Composable
private fun PageAction(
    tag: String,
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant
) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(30.dp).testTag(tag)) {
        Icon(icon, contentDescription = description, tint = tint, modifier = Modifier.size(16.dp))
    }
}

/** Multi-page chooser for the document pages are inserted from. */
@Composable
private fun InsertFromPdfDialog(
    source: InsertSource,
    selection: Set<Int>,
    onToggle: (Int) -> Unit,
    onSelectAll: () -> Unit,
    onDismiss: () -> Unit,
    onInsert: () -> Unit
) {
    val density = LocalDensity.current
    val previewWidthPx = with(density) { 200.dp.toPx() }.roundToInt()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Insert pages from ${source.displayName}", style = PdfType.title) },
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "${source.pageCount} pages · ${selection.size} selected",
                        style = PdfType.caption,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onSelectAll) { Text("All", style = PdfType.caption) }
                }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    modifier = Modifier.fillMaxWidth().height(300.dp).testTag("insert_source_grid"),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    itemsIndexed((0 until source.pageCount).toList(), key = { _, index -> index }) { index, _ ->
                        val preview = rememberPageThumbnail(source.file, index, previewWidthPx)
                        val selected = index in selection
                        Box(
                            modifier = Modifier
                                .aspectRatio(0.72f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                                    else MaterialTheme.colorScheme.surfaceVariant
                                )
                                .border(
                                    width = if (selected) 2.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                    shape = RoundedCornerShape(8.dp)
                                )
                                .clickable { onToggle(index) }
                                .testTag("insert_source_page_$index"),
                            contentAlignment = Alignment.Center
                        ) {
                            if (preview != null) {
                                androidx.compose.foundation.Image(
                                    bitmap = preview.asImageBitmap(),
                                    contentDescription = "Page ${index + 1}",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize().padding(2.dp)
                                )
                            }
                            Text(
                                "${index + 1}",
                                style = PdfType.caption.copy(fontSize = 10.sp),
                                color = Color.White,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .background(if (selected) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.4f))
                                    .padding(1.dp),
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onInsert, enabled = selection.isNotEmpty()) { Text("Insert ${selection.size}") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
