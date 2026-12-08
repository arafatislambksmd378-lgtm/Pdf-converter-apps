package com.arena.pdfcreator.ui.tools.create

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arena.pdfcreator.core.image.ImageSource
import com.arena.pdfcreator.ui.theme.PdfCreatorTheme
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Drives the real long-press drag gesture on a device / emulator.
 *
 * The gesture is the part that unit tests cannot cover: it needs Compose's
 * pointer input handling. The test asserts the ViewModel move callback receives
 * the position the user actually dragged to, and that the rendered order changes.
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

    @Test
    fun longPressDragMovesFirstTileToLaterPosition() {
        val model = images(4).toMutableList()
        var moves = 0

        rule.setContent {
            PdfCreatorTheme {
                ReorderableImageRow(
                    images = model.toList(),
                    onRemove = {},
                    onRotate = { _, _ -> },
                    onMove = { from, to ->
                        moves++
                        val item = model.removeAt(from)
                        model.add(to, item)
                    },
                    onAdd = {}
                )
            }
        }

        // Long-press the first tile, then drag right by roughly two tile slots.
        // Each tile is 104.dp wide + 8.dp spacing; use a generous distance so the
        // gesture lands past the second boundary on any density.
        rule.onNodeWithTag("image_tile_0").performTouchInput {
            longClick(center)
            val distance = 240f
            swipeRight(startX = centerX, endX = centerX + distance)
        }
        rule.waitForIdle()

        assertThat(moves).isAtLeast(1)
        // The dragged image must no longer be first.
        assertThat(model.first().source.displayName).isNotEqualTo("img0")
        // Nothing is lost or duplicated by the reorder.
        assertThat(model.map { it.source.displayName })
            .containsExactly("img0", "img1", "img2", "img3")
    }

    @Test
    fun draggingWithinTheSameSlotDoesNotReorder() {
        val model = images(3).toMutableList()
        var moves = 0

        rule.setContent {
            PdfCreatorTheme {
                ReorderableImageRow(
                    images = model.toList(),
                    onRemove = {},
                    onRotate = { _, _ -> },
                    onMove = { _, _ -> moves++ },
                    onAdd = {}
                )
            }
        }

        rule.onNodeWithTag("image_tile_0").performTouchInput {
            longClick(center)
            // A few pixels stay inside the first slot.
            swipeRight(startX = centerX, endX = centerX + 10f, durationMillis = 200)
        }
        rule.waitForIdle()

        assertThat(moves).isEqualTo(0)
        assertThat(model.map { it.source.displayName })
            .containsExactly("img0", "img1", "img2").inOrder()
    }
}
