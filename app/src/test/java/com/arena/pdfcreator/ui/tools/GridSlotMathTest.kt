package com.arena.pdfcreator.ui.tools

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.abs

/**
 * Pins the geometry behind long-press drag reordering in the image and page grids.
 *
 * The gesture itself (long press, follow the finger, drop) is exercised by
 * `ImagesToPdfDragReorderInstrumentedTest` on a device; these tests pin the maths
 * it relies on, which is what decides *which* slot a movement selects and which
 * tiles have to slide aside — including the two-column case where moving one slot
 * means changing row *and* column.
 */
class GridSlotMathTest {

    // A two column grid of 180x240 slots with 10 px gaps, like the image grid.
    private val slotWidth = 190f
    private val slotHeight = 250f
    private val columns = 2
    private val itemCount = 9

    private fun target(from: Int, x: Float, y: Float) = GridSlotMath.dropTarget(
        from = from,
        dragX = x,
        dragY = y,
        slotWidth = slotWidth,
        slotHeight = slotHeight,
        columns = columns,
        itemCount = itemCount
    )

    // ------------------------------------------------------------ drop target

    @Test
    fun `a drag of less than half a slot keeps the tile where it is`() {
        assertThat(target(from = 0, x = 0f, y = 0f)).isEqualTo(0)
        assertThat(target(from = 4, x = slotWidth * 0.4f, y = slotHeight * 0.4f)).isEqualTo(4)
        assertThat(target(from = 4, x = -slotWidth * 0.49f, y = -slotHeight * 0.49f)).isEqualTo(4)
    }

    @Test
    fun `half a slot is the tipping point`() {
        assertThat(target(from = 0, x = slotWidth * 0.5f, y = 0f)).isEqualTo(1)
        assertThat(target(from = 0, x = 0f, y = slotHeight * 0.5f)).isEqualTo(2)
    }

    @Test
    fun `one row down moves two positions in a two column grid`() {
        assertThat(target(from = 0, x = 0f, y = slotHeight)).isEqualTo(2)
        assertThat(target(from = 1, x = 0f, y = slotHeight)).isEqualTo(3)
        assertThat(target(from = 0, x = 0f, y = slotHeight * 2f)).isEqualTo(4)
        assertThat(target(from = 3, x = 0f, y = -slotHeight)).isEqualTo(1)
    }

    @Test
    fun `one column sideways moves one position`() {
        assertThat(target(from = 0, x = slotWidth, y = 0f)).isEqualTo(1)
        assertThat(target(from = 1, x = -slotWidth, y = 0f)).isEqualTo(0)
    }

    @Test
    fun `a diagonal drag combines row and column`() {
        // Down one row and left one column from position 3 -> position 4.
        assertThat(target(from = 3, x = -slotWidth, y = slotHeight)).isEqualTo(4)
        // Up one row and right one column from position 4 -> position 3.
        assertThat(target(from = 4, x = slotWidth, y = -slotHeight)).isEqualTo(3)
    }

    @Test
    fun `the target never leaves the list`() {
        assertThat(target(from = 0, x = 0f, y = -slotHeight * 20f)).isEqualTo(0)
        assertThat(target(from = 0, x = -slotWidth * 20f, y = 0f)).isEqualTo(0)
        assertThat(target(from = itemCount - 1, x = 0f, y = slotHeight * 20f)).isEqualTo(itemCount - 1)
        assertThat(target(from = itemCount - 1, x = slotWidth * 20f, y = 0f)).isEqualTo(itemCount - 1)
    }

    @Test
    fun `dragging the last tile of an odd list into the missing cell is clamped`() {
        // 9 items in 2 columns: the last row has a single tile, so "one column
        // right" from position 8 has nowhere to go.
        assertThat(target(from = 8, x = slotWidth, y = 0f)).isEqualTo(8)
    }

    @Test
    fun `a single item list has nothing to reorder`() {
        val single = GridSlotMath.dropTarget(
            from = 0, dragX = slotWidth * 10f, dragY = slotHeight * 10f,
            slotWidth = slotWidth, slotHeight = slotHeight, columns = 2, itemCount = 1
        )
        assertThat(single).isEqualTo(0)
    }

    @Test
    fun `an unmeasured grid falls back to one slot per movement instead of dividing by zero`() {
        val fallback = GridSlotMath.dropTarget(
            from = 2, dragX = 500f, dragY = 500f,
            slotWidth = 0f, slotHeight = 0f, columns = 2, itemCount = 9
        )
        assertThat(fallback).isIn(0..8)
    }

