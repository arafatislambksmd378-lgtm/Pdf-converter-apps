package com.arena.pdfcreator.pdf

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.arena.pdfcreator.core.image.ImageSource
import com.arena.pdfcreator.core.image.ImageToPdfOptions
import com.google.common.truth.Truth.assertThat
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Real-device assertions that Robolectric cannot make.
 *
 * These are kept separate from ImageToPdfQualityTest on purpose: they need the
 * genuine Android image decoder. Robolectric's BitmapFactory never reports
 * hasAlpha(), so no SMask can be produced on the JVM, and its matrix transform
 * carries no pixel data, so a rotated embed cannot be verified there either.
 * Treating those tests as JVM tests would mean asserting a fake.
 */
@RunWith(AndroidJUnit4::class)
class ImageToPdfDeviceQualityTest {

    private lateinit var dir: File

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        dir = File(context.cacheDir, "device-quality-${System.nanoTime()}").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    private fun copyFixture(assetName: String, targetName: String = assetName): File {
        val context = InstrumentationRegistry.getInstrumentation().context
        val target = File(dir, targetName)
        context.assets.open(assetName).use { input ->
            target.outputStream().use { input.copyTo(it) }
        }
        return target
    }

    private fun source(file: File, rotation: Int = 0): ImageSource {
        val dims = ImageCodec.dimensions(file)
        return ImageSource(file, file.name, dims.mime, dims.width, dims.height, file.length(), rotation)
    }

    private fun runEngine(image: ImageSource, name: String, options: ImageToPdfOptions = ImageToPdfOptions()): File {
        val out = File(dir, name)
        ImageToPdfEngine().create(ImageToPdfEngine.Request(listOf(image), options, out))
        return out
    }

    private fun firstImage(pdf: File): PDImageXObject = PDDocument.load(pdf).use { doc ->
        val res = doc.getPage(0).resources ?: error("no resources")
        res.xObjectNames.mapNotNull { name ->
            if (res.isImageXObject(name)) res.getXObject(name) as? PDImageXObject else null
        }.first()
    }

    @Test
    fun pngAlphaIsPreservedAsSoftMaskOnDevice() {
        val src = copyFixture("alpha_160x120.png")
        // The real decoder must report alpha for a transparent PNG.
        val out = runEngine(source(src), "alpha.pdf")
        PDDocument.load(out).use { doc ->
            val res = doc.getPage(0).resources!!
            val image = res.xObjectNames.mapNotNull { name ->
                if (res.isImageXObject(name)) res.getXObject(name) as? PDImageXObject else null
            }.first()
            assertThat(image.width).isEqualTo(160)
            assertThat(image.height).isEqualTo(120)
            // Transparency survives as a soft mask instead of being dropped.
            assertThat(image.cosObject.getDictionaryObject(COSName.SMASK)).isNotNull()
            // And it is lossless, never JPEG.
            assertThat(image.cosObject.getItem(COSName.FILTER)?.toString() ?: "")
                .doesNotContain("DCTDecode")
        }
    }

    @Test
    fun userRotationEmbedsFullResolutionRotatedPixels() {
        val src = copyFixture("rot_400x250.png")
        listOf(90, 180, 270).forEach { degrees ->
            val out = runEngine(source(src, rotation = degrees), "rot$degrees.pdf")
            val image = firstImage(out)
            when (degrees) {
                180 -> {
                    assertThat(image.width).isEqualTo(400)
                    assertThat(image.height).isEqualTo(250)
                }
                else -> {
                    // 90/270 swap the axes; pixel count is unchanged (100k px).
                    assertThat(image.width).isEqualTo(250)
                    assertThat(image.height).isEqualTo(400)
                }
            }
            assertThat(image.width.toLong() * image.height).isEqualTo(400L * 250L)
        }
    }

    @Test
    fun rotatedTransparentPngKeepsSoftMaskAndResolution() {
        val src = copyFixture("alpha_160x120.png")
        val out = runEngine(source(src, rotation = 90), "rotated-alpha.pdf")
        PDDocument.load(out).use { doc ->
            val resources = doc.getPage(0).resources!!
            val image = resources.getXObject(resources.xObjectNames.single()) as PDImageXObject
            assertThat(image.width).isEqualTo(120)
            assertThat(image.height).isEqualTo(160)
            assertThat(image.cosObject.getDictionaryObject(COSName.SMASK)).isNotNull()
        }
    }

    @Test
    fun exifOrientationIsAppliedAtFullResolutionOnDevice() {
        val src = copyFixture("exif_rot90_200x100.jpg")
        assertThat(ImageCodec.orientation(src).rotationDegrees).isEqualTo(90)

        val out = runEngine(source(src), "exif.pdf")
        val image = firstImage(out)
        // Stored 200x100 rotated 90 degrees -> 100x200, full resolution retained.
        assertThat(image.width).isEqualTo(100)
        assertThat(image.height).isEqualTo(200)
    }

    @Test
    fun largeJpegRoundTripsWithByteIdenticalStreamOnDevice() {
        val src = copyFixture("jpeg_240x180.jpg")
        val original = src.readBytes()
        val out = runEngine(source(src), "jpeg.pdf")
        PDDocument.load(out).use { doc ->
            val res = doc.getPage(0).resources!!
            val image = res.xObjectNames.mapNotNull { name ->
                if (res.isImageXObject(name)) res.getXObject(name) as? PDImageXObject else null
            }.first()
            val raw = (image.cosObject as COSStream).createRawInputStream().use { it.readBytes() }
            assertThat(raw).isEqualTo(original)
            assertThat(image.width).isEqualTo(240)
            assertThat(image.height).isEqualTo(180)
        }
    }

    @Test
    fun bengaliTextIsEmbeddedAndExtractableOnDevice() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        com.arena.pdfcreator.pdf.UnicodeFontProvider.init(context)
        val output = File(dir, "bengali.pdf")
        val phrase = "বাংলা ভাষায় PDF তৈরি এবং সম্পাদনা"
        UnicodePdfText.writePlainTextPdf(phrase, com.arena.pdfcreator.core.pdf.PageSizeMm.A4, 14f, output)

        val extracted = ExtractEngine()
            .toText(ExtractEngine.TextRequest(output, File(dir, "bengali.txt")))
            .primary.readText()
        assertThat(extracted).contains("বাংলা")
        assertThat(extracted).doesNotContain("?")
    }
}
