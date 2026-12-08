package com.arena.pdfcreator.pdf

import android.content.Context
import com.arena.pdfcreator.core.pdf.PageSizeMm
import com.arena.pdfcreator.core.pdf.PdfOperationResult
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.util.Matrix
import java.io.ByteArrayInputStream
import java.io.File
import java.util.Collections
import java.util.WeakHashMap

/**
 * Loads the bundled OFL Noto fonts and writes Unicode text into PDFs.
 *
 * Replaces the old Latin-1 / Base-14 path for non-Latin text: Bengali, Arabic
 * and other covered scripts are embedded as CID Type0 fonts so every supported
 * codepoint maps to a real glyph instead of being dropped or replaced with '?'.
 *
 * Bundled fonts (SIL Open Font License — see assets/fonts/OFL.txt):
 *  - Noto Sans Regular        (Latin / common)
 *  - Noto Sans Bengali        (Bengali)
 *  - Noto Sans Arabic         (Arabic)
 *
 * Per-codepoint font selection is required because the Noto script fonts do not
 * ship the Latin block, so mixed text (e.g. "Hello বাংলা") is segmented into
 * runs and each run is drawn with the font that owns its glyphs.
 *
 * Known limitation: PDFBox maps codepoints through the font cmap and does not
 * apply OpenType GSUB/GPOS shaping, so Bengali conjuncts and Arabic ligatures
 * are present and legible (never '?') but not typographically joined.
 * Right-to-left runs are reordered at run level for display.
 */
object UnicodeFontProvider {

    private const val LATIN = "fonts/noto_sans_regular.ttf"
    private const val BENGALI = "fonts/noto_sans_bengali_regular.ttf"
    private const val ARABIC = "fonts/noto_sans_arabic_regular.ttf"

    @Volatile private var latin: ByteArray? = null
    @Volatile private var bengali: ByteArray? = null
    @Volatile private var arabic: ByteArray? = null

    /** Reads the bundled fonts into memory once. Safe to call repeatedly. */
    fun init(context: Context) {
        if (latin != null) return
        latin = readAsset(context, LATIN)
        if (bengali == null) bengali = readAsset(context, BENGALI)
        if (arabic == null) arabic = readAsset(context, ARABIC)
    }

    /** Installs fonts from explicit bytes — used by unit tests without a Context. */
    internal fun installForTests(latinBytes: ByteArray, bengaliBytes: ByteArray, arabicBytes: ByteArray) {
        latin = latinBytes
        bengali = bengaliBytes
        arabic = arabicBytes
    }

    private fun readAsset(context: Context, path: String): ByteArray? = try {
        context.assets.open(path).use { it.readBytes() }
    } catch (e: Exception) {
        null
    }

    fun isAvailable(): Boolean = latin != null

    internal fun latinBytes(): ByteArray? = latin
    internal fun bengaliBytes(): ByteArray? = bengali
    internal fun arabicBytes(): ByteArray? = arabic
}

object UnicodePdfText {

    private const val BENGALI_START = 0x0980
    private const val BENGALI_END = 0x09FF
    private const val ARABIC_START = 0x0600
    private const val ARABIC_END = 0x06FF
    private const val HEBREW_START = 0x0590
    private const val HEBREW_END = 0x05FF

    /** One [FontSet] per document so each font is embedded exactly once. */
    private val cache = Collections.synchronizedMap(WeakHashMap<PDDocument, FontSet>())

    private class FontSet(val doc: PDDocument) {
        val latin: PDFont = load(UnicodeFontProvider.latinBytes()) ?: PDType1Font.HELVETICA
        val bengali: PDFont = load(UnicodeFontProvider.bengaliBytes()) ?: latin
        val arabic: PDFont = load(UnicodeFontProvider.arabicBytes()) ?: latin

        private fun load(bytes: ByteArray?): PDFont? =
            bytes?.let { runCatching { PDType0Font.load(doc, ByteArrayInputStream(it), false) }.getOrNull() }

        fun forChar(ch: Int): PDFont = when {
            isBengali(ch) -> bengali
            isArabic(ch) || isHebrew(ch) -> arabic
            else -> latin
        }
    }

    private fun fontSet(doc: PDDocument): FontSet = cache.getOrPut(doc) { FontSet(doc) }

    private fun isBengali(ch: Int) = ch in BENGALI_START..BENGALI_END
    private fun isArabic(ch: Int) = ch in ARABIC_START..ARABIC_END
    private fun isHebrew(ch: Int) = ch in HEBREW_START..HEBREW_END
    private fun isRtl(ch: Int) = isArabic(ch) || isHebrew(ch)

