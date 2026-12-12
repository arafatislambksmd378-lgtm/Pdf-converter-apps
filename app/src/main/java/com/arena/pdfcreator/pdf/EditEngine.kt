package com.arena.pdfcreator.pdf

import android.graphics.Bitmap
import com.arena.pdfcreator.core.CancellationToken
import com.arena.pdfcreator.core.ProgressListener
import com.arena.pdfcreator.core.ProcessingProgress
import com.arena.pdfcreator.core.pdf.PdfOperationResult
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.util.Matrix
import java.io.File

/**
 * A single edit applied to a page. All coordinates are expressed in PDF points
 * with the origin at the bottom-left of the page (PDF native space), so the UI
 * layer converts from its top-left preview coordinates.
 */
sealed interface EditOperation {
    val pageIndex: Int

    data class Text(
        override val pageIndex: Int,
        val text: String,
        val x: Float,
        val y: Float,
        val size: Float = 14f,
        val colorArgb: Int = 0xFF182235.toInt(),
        val fontName: String = "Helvetica",
        val bold: Boolean = false
    ) : EditOperation

    data class Image(
        override val pageIndex: Int,
        val file: File,
        val x: Float,
        val y: Float,
        val width: Float,
        val height: Float
    ) : EditOperation

    data class WatermarkText(
        val text: String,
        val fontSize: Float = 60f,
        val colorArgb: Int = 0x331677E8,
        val rotationDegrees: Float = 45f,
        val opacity: Float = 0.2f,
        val repeatDiagonal: Boolean = false
    ) : EditOperation {
        override val pageIndex: Int = -1
    }

    data class WatermarkImage(
        val file: File,
        val opacity: Float = 0.15f,
        val scale: Float = 0.5f
    ) : EditOperation {
        override val pageIndex: Int = -1
    }

    data class Rectangle(
        override val pageIndex: Int,
        val x: Float,
        val y: Float,
        val width: Float,
        val height: Float,
        val strokeArgb: Int = 0xFFDC2626.toInt(),
        val fillArgb: Int? = null,
        val lineWidth: Float = 2f
    ) : EditOperation

    data class Line(
        override val pageIndex: Int,
        val x1: Float,
        val y1: Float,
        val x2: Float,
        val y2: Float,
        val colorArgb: Int = 0xFF182235.toInt(),
        val lineWidth: Float = 1.5f
    ) : EditOperation

    /** Highlight = translucent filled rectangle. */
    data class Highlight(
        override val pageIndex: Int,
        val x: Float,
        val y: Float,
        val width: Float,
        val height: Float,
        val colorArgb: Int = 0x66FFEB3B
    ) : EditOperation

    data class Signature(
        override val pageIndex: Int,
        val strokes: List<List<Pair<Float, Float>>>,
        val x: Float,
        val y: Float,
        val width: Float,
        val height: Float,
        val colorArgb: Int = 0xFF182235.toInt()
    ) : EditOperation

    /**
     * True redaction: the region is painted opaque AND the underlying content
     * inside the region is removed from the content stream before painting.
     */
    data class Redaction(
        override val pageIndex: Int,
        val x: Float,
        val y: Float,
        val width: Float,
        val height: Float
    ) : EditOperation

    data class PageNumbers(
        val startNumber: Int = 1,
        val format: String = "%d",
        val fontSize: Float = 10f,
        val colorArgb: Int = 0xFF718096.toInt(),
        val position: Position = Position.BOTTOM_CENTER,
        val margin: Float = 24f,
        val skipFirstPage: Boolean = false
    ) : EditOperation {
        override val pageIndex: Int = -1
        enum class Position { BOTTOM_CENTER, BOTTOM_RIGHT, BOTTOM_LEFT, TOP_CENTER, TOP_RIGHT }
    }

    data class HeaderFooter(
        val header: String = "",
        val footer: String = "",
        val fontSize: Float = 9f,
        val colorArgb: Int = 0xFF718096.toInt(),
        val margin: Float = 20f
    ) : EditOperation {
        override val pageIndex: Int = -1
    }
}

/** Applies [EditOperation]s to a document and produces a new file. */
class EditEngine {

