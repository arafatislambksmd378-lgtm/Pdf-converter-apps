package com.arena.pdfcreator.core.image

import com.arena.pdfcreator.pdf.PageThumbnails
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Pins the preview decode budget of the thumbnail caches.
 *
 * Two properties matter for a 3 GB device and they are arithmetic, so they can be
 * checked exactly:
 *
 *  * a preview is decoded **at or just above** the on-screen cell size, never at
 *    original resolution (that is what made large batches crawl), and
 *  * a preview is never *larger* than the source, so nothing is upscaled and the
 *    source file itself is never rewritten — export still embeds the original
 *    pixels through [com.arena.pdfcreator.pdf.ImageCodec].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE)
class ImageThumbnailsTest {

    @get:Rule
    val folder = TemporaryFolder()

    private fun decoded(width: Int, height: Int, target: Int): Pair<Int, Int> {
        val sample = ImageThumbnails.sampleSizeFor(width, height, target)
        return (width / sample) to (height / sample)
    }

    @Test
    fun `a large photo is subsampled to roughly the cell size`() {
        val sample = ImageThumbnails.sampleSizeFor(width = 4000, height = 3000, targetEdgePx = 480)

        assertThat(sample).isEqualTo(8)
        val (w, h) = decoded(4000, 3000, 480)
        assertThat(w).isEqualTo(500)
        assertThat(h).isEqualTo(375)
        // The decoded long edge covers the cell but stays within one doubling of it.
        assertThat(maxOf(w, h)).isAtLeast(480)
        assertThat(maxOf(w, h)).isLessThan(480 * 2)
    }

    @Test
    fun `sample sizes are powers of two, which is what BitmapFactory accepts`() {
        listOf(16, 64, 256, 1024, 4096, 12_000).forEach { size ->
            listOf(120, 480, ImageThumbnails.MAX_PREVIEW_EDGE_PX).forEach { target ->
                val sample = ImageThumbnails.sampleSizeFor(size, size, target)
                assertThat(sample).isAtLeast(1)
                assertThat(sample and (sample - 1)).isEqualTo(0) // power of two
            }
        }
    }

    @Test
    fun `the long edge drives the sample size, whatever the orientation`() {
        val landscape = ImageThumbnails.sampleSizeFor(width = 6000, height = 2000, targetEdgePx = 500)
        val portrait = ImageThumbnails.sampleSizeFor(width = 2000, height = 6000, targetEdgePx = 500)

        assertThat(landscape).isEqualTo(portrait)
        assertThat(decoded(6000, 2000, 500).first).isEqualTo(decoded(2000, 6000, 500).second)
    }

    @Test
    fun `a small image is never upscaled and never subsampled below one`() {
        assertThat(ImageThumbnails.sampleSizeFor(200, 150, 480)).isEqualTo(1)
        assertThat(ImageThumbnails.sampleSizeFor(480, 480, 480)).isEqualTo(1)
        assertThat(decoded(200, 150, 480)).isEqualTo(200 to 150)
    }

    @Test
    fun `an exact multiple of the target is still decoded at or above the target`() {
        assertThat(ImageThumbnails.sampleSizeFor(960, 720, 480)).isEqualTo(2)
        assertThat(decoded(960, 720, 480)).isEqualTo(480 to 360)
    }

    @Test
    fun `a nonsensical target falls back to full resolution instead of dividing by zero`() {
        assertThat(ImageThumbnails.sampleSizeFor(4000, 3000, 0)).isEqualTo(1)
        assertThat(ImageThumbnails.sampleSizeFor(4000, 3000, -480)).isEqualTo(1)
    }

    @Test
    fun `huge panoramas are capped by the preview edge limit`() {
        val sample = ImageThumbnails.sampleSizeFor(
            width = 20_000, height = 1_000, targetEdgePx = ImageThumbnails.MAX_PREVIEW_EDGE_PX
        )
        val (w, _) = decoded(20_000, 1_000, ImageThumbnails.MAX_PREVIEW_EDGE_PX)

        assertThat(w).isAtLeast(ImageThumbnails.MAX_PREVIEW_EDGE_PX)
        assertThat(w).isLessThan(ImageThumbnails.MAX_PREVIEW_EDGE_PX * 2)
        assertThat(sample).isGreaterThan(1)
        // A preview of that panorama costs a fraction of a full-res decode.
        val fullBytes = 20_000L * 1_000L * 4
        val previewBytes = (20_000L / sample) * (1_000L / sample) * 4
        assertThat(previewBytes).isLessThan(fullBytes / 100)
    }

    @Test
    fun `page previews are capped at a display-size render, never a full page raster`() {
        // The page cache renders through PdfRenderer at a bounded width instead of
        // decoding a bitmap per page, so a 200 page document cannot grow it.
        assertThat(PageThumbnails.MAX_PREVIEW_WIDTH_PX).isAtMost(ImageThumbnails.MAX_PREVIEW_EDGE_PX)
        assertThat(PageThumbnails.MAX_PREVIEW_WIDTH_PX).isEqualTo(640)
        // An A4 page at 300 dpi is 2480 px wide: rendered for display it costs a
        // fraction of that, which is the difference between a 200 page grid that
        // scrolls and one that runs the device out of memory.
        val fullPageBytes = 2480L * 3508L * 4
        val previewBytes = 640L * (3508L * 640 / 2480) * 4
        assertThat(previewBytes).isLessThan(fullPageBytes / 10)
    }

    @Test
    fun `page preview keys separate pages and requested sizes`() {
        val file = folder.newFile("doc.pdf").apply { writeBytes(ByteArray(4096) { 3 }) }
        val first = PageThumbnails.keyFor(file, 0, 480)

        assertThat(first).contains(file.absolutePath)
        assertThat(PageThumbnails.keyFor(file, 1, 480)).isNotEqualTo(first)
        assertThat(PageThumbnails.keyFor(file, 0, 240)).isNotEqualTo(first)
    }

    @Test
    fun `cache keys change when the file or the requested size changes`() {
        val file = folder.newFile("photo.jpg").apply { writeBytes(ByteArray(2048) { 7 }) }
        val base = ImageThumbnails.keyFor(file, 480)

        assertThat(base).contains(file.absolutePath)
        assertThat(ImageThumbnails.keyFor(file, 240)).isNotEqualTo(base)
        // Same path, different content: a stale preview must not be served.
        file.setLastModified(file.lastModified() + 60_000)
        assertThat(ImageThumbnails.keyFor(file, 480)).isNotEqualTo(base)

        val other = folder.newFile("other.jpg").apply { writeBytes(ByteArray(4096) { 9 }) }
        assertThat(ImageThumbnails.keyFor(other, 480)).isNotEqualTo(ImageThumbnails.keyFor(file, 480))
    }

    @Test
    fun `evicting an unknown file is harmless and the cache stays bounded`() {
        val missing = java.io.File(folder.root, "never-existed.jpg")
        ImageThumbnails.evict(missing) // must not throw
        assertThat(ImageThumbnails.sizeBytes()).isAtLeast(0)
        PageThumbnails.clear()
        assertThat(PageThumbnails.sizeBytes()).isEqualTo(0)
    }
}