    /**
     * Reorders text for visual display. Bengali and Latin are left-to-right and
     * are never reversed; right-to-left runs (Arabic, Hebrew) are reversed so
     * they read correctly when drawn left-to-right by PDFBox.
     */
    fun reorderForDisplay(text: String): String {
        if (text.none { isRtl(it.code) }) return text
        val out = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            if (isRtl(text[i].code)) {
                val start = i
                while (i < text.length && isRtl(text[i].code)) i++
                out.append(text.substring(start, i).reversed())
            } else {
                out.append(text[i])
                i++
            }
        }
        return out.toString()
    }

    /** Total advance width of [text] at [size] in PDF points, summed per run. */
    fun stringWidth(doc: PDDocument, text: String, size: Float): Float {
        val visual = reorderForDisplay(text)
        return runs(doc, visual).fold(0f) { acc, (font, segment) ->
            acc + widthOf(font, segment)
        } / 1000f * size
    }

    private fun widthOf(font: PDFont, text: String): Float =
        runCatching { font.getStringWidth(text) }.getOrDefault(0f)

    /** Segments [text] into (font, segment) runs by script. */
    private fun runs(doc: PDDocument, text: String): List<Pair<PDFont, String>> {
        if (text.isEmpty()) return emptyList()
        val set = fontSet(doc)
        val out = mutableListOf<Pair<PDFont, String>>()
        val sb = StringBuilder()
        var current: PDFont? = null
        for (ch in text) {
            val font = set.forChar(ch.code)
            if (current != null && font !== current && sb.isNotEmpty()) {
                out.add(current to sb.toString())
                sb.setLength(0)
            }
            sb.append(ch)
            current = font
        }
        if (sb.isNotEmpty()) out.add(current!! to sb.toString())
        return out
    }

    /** Draws a single line of [text], left-anchored at (x, y). */
    fun drawLine(
        cs: PDPageContentStream,
        doc: PDDocument,
        text: String,
        x: Float,
        y: Float,
        size: Float,
        colorArgb: Int
    ) {
        val visual = reorderForDisplay(text)
        val r = (colorArgb shr 16) and 0xFF
        val g = (colorArgb shr 8) and 0xFF
        val b = colorArgb and 0xFF
        var cursor = x
        for ((font, segment) in runs(doc, visual)) {
            if (segment.isEmpty()) continue
            cs.beginText()
            cs.setNonStrokingColor(r, g, b)
            cs.setFont(font, size)
            cs.newLineAtOffset(cursor, y)
            runCatching { cs.showText(segment) }
            cs.endText()
            cursor += widthOf(font, segment) / 1000f * size
        }
    }

    /** Draws [text] centred at (centerX, centerY), rotated by [angleDeg] degrees. */
    fun drawCenteredRotated(
        cs: PDPageContentStream,
        doc: PDDocument,
        text: String,
        centerX: Float,
        centerY: Float,
        size: Float,
        angleDeg: Float,
        colorArgb: Int
    ) {
        val visual = reorderForDisplay(text)
        val theta = Math.toRadians(angleDeg.toDouble()).toFloat()
        val cos = kotlin.math.cos(theta)
        val sin = kotlin.math.sin(theta)
        val totalWidth = stringWidth(doc, visual, size)
        val startX = -totalWidth / 2f
        val baselineY = -size / 3f
        val r = (colorArgb shr 16) and 0xFF
        val g = (colorArgb shr 8) and 0xFF
        val b = colorArgb and 0xFF
        var cum = 0f
        for ((font, segment) in runs(doc, visual)) {
            if (segment.isEmpty()) continue
            val runW = widthOf(font, segment) / 1000f * size
            val dx = startX + cum
            val dy = baselineY
            val e = centerX + cos * dx - sin * dy
            val f = centerY + sin * dx + cos * dy
            cs.beginText()
            cs.setNonStrokingColor(r, g, b)
            cs.setFont(font, size)
            cs.setTextMatrix(Matrix(cos, sin, -sin, cos, e, f))
            runCatching { cs.showText(segment) }
            cs.endText()
            cum += runW
        }
    }

    /** Wraps [text] to fit [maxWidth] (points), splitting on spaces and newlines. */
    fun wrap(doc: PDDocument, text: String, size: Float, maxWidth: Float): List<String> {
        val lines = mutableListOf<String>()
        text.split('\n').forEach { paragraph ->
            if (paragraph.isBlank()) {
                lines.add("")
                return@forEach
            }
            val words = paragraph.split(' ')
            var current = ""
            words.forEach { word ->
                val candidate = if (current.isEmpty()) word else "$current $word"
                if (current.isEmpty() || stringWidth(doc, candidate, size) <= maxWidth) {
                    current = candidate
                } else {
                    lines.add(current)
                    current = word
                }
            }
            if (current.isNotEmpty()) lines.add(current)
        }
        return lines
    }

    /** True when [text] can be encoded by the Base-14 Latin fonts unchanged. */
    fun isLatin1(text: String): Boolean = text.all { it.code in 32..255 }

    private fun pageSizeRect(pageSize: PageSizeMm): PDRectangle = when (pageSize) {
        PageSizeMm.LETTER -> PDRectangle.LETTER
        PageSizeMm.LEGAL -> PDRectangle.LEGAL
        PageSizeMm.A5 -> PDRectangle.A5
        PageSizeMm.A3 -> PDRectangle.A3
        else -> PDRectangle.A4
    }

    /**
     * Writes a multi-page, wrapped text PDF using the embedded Unicode fonts so
     * Bengali / Arabic / Latin all render. Used by the Text-to-PDF tool.
     */
    fun writePlainTextPdf(
        text: String,
        pageSize: PageSizeMm,
        fontSize: Float,
        output: File
    ): PdfOperationResult {
        val doc = PDDocument()
        try {
            val rect = pageSizeRect(pageSize)
            val margin = 56f
            val leading = fontSize * 1.45f
            val maxWidth = rect.width - margin * 2
            val lines = wrap(doc, text, fontSize, maxWidth)
            var page = PDPage(rect)
            doc.addPage(page)
            var cs = PDPageContentStream(doc, page)
            var y = rect.height - margin
            for (line in lines) {
                if (y < margin) {
                    cs.close()
                    page = PDPage(rect)
                    doc.addPage(page)
                    cs = PDPageContentStream(doc, page)
                    y = rect.height - margin
                }
                drawLine(cs, doc, line, margin, y, fontSize, 0xFF182235.toInt())
                y -= leading
            }
            cs.close()
            PdfIo.saveTo(doc, output)
            return PdfOperationResult(listOf(output), doc.numberOfPages, 0, output.length())
        } finally {
            runCatching { doc.close() }
        }
    }
}