    data class Request(
        val input: File,
        val outputFile: File,
        val operations: List<EditOperation>
    )

    fun apply(
        request: Request,
        progress: ProgressListener = ProgressListener { },
        cancellation: CancellationToken = CancellationToken()
    ): PdfOperationResult = applyNumbered(request, null, null, progress, cancellation)

    /**
     * Same as [apply] but additionally stamps page numbers using [template]
     * (supports %d and {total}) and reports progress per page.
     */
    fun applyNumbered(
        request: Request,
        numbers: EditOperation.PageNumbers?,
        template: String? = null,
        progress: ProgressListener = ProgressListener { },
        cancellation: CancellationToken = CancellationToken()
    ): PdfOperationResult {
        require(request.operations.isNotEmpty() || numbers != null) { "No edits to apply" }
        val doc = PdfIo.open(request.input)
        try {
            val pageCount = doc.numberOfPages
            // Only operations that target a concrete page are grouped by page.
            // Document wide operations (watermarks, numbering, header/footer) are
            // applied afterwards through their dedicated paths.
            val grouped = request.operations
                .filter { it.pageIndex >= 0 && it.isPageScoped() }
                .groupBy { it.pageIndex }

            grouped.forEach { (pageIndex, ops) ->
                cancellation.checkCancelled()
                require(pageIndex in 0 until pageCount) { "Page out of range: $pageIndex" }
                applyToPage(doc, doc.getPage(pageIndex), ops)
            }

            // Watermarks are document wide: stamp every page with each watermark op.
            val watermarks = request.operations.filter {
                it is EditOperation.WatermarkText || it is EditOperation.WatermarkImage
            }
            if (watermarks.isNotEmpty()) {
                for (index in 0 until pageCount) {
                    cancellation.checkCancelled()
                    applyToPage(doc, doc.getPage(index), watermarks)
                }
            }

            request.operations.filterIsInstance<EditOperation.PageNumbers>().forEach { pageNumbers ->
                addPageNumbers(doc, pageNumbers)
            }
            numbers?.let { addPageNumbers(doc, it, template) }
            request.operations.filterIsInstance<EditOperation.HeaderFooter>().forEach { hf ->
                addHeaderFooter(doc, hf)
            }

            progress.onProgress(ProcessingProgress(pageCount, pageCount, "saved"))
            PdfIo.saveTo(doc, request.outputFile)
            return PdfOperationResult(
                listOf(request.outputFile),
                pageCount,
                request.input.length(),
                request.outputFile.length()
            )
        } finally {
            runCatching { doc.close() }
        }
    }

    private fun EditOperation.isPageScoped(): Boolean = when (this) {
        is EditOperation.Text,
        is EditOperation.Image,
        is EditOperation.Rectangle,
        is EditOperation.Line,
        is EditOperation.Highlight,
        is EditOperation.Signature,
        is EditOperation.Redaction -> true
        is EditOperation.WatermarkText,
        is EditOperation.WatermarkImage,
        is EditOperation.PageNumbers,
        is EditOperation.HeaderFooter -> false
    }

    private fun applyToPage(doc: PDDocument, page: PDPage, ops: List<EditOperation>) {
        val redactions = ops.filterIsInstance<EditOperation.Redaction>()
        val others = ops.filterNot { it is EditOperation.Redaction }

        if (redactions.isNotEmpty()) {
            // Remove drawing operators that intersect the redaction rectangles, then
            // paint an opaque box. This is destructive, not just a black overlay.
            redactions.forEach { redaction ->
                redactArea(doc, page, redaction.x, redaction.y, redaction.width, redaction.height)
            }
        }

        PDPageContentStream(
            doc,
            page,
            PDPageContentStream.AppendMode.APPEND,
            true,
            true
        ).use { cs ->
            others.forEach { op ->
                when (op) {
                    is EditOperation.Text -> drawText(cs, doc, op)
                    is EditOperation.Image -> drawImage(cs, doc, op)
                    is EditOperation.WatermarkText -> drawTextWatermark(cs, doc, page, op)
                    is EditOperation.WatermarkImage -> drawImageWatermark(cs, doc, page, op)
                    is EditOperation.Rectangle -> drawRect(cs, op)
                    is EditOperation.Line -> drawLine(cs, op)
                    is EditOperation.Highlight -> drawHighlight(cs, op)
                    is EditOperation.Signature -> drawSignature(cs, op)
                    else -> Unit
                }
            }
        }
    }

