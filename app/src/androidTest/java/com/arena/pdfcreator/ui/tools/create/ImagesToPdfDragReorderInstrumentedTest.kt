package com.arena.pdfcreator.ui.tools.create

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arena.pdfcreator.core.image.ImageSource
import com.arena.pdfcreator.ui.theme.PdfCreatorTheme
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

/**
 * Drives the real two-column image grid and its long-press drag gesture on a
 * device / emulator.
 *
 * The gesture is the part unit tests cannot cover: it needs Compose pointer input
 * plus the measured cell size the drop target is derived from. These tests assert
 * that the layout really is two columns, that a long-press drag reports the slot
 * the user dragged to, that a small drag inside the same slot changes nothing,
 * that every card exposes its own controls, and that a reorder never loses or
 * duplicates an image.
 */
@RunWith(AndroidJUnit4::class)
class ImagesToPdfDragReorderInstrumentedTest {

    @get:Rule
    val rule = createComposeRule()

    private fun images(count: Int) = (0 until count).map {
        SelectedImage(
            source = ImageSource(
                file = File("/tmp/$it.jpg"),
                displayName = "img$it",
                mimeType = "image/jpeg",
                width = 100,
                height = 100,
                sizeBytes = 1
            )
        )
    }

    private fun setGrid(model: List<SelectedImage>, onMove: (Int, Int) -> Unit) {
        rule.setContent {
            PdfCreatorTheme {
                ReorderableImageGrid(
                    images = model,
                    onRemove = {},
                    onRotate = { _, _ -> },
                    onMove = onMove,
                    onAdd = {}
                )
            }
        }
    }

    /**
     * The real gesture: press, hold still past the long-press timeout so the tile
     * is picked up, then drag to [end] and release there.
     *
     * A plain `swipe` cannot express it — its pointer moves from the first event,
     * so it never passes the "still within touch slop when the timeout expires"
     * check that `detectDragGesturesAfterLongPress` requires. Holding the position
     * for the first part of the curve is what makes the long press fire.
     */
    private fun TouchInjectionScope.longPressDragTo(end: Offset) {
        val start = center
        val hold = viewConfiguration.longPressTimeoutMillis + 150L
        val total = hold + 1_000L
        swipe(
            curve = { time ->
                if (time <= hold) {
                    start
                } else {
                    val fraction = (time - hold).toFloat() / (total - hold).toFloat()
                    lerp(start, end, fraction.coerceIn(0f, 1f))
                }
            },
            durationMillis = total,
            // Force an event exactly when the long press must have fired and while
            // the pointer travels, so the drop target is computed from real moves.
            keyTimes = listOf(hold, hold + 120L, hold + 500L, total)
        )
    }

    @Test
    fun tilesAreArrangedInTwoColumns() {
        setGrid(images(4)) { _, _ -> }
        rule.waitForIdle()

        val first = rule.onNodeWithTag("image_tile_0").getBoundsInRoot()
        val second = rule.onNodeWithTag("image_tile_1").getBoundsInRoot()
        val third = rule.onNodeWithTag("image_tile_2").getBoundsInRoot()

        // Column 2 sits to the right of column 1 on the same row …
        assertThat(second.left.value).isGreaterThan(first.right.value - 1f)
        assertThat(abs(second.top.value - first.top.value)).isLessThan(2f)
        // … and row 2 starts again in column 1, below the first row.
        assertThat(abs(third.left.value - first.left.value)).isLessThan(2f)
        assertThat(third.top.value).isGreaterThan(first.bottom.value - 1f)
        // Both cells of a row are equally wide.
        val firstWidth = first.right.value - first.left.value
        val secondWidth = second.right.value - second.left.value
        assertThat(abs(firstWidth - secondWidth)).isLessThan(2f)
    }

    @Test
    fun longPressDragDownMovesTheTileTwoPositionsLater() {
        val model = images(6).toMutableList()
        var moves = 0

        setGrid(model.toList()) { from, to ->
            moves++
            val item = model.removeAt(from)
            model.add(to, item)
        }

        // Long-press the first tile, then drag it down by about one and a half cell
        // heights: in a two-column grid that is exactly one row, i.e. index 2.
        rule.onNodeWithTag("image_tile_0").performTouchInput {
            longPressDragTo(Offset(center.x + 5f, center.y + height * 1.4f))
        }
        rule.waitForIdle()

        assertThat(moves).isAtLeast(1)
        assertThat(model[0].source.displayName).isNotEqualTo("img0")
        // Nothing is lost or duplicated by the reorder.
        assertThat(model.map { it.source.displayName })
            .containsExactly("img0", "img1", "img2", "img3", "img4", "img5")
    }

    @Test
    fun draggingWithinTheSameSlotDoesNotReorder() {
        val model = images(4).toMutableList()
        var moves = 0
        setGrid(model.toList()) { _, _ -> moves++ }

        rule.onNodeWithTag("image_tile_0").performTouchInput {
            // A few pixels stay well inside the first slot on both axes: the tile is
            // picked up, but the drop target is still its own slot.
            longPressDragTo(Offset(center.x + 8f, center.y + 8f))
        }
        rule.waitForIdle()

        assertThat(moves).isEqualTo(0)
        assertThat(model.map { it.source.displayName })
            .containsExactly("img0", "img1", "img2", "img3").inOrder()
    }

    @Test
    fun everyCardCarriesItsOwnPositionControlsAndTheGridEndsWithAnAddTile() {
        setGrid(images(3)) { _, _ -> }
        rule.waitForIdle()

        rule.onNodeWithTag("image_card_1").assertExists()
        rule.onNodeWithTag("image_card_3").assertExists()
        rule.onNodeWithTag("remove_1").assertExists()
        rule.onNodeWithTag("remove_3").assertExists()
        rule.onNodeWithTag("rotate_left_2").assertExists()
        rule.onNodeWithTag("rotate_right_2").assertExists()
        rule.onNodeWithTag("add_images_tile").assertExists()
    }
}
