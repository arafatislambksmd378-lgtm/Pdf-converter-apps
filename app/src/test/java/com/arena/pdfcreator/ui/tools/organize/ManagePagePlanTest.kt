package com.arena.pdfcreator.ui.tools.organize

import com.arena.pdfcreator.core.pdf.PageSizePt
import com.arena.pdfcreator.pdf.PagePlanEntry
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File

/**
 * Pins the editing rules of the Manage PDF Pages plan: what the grid shows, what
 * the insert position does, and what the engine is finally handed.
 *
 * The bytes those plans produce are verified by
 * [com.arena.pdfcreator.pdf.PageManagerEngineTest]; these tests are the cheap half
 * — every operation checked for page count, order and "the plan is never empty".
 */
class ManagePagePlanTest {

    private val source = File("/tmp/source.pdf")
    private val other = File("/tmp/other.pdf")
    private var nextId = 1000L

    private fun ids(): () -> Long = { nextId++ }

    /** A plan of [count] A4 source pages. */
    private fun plan(count: Int, sizes: List<PageSizePt> = emptyList()): ManagePagesUiState =
        ManagePagePlan.initial(count, sizes, source, ids())

    private fun titles(state: ManagePagesUiState) = state.pages.map { it.title }

    private fun insertSource(pageCount: Int = 3) = InsertSource(
        file = other,
        displayName = "other.pdf",
        pageCount = pageCount,
        pageSizes = List(pageCount) { PageSizePt(500f + it, 700f + it) }
    )

    // ----------------------------------------------------------------- initial

    @Test
    fun `a picked document becomes one plan page per document page`() {
        val state = plan(4, sizes = List(4) { PageSizePt(300f, 500f) })

        assertThat(state.pages).hasSize(4)
        assertThat(state.originalCount).isEqualTo(4)
        assertThat(titles(state)).containsExactly("Page 1", "Page 2", "Page 3", "Page 4").inOrder()
        assertThat(state.pages.map { it.originalNumber }).containsExactly(1, 2, 3, 4).inOrder()
        assertThat(state.pages.map { it.entry }).containsExactly(
            PagePlanEntry.Source(0), PagePlanEntry.Source(1), PagePlanEntry.Source(2), PagePlanEntry.Source(3)
        ).inOrder()
        assertThat(state.pages.map { it.widthPt }).containsExactly(300f, 300f, 300f, 300f)
        // The insert position starts at the end of the document.
        assertThat(state.insertIndex).isEqualTo(4)
        assertThat(state.selected).isEmpty()
    }

    @Test
    fun `every plan page has its own identity even when a page is used twice`() {
        val state = plan(3)
        val twice = ManagePagePlan.insertAt(
            state,
            index = 3,
            pages = listOf(state.pages[0].copy(id = newPageId(), entry = PagePlanEntry.Source(0)))
        )
        assertThat(twice.pages.map { it.id }.toSet()).hasSize(4)
        assertThat(ManagePagePlan.entriesOf(twice)).containsExactly(
            PagePlanEntry.Source(0), PagePlanEntry.Source(1), PagePlanEntry.Source(2), PagePlanEntry.Source(0)
        ).inOrder()
    }

    // -------------------------------------------------------------- deleting

    @Test
    fun `deleting the selection removes exactly those pages`() {
        val start = plan(5)
        val selected = setOf(start.pages[1].id, start.pages[3].id)

        val deletion = ManagePagePlan.delete(ManagePagePlan.selectAll(start).copy(selected = selected), selected)

        assertThat(deletion.removed).isEqualTo(2)
        assertThat(deletion.state.pages).hasSize(3)
        assertThat(titles(deletion.state)).containsExactly("Page 1", "Page 3", "Page 5").inOrder()
        assertThat(deletion.state.deletedCount).isEqualTo(2)
        // Selection of deleted pages disappears, the rest stays selected.
        assertThat(deletion.state.selected).isEmpty()
    }

    @Test
    fun `select all then delete everything is refused so a page always remains`() {
        val start = ManagePagePlan.selectAll(plan(3))

        val deletion = ManagePagePlan.delete(start, start.selected)

        assertThat(deletion.removed).isEqualTo(0)
        assertThat(deletion.state.pages).hasSize(3)
        assertThat(deletion.state).isEqualTo(start)
    }

    @Test
    fun `deleting the last remaining page is refused`() {
        val start = plan(1)
        val deletion = ManagePagePlan.delete(start, setOf(start.pages[0].id))

        assertThat(deletion.removed).isEqualTo(0)
        assertThat(deletion.state.pages).hasSize(1)
    }