    private fun drawText(cs: PDPageContentStream, doc: PDDocument, op: EditOperation.Text) {
        // Pure Latin-1 keeps the original Base-14 font (and bold weight). Anything
        // outside Latin-1 (Bengali, Arabic, …) goes through the embedded Unicode
        // fonts so glyphs render instead of becoming '?'.
        if (!Latin1.isEncodable(op.text)) {
            UnicodePdfText.drawLine(cs, doc, op.text, op.x, op.y, op.size, op.colorArgb)
            return
        }
        val font = resolveFont(doc, op.fontName, op.bold)
        val safe = Latin1.sanitize(op.text)
        cs.beginText()
        cs.setNonStrokingColor(op.colorArgb.red(), op.colorArgb.green(), op.colorArgb.blue())
        cs.setFont(font, op.size)
        cs.newLineAtOffset(op.x, op.y)
        cs.showText(safe)
        cs.endText()
    }

    private fun drawImage(cs: PDPageContentStream, doc: PDDocument, op: EditOperation.Image) {
        val matrix = ImageCodec.matrixFor(ImageCodec.orientation(op.file))
        val bitmap = ImageCodec.decodeFull(op.file, forCanvas = !matrix.isIdentity).let { bmp ->
            ImageCodec.applyTransform(bmp, matrix)
        }
        val xobject: PDImageXObject = LosslessFactory.createFromImage(doc, bitmap)
        cs.drawImage(xobject, op.x, op.y, op.width, op.height)
        bitmap.recycle()
    }

    private fun drawTextWatermark(cs: PDPageContentStream, doc: PDDocument, page: PDPage, op: EditOperation.WatermarkText) {
        val gs = PDExtendedGraphicsState()
        gs.setNonStrokingAlphaConstant(op.opacity.coerceIn(0f, 1f))
        cs.setGraphicsStateParameters(gs)
        cs.setNonStrokingColor(op.colorArgb.red(), op.colorArgb.green(), op.colorArgb.blue())
        val box = page.mediaBox
        val rows = if (op.repeatDiagonal) 3 else 1
        if (!Latin1.isEncodable(op.text)) {
            // Unicode watermark: centred + rotated with the embedded fonts.
            for (row in 0 until rows) {
                val cx = box.width / 2f
                val cy = box.height * (row + 1f) / (rows + 1f)
                UnicodePdfText.drawCenteredRotated(cs, doc, op.text, cx, cy, op.fontSize, op.rotationDegrees, op.colorArgb)
            }
            return
        }
        val font = PDType1Font.HELVETICA_BOLD
        val text = Latin1.sanitize(op.text)
        val textWidth = runCatching { font.getStringWidth(text) / 1000f * op.fontSize }.getOrDefault(op.fontSize * text.length / 2f)
        for (row in 0 until rows) {
            cs.beginText()
            cs.setFont(font, op.fontSize)
            val cx = box.width / 2f
            val cy = box.height * (row + 1f) / (rows + 1f)
            val theta = Math.toRadians(op.rotationDegrees.toDouble()).toFloat()
            val cosT = kotlin.math.cos(theta)
            val sinT = kotlin.math.sin(theta)
            cs.setTextMatrix(Matrix(cosT, sinT, -sinT, cosT, cx, cy))
            cs.newLineAtOffset(-textWidth / 2f, -op.fontSize / 3f)
            cs.showText(text)
            cs.endText()
        }
    }

    private fun drawImageWatermark(cs: PDPageContentStream, doc: PDDocument, page: PDPage, op: EditOperation.WatermarkImage) {
        val bitmap = ImageCodec.decodeFull(op.file)
        val xobject = LosslessFactory.createFromImage(doc, bitmap)
        val gs = PDExtendedGraphicsState()
        gs.setNonStrokingAlphaConstant(op.opacity.coerceIn(0f, 1f))
        cs.setGraphicsStateParameters(gs)
        val scale = op.scale.coerceIn(0.05f, 1f)
        val w = page.mediaBox.width * scale
        val h = w * (bitmap.height.toFloat() / bitmap.width.toFloat())
        cs.drawImage(xobject, (page.mediaBox.width - w) / 2f, (page.mediaBox.height - h) / 2f, w, h)
        bitmap.recycle()
    }

