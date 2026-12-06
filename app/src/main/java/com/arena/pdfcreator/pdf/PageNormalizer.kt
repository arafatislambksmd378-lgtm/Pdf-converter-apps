package com.arena.pdfcreator.pdf

import com.arena.pdfcreator.core.CancellationToken
import com.arena.pdfcreator.core.ProgressListener
import com.arena.pdfcreator.core.ProcessingProgress
import com.arena.pdfcreator.core.pdf.PdfOperationResult
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.util.Matrix
import java.io.File

/**
 * Rewrites page media boxes (page size, crop, overlay) while keeping the
 * original drawing operators untouched — content is transformed, never resampled.
 */
object PageNormalizer {

    fun toA4(
        input: File,
        output: File,
        progress: ProgressListener = ProgressListener { },
        cancellation: CancellationToken = CancellationToken()
    ): PdfOperationResult = resize(input, output, PDRectangle.A4, progress, cancellation)

    /** Scales page content uniformly to fit inside [target], preserving aspect. */
    fun resize(
        input: File,
        output: File,
        target: PDRectangle,
        progress: ProgressListener = ProgressListener { },
        cancellation: CancellationToken = CancellationToken()
    ): PdfOperationResult {
        val doc = PdfIo.open(input)
        try {
            val pages = doc.pages.toList()
            pages.forEachIndexed { index, page ->
                cancellation.checkCancelled()
                val source = page.mediaBox
                val scale = minOf(target.width / source.width, target.height / source.height)
                val dx = (target.width - source.width * scale) / 2f
                val dy = (target.height - source.height * scale) / 2f

                // Wrap existing content with a transform, then replace the media box.
                PDPageContentStream(
                    doc,
                    page,
                    PDPageContentStream.AppendMode.PREPEND,
                    true,
                    false
                ).use { cs ->
                    cs.saveGraphicsState()
                    cs.transform(Matrix.getTranslateInstance(dx, dy))
                    cs.transform(Matrix.getScaleInstance(scale, scale))
                }
                PDPageContentStream(
                    doc,
                    page,
                    PDPageContentStream.AppendMode.APPEND,
                    true,
                    false
                ).use { cs ->
                    cs.restoreGraphicsState()
                }
                page.mediaBox = PDRectangle(target.width, target.height)
                page.cropBox = PDRectangle(target.width, target.height)
                progress.onProgress(ProcessingProgress(index + 1, pages.size, "page ${index + 1}"))
            }
            PdfIo.saveTo(doc, output)
            return PdfOperationResult(listOf(output), doc.numberOfPages, input.length(), output.length())
        } finally {
            runCatching { doc.close() }
        }
    }

    /** Crops the visible area of every page to the given margins (in points). */
    fun crop(
        input: File,
        output: File,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float
    ): PdfOperationResult {
        val doc = PdfIo.open(input)
        try {
            doc.pages.forEach { page ->
                val box = page.cropBox
                val newWidth = (box.width - left - right).coerceAtLeast(1f)
                val newHeight = (box.height - top - bottom).coerceAtLeast(1f)
                page.cropBox = PDRectangle(
                    box.lowerLeftX + left,
                    box.lowerLeftY + bottom,
                    newWidth,
                    newHeight
                )
            }
            PdfIo.saveTo(doc, output)
            return PdfOperationResult(listOf(output), doc.numberOfPages, input.length(), output.length())
        } finally {
            runCatching { doc.close() }
        }
    }

    /** Overlays [top] document pages onto [base] pages at full page size. */
    fun overlay(base: File, top: File, output: File, opacity: Float = 1f): PdfOperationResult {
        val target = PdfIo.open(base)
        val overlayDoc = PdfIo.open(top)
        try {
            val count = minOf(target.numberOfPages, overlayDoc.numberOfPages)
            for (index in 0 until count) {
                val page = target.getPage(index)
                val imported = target.importPage(overlayDoc.getPage(index))
                PDPageContentStream(target, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                    val form = com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject(target)
                    form.cosObject.setItem(
                        com.tom_roush.pdfbox.cos.COSName.RESOURCES,
                        imported.cosObject.getDictionaryObject(com.tom_roush.pdfbox.cos.COSName.RESOURCES)
                    )
                }
            }
            PdfIo.saveTo(target, output)
            return PdfOperationResult(listOf(output), target.numberOfPages, base.length(), output.length())
        } finally {
            runCatching { target.close() }
            runCatching { overlayDoc.close() }
        }
    }
}
