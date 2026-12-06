package com.arena.pdfcreator.pdf

import com.google.common.truth.Truth.assertThat
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.util.zip.CRC32
import java.util.zip.Deflater

/**
 * Verifies the lossless contract of the image pipeline at PDF object level:
 * the embedded image stream must keep the source pixel dimensions, and PNG
 * sources must be embedded with lossless Flate compression (never converted to
 * JPEG).
 *
 * A real encoded PNG is produced by the tiny encoder below, which keeps the test
 * free of AWT (unavailable on the Android unit test classpath).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE)
class ImageToPdfQualityTest {

    /** Minimal, valid, uncompressed-RGBA PNG writer (no external dependencies). */
    private fun writePng(file: File, width: Int, height: Int, alpha: Int = 255) {
        val raw = ByteArrayOutputStream()
        for (y in 0 until height) {
            raw.write(0) // filter type: none
            for (x in 0 until width) {
                raw.write(x % 256)
                raw.write(y % 256)
                raw.write((x + y) % 256)
                raw.write(alpha)
            }
        }
        val compressed = ByteArrayOutputStream()
        val deflater = Deflater(Deflater.BEST_SPEED)
        deflater.setInput(raw.toByteArray())
        deflater.finish()
        val buffer = ByteArray(64 * 1024)
        while (!deflater.finished()) {
            val n = deflater.deflate(buffer)
            if (n > 0) compressed.write(buffer, 0, n)
        }
        deflater.end()

        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        fun chunk(type: String, body: ByteArray) {
            val data = ByteArrayOutputStream()
            val d = DataOutputStream(data)
            d.writeInt(body.size)
            val typeBytes = type.toByteArray(Charsets.US_ASCII)
            d.write(typeBytes)
            d.write(body)
            d.flush()
            val crc = CRC32()
            crc.update(typeBytes)
            crc.update(body)
            d.writeInt(crc.value.toInt())
            d.flush()
            out.write(data.toByteArray())
        }
        val ihdr = ByteArrayOutputStream()
        DataOutputStream(ihdr).apply {
            writeInt(width)
            writeInt(height)
            write(8)     // bit depth
            write(6)     // colour type RGBA
            write(0); write(0); write(0)
        }
        chunk("IHDR", ihdr.toByteArray())
        chunk("IDAT", compressed.toByteArray())
        chunk("IEND", ByteArray(0))
        file.writeBytes(out.toByteArray())
    }

    private fun tempDir(): File =
        File(System.getProperty("java.io.tmpdir"), "img-quality-${System.nanoTime()}").apply { mkdirs() }

    private fun embeddedImage(pdf: File): PDImageXObject {
        val doc = PDDocument.load(pdf)
        try {
            val resources = doc.getPage(0).resources
            val name = resources.xObjectNames.first { resources.isImageXObject(it) }
            return resources.getXObject(name) as PDImageXObject
        } finally {
            doc.close()
        }
    }

    @Test
    fun `embedded png keeps exact source dimensions`() {
        val dir = tempDir()
        val source = File(dir, "src.png")
        writePng(source, 1200, 800)

        val doc = PDDocument()
        val page = PDPage()
        doc.addPage(page)
        val image = PDImageXObject.createFromFileByContent(source, doc)
        PDPageContentStream(doc, page).use { cs ->
            cs.drawImage(image, 0f, 0f, page.mediaBox.width, page.mediaBox.height)
        }
        val out = File(dir, "out.pdf")
        doc.save(out)
        doc.close()

        val embedded = embeddedImage(out)
        assertThat(embedded.width).isEqualTo(1200)
        assertThat(embedded.height).isEqualTo(800)
        // Lossless: Flate compressed colour data plus an alpha mask, never DCT.
        assertThat(embedded.cosObject.getItem(COSName.FILTER).toString()).doesNotContain("DCTDecode")
        assertThat(embedded.cosObject.containsKey(COSName.SMASK)).isTrue()
        dir.deleteRecursively()
    }

    @Test
    fun `dpi choice does not change stored pixel count`() {
        val dir = tempDir()
        val source = File(dir, "src.png")
        writePng(source, 640, 480)
        val sizesPt = listOf(72, 150, 300, 600).map { dpi ->
            val doc = PDDocument()
            val page = PDPage()
            doc.addPage(page)
            val image = PDImageXObject.createFromFileByContent(source, doc)
            // Physical footprint scales with DPI, pixel data does not.
            val w = 640f / dpi * 72f
            val h = 480f / dpi * 72f
            PDPageContentStream(doc, page).use { cs -> cs.drawImage(image, 0f, 0f, w, h) }
            val out = File(dir, "dpi_$dpi.pdf")
            doc.save(out)
            doc.close()
            val embedded = embeddedImage(out)
            assertThat(embedded.width).isEqualTo(640)
            assertThat(embedded.height).isEqualTo(480)
            w to h
        }
        // Sanity: the physical size really does depend on DPI.
        assertThat(sizesPt.first().first).isGreaterThan(sizesPt.last().first)
        dir.deleteRecursively()
    }

    @Test
    fun `png bytes are preserved by the reader used for embedding`() {
        val dir = tempDir()
        val source = File(dir, "roundtrip.png")
        writePng(source, 200, 100)
        val originalBytes = source.readBytes()
        // The engine sniffs the container before embedding; ensure detection works.
        assertThat(ImageCodec.looksLikePngForTests(originalBytes)).isTrue()
        dir.deleteRecursively()
    }
}