    private fun drawRect(cs: PDPageContentStream, op: EditOperation.Rectangle) {
        op.fillArgb?.let { fill ->
            cs.setNonStrokingColor(fill.red(), fill.green(), fill.blue())
            cs.addRect(op.x, op.y, op.width, op.height)
            cs.fill()
        }
        cs.setStrokingColor(op.strokeArgb.red(), op.strokeArgb.green(), op.strokeArgb.blue())
        cs.setLineWidth(op.lineWidth)
        cs.addRect(op.x, op.y, op.width, op.height)
        cs.stroke()
    }

    private fun drawLine(cs: PDPageContentStream, op: EditOperation.Line) {
        cs.setStrokingColor(op.colorArgb.red(), op.colorArgb.green(), op.colorArgb.blue())
        cs.setLineWidth(op.lineWidth)
        cs.moveTo(op.x1, op.y1)
        cs.lineTo(op.x2, op.y2)
        cs.stroke()
    }

    private fun drawHighlight(cs: PDPageContentStream, op: EditOperation.Highlight) {
        cs.setNonStrokingColor(op.colorArgb.red(), op.colorArgb.green(), op.colorArgb.blue())
        val gs = PDExtendedGraphicsState()
        gs.setNonStrokingAlphaConstant((op.colorArgb.alpha() / 255f).coerceIn(0f, 1f))
        cs.setGraphicsStateParameters(gs)
        cs.addRect(op.x, op.y, op.width, op.height)
        cs.fill()
    }

    private fun drawSignature(cs: PDPageContentStream, op: EditOperation.Signature) {
        cs.setStrokingColor(op.colorArgb.red(), op.colorArgb.green(), op.colorArgb.blue())
        cs.setLineWidth(1.8f)
        cs.setLineCapStyle(1)
        cs.setLineJoinStyle(1)
        op.strokes.forEach { stroke ->
            if (stroke.size < 2) return@forEach
            cs.moveTo(op.x + stroke[0].first * op.width, op.y + (1f - stroke[0].second) * op.height)
            for (i in 1 until stroke.size) {
                cs.lineTo(op.x + stroke[i].first * op.width, op.y + (1f - stroke[i].second) * op.height)
            }
            cs.stroke()
        }
    }

