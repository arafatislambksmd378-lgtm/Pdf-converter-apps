package com.arena.pdfcreator.ui.tools

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt

/**
 * Long-press drag reordering for a multi-column [androidx.compose.foundation.lazy.grid.LazyVerticalGrid].
 *
 * Model (the same one the previous single-row strip used, extended to two axes):
 * a long press picks a tile up, the finger chooses the destination slot, and the
 * list is reordered **once, on release**. Committing on drop keeps the gesture
 * stable — the list is never rebuilt underneath an active drag — while the other
 * tiles shift sideways/upwards to open the gap the tile will land in.
 *
 * Finger movement is converted to a slot delta with the *measured* cell size, so
 * it works at any screen width and any column count. When the grid auto-scrolls
 * under the finger, the tile's layout offset changes; that shift is added back so
 * the tile stays under the finger and the drop target stays correct.
 *
 * Nothing here is specific to images or PDF pages: both grids share it.
 */
class GridDragState internal constructor(
    private val gridState: LazyGridState,
    val columns: Int
) {

    /** Index of the tile being dragged, or null. Observable. */
    private val draggingIndexState = mutableStateOf<Int?>(null)
    val draggingIndex: Int? get() = draggingIndexState.value

    private val itemCountState = mutableIntStateOf(0)
    /** Number of reorderable items in the grid. */
    val itemCount: Int get() = itemCountState.value

    private val headerItemsState = mutableIntStateOf(0)
    /** Full-width items rendered before the first reorderable cell. */
    val headerItems: Int get() = headerItemsState.value

    internal var moveCallback: (Int, Int) -> Unit = { _, _ -> }

    /** Called from composition so the controller always sees the current list. */
    internal fun sync(count: Int, headers: Int) {
        if (itemCountState.intValue != count) itemCountState.intValue = count
        if (headerItemsState.intValue != headers) headerItemsState.intValue = headers
    }

    // Measured cell size; written once, on the first layout pass.
    private var cellWidthPx by mutableFloatStateOf(0f)
    private var cellHeightPx by mutableFloatStateOf(0f)

    // Finger movement since the drag started, in pixels.
    private var dragX by mutableFloatStateOf(0f)
    private var dragY by mutableFloatStateOf(0f)

    // Layout offset of the dragged tile when the drag started.
    private var dragStartX by mutableFloatStateOf(0f)
    private var dragStartY by mutableFloatStateOf(0f)

    // Values supplied by the composable factory; plain fields because they are
    // derived from density and never change for the lifetime of the grid.
    internal var spacingPx: Float = 0f
    internal var fallbackCellWidthPx: Float = 0f
    internal var fallbackCellHeightPx: Float = 0f
    internal var autoScrollEdgePx: Float = 0f
    internal var autoScrollStepPx: Float = 0f

    private fun slotWidth(): Float =
        (if (cellWidthPx > 0f) cellWidthPx else fallbackCellWidthPx) + spacingPx

    private fun slotHeight(): Float =
        (if (cellHeightPx > 0f) cellHeightPx else fallbackCellHeightPx) + spacingPx

    /** Layout offset of the dragged tile, when it is on screen. */
    private fun draggedItemOffset(): Offset? {
        val from = draggingIndex ?: return null
        val info = gridState.layoutInfo.visibleItemsInfo
            .firstOrNull { it.index == from + headerItems } ?: return null
        return Offset(info.offset.x.toFloat(), info.offset.y.toFloat())
    }

    /** Finger movement in content space, compensated for auto-scrolling. */
    private fun effectiveDrag(): Offset {
        val current = draggedItemOffset()
        return Offset(
            dragX + (dragStartX - (current?.x ?: dragStartX)),
            dragY + (dragStartY - (current?.y ?: dragStartY))
        )
    }

    /**
     * Index the dragged tile would land in if released now. Recomputed on demand
     * (composition *and* release) so a drop between frames is never one move behind.
     */
    fun dropTarget(): Int? {
        val from = draggingIndex ?: return null
        val drag = effectiveDrag()
        return GridSlotMath.dropTarget(
            from = from,
            dragX = drag.x,
            dragY = drag.y,
            slotWidth = slotWidth(),
            slotHeight = slotHeight(),
            columns = columns,
            itemCount = itemCount
        )
    }

    /** 1-based slot the dragged tile will occupy, for its on-tile badge. */
    fun dropPosition(): Int? = dropTarget()?.let { it + 1 }

    fun isDragging(index: Int): Boolean = draggingIndex == index

    /**
     * Visual offset of a tile that has to make room: moving one slot earlier or
     * later can mean "one column sideways" *or* "one row up/down and to the other
     * side", depending on the tile's column.
     */
    private fun slotShift(index: Int, deltaSlots: Int): Offset {
        val shift = GridSlotMath.shiftOffset(
            index = index,
            deltaSlots = deltaSlots,
            columns = columns,
            slotWidth = slotWidth(),
            slotHeight = slotHeight(),
            itemCount = itemCount
        )
        return Offset(shift.x, shift.y)
    }

    /** How many slots [index] has to move aside for the current drag, if any. */
    private fun shiftFor(index: Int): Int {
        val from = draggingIndex ?: return 0
        val to = dropTarget() ?: return 0
        return GridSlotMath.shiftSlots(index, from, to)
    }

    /**
     * Modifier for one reorderable cell: measures the cell, lifts it while it is
     * dragged, shifts it aside when another tile is dropped onto its slot, and
     * owns the long-press gesture.
     */
    fun itemModifier(index: Int): Modifier = Modifier
        .onSizeChanged { size ->
            if (cellWidthPx <= 0f && size.width > 0 && size.height > 0) {
                cellWidthPx = size.width.toFloat()
                cellHeightPx = size.height.toFloat()
            }
        }
        .graphicsLayer {
            // Every property is set explicitly on both branches: the layer may be
            // reused across draws, so a value left over from a finished drag would
            // otherwise stay visible.
            if (draggingIndex == index) {
                val drag = effectiveDrag()
                translationX = drag.x
                translationY = drag.y
                alpha = 1f
                shadowElevation = 12.dp.toPx()
                scaleX = 1.04f
                scaleY = 1.04f
            } else {
                val shift = shiftFor(index)
                val offset = if (shift == 0) Offset.Zero else slotShift(index, shift)
                translationX = offset.x
                translationY = offset.y
                alpha = if (shift == 0) 1f else 0.78f
                shadowElevation = 0f
                scaleX = 1f
                scaleY = 1f
            }
        }
        .zIndex(if (draggingIndex == index) 1f else 0f)
        .pointerInput(index, itemCount) {
            try {
                detectDragGesturesAfterLongPress(
                    onDragStart = {
                        draggingIndexState.value = index
                        dragX = 0f
                        dragY = 0f
                        val start = draggedItemOffset()
                        dragStartX = start?.x ?: 0f
                        dragStartY = start?.y ?: 0f
                    },
                    onDrag = { change, amount ->
                        change.consume()
                        dragX += amount.x
                        dragY += amount.y
                    },
                    onDragEnd = { finishDrag() },
                    onDragCancel = { resetDrag() }
                )
            } finally {
                // The gesture can also end because the cell left the composition
                // (list changed, screen closed). Never leave a tile stuck as dragged.
                if (draggingIndexState.value == index) resetDrag()
            }
        }

    private fun finishDrag() {
        val from = draggingIndex
        val to = dropTarget()
        resetDrag()
        if (from != null && to != null && from != to) moveCallback(from, to)
    }

    private fun resetDrag() {
        draggingIndexState.value = null
        dragX = 0f
        dragY = 0f
    }

    /** Scrolls the grid while the dragged tile approaches the top or bottom edge. */
    internal suspend fun autoScrollLoop() {
        val from = draggingIndex ?: return
        while (true) {
            withFrameNanos { }
            if (draggingIndex != from) return
            val info = gridState.layoutInfo
            val item = info.visibleItemsInfo.firstOrNull { it.index == from + headerItems } ?: continue
            // Visual top of the dragged tile = layout offset + translation, which
            // reduces to the offset captured at drag start plus finger movement.
            val visualCentre = dragStartY + dragY + item.size.height / 2f
            val top = info.viewportStartOffset + autoScrollEdgePx
            val bottom = info.viewportStartOffset + info.viewportSize.height - autoScrollEdgePx
            val step = when {
                visualCentre < top -> -(top - visualCentre).coerceAtMost(autoScrollStepPx)
                visualCentre > bottom -> (visualCentre - bottom).coerceAtMost(autoScrollStepPx)
                else -> 0f
            }
            if (step != 0f) gridState.scrollBy(step)
        }
    }
}