    @Test
    fun `a range spec refers to the positions currently on screen`() {
        val start = plan(8)
        // "2-5,8" against the current order.
        val deletion = ManagePagePlan.deleteRange(start, "2-5,8")

        assertThat(deletion.removed).isEqualTo(5)
        assertThat(titles(deletion.state)).containsExactly("Page 1", "Page 6", "Page 7").inOrder()
    }

    @Test
    fun `a range spec follows a reorder and uses the new positions`() {
        val reordered = ManagePagePlan.move(plan(5), from = 0, to = 4)
        assertThat(titles(reordered)).containsExactly("Page 2", "Page 3", "Page 4", "Page 5", "Page 1").inOrder()

        // Deleting positions 1-2 now removes the pages that moved to the front.
        val deletion = ManagePagePlan.deleteRange(reordered, "1-2")

        assertThat(deletion.removed).isEqualTo(2)
        assertThat(titles(deletion.state)).containsExactly("Page 4", "Page 5", "Page 1").inOrder()
    }

    @Test
    fun `an invalid or empty range spec deletes nothing instead of throwing`() {
        val start = plan(4)
        assertThat(ManagePagePlan.deleteRange(start, "").removed).isEqualTo(0)
        assertThat(ManagePagePlan.deleteRange(start, "not-a-range").removed).isEqualTo(0)
        assertThat(ManagePagePlan.deleteRange(start, "99").removed).isEqualTo(0)
        assertThat(ManagePagePlan.deleteRange(start, "").state.pages).hasSize(4)
    }

    @Test
    fun `a range spec cannot delete every page either`() {
        val start = plan(3)
        val deletion = ManagePagePlan.deleteRange(start, "1-3")

        assertThat(deletion.removed).isEqualTo(0)
        assertThat(deletion.state.pages).hasSize(3)
    }

    @Test
    fun `the insert position is pulled back inside the plan after a delete`() {
        val start = plan(5).copy(insertIndex = 5)
        val deletion = ManagePagePlan.deleteRange(start, "3-5")

        assertThat(deletion.state.pages).hasSize(2)
        assertThat(deletion.state.insertIndex).isEqualTo(2)
    }

    // ------------------------------------------------------------- inserting

    @Test
    fun `blank pages can be inserted at the beginning, the middle and the end`() {
        val start = plan(3)

        val atStart = ManagePagePlan.insertBlank(start, count = 2, index = 0, nextId = ids())
        assertThat(atStart.pages).hasSize(5)
        assertThat(atStart.pages.take(2).map { it.isBlank }).containsExactly(true, true)
        assertThat(titles(atStart).drop(2)).containsExactly("Page 1", "Page 2", "Page 3").inOrder()

        val inMiddle = ManagePagePlan.insertBlank(start, count = 1, index = 1, nextId = ids())
        assertThat(inMiddle.pages).hasSize(4)
        assertThat(inMiddle.pages[1].isBlank).isTrue()
        assertThat(titles(inMiddle)).containsExactly("Page 1", "Blank page", "Page 2", "Page 3").inOrder()

        val atEnd = ManagePagePlan.insertBlank(start, count = 1, index = 3, nextId = ids())
        assertThat(atEnd.pages).hasSize(4)
        assertThat(atEnd.pages.last().isBlank).isTrue()
        assertThat(atEnd.insertedCount).isEqualTo(1)
    }

    @Test
    fun `a blank page takes the size of the page it lands next to`() {
        val landscape = plan(2, sizes = listOf(PageSizePt(842f, 595f), PageSizePt(842f, 595f)))

        val inserted = ManagePagePlan.insertBlank(landscape, count = 1, index = 1, nextId = ids())
        val blank = inserted.pages[1]

        assertThat(blank.widthPt).isEqualTo(842f)
        assertThat(blank.heightPt).isEqualTo(595f)
        assertThat(blank.entry).isEqualTo(PagePlanEntry.Blank(842f, 595f))
    }

    @Test
    fun `inserting blanks at the end of an empty plan falls back to A4`() {
        val inserted = ManagePagePlan.insertBlank(ManagePagesUiState(), count = 1, index = 0, nextId = ids())

        assertThat(inserted.pages).hasSize(1)
        assertThat(inserted.pages[0].widthPt).isEqualTo(595f)
        assertThat(inserted.pages[0].heightPt).isEqualTo(842f)
    }