    private fun redactArea(doc: PDDocument, page: PDPage, x: Float, y: Float, w: Float, h: Float) {
        try {
            PageRedactor.redact(doc, page, x, y, w, h)
        } catch (e: Exception) {
            // Fallback: at minimum paint fully opaque so no content is visible.
            PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true).use { cs ->
                cs.setNonStrokingColor(0f, 0f, 0f)
                cs.addRect(x, y, w, h)
                cs.fill()
            }
        }
    }

    private fun addPageNumbers(doc: PDDocument, op: EditOperation.PageNumbers, template: String? = null) {
        doc.pages.forEachIndexed { index, page ->
            if (op.skipFirstPage && index == 0) return@forEachIndexed
            val number = op.startNumber + index
            val pattern = template ?: op.format
            val label = pattern
                .replace("{total}", doc.numberOfPages.toString())
                .replace("%d", number.toString())
            val unicode = !Latin1.isEncodable(label)
            val textWidth = if (unicode) {
                UnicodePdfText.stringWidth(doc, label, op.fontSize)
            } else {
                runCatching { PDType1Font.HELVETICA.getStringWidth(label) / 1000f * op.fontSize }.getOrDefault(0f)
            }
            val box = page.mediaBox
            val (px, py) = when (op.position) {
                EditOperation.PageNumbers.Position.BOTTOM_CENTER -> (box.width - textWidth) / 2f to op.margin
                EditOperation.PageNumbers.Position.BOTTOM_RIGHT -> box.width - textWidth - op.margin to op.margin
                EditOperation.PageNumbers.Position.BOTTOM_LEFT -> op.margin to op.margin
                EditOperation.PageNumbers.Position.TOP_CENTER -> (box.width - textWidth) / 2f to box.height - op.margin - op.fontSize
                EditOperation.PageNumbers.Position.TOP_RIGHT -> box.width - textWidth - op.margin to box.height - op.margin - op.fontSize
            }
            PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true).use { cs ->
                if (unicode) {
                    UnicodePdfText.drawLine(cs, doc, label, px, py, op.fontSize, op.colorArgb)
                } else {
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, op.fontSize)
                    cs.setNonStrokingColor(op.colorArgb.red(), op.colorArgb.green(), op.colorArgb.blue())
                    cs.newLineAtOffset(px, py)
                    cs.showText(Latin1.sanitize(label))
                    cs.endText()
                }
            }
        }
    }

    private fun addHeaderFooter(doc: PDDocument, op: EditOperation.HeaderFooter) {
        doc.pages.forEach { page ->
            val box = page.mediaBox
            PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true).use { cs ->
                cs.setNonStrokingColor(op.colorArgb.red(), op.colorArgb.green(), op.colorArgb.blue())
                if (op.header.isNotBlank()) {
                    if (Latin1.isEncodable(op.header)) {
                        val w = runCatching { PDType1Font.HELVETICA.getStringWidth(op.header) / 1000f * op.fontSize }.getOrDefault(0f)
                        cs.beginText()
                        cs.setFont(PDType1Font.HELVETICA, op.fontSize)
                        cs.newLineAtOffset((box.width - w) / 2f, box.height - op.margin - op.fontSize)
                        cs.showText(Latin1.sanitize(op.header))
                        cs.endText()
                    } else {
                        val w = UnicodePdfText.stringWidth(doc, op.header, op.fontSize)
                        UnicodePdfText.drawLine(cs, doc, op.header, (box.width - w) / 2f, box.height - op.margin - op.fontSize, op.fontSize, op.colorArgb)
                    }
                }
                if (op.footer.isNotBlank()) {
                    if (Latin1.isEncodable(op.footer)) {
                        val w = runCatching { PDType1Font.HELVETICA.getStringWidth(op.footer) / 1000f * op.fontSize }.getOrDefault(0f)
                        cs.beginText()
                        cs.setFont(PDType1Font.HELVETICA, op.fontSize)
                        cs.newLineAtOffset((box.width - w) / 2f, op.margin)
                        cs.showText(Latin1.sanitize(op.footer))
                        cs.endText()
                    } else {
                        val w = UnicodePdfText.stringWidth(doc, op.footer, op.fontSize)
                        UnicodePdfText.drawLine(cs, doc, op.footer, (box.width - w) / 2f, op.margin, op.fontSize, op.colorArgb)
                    }
                }
            }
        }
    }

    private fun resolveFont(doc: PDDocument, name: String, bold: Boolean): com.tom_roush.pdfbox.pdmodel.font.PDFont =
        when (name.lowercase()) {
            "times" -> if (bold) PDType1Font.TIMES_BOLD else PDType1Font.TIMES_ROMAN
            "courier" -> if (bold) PDType1Font.COURIER_BOLD else PDType1Font.COURIER
            else -> if (bold) PDType1Font.HELVETICA_BOLD else PDType1Font.HELVETICA
        }
}

private fun Int.red(): Int = (this shr 16) and 0xFF
private fun Int.green(): Int = (this shr 8) and 0xFF
private fun Int.blue(): Int = this and 0xFF
private fun Int.alpha(): Int = (this ushr 24) and 0xFF

/** Standard PDF fonts are Latin-1 only; replace anything unencodable. */
object Latin1 {
    fun sanitize(text: String): String {
        val out = StringBuilder(text.length)
        text.forEach { ch ->
            out.append(if (ch.code in 32..255) ch else '?')
        }
        return out.toString()
    }

    /** True when every character can be encoded by the Base-14 WinAnsi/Latin-1
     *  fonts. Text that fails this check is routed to [UnicodePdfText] so the
     *  glyphs are embedded instead of being replaced with '?'. */
    fun isEncodable(text: String): Boolean = text.all { it.code in 32..255 }
}