/**
 * Creates and keeps a [GridDragState] for a grid, and drives its auto-scrolling.
 *
 * @param itemCount number of reorderable cells (excludes full-width header items)
 * @param headerItems full-width items rendered before the first reorderable cell
 * @param fallbackCellWidth/Height used only until the first cell is measured
 */
@Composable
fun rememberGridDragState(
    gridState: LazyGridState,
    itemCount: Int,
    onMove: (Int, Int) -> Unit,
    columns: Int = 2,
    headerItems: Int = 0,
    spacing: Dp = 0.dp,
    fallbackCellWidth: Dp = 160.dp,
    fallbackCellHeight: Dp = 220.dp
): GridDragState {
    val density = LocalDensity.current
    val state = remember(gridState, columns) { GridDragState(gridState, columns) }
    state.sync(itemCount, headerItems)
    state.moveCallback = onMove
    state.spacingPx = with(density) { spacing.toPx() }
    state.fallbackCellWidthPx = with(density) { fallbackCellWidth.toPx() }
    state.fallbackCellHeightPx = with(density) { fallbackCellHeight.toPx() }
    state.autoScrollEdgePx = with(density) { 56.dp.toPx() }
    state.autoScrollStepPx = with(density) { 26.dp.toPx() }
    LaunchedEffect(state.draggingIndex) { state.autoScrollLoop() }
    return state
}