    @Test
    fun `the blank count is bounded so one tap cannot flood the plan`() {
        val inserted = ManagePagePlan.insertBlank(plan(1), count = 5_000, index = 1, nextId = ids())
        assertThat(inserted.pages).hasSize(1 + ManagePagePlan.MAX_BLANK_INSERT)
        val none = ManagePagePlan.insertBlank(plan(1), count = 0, index = 1, nextId = ids())
        assertThat(none.pages).hasSize(2)
    }

    @Test
    fun `pages from another document are inserted in ascending page order`() {
        val start = plan(3).copy(insertIndex = 1)

        val inserted = ManagePagePlan.insertFromSource(
            start, insertSource(pageCount = 4), pageIndices = listOf(2, 0), nextId = ids()
        )

        assertThat(inserted.pages).hasSize(5)
        assertThat(titles(inserted)).containsExactly("Page 1", "other.pdf", "other.pdf", "Page 2", "Page 3").inOrder()
        assertThat(inserted.pages[1].entry).isEqualTo(PagePlanEntry.Foreign(other, 0))
        assertThat(inserted.pages[2].entry).isEqualTo(PagePlanEntry.Foreign(other, 2))
        // The foreign page keeps its own geometry for the thumbnail and the card.
        assertThat(inserted.pages[2].widthPt).isEqualTo(502f)
        assertThat(inserted.pages[2].thumbnailFile).isEqualTo(other)
        assertThat(inserted.pages[2].thumbnailIndex).isEqualTo(2)
        assertThat(inserted.insertedCount).isEqualTo(2)
    }

    @Test
    fun `page indices outside the source document are ignored`() {
        val start = plan(2)
        val inserted = ManagePagePlan.insertFromSource(
            start, insertSource(pageCount = 2), pageIndices = listOf(0, 5, -1), nextId = ids()
        )

        assertThat(inserted.pages).hasSize(3)
        assertThat(inserted.insertedCount).isEqualTo(1)
    }

    @Test
    fun `the insert position moves past what was just inserted`() {
        val start = plan(3).copy(insertIndex = 1)
        val inserted = ManagePagePlan.insertBlank(start, count = 2, index = 1, nextId = ids())

        assertThat(inserted.insertIndex).isEqualTo(3)
        // Inserting again stacks after the previous insert, not inside it.
        val again = ManagePagePlan.insertBlank(inserted, count = 1, nextId = ids())
        assertThat(again.pages).hasSize(6)
        assertThat(again.pages[3].isBlank).isTrue()
    }

    @Test
    fun `an insert index outside the plan is clamped instead of throwing`() {
        val start = plan(2)
        assertThat(ManagePagePlan.insertBlank(start, 1, index = 99, nextId = ids()).pages).hasSize(3)
        assertThat(ManagePagePlan.insertBlank(start, 1, index = -5, nextId = ids()).pages).hasSize(3)
        assertThat(ManagePagePlan.insertAt(start, 99, emptyList())).isEqualTo(start)
    }

    // ------------------------------------------------------------ reordering

    @Test
    fun `a drag moves one page and keeps every other page exactly once`() {
        val start = plan(5)

        val moved = ManagePagePlan.move(start, from = 0, to = 4)

        assertThat(titles(moved)).containsExactly("Page 2", "Page 3", "Page 4", "Page 5", "Page 1").inOrder()
        assertThat(moved.pages.map { it.id }.toSet()).isEqualTo(start.pages.map { it.id }.toSet())
        assertThat(ManagePagePlan.entriesOf(moved)).containsExactly(
            PagePlanEntry.Source(1), PagePlanEntry.Source(2), PagePlanEntry.Source(3),
            PagePlanEntry.Source(4), PagePlanEntry.Source(0)
        ).inOrder()
    }

    @Test
    fun `dragging backwards and dropping on the same slot are both handled`() {
        val start = plan(4)

        assertThat(titles(ManagePagePlan.move(start, from = 3, to = 1)))
            .containsExactly("Page 1", "Page 4", "Page 2", "Page 3").inOrder()
        assertThat(ManagePagePlan.move(start, from = 2, to = 2)).isEqualTo(start)
    }

    @Test
    fun `an out of range drag is ignored rather than crashing the screen`() {
        val start = plan(3)
        assertThat(ManagePagePlan.move(start, 0, 9)).isEqualTo(start)
        assertThat(ManagePagePlan.move(start, -1, 0)).isEqualTo(start)
        assertThat(ManagePagePlan.moveBy(start, 0, -1)).isEqualTo(start)
        assertThat(ManagePagePlan.moveBy(start, 2, 1)).isEqualTo(start)
    }

