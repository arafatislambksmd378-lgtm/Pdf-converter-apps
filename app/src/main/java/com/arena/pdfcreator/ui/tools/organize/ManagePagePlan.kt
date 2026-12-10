package com.arena.pdfcreator.ui.tools.organize

import com.arena.pdfcreator.core.pdf.PageRange
import com.arena.pdfcreator.pdf.PagePlanEntry

/**
 * Every edit the Manage PDF Pages screen can make to its page plan.
 *
 * The plan is a plain value (a list of pages plus what is selected and where the
 * next insert goes), so all editing rules live here as pure functions instead of
 * inside the ViewModel: deleting, inserting blanks, inserting pages from another
 * document, reordering by drag or by the arrow buttons, and the insert position.
 *
 * Two rules matter more than the rest and are pinned by
 * [com.arena.pdfcreator.ui.tools.organize.ManagePagePlanTest]:
 *
 *  * a delete that would empty the plan is refused — a PDF always keeps a page;
 *  * positions shown to the user (1-based, current order) are what a range spec
 *    like `2-5,8` refers to, not the original page numbers.
 */
object ManagePagePlan {

    /** Result of a delete: the new plan and how many pages actually went away. */
    data class Deletion(val state: ManagePagesUiState, val removed: Int)

    private const val A4_WIDTH_PT = 595f
    private const val A4_HEIGHT_PT = 842f

    // ------------------------------------------------------------- selection

    fun toggle(state: ManagePagesUiState, id: Long): ManagePagesUiState {
        val next = state.selected.toMutableSet()
        if (!next.add(id)) next.remove(id)
        return state.copy(selected = next)
    }

    fun selectAll(state: ManagePagesUiState): ManagePagesUiState =
        state.copy(selected = state.pages.map { it.id }.toSet())

    fun clearSelection(state: ManagePagesUiState): ManagePagesUiState =
        state.copy(selected = emptySet())

    /** The insert position always stays a valid list index (0..size). */
    fun setInsertIndex(state: ManagePagesUiState, index: Int): ManagePagesUiState =
        state.copy(insertIndex = index.coerceIn(0, state.pages.size))

    /** Places the insert position right after the last selected page. */
    fun insertAfterSelection(state: ManagePagesUiState): ManagePagesUiState {
        val position = state.pages.indexOfLast { it.id in state.selected }
        return if (position < 0) state else state.copy(insertIndex = position + 1)
    }

    // ------------------------------------------------------------ reordering

    /** The reorder a drag applies on release: the page at [from] ends up at [to]. */
    fun move(state: ManagePagesUiState, from: Int, to: Int): ManagePagesUiState {
        if (from !in state.pages.indices || to !in state.pages.indices) return state
        val list = state.pages.toMutableList()
        list.add(to, list.removeAt(from))
        return state.copy(pages = list, insertIndex = state.insertIndex.coerceIn(0, list.size))
    }

    /** One step with the on-card arrow buttons; refuses to leave the list. */
    fun moveBy(state: ManagePagesUiState, index: Int, delta: Int): ManagePagesUiState {
        val target = index + delta
        if (index !in state.pages.indices || target !in state.pages.indices) return state
        return move(state, index, target)
    }

    // -------------------------------------------------------------- deleting

    /**
     * Deletes the pages with these ids. A plan is never emptied: if every page is
     * selected the delete is refused and [Deletion.removed] is 0, so the screen can
     * say why nothing happened instead of showing an empty document.
     */
    fun delete(state: ManagePagesUiState, ids: Set<Long>): Deletion {
        if (ids.isEmpty()) return Deletion(state, 0)
        val kept = state.pages.filterNot { it.id in ids }
        if (kept.isEmpty()) return Deletion(state, 0)
        val removed = state.pages.size - kept.size
        val keptIds = kept.map { it.id }.toSet()
        return Deletion(
            state = state.copy(
                pages = kept,
                selected = state.selected.filter { it in keptIds }.toSet(),
                deletedCount = state.deletedCount + removed,
                insertIndex = state.insertIndex.coerceIn(0, kept.size)
            ),
            removed = removed
        )
    }

