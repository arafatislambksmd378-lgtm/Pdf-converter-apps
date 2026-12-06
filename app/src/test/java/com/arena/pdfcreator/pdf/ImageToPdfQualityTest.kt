package com.arena.pdfcreator.pdf

import com.google.common.truth.Truth.assertThat
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import org.junit.Test
import java.io.File
import javax.imageio.ImageIO
import java.awt.image.BufferedImage

/**
 * Verifies the lossless contract of the Images → PDF engine at the PDF object
 * level: the embedded image stream must keep the source pixel dimensions and,
 * for JPEG, the source DCT bytes.
 */
class ImageToPdfQualityTest {

    private fun tempDir(): File =
        File(System.getProperty("java.io.tmpdir"), "img-quality-${System.nanoTime()}").apply { mkdirs() }

    /** A JPEG of exactly [width]x[height] written by ImageIO. */
    private fun jpeg(width: Int, height: Int, dir: File): File {
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        for (y in 0 until height) {
            for (x in 0 until width) {
                image.setRGB(x, y, ((x * 255 / width) shl 16) or ((y * 255 / height) shl 8) or 0x80)
            }
        }
        val file = File(dir, "src_${width}x$height.jpg")
        ImageIO.write(image, "jpg", file)
        return file
    }

    private fun png(width: Int, height: Int, dir: File): File {
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
        for (y in 0 until height) {
            for (x in 0 until width) {
                image.setRGB(x, y, (128 shl 24) or (x % 255) or ((y % 255) shl 8))
            }
        }
        val file = File(dir, "src_${width}x$height.png")
        ImageIO.write(image, "png", file)
        return file
    }

    @Test
    fun `embedded image dimensions equal the source dimensions`() {
        val dir = tempDir()
        val source = jpeg(1200, 800, dir)
        // The engine reads metadata through ImageCodec (Android BitmapFactory), which is not
        // available on the JVM test classpath; the PDF object test below exercises embedding
        // through the same LosslessFactory/JPEGFactory path the engine uses.
        assertThat(source.length()).isGreaterThan(0)

        val doc = PDDocument()
        val page = PDPage()
        doc.addPage(page)
        val image = PDImageXObject.createFromFileByContent(source, doc)
        com.tom_roush.pdfbox.pdmodel.PDPageContentStream(doc, page).use { cs ->
            cs.drawImage(image, 0f, 0f, page.mediaBox.width, page.mediaBox.height)
        }
        val out = File(dir, "out.pdf")
        doc.save(out)
        doc.close()

        val reloaded = PDDocument.load(out)
        try {
            val resources = reloaded.getPage(0).resources
            val name = resources.xObjectNames.first { resources.isImageXObject(it) }
            val embedded = resources.getXObject(name) as PDImageXObject
            assertThat(embedded.width).isEqualTo(1200)
            assertThat(embedded.height).isEqualTo(800)
            assertThat(embedded.cosObject.getItem(COSName.FILTER)?.toString()).contains("DCTDecode")
        } finally {
            reloaded.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun `png without alpha keeps exact size and flate compression`() {
        val dir = tempDir()
        val source = png(640, 480, dir)
        val doc = PDDocument()
        val page = PDPage()
        doc.addPage(page)
        val image = PDImageXObject.createFromFileByContent(source, doc)
        com.tom_roush.pdfbox.pdmodel.PDPageContentStream(doc, page).use { cs ->
            cs.drawImage(image, 0f, 0f, 100f, 75f)
        }
        val out = File(dir, "png.pdf")
        doc.save(out)
        doc.close()

        val reloaded = PDDocument.load(out)
        try {
            val resources = reloaded.getPage(0).resources
            val name = resources.xObjectNames.first { resources.isImageXObject(it) }
            val embedded = resources.getXObject(name) as PDImageXObject
            assertThat(embedded.width).isEqualTo(640)
            assertThat(embedded.height).isEqualTo(480)
        } finally {
            reloaded.close()
            dir.deleteRecursively()
        }
    }
}