    @Test
    fun `a three column grid moves three positions per row`() {
        val three = GridSlotMath.dropTarget(
            from = 1, dragX = 0f, dragY = slotHeight,
            slotWidth = slotWidth, slotHeight = slotHeight, columns = 3, itemCount = 12
        )
        assertThat(three).isEqualTo(4)
    }

    // ------------------------------------------------------------- shift slots

    @Test
    fun `tiles between the source and the target move aside by one slot`() {
        // Drag position 1 down to position 4: 2, 3 and 4 shift back one slot.
        assertThat(GridSlotMath.shiftSlots(index = 2, from = 1, target = 4)).isEqualTo(-1)
        assertThat(GridSlotMath.shiftSlots(index = 4, from = 1, target = 4)).isEqualTo(-1)
        // The dragged tile and untouched tiles do not move.
        assertThat(GridSlotMath.shiftSlots(index = 1, from = 1, target = 4)).isEqualTo(0)
        assertThat(GridSlotMath.shiftSlots(index = 0, from = 1, target = 4)).isEqualTo(0)
        assertThat(GridSlotMath.shiftSlots(index = 5, from = 1, target = 4)).isEqualTo(0)
    }

    @Test
    fun `dragging backwards shifts the tiles in between forward`() {
        // Drag position 5 up to position 2: 2, 3 and 4 shift one slot later.
        assertThat(GridSlotMath.shiftSlots(index = 2, from = 5, target = 2)).isEqualTo(1)
        assertThat(GridSlotMath.shiftSlots(index = 4, from = 5, target = 2)).isEqualTo(1)
        assertThat(GridSlotMath.shiftSlots(index = 5, from = 5, target = 2)).isEqualTo(0)
        assertThat(GridSlotMath.shiftSlots(index = 1, from = 5, target = 2)).isEqualTo(0)
    }

    @Test
    fun `a drop on the same slot shifts nothing`() {
        (0 until 6).forEach { index ->
            assertThat(GridSlotMath.shiftSlots(index, from = 3, target = 3)).isEqualTo(0)
        }
    }

    // ----------------------------------------------------------- shift offsets

    @Test
    fun `a tile that moves one slot in the same row moves one column sideways`() {
        // Position 0 -> 1 is a sideways move.
        val offset = GridSlotMath.shiftOffset(
            index = 0, deltaSlots = 1, columns = 2,
            slotWidth = slotWidth, slotHeight = slotHeight, itemCount = 6
        )
        assertThat(offset).isEqualTo(SlotShift(slotWidth, 0f))
    }

    @Test
    fun `a tile that moves one slot across a row break moves a row and back a column`() {
        // Position 1 -> 2 wraps to the next row: right by one column becomes left
        // by one column and down by one row.
        val offset = GridSlotMath.shiftOffset(
            index = 1, deltaSlots = 1, columns = 2,
            slotWidth = slotWidth, slotHeight = slotHeight, itemCount = 6
        )
        assertThat(abs(offset.x + slotWidth)).isLessThan(0.01f)
        assertThat(offset.y).isEqualTo(slotHeight)
    }

    @Test
    fun `moving two slots in a two column grid is exactly one row`() {
        val offset = GridSlotMath.shiftOffset(
            index = 0, deltaSlots = 2, columns = 2,
            slotWidth = slotWidth, slotHeight = slotHeight, itemCount = 6
        )
        assertThat(offset).isEqualTo(SlotShift(0f, slotHeight))
    }

    @Test
    fun `a tile asked to move outside the list stays put`() {
        val before = GridSlotMath.shiftOffset(
            index = 0, deltaSlots = -1, columns = 2,
            slotWidth = slotWidth, slotHeight = slotHeight, itemCount = 6
        )
        val after = GridSlotMath.shiftOffset(
            index = 5, deltaSlots = 1, columns = 2,
            slotWidth = slotWidth, slotHeight = slotHeight, itemCount = 6
        )
        assertThat(before).isEqualTo(SlotShift.Zero)
        assertThat(after).isEqualTo(SlotShift.Zero)
    }

    @Test
    fun `every drag leaves the grid with exactly one tile per slot`() {
        // Whatever the finger does, the tiles that move aside plus the dragged tile
        // must still fill every slot once: no overlaps and no gaps.
        for (from in 0 until itemCount) {
            for (to in 0 until itemCount) {
                val direction = if (from < to) -1 else if (from > to) 1 else 0
                val occupied = (0 until itemCount).map { index ->
                    val slots = GridSlotMath.shiftSlots(index, from, to)
                    if (index == from) {
                        assertThat(slots).isEqualTo(0)
                        to
                    } else {
                        if (slots != 0) assertThat(slots).isEqualTo(direction)
                        index + slots
                    }
                }
                assertThat(occupied.toSet()).isEqualTo((0 until itemCount).toSet())
            }
        }
    }
}
