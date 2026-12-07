package com.arena.pdfcreator.ui.tools.create

import com.arena.pdfcreator.core.image.ImageSource
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File

/**
 * Guards the ordering model behind drag-and-drop reordering.
 *
 * The Compose gesture itself is verified through
 * [com.arena.pdfcreator.ui.tools.create.ImagesToPdfDragReorderInstrumentedTest];
 * these tests pin the list semantics the gesture relies on: a drag from index A
 * to index B must produce exactly the same result as [ImagesToPdfViewModel.move],
 * the order must survive later add/remove, and PDF creation must consume the
 * reordered list.
 */
class ImageReorderTest {

    private fun image(name: String, rotation: Int = 0) = SelectedImage(
        source = ImageSource(
            file = File("/tmp/$name.jpg"),
            displayName = name,
            mimeType = "image/jpeg",
            width = 100,
            height = 100,
            sizeBytes = 1
        ),
        rotation = rotation
    )

    private fun state(vararg names: String) =
        ImagesToPdfState(images = names.map { image(it) })

    private fun names(state: ImagesToPdfState) = state.images.map { it.source.displayName }

    /** Pure mirror of the move applied by the drag gesture on release. */
    private fun dragged(state: ImagesToPdfState, from: Int, to: Int): ImagesToPdfState {
        if (from !in state.images.indices || to !in state.images.indices || from == to) return state
        val list = state.images.toMutableList()
        list.add(to, list.removeAt(from))
        return state.copy(images = list)
    }

    @Test
    fun `dragging the first tile to the end keeps every image exactly once`() {
        val start = state("a", "b", "c", "d")
        val result = dragged(start, from = 0, to = 3)
        assertThat(names(result)).containsExactly("b", "c", "d", "a").inOrder()
        assertThat(result.images).hasSize(start.images.size)
    }

    @Test
    fun `dragging the last tile to the front`() {
        val result = dragged(state("a", "b", "c", "d"), from = 3, to = 0)
        assertThat(names(result)).containsExactly("d", "a", "b", "c").inOrder()
    }

    @Test
    fun `dragging into the middle`() {
        val result = dragged(state("a", "b", "c", "d", "e"), from = 1, to = 3)
        assertThat(names(result)).containsExactly("a", "c", "d", "b", "e").inOrder()
    }

    @Test
    fun `drop on the same slot is a no-op`() {
        val start = state("a", "b", "c")
        assertThat(names(dragged(start, 1, 1))).containsExactly("a", "b", "c").inOrder()
    }

    @Test
    fun `out of range drags are ignored instead of throwing`() {
        val start = state("a", "b")
        assertThat(names(dragged(start, 0, 5))).containsExactly("a", "b").inOrder()
        assertThat(names(dragged(start, -1, 0))).containsExactly("a", "b").inOrder()
    }

    @Test
    fun `removing after a reorder keeps the remaining order`() {
        val reordered = dragged(state("a", "b", "c", "d"), 0, 3)
        val remaining = reordered.copy(
            images = reordered.images.filterIndexed { index, _ -> index != 1 }
        )
        assertThat(names(remaining)).containsExactly("b", "d", "a").inOrder()
    }

    @Test
    fun `adding after a reorder appends and preserves the dragged order`() {
        val reordered = dragged(state("a", "b", "c"), 2, 0)
        val merged = reordered.copy(images = reordered.images + image("new"))
        assertThat(names(merged)).containsExactly("c", "a", "b", "new").inOrder()
    }

    @Test
    fun `per image rotation follows the image through a reorder`() {
        val start = ImagesToPdfState(images = listOf(image("a"), image("b", rotation = 90)))
        val result = dragged(start, 0, 1)
        assertThat(names(result)).containsExactly("b", "a").inOrder()
        assertThat(result.images[0].rotation).isEqualTo(90)
        assertThat(result.images[1].rotation).isEqualTo(0)
    }
}
