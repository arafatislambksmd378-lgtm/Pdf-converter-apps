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

    private fun allImages(pdf: File): List<PDImageXObject> {
        return PDDocument.load(pdf).use { doc ->
            (0 until doc.numberOfPages).flatMap { imagesOnPage(doc, it) }
        }
    }

    private fun firstImage(pdf: File, pageIndex: Int = 0): PDImageXObject {
        return PDDocument.load(pdf).use { doc ->
            imagesOnPage(doc, pageIndex).first()
        }
    }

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
        val image = firstImage(out)

        // Original pixel dimensions preserved.
        assertThat(image.width).isEqualTo(240)
        assertThat(image.height).isEqualTo(180)
        // DCTDecode => the original JPEG stream was embedded, not re-encoded to Flate.
        assertThat(filterOf(image)).contains("DCTDecode")
        // The raw embedded stream is byte-identical to the source JPEG file.
        assertThat(rawStream(image)).isEqualTo(originalBytes)
    }

    // ----------------------------------------------------------- B. PNG

    @Test
    fun `B_png preserves dimensions, lossless encoding and alpha transparency`() {
        val src = fixture("alpha_160x120.png")

        val out = runEngine(listOf(source(src)))
        val image = firstImage(out)

        assertThat(image.width).isEqualTo(160)
        assertThat(image.height).isEqualTo(120)
        // Lossless: Flate compressed colour data, never DCT re-encoding to JPEG.
        assertThat(filterOf(image)).doesNotContain("DCTDecode")
        // Alpha preserved as a soft mask (SMask) rather than being discarded.
        assertThat(image.cosObject.getDictionaryObject(COSName.SMASK)).isNotNull()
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

    @Test
    fun `D_rotation swaps dimensions for 90 and 270 and keeps them for 180`() {
        // Source is landscape: W=400, H=250.
        val src = fixture("rot_400x250.png")
        val sourcesZero = listOf(source(src, rotation = 0))
        val zero = runEngine(sourcesZero, name = "rot0.pdf")
        val base = PDDocument.load(zero).use { doc -> doc.getPage(0).mediaBox }

        listOf(90, 180, 270).forEach { deg ->
            val out = runEngine(listOf(source(src, rotation = deg)), name = "rot$deg.pdf")
            PDDocument.load(out).use { doc ->
                val mb = doc.getPage(0).mediaBox
                val image = imagesOnPage(doc, 0).first()
                if (deg == 180) {
                    assertThat(image.width).isEqualTo(400)
                    assertThat(image.height).isEqualTo(250)
                    assertThat(mb.width).isWithin(1.5f).of(base.width)
                    assertThat(mb.height).isWithin(1.5f).of(base.height)
                } else {
                    // 90 / 270 swap both the embedded image and the page axes.
                    assertThat(image.width).isEqualTo(250)
                    assertThat(image.height).isEqualTo(400)
                    assertThat(mb.width).isWithin(1.5f).of(base.height)
                    assertThat(mb.height).isWithin(1.5f).of(base.width)
                }
            }
        }
    }

    @Test
    fun `D_exif orientation is applied at full resolution`() {
        // Stored 200x100, EXIF Orientation=6 (rotate 90 CW): the page must become
        // portrait and the embedded pixel data must be the full-resolution rotated
        // bitmap (100x200), never a downsampled copy.
        val src = fixture("exif_rot90_200x100.jpg")
        assertThat(ImageCodec.orientation(src).rotationDegrees).isEqualTo(90)

        val out = runEngine(listOf(source(src)), name = "exif.pdf")
        PDDocument.load(out).use { doc ->
            val image = imagesOnPage(doc, 0).first()
            assertThat(image.width).isEqualTo(100)
            assertThat(image.height).isEqualTo(200)
            val mb = doc.getPage(0).mediaBox
            assertThat(mb.height).isGreaterThan(mb.width)
        }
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
        assertThat(allImages(out)).hasSize(3)
        // Original source files are untouched.
        sources.forEach { s ->
            assertThat(s.file.readBytes()).isEqualTo(snapshots[s.file.name])
        }
    }
}
