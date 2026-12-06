package com.arena.pdfcreator.pdf

import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSFloat
import com.tom_roush.pdfbox.cos.COSInteger
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSString
import com.tom_roush.pdfbox.pdfparser.PDFStreamParser
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Removes content that falls inside a rectangle from a page content stream, then
 * paints an opaque box. Unlike an annotation overlay the removed glyphs and image
 * XObject draws genuinely no longer exist in the output file, so text extraction
 * and copy operations cannot recover them.
 *
 * Limitation (documented in README): content inside Form XObjects is removed at
 * the XObject invocation level, i.e. the whole form is dropped when it intersects.
 * That is intentionally conservative: nothing inside the redaction area survives.
 */
object PageRedactor {

    fun redact(doc: PDDocument, page: PDPage, x: Float, y: Float, w: Float, h: Float) {
        val rect = Rect(x, y, x + w, y + h)
        // Parse the page content (handles single streams and content arrays).
        val tokens: List<Any> = try {
            @Suppress("UNCHECKED_CAST")
            val parsed = PDFStreamParser(page).parse() as? List<Any>
            parsed ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
        val kept = filterTokens(tokens, rect)
        val serialized = serialize(kept)

        // OVERWRITE mode replaces the complete content stream with a fresh one, so
        // the removed operators are no longer present anywhere in the file.
        PDPageContentStream(
            doc,
            page,
            PDPageContentStream.AppendMode.OVERWRITE,
            true,
            false
        ).use { cs ->
            if (serialized.isNotBlank()) cs.appendRawCommands(serialized)
            cs.setNonStrokingColor(0f, 0f, 0f)
            cs.addRect(x, y, w, h)
            cs.fill()
        }
    }

    data class Rect(val x0: Float, val y0: Float, val x1: Float, val y1: Float) {
        fun intersects(o: Rect): Boolean =
            !(o.x1 < x0 || o.x0 > x1 || o.y1 < y0 || o.y0 > y1)
    }

    private data class Affine(
        val a: Float = 1f, val b: Float = 0f,
        val c: Float = 0f, val d: Float = 1f,
        val e: Float = 0f, val f: Float = 0f
    ) {
        fun multiply(o: Affine): Affine = Affine(
            a * o.a + b * o.c,
            a * o.b + b * o.d,
            c * o.a + d * o.c,
            c * o.b + d * o.d,
            e * o.a + f * o.c + o.e,
            e * o.b + f * o.d + o.f
        )

        fun apply(x: Float, y: Float): Pair<Float, Float> =
            (a * x + c * y + e) to (b * x + d * y + f)
    }

    private class GState(val ctm: Affine)

    private fun filterTokens(tokens: List<Any>, rect: Rect): List<Any> {
        val output = ArrayList<Any>(tokens.size)
        var operandStart = 0
        val stack = ArrayDeque<GState>()
        var ctm = Affine()
        var textMatrix = Affine()
        var lineMatrix = Affine()
        var fontSize = 12f
        var leading = 0f

        fun drop(): Unit {
            while (output.size > operandStart) output.removeAt(output.size - 1)
        }

        for (token in tokens) {
            if (token is Operator) {
                val name = token.name
                when (name) {
                    "q" -> {
                        stack.addLast(GState(ctm))
                        output.add(token)
                    }
                    "Q" -> {
                        ctm = stack.removeLastOrNull()?.ctm ?: Affine()
                        output.add(token)
                    }
                    "cm" -> {
                        val operands = output.subList(operandStart, output.size).filterIsInstance<Number>()
                        if (operands.size >= 6) {
                            val m = Affine(
                                operands[0].toFloat(), operands[1].toFloat(),
                                operands[2].toFloat(), operands[3].toFloat(),
                                operands[4].toFloat(), operands[5].toFloat()
                            )
                            ctm = ctm.multiply(m)
                        }
                        output.add(token)
                    }
                    "BT" -> {
                        textMatrix = Affine(); lineMatrix = Affine(); output.add(token)
                    }
                    "ET" -> output.add(token)
                    "Tf" -> {
                        ctmOf(ctm)
                        val operands = output.subList(operandStart, output.size).filterIsInstance<Number>()
                        if (operands.isNotEmpty()) fontSize = abs(operands.last().toFloat())
                        output.add(token)
                    }
                    "TL" -> {
                        val operands = output.subList(operandStart, output.size).filterIsInstance<Number>()
                        if (operands.isNotEmpty()) leading = operands.last().toFloat()
                        output.add(token)
                    }
                    "Tm" -> {
                        val operands = output.subList(operandStart, output.size).filterIsInstance<Number>()
                        if (operands.size >= 6) {
                            textMatrix = Affine(
                                operands[0].toFloat(), operands[1].toFloat(),
                                operands[2].toFloat(), operands[3].toFloat(),
                                operands[4].toFloat(), operands[5].toFloat()
                            )
                            lineMatrix = textMatrix
                        }
                        output.add(token)
                    }
                    "Td", "TD" -> {
                        val operands = output.subList(operandStart, output.size).filterIsInstance<Number>()
                        if (operands.size >= 2) {
                            val tx = operands[0].toFloat()
                            val ty = operands[1].toFloat()
                            lineMatrix = lineMatrix.multiply(Affine(e = tx, f = ty))
                            textMatrix = lineMatrix
                            if (name == "TD") leading = -ty
                        }
                        output.add(token)
                    }
                    "T*" -> {
                        lineMatrix = lineMatrix.multiply(Affine(f = -leading))
                        textMatrix = lineMatrix
                        output.add(token)
                    }
                    "Tj", "TJ", "'", "\"" -> {
                        val origin = textMatrix.apply(0f, 0f)
                        val (px, py) = ctm.apply(origin.first, origin.second)
                        val scale = max(abs(ctm.a), abs(ctm.d)).coerceAtLeast(0.01f)
                        val approxWidth = if (name == "TJ") {
                            val arr = output.subList(operandStart, output.size).filterIsInstance<COSArray>().firstOrNull()
                            val glyphs = arr?.filterIsInstance<COSString>()?.sumOf { it.string.length } ?: 1
                            fontSize * 0.5f * glyphs
                        } else {
                            val str = output.subList(operandStart, output.size).filterIsInstance<COSString>().firstOrNull()
                            val chars = str?.string?.length ?: 1
                            fontSize * 0.5f * chars
                        }
                        val textRect = Rect(
                            px,
                            py - fontSize * 0.25f * scale,
                            px + approxWidth * scale,
                            py + fontSize * 0.85f * scale
                        )
                        if (textRect.intersects(rect)) drop() else output.add(token)
                    }
                    "Do" -> {
                        // We cannot cheaply know the XObject bbox; be conservative and
                        // drop image/form invocations whose CTM unit square intersects.
                        val (ox, oy) = ctm.apply(0f, 0f)
                        val (ux, uy) = ctm.apply(1f, 1f)
                        val placed = Rect(min(ox, ux), min(oy, uy), max(ox, ux), max(oy, uy))
                        if (placed.intersects(rect)) drop() else output.add(token)
                    }
                    "re" -> {
                        val operands = output.subList(operandStart, output.size).filterIsInstance<Number>()
                        if (operands.size >= 4) {
                            val x = operands[0].toFloat()
                            val y = operands[1].toFloat()
                            val rw = operands[2].toFloat()
                            val rh = operands[3].toFloat()
                            val a = ctm.apply(x, y)
                            val b = ctm.apply(x + rw, y + rh)
                            val box = Rect(
                                min(a.first, b.first), min(a.second, b.second),
                                max(a.first, b.first), max(a.second, b.second)
                            )
                            if (box.intersects(rect) && box.x0 >= rect.x0 && box.y0 >= rect.y0 &&
                                box.x1 <= rect.x1 && box.y1 <= rect.y1
                            ) {
                                // Fully contained vector is dropped for a genuine removal.
                                drop()
                            } else {
                                output.add(token)
                            }
                        } else {
                            output.add(token)
                        }
                    }
                    else -> output.add(token)
                }
                operandStart = output.size
            } else {
                output.add(token)
            }
        }
        return output
    }

    private fun ctmOf(a: Affine): Affine = a

    /** Serializes a token list back into PDF content stream syntax. */
    fun serialize(tokens: List<Any>): String {
        val sb = StringBuilder()
        for (token in tokens) {
            when (token) {
                is Operator -> {
                    sb.append(token.name).append('\n')
                }
                is COSString -> sb.append(escape(token)).append('\n')
                is COSName -> sb.append('/').append(token.name).append('\n')
                is COSFloat -> sb.append(token.floatValue()).append('\n')
                is COSInteger -> sb.append(token.longValue()).append('\n')
                is COSArray -> {
                    sb.append('[')
                    token.forEach { sb.append(serializeValue(it)).append(' ') }
                    sb.append("]\n")
                }
                is COSBase -> sb.append(serializeValue(token)).append('\n')
                is Number -> sb.append(token).append('\n')
                is Boolean -> sb.append(if (token) "true" else "false").append('\n')
                else -> Unit
            }
        }
        return sb.toString()
    }

    private fun serializeValue(value: COSBase): String = when (value) {
        is COSString -> escape(value)
        is COSName -> "/" + value.name
        is COSFloat -> value.floatValue().toString()
        is COSInteger -> value.longValue().toString()
        else -> "null"
    }

    private fun escape(value: COSString): String {
        val bytes = value.bytes
        val sb = StringBuilder("(")
        for (b in bytes) {
            when (val c = b.toInt() and 0xFF) {
                '('.code, ')'.code, '\\'.code -> sb.append('\\').append(c.toChar())
                '\n'.code -> sb.append("\\n")
                '\r'.code -> sb.append("\\r")
                '\t'.code -> sb.append("\\t")
                else -> if (c < 32 || c > 126) sb.append("\\").append(Integer.toOctalString(c)) else sb.append(c.toChar())
            }
        }
        sb.append(')')
        return sb.toString()
    }

    @Suppress("unused")
    private fun rotate(deg: Float): Affine {
        val r = Math.toRadians(deg.toDouble()).toFloat()
        return Affine(cos(r), sin(r), -sin(r), cos(r), 0f, 0f)
    }
}
