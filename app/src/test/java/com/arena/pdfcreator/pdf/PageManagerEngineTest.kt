package com.arena.pdfcreator.pdf

import androidx.test.core.app.ApplicationProvider
import com.arena.pdfcreator.core.AppErrorCode
import com.arena.pdfcreator.core.pdf.PageRange
import com.google.common.truth.Truth.assertThat
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageFitDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.text.PDFTextStripper
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import kotlin.math.abs

/**
 * Drives the real [PageManagerEngine] against real PDFBox documents and inspects
 * the bytes it wrote: page count, per-page content and order, page geometry and
 * rotation, document metadata, bookmarks, and that the source file is untouched.
 *
 * These are the assertions behind "manage pages without damaging the rest of the
 * document": nothing here is a mock, and a page that came out rasterized,
 * reordered wrongly or with a lost media box fails.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE)
class PageManagerEngineTest {

    private lateinit var dir: File
    private val engine = PageManagerEngine()

    @Before
    fun setUp() {
        PDFBoxResourceLoader.init(ApplicationProvider.getApplicationContext())
        dir = File(System.getProperty("java.io.tmpdir"), "page-manager-${System.nanoTime()}").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    // ---------------------------------------------------------------- fixtures

    /** A document whose pages carry distinguishable, extractable text. */
    private fun makePdf(name: String, pages: Int, marker: String = "page"): File {
        val file = File(dir, name)
        PDDocument().use { doc ->
            for (index in 0 until pages) {
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 14f)
                    cs.newLineAtOffset(72f, 720f)
                    cs.showText("$marker ${index + 1}")
                    cs.endText()
                }
            }
            doc.save(file)
        }
        return file
    }

    /** Extracts the text of one page (1-based) of a saved document. */
    private fun textOf(file: File, pageNumber: Int): String {
        PdfIo.open(file).use { doc ->
            val stripper = PDFTextStripper().apply {
                startPage = pageNumber
                endPage = pageNumber
            }
            return stripper.getText(doc).trim()
        }
    }

    private fun pageTexts(file: File): List<String> =
        (1..PdfIo.pageCount(file)).map { textOf(file, it) }

    private fun pagesOf(file: String, plan: List<PagePlanEntry>): File {
        val output = File(dir, "out-${System.nanoTime()}.pdf")
        val result = engine.apply(PageManagerEngine.Request(File(dir, file), plan, output))
        assertThat(result.pageCount).isEqualTo(plan.size)
        assertThat(output.length()).isGreaterThan(0L)
        return output
    }

    private fun source(n: Int) = PagePlanEntry.Source(n)

    // ---------------------------------------------------------------- deleting

    @Test
    fun `deleting one page keeps every other page in order`() {
        val pdf = makePdf("delete-one.pdf", 5)
        val output = pagesOf("delete-one.pdf", listOf(source(0), source(1), source(3), source(4)))

        assertThat(PdfIo.pageCount(output)).isEqualTo(4)
        assertThat(pageTexts(output)).containsExactly("page 1", "page 2", "page 4", "page 5").inOrder()
        // The source document is never touched.
        assertThat(pdf.length()).isGreaterThan(0L)
        assertThat(pageTexts(pdf)).hasSize(5)
    }

    @Test
    fun `deleting several pages keeps the survivors untouched`() {
        makePdf("delete-many.pdf", 6)
        val keep = listOf(1, 3, 5).map { source(it) }
        val output = pagesOf("delete-many.pdf", keep)

        assertThat(PdfIo.pageCount(output)).isEqualTo(3)
        assertThat(pageTexts(output)).containsExactly("page 2", "page 4", "page 6").inOrder()
    }

    @Test
    fun `a custom range selection deletes exactly those pages`() {
        makePdf("delete-range.pdf", 8)
        // The same parsing the UI uses for "2-5,8".
        val doomed = PageRange.parse("2-5,8", 8)
        assertThat(doomed).containsExactly(1, 2, 3, 4, 7)
        val plan = (0 until 8).filterNot { it in doomed }.map { source(it) }
        val output = pagesOf("delete-range.pdf", plan)

        assertThat(PdfIo.pageCount(output)).isEqualTo(3)
        assertThat(pageTexts(output)).containsExactly("page 1", "page 7", "page 8").inOrder()
    }

    @Test
    fun `an empty plan or an unknown page is rejected instead of writing a broken file`() {
        makePdf("invalid.pdf", 3)
        val output = File(dir, "never-written.pdf")

        val empty = runCatching { engine.apply(PageManagerEngine.Request(File(dir, "invalid.pdf"), emptyList(), output)) }
        assertThat(empty.isFailure).isTrue()
        val code = (empty.exceptionOrNull() as? PdfFileException)?.code
        assertThat(code).isEqualTo(AppErrorCode.NO_PAGES_SELECTED)

        val outOfRange = runCatching {
            engine.apply(PageManagerEngine.Request(File(dir, "invalid.pdf"), listOf(source(9)), output))
        }
        assertThat(outOfRange.isFailure).isTrue()
        assertThat(output.exists()).isFalse()
    }

    // ---------------------------------------------------------------- inserting

    @Test
    fun `a blank page can be inserted at the beginning, the middle and the end`() {
        makePdf("blank.pdf", 3)

        val atStart = pagesOf("blank.pdf", listOf(PagePlanEntry.Blank(595f, 842f), source(0), source(1), source(2)))
        assertThat(PdfIo.pageCount(atStart)).isEqualTo(4)
        assertThat(textOf(atStart, 1)).isEmpty()
        assertThat(pageTexts(atStart).drop(1)).containsExactly("page 1", "page 2", "page 3").inOrder()

        val inMiddle = pagesOf("blank.pdf", listOf(source(0), PagePlanEntry.Blank(400f, 600f), source(1), source(2)))
        assertThat(PdfIo.pageCount(inMiddle)).isEqualTo(4)
        assertThat(pageTexts(inMiddle)).containsExactly("page 1", "", "page 2", "page 3").inOrder()
        PdfIo.open(inMiddle).use { doc ->
            val blank = doc.getPage(1).mediaBox
            assertThat(abs(blank.width - 400f)).isLessThan(0.5f)
            assertThat(abs(blank.height - 600f)).isLessThan(0.5f)
        }

        val atEnd = pagesOf("blank.pdf", listOf(source(0), source(1), source(2), PagePlanEntry.Blank(595f, 842f)))
        assertThat(PdfIo.pageCount(atEnd)).isEqualTo(4)
        assertThat(pageTexts(atEnd).take(3)).containsExactly("page 1", "page 2", "page 3").inOrder()
        assertThat(textOf(atEnd, 4)).isEmpty()
    }

    @Test
    fun `pages from another document can be inserted in the middle`() {
        makePdf("base.pdf", 3, "base")
        val other = makePdf("other.pdf", 3, "other")

        val output = File(dir, "inserted.pdf")
        val result = engine.apply(
            PageManagerEngine.Request(
                input = File(dir, "base.pdf"),
                plan = listOf(
                    source(0),
                    PagePlanEntry.Foreign(other, 1),
                    PagePlanEntry.Foreign(other, 2),
                    source(1),
                    source(2)
                ),
                outputFile = output
            )
        )

        assertThat(result.pageCount).isEqualTo(5)
        assertThat(pageTexts(output)).containsExactly("base 1", "other 2", "other 3", "base 2", "base 3").inOrder()
    }

    @Test
    fun `the same source page may appear twice in a plan`() {
        makePdf("twice.pdf", 2)
        val output = pagesOf("twice.pdf", listOf(source(0), source(0), source(1)))

        assertThat(PdfIo.pageCount(output)).isEqualTo(3)
        assertThat(pageTexts(output)).containsExactly("page 1", "page 1", "page 2").inOrder()
    }

    // ---------------------------------------------------------------- reordering

    @Test
    fun `the output follows the displayed order exactly`() {
        makePdf("reorder.pdf", 5)
        val output = pagesOf("reorder.pdf", listOf(source(4), source(0), source(3), source(1), source(2)))

        assertThat(pageTexts(output)).containsExactly("page 5", "page 1", "page 4", "page 2", "page 3").inOrder()
    }

    @Test
    fun `delete, insert and reorder can be combined in one save`() {
        makePdf("combined.pdf", 6, "c")
        val other = makePdf("combined-other.pdf", 2, "x")
        val output = pagesOf(
            "combined.pdf",
            listOf(
                source(5),
                PagePlanEntry.Foreign(other, 0),
                source(2),
                PagePlanEntry.Blank(595f, 842f),
                source(0)
            )
        )

        assertThat(PdfIo.pageCount(output)).isEqualTo(5)
        assertThat(pageTexts(output)).containsExactly("c 6", "x 1", "c 3", "", "c 1").inOrder()
    }

    // ---------------------------------------------------------------- fidelity

    @Test
    fun `page geometry and rotation of untouched pages survive`() {
        val file = File(dir, "geometry.pdf")
        PDDocument().use { doc ->
            val portrait = PDPage(PDRectangle(400f, 700f))
            doc.addPage(portrait)
            PDPageContentStream(doc, portrait).use { cs ->
                cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f); cs.newLineAtOffset(40f, 650f)
                cs.showText("portrait 1"); cs.endText()
            }
            val landscape = PDPage(PDRectangle(900f, 500f))
            doc.addPage(landscape)
            PDPageContentStream(doc, landscape).use { cs ->
                cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f); cs.newLineAtOffset(40f, 450f)
                cs.showText("landscape 2"); cs.endText()
            }
            val rotated = PDPage(PDRectangle.A4)
            rotated.rotation = 90
            doc.addPage(rotated)
            PDPageContentStream(doc, rotated).use { cs ->
                cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f); cs.newLineAtOffset(40f, 780f)
                cs.showText("rotated 3"); cs.endText()
            }
            doc.save(file)
        }

        // Drop the middle page and swap the other two.
        val output = pagesOf("geometry.pdf", listOf(source(2), source(0)))
        PdfIo.open(output).use { doc ->
            assertThat(doc.numberOfPages).isEqualTo(2)
            val first = doc.getPage(0)
            assertThat(abs(first.mediaBox.width - 595f)).isLessThan(1f)
            assertThat(first.rotation).isEqualTo(90)
            val second = doc.getPage(1)
            assertThat(abs(second.mediaBox.width - 400f)).isLessThan(0.5f)
            assertThat(abs(second.mediaBox.height - 700f)).isLessThan(0.5f)
        }
        assertThat(pageTexts(output)).containsExactly("rotated 3", "portrait 1").inOrder()
    }

    @Test
    fun `pages that inherit their media box from a tree node keep it`() {
        // A page tree with an intermediate node holding /MediaBox, which real
        // world PDFs use. Re-parenting pages without materialising the inherited
        // value would silently resize them.
        val file = File(dir, "inherited.pdf")
        PDDocument().use { doc ->
            for (index in 0 until 3) {
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f); cs.newLineAtOffset(40f, 460f)
                    cs.showText("inherited ${index + 1}"); cs.endText()
                }
            }
            val root = doc.pages.cosObject
            val pageDicts = doc.pages.map { it.cosObject }
            val intermediate = COSDictionary().apply {
                setItem(COSName.TYPE, COSName.PAGES)
                setItem(COSName.PARENT, root)
                setItem(COSName.MEDIA_BOX, PDRectangle(300f, 500f))
                setItem(COSName.KIDS, COSArray().apply { pageDicts.forEach { add(it) } })
                setInt(COSName.COUNT, pageDicts.size)
            }
            pageDicts.forEach { dict ->
                dict.setItem(COSName.PARENT, intermediate)
                dict.removeItem(COSName.MEDIA_BOX) // now inherited
            }
            root.setItem(COSName.KIDS, COSArray().apply { add(intermediate) })
            root.setInt(COSName.COUNT, pageDicts.size)
            doc.save(file)
        }
        // Sanity check: the source really does inherit its size.
        PdfIo.open(file).use { doc ->
            assertThat(doc.getPage(0).cosObject.containsKey(COSName.MEDIA_BOX)).isFalse()
            assertThat(abs(doc.getPage(0).mediaBox.width - 300f)).isLessThan(0.5f)
        }

        val output = pagesOf("inherited.pdf", listOf(source(2), source(0)))
        PdfIo.open(output).use { doc ->
            assertThat(doc.numberOfPages).isEqualTo(2)
            doc.pages.forEach { page ->
                assertThat(abs(page.mediaBox.width - 300f)).isLessThan(0.5f)
                assertThat(abs(page.mediaBox.height - 500f)).isLessThan(0.5f)
            }
        }
        assertThat(pageTexts(output)).containsExactly("inherited 3", "inherited 1").inOrder()
    }

    @Test
    fun `document metadata is carried over`() {
        val file = File(dir, "meta.pdf")
        PDDocument().use { doc ->
            for (index in 0 until 3) {
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f); cs.newLineAtOffset(40f, 780f)
                    cs.showText("meta ${index + 1}"); cs.endText()
                }
            }
            doc.documentInformation.title = "বৃত্তান্ত"
            doc.documentInformation.author = "QA Author"
            doc.documentInformation.subject = "subject"
            doc.save(file)
        }

        val output = pagesOf("meta.pdf", listOf(source(0), source(2)))
        val info = (PdfIo.info(output) as com.arena.pdfcreator.core.AppResult.Success).value
        assertThat(info.title).isEqualTo("বৃত্তান্ত")
        assertThat(info.author).isEqualTo("QA Author")
        assertThat(info.subject).isEqualTo("subject")
        assertThat(info.pageCount).isEqualTo(2)
    }

    @Test
    fun `bookmarks survive a reorder and follow their page`() {
        bookmarkedPdf("keep-bookmarks.pdf", 4, bookmarks = listOf(1 to "Chapter one", 3 to "Chapter two"))
        // Reverse the document: source page 1 lands at index 3, page 3 at index 1.
        val output = pagesOf("keep-bookmarks.pdf", listOf(source(3), source(2), source(1), source(0)))

        val bookmarks = BookmarkEngine().readBookmarks(output)
        assertThat(bookmarks.map { it.first }).containsExactly("Chapter one", "Chapter two").inOrder()
        assertThat(bookmarks.map { it.second }).containsExactly(3, 1).inOrder()
        assertThat(pageTexts(output)).containsExactly("bm 4", "bm 3", "bm 2", "bm 1").inOrder()
    }

    @Test
    fun `bookmarks to deleted pages are dropped and the rest is kept`() {
        bookmarkedPdf("prune-bookmarks.pdf", 4, bookmarks = listOf(1 to "Chapter one", 3 to "Chapter two"))
        // Delete page 3 (index 2), which "Chapter two" points at.
        val output = pagesOf("prune-bookmarks.pdf", listOf(source(0), source(1), source(3)))

        val bookmarks = BookmarkEngine().readBookmarks(output)
        assertThat(bookmarks.map { it.first }).containsExactly("Chapter one")
        assertThat(bookmarks.map { it.second }).containsExactly(0)
        assertThat(PdfIo.pageCount(output)).isEqualTo(3)
        assertThat(pageTexts(output)).containsExactly("bm 1", "bm 2", "bm 4").inOrder()
    }

    /** A document with an outline; [bookmarks] pairs 1-based page numbers with titles. */
    private fun bookmarkedPdf(name: String, pages: Int, bookmarks: List<Pair<Int, String>>): File {
        val file = File(dir, name)
        PDDocument().use { doc ->
            for (index in 0 until pages) {
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f); cs.newLineAtOffset(40f, 780f)
                    cs.showText("bm ${index + 1}"); cs.endText()
                }
            }
            val outline = PDDocumentOutline()
            doc.documentCatalog.documentOutline = outline
            bookmarks.forEach { (pageNumber, title) ->
                val item = PDOutlineItem().apply { this.title = title }
                val destination = PDPageFitDestination().apply { page = doc.getPage(pageNumber - 1) }
                item.destination = destination
                outline.addLast(item)
            }
            doc.save(file)
        }
        return file
    }

    @Test
    fun `the source file is never modified`() {
        val pdf = makePdf("untouched.pdf", 4)
        val before = pdf.readBytes()
        pagesOf("untouched.pdf", listOf(source(2), source(0)))
        assertThat(pdf.readBytes()).isEqualTo(before)
    }

    @Test
    fun `a large document is managed without loading every page into a plan twice`() {
        makePdf("large.pdf", 60)
        // Delete every third page and reverse the rest.
        val plan = (0 until 60).filter { it % 3 != 0 }.reversed().map { source(it) }
        val output = pagesOf("large.pdf", plan)

        assertThat(PdfIo.pageCount(output)).isEqualTo(40)
        assertThat(textOf(output, 1)).isEqualTo("page 59")
        assertThat(textOf(output, 40)).isEqualTo("page 2")
    }
}
