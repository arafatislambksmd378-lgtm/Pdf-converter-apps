package com.arena.pdfcreator.core.pdf

import com.arena.pdfcreator.core.AppErrorCode
import com.arena.pdfcreator.core.CancellationToken
import com.arena.pdfcreator.core.ProgressListener
import java.io.File

/** Immutable description of a PDF document on disk. */
data class PdfInfo(
    val file: File,
    val pageCount: Int,
    val isEncrypted: Boolean,
    val title: String? = null,
    val author: String? = null,
    val subject: String? = null,
    val creator: String? = null,
    val producer: String? = null,
    val pdfVersion: String = "",
    val pageSizes: List<PageSizePt> = emptyList(),
    val fileSizeBytes: Long = 0L
) {
    val isReadable: Boolean get() = pageCount > 0 && !isEncrypted
}

data class PageSizePt(val width: Float, val height: Float) {
    val isLandscape: Boolean get() = width > height
    fun toPoints(size: com.arena.pdfcreator.core.pdf.PageSizeMm, orientation: Orientation): PageSizePt {
        val w = size.widthMm * POINTS_PER_MM
        val h = size.heightMm * POINTS_PER_MM
        return when (orientation) {
            Orientation.PORTRAIT -> PageSizePt(minOf(w, h), maxOf(w, h))
            Orientation.LANDSCAPE -> PageSizePt(maxOf(w, h), minOf(w, h))
            Orientation.AUTO -> this
        }
    }

    companion object {
        const val POINTS_PER_MM = 72f / 25.4f
        const val POINTS_PER_INCH = 72f
        fun mm(w: Float, h: Float) = PageSizePt(w * POINTS_PER_MM, h * POINTS_PER_MM)
        fun inch(w: Float, h: Float) = PageSizePt(w * POINTS_PER_INCH, h * POINTS_PER_INCH)
        val ZERO = PageSizePt(0f, 0f)
    }
}

enum class Orientation { PORTRAIT, LANDSCAPE, AUTO }

/** Standard page sizes in millimetres. */
enum class PageSizeMm(val widthMm: Float, val heightMm: Float, val label: String) {
    A0(841f, 1189f, "A0"),
    A1(594f, 841f, "A1"),
    A2(420f, 594f, "A2"),
    A3(297f, 420f, "A3"),
    A4(210f, 297f, "A4"),
    A5(148f, 210f, "A5"),
    A6(105f, 148f, "A6"),
    LETTER(215.9f, 279.4f, "Letter"),
    LEGAL(215.9f, 355.6f, "Legal"),
    TABLOID(279.4f, 431.8f, "Tabloid");

    companion object {
        fun fromLabel(label: String): PageSizeMm? = entries.firstOrNull { it.label.equals(label, true) }
    }
}

/** Result of a structural pdf operation. */
data class PdfOperationResult(
    val outputFiles: List<File>,
    val pageCount: Int,
    val originalSizeBytes: Long = 0,
    val outputSizeBytes: Long = 0,
    val warnings: List<AppErrorCode> = emptyList()
) {
    val primary: File get() = outputFiles.first()
}

/** Options shared by page selection workflows. */
data class PageRange(
    val start: Int,
    val end: Int
) {
    init {
        require(start >= 0) { "start must be >= 0" }
        require(end >= start) { "end must be >= start" }
    }

    /** Inclusive, 0 based indices. */
    fun indices(): IntRange = start..end
    fun count(): Int = end - start + 1

    companion object {
        /** Parses "1-3,5,8-9" into a sorted, de-duplicated list of 0 based indices. */
        fun parse(spec: String, pageCount: Int): List<Int> {
            if (spec.isBlank()) return emptyList()
            val out = LinkedHashSet<Int>()
            spec.split(',', ';').forEach { raw ->
                val token = raw.trim()
                if (token.isEmpty()) return@forEach
                if (token.contains('-')) {
                    val parts = token.split('-')
                    require(parts.size == 2) { "Invalid range: $token" }
                    val a = parts[0].trim().toIntOrNull() ?: throw IllegalArgumentException("Invalid range: $token")
                    val b = parts[1].trim().toIntOrNull() ?: throw IllegalArgumentException("Invalid range: $token")
                    val from = minOf(a, b)
                    val to = maxOf(a, b)
                    for (i in from..to) {
                        if (i in 1..pageCount) out.add(i - 1)
                    }
                } else {
                    val n = token.toIntOrNull() ?: throw IllegalArgumentException("Invalid page: $token")
                    if (n in 1..pageCount) out.add(n - 1)
                }
            }
            return out.sorted()
        }

        fun all(pageCount: Int): List<Int> = if (pageCount <= 0) emptyList() else (0 until pageCount).toList()
        fun odd(pageCount: Int): List<Int> = all(pageCount).filter { (it + 1) % 2 == 1 }
        fun even(pageCount: Int): List<Int> = all(pageCount).filter { (it + 1) % 2 == 0 }

        /** Splits [pageCount] pages into [parts] roughly equal chunks of indices. */
        fun equalParts(pageCount: Int, parts: Int): List<List<Int>> {
            if (parts <= 0 || pageCount <= 0) return emptyList()
            val per = pageCount / parts
            val remainder = pageCount % parts
            val out = mutableListOf<List<Int>>()
            var cursor = 0
            for (i in 0 until parts) {
                val size = per + if (i < remainder) 1 else 0
                if (size <= 0) continue
                out.add((cursor until cursor + size).toList())
                cursor += size
            }
            return out
        }

        fun chunks(pageCount: Int, chunkSize: Int): List<List<Int>> {
            if (chunkSize <= 0) return emptyList()
            return all(pageCount).chunked(chunkSize)
        }
    }
}

/** Progress aware engine contract. Every implementation is fully offline. */
interface PdfTool {
    val id: String
    suspend fun execute(
        progress: ProgressListener = ProgressListener { },
        cancellation: CancellationToken = CancellationToken()
    ): PdfOperationResult
}

/** Exposed page geometry, used by the editor overlay and preview renderer. */
data class PdfPageBox(
    val index: Int,
    val widthPt: Float,
    val heightPt: Float,
    val rotation: Int
) {
    val displayWidth: Float get() = if (rotation % 180 == 0) widthPt else heightPt
    val displayHeight: Float get() = if (rotation % 180 == 0) heightPt else widthPt
}
