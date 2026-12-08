package com.arena.pdfcreator.pdf

import androidx.test.core.app.ApplicationProvider
import com.arena.pdfcreator.core.pdf.PageSizeMm
import com.arena.pdfcreator.pdf.EditEngine.Request
import com.arena.pdfcreator.pdf.EditOperation.HeaderFooter
import com.arena.pdfcreator.pdf.EditOperation.Text
import com.arena.pdfcreator.pdf.EditOperation.WatermarkText
import com.google.common.truth.Truth.assertThat
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Verifies that Unicode text (Bengali, Arabic, mixed) is embedded into generated
 * PDFs as real, extractable glyphs — never replaced with '?'.
 *
 * Each test drives the real [EditEngine] / [UnicodePdfText] pipeline and then
 * extracts the text back out of the produced PDF. A successful round trip
 * (Bengali codepoints survive extraction) proves the font is embedded with a
 * ToUnicode CMap; a '?' substitution would fail these assertions.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE)
class UnicodePdfTextTest {

    private lateinit var dir: File

    private val bengali = "বাংলা ভাষায় PDF তৈরি এবং সম্পাদনা"
    private val arabic = "مرحبا بالعالم"

    @Before
    fun setUp() {
        PDFBoxResourceLoader.init(ApplicationProvider.getApplicationContext())
        UnicodeFontProvider.init(ApplicationProvider.getApplicationContext())
        dir = File(System.getProperty("java.io.tmpdir"), "unicode-${System.nanoTime()}").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    private fun blankPdf(name: String, pages: Int = 1): File {
        val file = File(dir, name)
        PDDocument().use { doc ->
            repeat(pages) { doc.addPage(PDPage(PDRectangle.A4)) }
            doc.save(file)
        }
        return file
    }

    private fun extractedText(pdf: File): String =
        ExtractEngine().toText(ExtractEngine.TextRequest(pdf, File(dir, pdf.nameWithoutExtension + ".txt"))).primary.readText()

    private fun hasEmbeddedFont(pdf: File): Boolean {
        return PDDocument.load(pdf).use { doc ->
            doc.pages.any { page ->
                val res = page.resources ?: return@any false
                res.fontNames.any { name -> (res.getFont(name)?.isEmbedded ?: false) }
            }
        }
    }

    @Test
    fun `A_bengali text added via Add Text round trips without question marks`() {
        val input = blankPdf("in.pdf")
        val output = File(dir, "addtext.pdf")
        EditEngine().apply(Request(input, output, listOf(Text(0, bengali, 72f, 700f, 18f))))

        val text = extractedText(output)
        assertThat(text).contains("বাংলা")
        assertThat(text).doesNotContain("?")
        assertThat(hasEmbeddedFont(output)).isTrue()
    }

    @Test
    fun `B_bengali watermark is embedded on every page`() {
        val input = blankPdf("wm_in.pdf", pages = 2)
        val output = File(dir, "wm.pdf")
        // Unrotated so the extracted reading order is deterministic: a watermark
        // is split into one text object per script run, and PDFTextStripper sorts
        // rotated text objects by position rather than by draw order.
        EditEngine().apply(
            Request(input, output, listOf(WatermarkText("বাংলা ওয়াটারমার্ক", fontSize = 40f, rotationDegrees = 0f)))
        )

        val text = extractedText(output)
        // Both pages carry the watermark.
        assertThat(text.split("বাংলা").size - 1).isAtLeast(2)
        assertThat(text).contains("ওয়াটারমার্ক")
        assertThat(text).doesNotContain("?")
    }

    @Test
    fun `B_rotated bengali watermark still writes real glyphs, never question marks`() {
        val input = blankPdf("wm45_in.pdf", pages = 1)
        val output = File(dir, "wm45.pdf")
        EditEngine().apply(Request(input, output, listOf(WatermarkText("বাংলা", fontSize = 40f))))

        // The font is embedded and no '?' substitution happened. Exact reading
        // order is not asserted because rotated runs are re-sorted by extractors.
        assertThat(hasEmbeddedFont(output)).isTrue()
        assertThat(extractedText(output)).doesNotContain("?")
    }

    @Test
    fun `C_bengali header and footer are embedded`() {
        val input = blankPdf("hf_in.pdf")
        val output = File(dir, "hf.pdf")
        EditEngine().apply(
            Request(input, output, listOf(HeaderFooter(header = "শিরোনাম", footer = "পাদচরণ", fontSize = 11f)))
        )
        val text = extractedText(output)
        assertThat(text).contains("শিরোনাম")
        assertThat(text).contains("পাদচরণ")
        assertThat(text).doesNotContain("?")
    }

    @Test
    fun `D_text to pdf preserves bengali with wrapping and embedded font`() {
        val output = File(dir, "textpdf.pdf")
        val result = UnicodePdfText.writePlainTextPdf(
            text = bengali + "\nSecond line: দ্বিতীয় পংক্তি",
            pageSize = PageSizeMm.A4,
            fontSize = 14f,
            output = output
        )
        assertThat(output.exists()).isTrue()
        assertThat(result.pageCount).isAtLeast(1)
        val text = extractedText(output)
        assertThat(text).contains("বাংলা")
        assertThat(text).contains("দ্বিতীয়")
        assertThat(text).doesNotContain("?")
        assertThat(hasEmbeddedFont(output)).isTrue()
    }

    @Test
    fun `E_arabic text is embedded without question marks`() {
        val input = blankPdf("ar_in.pdf")
        val output = File(dir, "ar.pdf")
        EditEngine().apply(Request(input, output, listOf(Text(0, arabic, 72f, 700f, 18f))))
        val text = extractedText(output)
        assertThat(text).contains("مرحبا")
        assertThat(text).doesNotContain("?")
    }

    @Test
    fun `F_mixed latin and bengali in one line both survive`() {
        val input = blankPdf("mix_in.pdf")
        val output = File(dir, "mix.pdf")
        EditEngine().apply(Request(input, output, listOf(Text(0, "Hello বাংলা World 123", 72f, 700f, 16f))))
        val text = extractedText(output)
        assertThat(text).contains("Hello")
        assertThat(text).contains("বাংলা")
        assertThat(text).contains("World")
        assertThat(text).doesNotContain("?")
    }

    @Test
    fun `G_pure latin text still uses the base-14 path and stays selectable`() {
        val input = blankPdf("lat_in.pdf")
        val output = File(dir, "lat.pdf")
        EditEngine().apply(Request(input, output, listOf(Text(0, "Plain ASCII text 123", 72f, 700f, 16f))))
        val text = extractedText(output)
        assertThat(text).contains("Plain ASCII text 123")
    }

    @Test
    fun `H_bookmark titles keep bengali instead of being sanitised to question marks`() {
        val input = blankPdf("bm_in.pdf", pages = 2)
        val output = File(dir, "bm.pdf")
        BookmarkEngine().writeBookmarks(
            input,
            output,
            listOf("বাংলা অধ্যায়" to 0, "Second chapter" to 1)
        )
        assertThat(BookmarkEngine().readBookmarks(output).map { it.first })
            .containsExactly("বাংলা অধ্যায়", "Second chapter").inOrder()
    }

    @Test
    fun `I_page number format with bengali numerals renders as text`() {
        val input = blankPdf("pn_in.pdf", pages = 3)
        val output = File(dir, "pn.pdf")
        EditEngine().apply(
            Request(input, output, listOf(EditOperation.PageNumbers(format = "পৃষ্ঠা %d / {total}")))
        )
        val text = extractedText(output)
        assertThat(text).contains("পৃষ্ঠা")
        assertThat(text).doesNotContain("?")
    }
}
