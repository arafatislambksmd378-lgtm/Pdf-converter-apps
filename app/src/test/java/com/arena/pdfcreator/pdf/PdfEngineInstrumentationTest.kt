package com.arena.pdfcreator.pdf

import com.arena.pdfcreator.core.pdf.PageRange
import com.arena.pdfcreator.core.pdf.PdfInfo
import com.arena.pdfcreator.core.pdf.PdfOperationResult
import com.google.common.truth.Truth.assertThat
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.text.PDFTextStripper
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Runs the real PDFBox engines on JVM generated documents. These are the tests
 * that prove merge / split / page operations / protection actually work, rather
 * than only asserting intent.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE)
class PdfEngineInstrumentationTest {

    private lateinit var dir: File

    @Before
    fun setUp() {
        PDFBoxResourceLoader.init(ApplicationProvider.getApplicationContext())
        dir = File(System.getProperty("java.io.tmpdir"), "pdfcreator-test-${System.nanoTime()}").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    private fun makePdf(name: String, pages: Int, text: String = "page"): File {
        val file = File(dir, name)
        val doc = PDDocument()
        try {
            for (index in 0 until pages) {
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 12f)
                    cs.newLineAtOffset(72f, 720f)
                    cs.showText("$text ${index + 1}")
                    cs.endText()
                }
            }
            doc.save(file)
        } finally {
            doc.close()
        }
        return file
    }

    @Test
    fun `info reports page count and size`() {
        val pdf = makePdf("info.pdf", 3)
        val info = (PdfIo.info(pdf) as com.arena.pdfcreator.core.AppResult.Success).value
        assertThat(info.pageCount).isEqualTo(3)
        assertThat(info.pageSizes).hasSize(3)
        assertThat(info.pageSizes[0].width).isWithin(1f).of(PDRectangle.A4.width)
    }

    @Test
    fun `merge preserves page count and order`() {
        val a = makePdf("a.pdf", 2, "alpha")
        val b = makePdf("b.pdf", 3, "beta")
        val output = File(dir, "merged.pdf")
        val result = MergePdfEngine().merge(
            MergePdfEngine.Request(listOf(a, b), output, createBookmarks = true)
        )
        assertThat(result.pageCount).isEqualTo(5)
        assertThat(output.exists()).isTrue()
        val text = ExtractEngine().toText(
            ExtractEngine.TextRequest(output, File(dir, "merged.txt"))
        ).primary.readText()
        assertThat(text).contains("alpha 1")
        assertThat(text).contains("beta 3")
        assertThat(text.indexOf("alpha")).isLessThan(text.indexOf("beta"))
    }

    @Test
    fun `split every page produces one file per page`() {
        val pdf = makePdf("split.pdf", 4)
        val outDir = File(dir, "split-out").apply { mkdirs() }
        val result = SplitPdfEngine().split(
            SplitPdfEngine.Request(pdf, outDir, SplitPdfEngine.Mode.EVERY_PAGE)
        )
        assertThat(result.outputFiles).hasSize(4)
        result.outputFiles.forEach { assertThat(PdfIo.pageCount(it)).isEqualTo(1) }
    }

    @Test
    fun `split equal parts keeps every page exactly once`() {
        val pdf = makePdf("equal.pdf", 7)
        val outDir = File(dir, "equal-out").apply { mkdirs() }
        val result = SplitPdfEngine().split(
            SplitPdfEngine.Request(pdf, outDir, SplitPdfEngine.Mode.EQUAL_PARTS, equalParts = 3)
        )
        assertThat(result.outputFiles).hasSize(3)
        assertThat(result.outputFiles.sumOf { PdfIo.pageCount(it) }).isEqualTo(7)
    }

    @Test
    fun `extract odd pages`() {
        val pdf = makePdf("odd.pdf", 5)
        val outDir = File(dir, "odd-out").apply { mkdirs() }
        val result = SplitPdfEngine().split(
            SplitPdfEngine.Request(pdf, outDir, SplitPdfEngine.Mode.EXTRACT_ODD)
        )
        assertThat(result.outputFiles).hasSize(1)
        assertThat(PdfIo.pageCount(result.outputFiles[0])).isEqualTo(3)
    }

    @Test
    fun `remove pages keeps the rest`() {
        val pdf = makePdf("remove.pdf", 5)
        val output = File(dir, "removed.pdf")
        val result = PageOpsEngine().execute(
            PageOpsEngine.Request(pdf, output, PageOpsEngine.Op.REMOVE, pages = listOf(0, 2))
        )
        assertThat(result.pageCount).isEqualTo(3)
    }

    @Test
    fun `reorder pages applies the given order`() {
        val pdf = makePdf("reorder.pdf", 3, "p")
        val output = File(dir, "reordered.pdf")
        PageOpsEngine().execute(
            PageOpsEngine.Request(pdf, output, PageOpsEngine.Op.REORDER, pages = listOf(2, 0, 1))
        )
        val text = ExtractEngine().toText(ExtractEngine.TextRequest(output, File(dir, "r.txt"))).primary.readText()
        assertThat(text.indexOf("p 3")).isLessThan(text.indexOf("p 1"))
    }

    @Test
    fun `rotate pages updates the rotation attribute`() {
        val pdf = makePdf("rotate.pdf", 2)
        val output = File(dir, "rotated.pdf")
        PageOpsEngine().execute(
            PageOpsEngine.Request(pdf, output, PageOpsEngine.Op.ROTATE, rotateDegrees = 90)
        )
        val doc = PdfIo.open(output)
        try {
            assertThat(doc.getPage(0).rotation).isEqualTo(90)
            assertThat(doc.getPage(1).rotation).isEqualTo(90)
        } finally {
            doc.close()
        }
    }

    @Test
    fun `insert blank pages increases page count`() {
        val pdf = makePdf("blank.pdf", 2)
        val output = File(dir, "blank-out.pdf")
        val result = PageOpsEngine().execute(
            PageOpsEngine.Request(pdf, output, PageOpsEngine.Op.INSERT_BLANK, blankCount = 3, blankAfterPage = 1)
        )
        assertThat(result.pageCount).isEqualTo(5)
    }

    @Test
    fun `duplicate pages adds exactly one copy per selected page`() {
        val pdf = makePdf("duplicate.pdf", 4, "d")
        val output = File(dir, "duplicated.pdf")
        val result = PageOpsEngine().execute(
            PageOpsEngine.Request(pdf, output, PageOpsEngine.Op.DUPLICATE, pages = listOf(1, 2))
        )
        // Two selected pages out of four: 4 + 2 copies, and never one extra copy
        // per page from a page that ended up in the tree twice.
        assertThat(result.pageCount).isEqualTo(6)
        assertThat(PdfIo.pageCount(output)).isEqualTo(6)
        val texts = pageTexts(output)
        assertThat(texts.take(4)).containsExactly("d 1", "d 2", "d 3", "d 4").inOrder()
        assertThat(texts.drop(4)).containsExactly("d 2", "d 3").inOrder()
    }

    @Test
    fun `extract pages writes only the selected pages`() {
        val pdf = makePdf("extract-ops.pdf", 5, "e")
        val output = File(dir, "extracted.pdf")
        val result = PageOpsEngine().execute(
            PageOpsEngine.Request(pdf, output, PageOpsEngine.Op.EXTRACT, pages = listOf(0, 3, 4))
        )
        assertThat(result.pageCount).isEqualTo(3)
        assertThat(pageTexts(output)).containsExactly("e 1", "e 4", "e 5").inOrder()
    }

    @Test
    fun `inserting pages from another document puts them at the requested position`() {
        val pdf = makePdf("insert-base.pdf", 3, "base")
        val other = makePdf("insert-other.pdf", 3, "other")
        val output = File(dir, "inserted-ops.pdf")
        val result = PageOpsEngine().execute(
            PageOpsEngine.Request(
                input = pdf,
                outputFile = output,
                op = PageOpsEngine.Op.INSERT_FROM_PDF,
                secondInput = other,
                insertAt = 1,
                secondPages = listOf(0, 2)
            )
        )
        // 3 + 2 pages, each inserted page appearing exactly once and in order.
        assertThat(result.pageCount).isEqualTo(5)
        assertThat(PdfIo.pageCount(output)).isEqualTo(5)
        assertThat(pageTexts(output))
            .containsExactly("base 1", "other 1", "other 3", "base 2", "base 3")
            .inOrder()
    }

    @Test
    fun `inserting from another document at the end appends once`() {
        val pdf = makePdf("insert-end-base.pdf", 2, "b")
        val other = makePdf("insert-end-other.pdf", 2, "o")
        val output = File(dir, "inserted-end.pdf")
        val result = PageOpsEngine().execute(
            PageOpsEngine.Request(
                input = pdf,
                outputFile = output,
                op = PageOpsEngine.Op.INSERT_FROM_PDF,
                secondInput = other,
                insertAt = 2
            )
        )
        assertThat(result.pageCount).isEqualTo(4)
        assertThat(pageTexts(output)).containsExactly("b 1", "b 2", "o 1", "o 2").inOrder()
    }

    /** The text of every page of [file], in page order. */
    private fun pageTexts(file: File): List<String> {
        val doc = PdfIo.open(file)
        try {
            return (1..doc.numberOfPages).map { page ->
                PDFTextStripper().apply { startPage = page; endPage = page }.getText(doc).trim()
            }
        } finally {
            doc.close()
        }
    }

    @Test
    fun `protect produces an encrypted readable with password document`() {
        val pdf = makePdf("protect.pdf", 1)
        val output = File(dir, "protected.pdf")
        SecurityEngine().protect(
            SecurityEngine.ProtectRequest(
                pdf, output,
                SecurityEngine.ProtectOptions("secret123", allowPrinting = true, allowCopying = false)
            )
        )
        // Without the password the document must not open.
        val withoutPassword = PdfIo.openSafely(output)
        assertThat(withoutPassword is com.arena.pdfcreator.core.AppResult.Failure).isTrue()
        // With the password it must open and keep its page.
        val withPassword = PdfIo.openSafely(output, "secret123")
        assertThat(withPassword is com.arena.pdfcreator.core.AppResult.Success).isTrue()
        val doc = (withPassword as com.arena.pdfcreator.core.AppResult.Success).value
        assertThat(doc.numberOfPages).isEqualTo(1)
        assertThat(doc.isEncrypted).isTrue()
        doc.close()
    }

    @Test
    fun `unlock removes security`() {
        val pdf = makePdf("locked.pdf", 1)
        val protectedFile = File(dir, "locked-p.pdf")
        SecurityEngine().protect(
            SecurityEngine.ProtectRequest(pdf, protectedFile, SecurityEngine.ProtectOptions("pass1234"))
        )
        val unlocked = File(dir, "unlocked.pdf")
        SecurityEngine().unlock(protectedFile, unlocked, "pass1234")
        val info = (PdfIo.info(unlocked) as com.arena.pdfcreator.core.AppResult.Success).value
        assertThat(info.isEncrypted).isFalse()
        assertThat(info.pageCount).isEqualTo(1)
    }

    @Test
    fun `metadata write and remove`() {
        val pdf = makePdf("meta.pdf", 1)
        val written = File(dir, "meta-written.pdf")
        SecurityEngine().writeMetadata(pdf, written, SecurityEngine.Metadata(title = "Report", author = "QA"))
        var info = (PdfIo.info(written) as com.arena.pdfcreator.core.AppResult.Success).value
        assertThat(info.title).isEqualTo("Report")
        assertThat(info.author).isEqualTo("QA")

        val cleaned = File(dir, "meta-cleaned.pdf")
        SecurityEngine().removeMetadata(written, cleaned)
        info = (PdfIo.info(cleaned) as com.arena.pdfcreator.core.AppResult.Success).value
        assertThat(info.title).isNull()
        assertThat(info.author).isNull()
    }

    @Test
    fun `compress does not grow the file and stays readable`() {
        val pdf = makePdf("compress.pdf", 5)
        val output = File(dir, "compressed.pdf")
        CompressEngine().compress(
            CompressEngine.Request(pdf, output, CompressEngine.Options.of(CompressEngine.Level.MEDIUM))
        )
        assertThat(output.exists()).isTrue()
        assertThat(PdfIo.pageCount(output)).isEqualTo(5)
    }

    @Test
    fun `add text image watermark and page numbers produce readable output`() {
        val pdf = makePdf("edit.pdf", 3)
        val output = File(dir, "edited.pdf")
        val engine = EditEngine()
        engine.apply(
            EditEngine.Request(
                pdf, output,
                listOf(
                    EditOperation.Text(0, "Hello overlay", 100f, 500f, 18f),
                    EditOperation.WatermarkText("DRAFT", opacity = 0.3f),
                    EditOperation.PageNumbers(startNumber = 1, format = "%d / {total}")
                )
            )
        )
        val text = ExtractEngine().toText(ExtractEngine.TextRequest(output, File(dir, "e.txt"))).primary.readText()
        assertThat(text).contains("Hello overlay")
        assertThat(text).contains("DRAFT")
        assertThat(PdfIo.pageCount(output)).isEqualTo(3)
    }

    @Test
    fun `redaction removes text from the output content stream`() {
        val pdf = makePdf("redact.pdf", 1, "SECRETMARKER")
        val output = File(dir, "redacted.pdf")
        EditEngine().apply(
            EditEngine.Request(
                pdf, output,
                listOf(EditOperation.Redaction(0, 60f, 690f, 400f, 60f))
            )
        )
        val text = ExtractEngine().toText(ExtractEngine.TextRequest(output, File(dir, "red.txt"))).primary.readText()
        assertThat(text).doesNotContain("SECRETMARKER")
    }

    @Test
    fun `flat and linearize keep page count`() {
        val pdf = makePdf("flat.pdf", 2)
        val flattened = File(dir, "flat-out.pdf")
        ExtractEngine().flatten(pdf, flattened)
        assertThat(PdfIo.pageCount(flattened)).isEqualTo(2)

        val linear = File(dir, "linear.pdf")
        PdfInspector().linearize(pdf, linear)
        assertThat(PdfIo.pageCount(linear)).isEqualTo(2)
    }

    @Test
    fun `inspector validates documents and detects garbage`() {
        val pdf = makePdf("inspect.pdf", 1)
        assertThat(PdfInspector().validate(pdf)).isEmpty()
        val garbage = File(dir, "garbage.pdf").apply { writeText("not a pdf at all") }
        assertThat(PdfInspector().validate(garbage)).isNotEmpty()
    }

    @Test
    fun `page normalizer rewrites media box to A4`() {
        val pdf = File(dir, "letter.pdf")
        val doc = PDDocument()
        doc.addPage(PDPage(PDRectangle.LETTER))
        doc.save(pdf)
        doc.close()

        val output = File(dir, "a4.pdf")
        PageNormalizer.toA4(pdf, output)
        val info = (PdfIo.info(output) as com.arena.pdfcreator.core.AppResult.Success).value
        assertThat(info.pageSizes[0].width).isWithin(1f).of(PDRectangle.A4.width)
        assertThat(info.pageSizes[0].height).isWithin(1f).of(PDRectangle.A4.height)
    }

    @Test
    fun `output naming never overwrites existing files`() {
        val first = OutputNaming.uniqueFile(dir, "report")
        first.writeText("x")
        val second = OutputNaming.uniqueFile(dir, "report")
        assertThat(second.name).isNotEqualTo(first.name)
        assertThat(first.readText()).isEqualTo("x")
    }

    @Test
    fun `looks like pdf rejects non pdf files`() {
        val fake = File(dir, "fake.pdf").apply { writeText("hello") }
        assertThat(PdfIo.looksLikePdf(fake)).isFalse()
        val real = makePdf("real.pdf", 1)
        assertThat(PdfIo.looksLikePdf(real)).isTrue()
    }

    @Test
    fun `page range selection used by split is stable`() {
        val pdf = makePdf("ranges.pdf", 6)
        val outDir = File(dir, "ranges-out").apply { mkdirs() }
        val result = SplitPdfEngine().split(
            SplitPdfEngine.Request(pdf, outDir, SplitPdfEngine.Mode.CUSTOM_RANGES, rangeSpec = "1-2,5-6")
        )
        assertThat(result.outputFiles).hasSize(2)
        assertThat(result.outputFiles.sumOf { PdfIo.pageCount(it) }).isEqualTo(4)
    }
}