    /**
     * Deletes pages by their **current** 1-based positions, parsed from a spec such
     * as `2-5,8`. Invalid specs delete nothing rather than throwing.
     */
    fun deleteRange(state: ManagePagesUiState, spec: String): Deletion {
        val positions = runCatching { PageRange.parse(spec, state.pages.size) }.getOrDefault(emptyList())
        if (positions.isEmpty()) return Deletion(state, 0)
        val ids = positions.mapNotNull { state.pages.getOrNull(it)?.id }.toSet()
        return delete(state, ids)
    }

    // ------------------------------------------------------------- inserting

    /**
     * Inserts [count] blank pages at [index]. They take the size of the page they
     * land next to, so a blank inserted into a landscape document is landscape.
     */
    fun insertBlank(
        state: ManagePagesUiState,
        count: Int,
        index: Int = state.insertIndex,
        nextId: () -> Long = ::newPageId
    ): ManagePagesUiState {
        val reference = state.pages.getOrNull(index) ?: state.pages.getOrNull(index - 1)
        val width = reference?.widthPt ?: A4_WIDTH_PT
        val height = reference?.heightPt ?: A4_HEIGHT_PT
        val pages = (1..count.coerceIn(1, MAX_BLANK_INSERT)).map {
            ManagedPage(
                id = nextId(),
                entry = PagePlanEntry.Blank(width, height),
                title = "Blank page",
                originalNumber = null,
                widthPt = width,
                heightPt = height,
                thumbnailFile = null,
                thumbnailIndex = 0
            )
        }
        return insertAt(state, index, pages)
    }

    /** Inserts the chosen pages of a second PDF, in ascending page order. */
    fun insertFromSource(
        state: ManagePagesUiState,
        source: InsertSource,
        pageIndices: List<Int>,
        index: Int = state.insertIndex,
        nextId: () -> Long = ::newPageId
    ): ManagePagesUiState {
        if (pageIndices.isEmpty()) return state
        val pages = pageIndices.filter { it in 0 until source.pageCount }.sorted().map { pageIndex ->
            val size = source.pageSizes.getOrNull(pageIndex)
            ManagedPage(
                id = nextId(),
                entry = PagePlanEntry.Foreign(source.file, pageIndex),
                title = source.displayName,
                originalNumber = null,
                widthPt = size?.width ?: A4_WIDTH_PT,
                heightPt = size?.height ?: A4_HEIGHT_PT,
                thumbnailFile = source.file,
                thumbnailIndex = pageIndex
            )
        }
        return insertAt(state, index, pages)
    }

    /**
     * Inserts [pages] at [index] and leaves the insert position just after them, so
     * inserting several pages in a row stacks them in reading order.
     */
    fun insertAt(
        state: ManagePagesUiState,
        index: Int,
        pages: List<ManagedPage>
    ): ManagePagesUiState {
        if (pages.isEmpty()) return state
        val at = index.coerceIn(0, state.pages.size)
        val list = state.pages.toMutableList()
        list.addAll(at, pages)
        return state.copy(
            pages = list,
            insertedCount = state.insertedCount + pages.size,
            insertIndex = (at + pages.size).coerceIn(0, list.size)
        )
    }

    /** Builds the initial plan for a freshly picked document. */
    fun initial(
        pageCount: Int,
        sizes: List<com.arena.pdfcreator.core.pdf.PageSizePt>,
        thumbnailFile: java.io.File,
        nextId: () -> Long = ::newPageId
    ): ManagePagesUiState = ManagePagesUiState(
        pages = (0 until pageCount).map { index ->
            ManagedPage(
                id = nextId(),
                entry = PagePlanEntry.Source(index),
                title = "Page ${index + 1}",
                originalNumber = index + 1,
                widthPt = sizes.getOrNull(index)?.width ?: A4_WIDTH_PT,
                heightPt = sizes.getOrNull(index)?.height ?: A4_HEIGHT_PT,
                thumbnailFile = thumbnailFile,
                thumbnailIndex = index
            )
        },
        selected = emptySet(),
        insertIndex = pageCount,
        originalCount = pageCount
    )

    /** The plan as the engine consumes it: entries only, in display order. */
    fun entriesOf(state: ManagePagesUiState): List<PagePlanEntry> = state.pages.map { it.entry }

    /** Highest number of blank pages one insert may add. */
    const val MAX_BLANK_INSERT = 100
}

private val pageIdCounter = java.util.concurrent.atomic.AtomicLong(1L)

/** Stable identity for a plan cell: unique even when the same page is used twice. */
internal fun newPageId(): Long = pageIdCounter.getAndIncrement()