/**
 * Pure geometry of a multi-column reorder.
 *
 * Kept free of Compose state so the semantics a drag relies on can be pinned by
 * ordinary JVM unit tests: which slot a finger movement selects, which tiles have
 * to move aside, and where each of them moves to.
 */
object GridSlotMath {

    /**
     * Slot the dragged tile lands in, from finger movement measured in content
     * space. Half a slot is the tipping point, and the result never leaves the list.
     */
    fun dropTarget(
        from: Int,
        dragX: Float,
        dragY: Float,
        slotWidth: Float,
        slotHeight: Float,
        columns: Int,
        itemCount: Int
    ): Int {
        if (itemCount < 2) return from.coerceIn(0, (itemCount - 1).coerceAtLeast(0))
        val width = if (slotWidth > 0f) slotWidth else 1f
        val height = if (slotHeight > 0f) slotHeight else 1f
        val colShift = (dragX / width).roundToInt()
        val rowShift = (dragY / height).roundToInt()
        return (from + rowShift * columns + colShift).coerceIn(0, itemCount - 1)
    }

    /**
     * How many slots [index] has to move aside so the tile dragged from [from] can
     * land in [target]: -1 (one slot earlier), 1 (one slot later) or 0 (stay).
     */
    fun shiftSlots(index: Int, from: Int, target: Int): Int = when {
        from == index -> 0
        from < target && index in (from + 1)..target -> -1
        from > target && index in target until from -> 1
        else -> 0
    }

    /**
     * Pixel offset of a tile that moves [deltaSlots] slots in a grid of [columns]
     * columns. Moving one slot can mean "one column sideways" *or* "one row and to
     * the other side", depending on the column the tile is in.
     */
    fun shiftOffset(
        index: Int,
        deltaSlots: Int,
        columns: Int,
        slotWidth: Float,
        slotHeight: Float,
        itemCount: Int
    ): SlotShift {
        val target = index + deltaSlots
        if (target < 0 || target >= itemCount) return SlotShift.Zero
        val colDelta = target % columns - index % columns
        val rowDelta = target / columns - index / columns
        return SlotShift(colDelta * slotWidth, rowDelta * slotHeight)
    }
}

/**
 * A pixel offset expressed without Compose types, so the drag geometry stays
 * testable on a plain JVM.
 */
data class SlotShift(val x: Float, val y: Float) {
    companion object {
        val Zero = SlotShift(0f, 0f)
    }
}