    @Test
    fun `the arrow buttons move one position at a time`() {
        val start = plan(4)

        val later = ManagePagePlan.moveBy(start, index = 0, delta = 1)
        assertThat(titles(later)).containsExactly("Page 2", "Page 1", "Page 3", "Page 4").inOrder()

        val earlier = ManagePagePlan.moveBy(later, index = 1, delta = -1)
        assertThat(titles(earlier)).containsExactly("Page 1", "Page 2", "Page 3", "Page 4").inOrder()
    }

    @Test
    fun `inserted pages travel with the reorder`() {
        val start = ManagePagePlan.insertBlank(plan(3), count = 1, index = 1, nextId = ids())
        // Move the blank from position 1 to the end.
        val moved = ManagePagePlan.move(start, from = 1, to = 3)

        assertThat(titles(moved)).containsExactly("Page 1", "Page 2", "Page 3", "Blank page").inOrder()
        assertThat(ManagePagePlan.entriesOf(moved)).containsExactly(
            PagePlanEntry.Source(0), PagePlanEntry.Source(1), PagePlanEntry.Source(2),
            PagePlanEntry.Blank(595f, 842f)
        ).inOrder()
    }

    @Test
    fun `selection follows the page it belongs to through a reorder`() {
        val start = plan(4)
        val selected = ManagePagePlan.toggle(start, start.pages[2].id)

        val moved = ManagePagePlan.move(selected, from = 2, to = 0)

        assertThat(moved.selected).containsExactly(start.pages[2].id)
        assertThat(moved.pages[0].id).isEqualTo(start.pages[2].id)
    }

    // ------------------------------------------------------------- selection

    @Test
    fun `select all, toggle and clear behave like a set`() {
        val start = plan(3)
        val all = ManagePagePlan.selectAll(start)
        assertThat(all.selected).hasSize(3)
        assertThat(all.selectedPositions).containsExactly(1, 2, 3).inOrder()

        val oneOff = ManagePagePlan.toggle(all, all.pages[1].id)
        assertThat(oneOff.selected).hasSize(2)
        val backOn = ManagePagePlan.toggle(oneOff, all.pages[1].id)
        assertThat(backOn.selected).hasSize(3)

        assertThat(ManagePagePlan.clearSelection(backOn).selected).isEmpty()
    }

    @Test
    fun `insert after selection places the position behind the last selected page`() {
        val start = plan(5)
        val selected = ManagePagePlan.toggle(ManagePagePlan.toggle(start, start.pages[1].id), start.pages[3].id)

        val positioned = ManagePagePlan.insertAfterSelection(selected)

        assertThat(positioned.insertIndex).isEqualTo(4)
        // With nothing selected the position is left alone.
        assertThat(ManagePagePlan.insertAfterSelection(start).insertIndex).isEqualTo(start.insertIndex)
    }

    @Test
    fun `the insert index never leaves the plan`() {
        val start = plan(3)
        assertThat(ManagePagePlan.setInsertIndex(start, 99).insertIndex).isEqualTo(3)
        assertThat(ManagePagePlan.setInsertIndex(start, -4).insertIndex).isEqualTo(0)
        assertThat(ManagePagePlan.setInsertIndex(start, 2).insertIndex).isEqualTo(2)
    }

    // ---------------------------------------------------------------- reset

    @Test
    fun `resetting rebuilds the plan from the picked document`() {
        // What "Reset" does on screen: throw the edited plan away and rebuild from
        // the document that was picked, so inserts and deletes are both undone.
        // deleteRange returns a Deletion (new state + how many were removed), so
        // the chain continues with its state.
        val edited = ManagePagePlan.insertBlank(plan(4), count = 2, index = 0, nextId = ids())
            .let { ManagePagePlan.move(it, from = 3, to = 2) }
            .let { ManagePagePlan.deleteRange(it, "1").state }
        assertThat(edited.deletedCount).isEqualTo(1)
        assertThat(edited.insertedCount).isEqualTo(2)
        assertThat(edited.pages).hasSize(5)

        val reset = ManagePagePlan.initial(pageCount = 4, sizes = emptyList(), thumbnailFile = source, nextId = ids())

        assertThat(titles(reset)).containsExactly("Page 1", "Page 2", "Page 3", "Page 4").inOrder()
        assertThat(ManagePagePlan.entriesOf(reset)).containsExactly(
            PagePlanEntry.Source(0), PagePlanEntry.Source(1), PagePlanEntry.Source(2), PagePlanEntry.Source(3)
        ).inOrder()
        assertThat(reset.deletedCount).isEqualTo(0)
        assertThat(reset.insertedCount).isEqualTo(0)
        assertThat(reset.insertIndex).isEqualTo(4)
        assertThat(reset.selected).isEmpty()
    }
}
