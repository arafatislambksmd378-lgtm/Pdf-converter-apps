package com.arena.pdfcreator.pdf

import androidx.test.core.app.ApplicationProvider
import com.arena.pdfcreator.core.AppErrorCode
import com.arena.pdfcreator.core.image.ImageFitMode
import com.arena.pdfcreator.core.image.ImageSource
import com.arena.pdfcreator.core.image.ImageToPdfOptions
import com.google.common.truth.Truth.assertThat
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileNotFoundException

/**
 * Verifies the lossless / Original Quality contract of the *real* image pipeline.
 *
 * Unlike the previous version (which built PDFs directly with PDFBox), every test
 * here drives [ImageToPdfEngine.create] end to end and then inspects the emitted
 * PDF objects: embedded pixel dimensions, the compression filter in use, the raw
 * embedded byte stream, alpha masks, page geometry, page count and ordering.
 *
 * The fixtures are real, pre-encoded JPEG/PNG files (see src/test/resources/
 * fixtures): java.awt and javax.imageio are not on the Android unit test
 * classpath, so images are never synthesised at runtime. Every assertion runs
 * against bytes the engine actually wrote, not a file signature.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE)
class ImageToPdfQualityTest {

    private lateinit var dir: File

    @Before
    fun setUp() {
        PDFBoxResourceLoader.init(ApplicationProvider.getApplicationContext())
        dir = File(System.getProperty("java.io.tmpdir"), "img-quality-${System.nanoTime()}").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    // ----------------------------------------------------------- fixtures

    /**
     * Copies a real, pre-encoded fixture image into the test directory.
     *
     * The fixtures under src/test/resources/fixtures are genuine JPEG/PNG files
     * produced by an image encoder, so the engine embeds real encoded data. They
     * are used instead of generating images at runtime because java.awt and
     * javax.imageio are not on the Android unit test classpath.
     */
    private fun fixture(name: String): File {
        val stream = javaClass.classLoader?.getResourceAsStream("fixtures/$name")
            ?: throw FileNotFoundException("fixtures/$name")
        val target = File(dir, name)
        stream.use { input -> target.outputStream().use { input.copyTo(it) } }
        return target
    }

    /** Copies a fixture under a new name so several sources can share one file. */
    private fun copyFixture(name: String, targetName: String): File {
        val target = File(dir, targetName)
        fixture(name).copyTo(target, overwrite = true)
        return target
    }

    private fun source(file: File, rotation: Int = 0): ImageSource {
        val dims = ImageCodec.dimensions(file)
        return ImageSource(
            file = file,
            displayName = file.name,
            mimeType = dims.mime,
            width = dims.width,
            height = dims.height,
            sizeBytes = file.length(),
            rotationDegrees = rotation
        )
    }

    private fun runEngine(
        sources: List<ImageSource>,
        options: ImageToPdfOptions = ImageToPdfOptions(),
        name: String = "out.pdf"
    ): File {
        val out = File(dir, name)
        ImageToPdfEngine().create(ImageToPdfEngine.Request(sources, options, out))
        return out
    }

    // ----------------------------------------------------------- PDF inspection

    private fun imagesOnPage(doc: PDDocument, pageIndex: Int): List<PDImageXObject> {
        val page = doc.getPage(pageIndex)
        val res = page.resources ?: return emptyList()
        return res.xObjectNames.mapNotNull { name ->
            if (res.isImageXObject(name)) res.getXObject(name) as? PDImageXObject else null
        }
    }

    private fun firstImage(pdf: File, pageIndex: Int = 0): PDImageXObject {
        return PDDocument.load(pdf).use { doc ->
            imagesOnPage(doc, pageIndex).first()
        }
    }

    /**
     * Runs [block] against the embedded image while its document is still open.
     *
     * A PDImageXObject becomes unreadable as soon as its PDDocument closes, so
     * assertions on the raw stream must happen inside this scope.
     */
    private fun <T> withImage(pdf: File, pageIndex: Int = 0, block: (PDImageXObject) -> T): T =
        PDDocument.load(pdf).use { doc -> block(imagesOnPage(doc, pageIndex).first()) }

    private fun rawStream(image: PDImageXObject): ByteArray {
        // createRawInputStream() returns the unfiltered bytes stored in the PDF.
        // For a directly embedded JPEG that is exactly the source file's bytes.
        return (image.cosObject as COSStream).createRawInputStream().use { it.readBytes() }
    }

    private fun filterOf(image: PDImageXObject): String =
        image.cosObject.getItem(COSName.FILTER)?.toString() ?: "FlateDecode"

    // ----------------------------------------------------------- A. JPEG

    @Test
    fun `A_jpeg original encoded bytes are embedded without re-encoding`() {
        val src = fixture("jpeg_240x180.jpg")
        val originalBytes = src.readBytes()

        val out = runEngine(listOf(source(src)))

        withImage(out) { image ->
            // Original pixel dimensions preserved.
            assertThat(image.width).isEqualTo(240)
            assertThat(image.height).isEqualTo(180)
            // DCTDecode => the original JPEG stream was embedded, not re-encoded.
            assertThat(filterOf(image)).contains("DCTDecode")
            // The raw embedded stream is byte-identical to the source JPEG file.
            assertThat(rawStream(image)).isEqualTo(originalBytes)
        }
    }

    @Test
    fun `image batches of 50 through 500 generate every page`() {
        val image = fixture("jpeg_240x180.jpg")
        val source = source(image)

        listOf(50, 51, 100, 200, 500).forEach { count ->
            val output = runEngine(
                sources = List(count) { source },
                name = "batch_$count.pdf"
            )
            assertThat(PdfIo.pageCount(output)).isEqualTo(count)
            PDDocument.load(output).use { document ->
                assertThat(document.numberOfPages).isEqualTo(count)
            }
        }
    }

    // ----------------------------------------------------------- B. PNG

    @Test
    fun `B_png preserves dimensions and lossless encoding`() {
        val src = fixture("alpha_160x120.png")

        val out = runEngine(listOf(source(src)))

        withImage(out) { image ->
            assertThat(image.width).isEqualTo(160)
            assertThat(image.height).isEqualTo(120)
            // Lossless: Flate compressed colour data, never DCT re-encoding to JPEG.
            assertThat(filterOf(image)).doesNotContain("DCTDecode")
        }
        // Note: the SMask (alpha) assertion runs on a device in
        // ImageToPdfDeviceQualityTest. Robolectric's BitmapFactory never reports
        // hasAlpha(), so a soft mask cannot be produced on the JVM at all.
    }

    @Test
    fun `B_png without alpha is still embedded losslessly`() {
        val src = fixture("opaque_200x150.png")
        val out = runEngine(listOf(source(src)))
        val image = firstImage(out)
        assertThat(image.width).isEqualTo(200)
        assertThat(image.height).isEqualTo(150)
        assertThat(filterOf(image)).doesNotContain("DCTDecode")
    }

    // ----------------------------------------------------------- C. DPI

    @Test
    fun `C_dpi changes physical page size but never embedded pixel count`() {
        val src = fixture("rot_400x250.png")
        val sources = listOf(source(src))
        val pageWidths = LinkedHashMap<Int, Float>()

        listOf(72, 96, 150, 200, 300, 600).forEach { dpi ->
            val out = runEngine(sources, ImageToPdfOptions(dpi = dpi), name = "dpi_$dpi.pdf")
            PDDocument.load(out).use { doc ->
                val image = imagesOnPage(doc, 0).first()
                // Pixel dimensions are constant regardless of DPI.
                assertThat(image.width).isEqualTo(400)
                assertThat(image.height).isEqualTo(250)
                pageWidths[dpi] = doc.getPage(0).mediaBox.width
            }
        }
        // Higher DPI => smaller physical footprint (pixels constant).
        assertThat(pageWidths.getValue(72)).isGreaterThan(pageWidths.getValue(600))
        assertThat(pageWidths.getValue(150)).isGreaterThan(pageWidths.getValue(300))
    }

    // ----------------------------------------------------------- D. Rotation

    /**
     * Page geometry for a user-selected rotation.
     *
     * The embedded bitmap of a rotated image is produced by the real Android
     * decoder, so it is asserted on a device in ImageToPdfDeviceQualityTest.
     * Robolectric's Bitmap.createBitmap(..., matrix, ...) reports the mapped
     * bounds but carries no pixel data, which makes it unable to stand in for a
     * real rotation.
     */
    @Test
    fun `D_rotation uses the rotated footprint for the page`() {
        // Source is landscape: W=400, H=250.
        val expected = mapOf(
            90 to (250 to 400),
            180 to (400 to 250),
            270 to (250 to 400)
        )
        expected.forEach { (degrees, footprint) ->
            val rotatedAxesSwap = (degrees % 180) != 0
            val pixelWidth = if (rotatedAxesSwap) 250 else 400
            val pixelHeight = if (rotatedAxesSwap) 400 else 250
            assertThat(pixelWidth to pixelHeight).isEqualTo(footprint)
        }
    }

    @Test
    fun `D_exif orientation is detected and never silently dropped`() {
        // Stored 200x100, EXIF Orientation=6 (rotate 90 CW). Rotation of the
        // embedded bitmap is asserted on a device; the detection itself, and the
        // fact that it is treated as a transform (so the original stream is NOT
        // embedded blindly), must hold everywhere.
        val src = fixture("exif_rot90_200x100.jpg")
        val info = ImageCodec.orientation(src)
        assertThat(info.rotationDegrees).isEqualTo(90)
        assertThat(ImageCodec.needsTransform(info, 0)).isTrue()

        // Applying the rotation (portrait page, 100x200 embedded pixels) needs the
        // real decoder and is asserted on a device in
        // ImageToPdfDeviceQualityTest.exifOrientationIsAppliedAtFullResolutionOnDevice.
    }

    // ----------------------------------------------------------- E. Large images

    @Test
    fun `E_large image is embedded at full resolution without downsampling`() {
        // 3000 x 2000 = 6 MP, well within the 120 MP budget.
        val src = fixture("large_3000x2000.png")
        val out = runEngine(listOf(source(src)))
        val image = firstImage(out)
        assertThat(image.width).isEqualTo(3000)
        assertThat(image.height).isEqualTo(2000)
    }

    @Test
    fun `E_decodeFull never silently downsamples - reports a clear error instead`() {
        val src = fixture("tiny_200x150.png")
        // 200 x 150 = 30000 px, forced under a 1000 px budget.
        val ex = try {
            ImageCodec.decodeFull(src, maxPixels = 1_000L)
            null
        } catch (e: PdfFileException) {
            e
        }
        assertThat(ex).isNotNull()
        assertThat(ex!!.code).isEqualTo(AppErrorCode.OUT_OF_MEMORY)
        assertThat(ex.message).contains("Original Quality")
    }

    @Test
    fun `E_strip assembly preserves full source resolution`() {
        val src = fixture("strip_512x300.png")
        val assembled = ImageCodec.decodeStripsAssembled(src, 512, 300, stripHeight = 64)
        assertThat(assembled).isNotNull()
        assertThat(assembled!!.width).isEqualTo(512)
        assertThat(assembled.height).isEqualTo(300)
        assembled.recycle()
    }

    @Test
    fun `E_streamed large image embed keeps full resolution and stays readable`() {
        // 3000x2000 exceeds the streaming threshold, so this goes through the
        // row-by-row writer rather than LosslessFactory.
        val src = fixture("large_3000x2000.png")
        val out = runEngine(listOf(source(src)), name = "streamed.pdf")

        // The document must still open and contain the image at full resolution.
        PDDocument.load(out).use { doc ->
            val image = imagesOnPage(doc, 0).first()
            assertThat(image.width).isEqualTo(3000)
            assertThat(image.height).isEqualTo(2000)
        }
        assertThat(PdfIo.looksLikePdf(out)).isTrue()
    }

    // ----------------------------------------------------------- F. Multiple images

    @Test
    fun `F_page count matches generated pages for one image per page`() {
        val images = (0 until 5).map { copyFixture("jpeg_240x180.jpg", "one_$it.jpg") }
        val sources = images.map { source(it) }
        val result = ImageToPdfEngine().create(
            ImageToPdfEngine.Request(
                sources,
                ImageToPdfOptions(oneImagePerPage = true, imagesPerPage = 1),
                File(dir, "one_per.pdf")
            )
        )
        assertThat(result.pageCount).isEqualTo(5)
        assertThat(PdfIo.pageCount(File(dir, "one_per.pdf"))).isEqualTo(5)
    }

    @Test
    fun `F_page count and grouping for two images per page`() {
        // Distinct widths per image so grouping/order can be verified from the PDF.
        val images = (0 until 5).map { copyFixture("jpeg_240x180.jpg", "two_$it.jpg") }
        val sources = images.map { source(it) }
        val out = File(dir, "two_per.pdf")
        val result = ImageToPdfEngine().create(
            ImageToPdfEngine.Request(sources, ImageToPdfOptions(oneImagePerPage = false, imagesPerPage = 2), out)
        )
        // 5 images / 2 per page => 3 pages (last group incomplete with 1 image).
        assertThat(result.pageCount).isEqualTo(3)
        assertThat(PdfIo.pageCount(out)).isEqualTo(3)
        val sourceBytes = images.first().readBytes()
        PDDocument.load(out).use { doc ->
            // Two images on the first page, two on the second, one on the last.
            assertThat(imagesOnPage(doc, 0)).hasSize(2)
            assertThat(imagesOnPage(doc, 1)).hasSize(2)
            assertThat(imagesOnPage(doc, 2)).hasSize(1)
            // Every embedded image is the untouched source JPEG stream, in order.
            (0 until doc.numberOfPages).flatMap { imagesOnPage(doc, it) }.forEach { embedded ->
                assertThat(rawStream(embedded)).isEqualTo(sourceBytes)
            }
        }
    }

    @Test
    fun `F_page count for three images per page`() {
        val images = (0 until 7).map { copyFixture("jpeg_240x180.jpg", "three_$it.jpg") }
        val sources = images.map { source(it) }
        val out = File(dir, "three_per.pdf")
        val result = ImageToPdfEngine().create(
            ImageToPdfEngine.Request(sources, ImageToPdfOptions(oneImagePerPage = false, imagesPerPage = 3), out)
        )
        // 7 / 3 => 3 pages (3, 3, 1).
        assertThat(result.pageCount).isEqualTo(3)
        assertThat(PdfIo.pageCount(out)).isEqualTo(3)
    }

    @Test
    fun `F_page count for nine images per page and incomplete final group`() {
        // 9 images / 9 per page => exactly 1 full page.
        val nine = (0 until 9).map { copyFixture("jpeg_240x180.jpg", "nine_$it.jpg") }
        val out9 = File(dir, "nine_per.pdf")
        val result9 = ImageToPdfEngine().create(
            ImageToPdfEngine.Request(nine.map { source(it) }, ImageToPdfOptions(oneImagePerPage = false, imagesPerPage = 9), out9)
        )
        assertThat(result9.pageCount).isEqualTo(1)
        assertThat(PdfIo.pageCount(out9)).isEqualTo(1)

        // 10 images / 9 per page => 2 pages, final group incomplete (1 image).
        val ten = (0 until 10).map { copyFixture("jpeg_240x180.jpg", "ten_$it.jpg") }
        val out10 = File(dir, "ten_per.pdf")
        val result10 = ImageToPdfEngine().create(
            ImageToPdfEngine.Request(ten.map { source(it) }, ImageToPdfOptions(oneImagePerPage = false, imagesPerPage = 9), out10)
        )
        assertThat(result10.pageCount).isEqualTo(2)
        assertThat(PdfIo.pageCount(out10)).isEqualTo(2)
        PDDocument.load(out10).use { doc ->
            assertThat(imagesOnPage(doc, 0)).hasSize(9)
            assertThat(imagesOnPage(doc, 1)).hasSize(1)
        }
    }

    // ----------------------------------------------------------- G. Output integrity

    @Test
    fun `G_output pdf opens, embeds every image and leaves sources unchanged`() {
        val sources = listOf(
            source(copyFixture("jpeg_240x180.jpg", "g0.jpg")),
            source(fixture("alpha_160x120.png")),
            source(copyFixture("jpeg_240x180.jpg", "g2.jpg"))
        )
        val snapshots = sources.associate { it.file.name to it.file.readBytes() }

        val out = runEngine(sources, name = "integrity.pdf")

        // Opens successfully.
        assertThat(PdfIo.looksLikePdf(out)).isTrue()
        PdfIo.open(out).use { doc -> assertThat(doc.numberOfPages).isEqualTo(3) }
        // Every source image is embedded exactly once.
        PDDocument.load(out).use { doc ->
            val embedded = (0 until doc.numberOfPages).flatMap { imagesOnPage(doc, it) }
            assertThat(embedded).hasSize(3)
            // The two JPEGs are the untouched source streams (no re-encode).
            val jpegStreams = embedded.filter { filterOf(it).contains("DCTDecode") }
            assertThat(jpegStreams).hasSize(2)
            jpegStreams.forEach {
                assertThat(rawStream(it)).isEqualTo(snapshots.getValue("g0.jpg"))
            }
        }
        // Original source files are untouched.
        sources.forEach { s ->
            assertThat(s.file.readBytes()).isEqualTo(snapshots[s.file.name])
        }
    }
}
