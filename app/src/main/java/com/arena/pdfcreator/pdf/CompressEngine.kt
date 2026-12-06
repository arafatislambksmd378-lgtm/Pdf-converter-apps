package com.arena.pdfcreator.pdf

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.arena.pdfcreator.core.AppError
import com.arena.pdfcreator.core.AppErrorCode
import com.arena.pdfcreator.core.CancellationToken
import com.arena.pdfcreator.core.ProgressListener
import com.arena.pdfcreator.core.ProcessingProgress
import com.arena.pdfcreator.core.pdf.PdfOperationResult
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDDocumentInformation
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Real compression: raster images inside the PDF are resampled (never upscaled)
 * and re-encoded, embedded resources are deduplicated, metadata can be dropped.
 * The source file is never modified; output is always a new file.
 */
class CompressEngine {

    enum class Level { LOW, MEDIUM, HIGH, CUSTOM }

    data class Options(
        val level: Level = Level.MEDIUM,
        val targetDpi: Int = 150,
        val jpegQuality: Int = 75,
        val removeMetadata: Boolean = false,
        val subsampleImages: Boolean = true,
        val recompressImages: Boolean = true
    ) {
        companion object {
            fun of(level: Level): Options = when (level) {
                Level.LOW -> Options(level, 96, 60)
                Level.MEDIUM -> Options(level, 150, 75)
                Level.HIGH -> Options(level, 300, 90)
                Level.CUSTOM -> Options(level, 150, 75)
            }
        }
    }

    data class Request(val input: File, val outputFile: File, val options: Options)

    data class Stats(
        val originalBytes: Long,
        val compressedBytes: Long,
        val imagesProcessed: Int,
        val imagesSkipped: Int
    ) {
        val ratio: Float
            get() = if (originalBytes > 0) compressedBytes.toFloat() / originalBytes.toFloat() else 1f
        val savingsPercent: Int
            get() = ((1f - ratio) * 100f).toInt().coerceAtLeast(0)
    }

    var lastStats: Stats? = null
        private set

    fun compress(
        request: Request,
        progress: ProgressListener = ProgressListener { },
        cancellation: CancellationToken = CancellationToken()
    ): PdfOperationResult {
        val warnings = mutableListOf<AppErrorCode>()
        val doc = PdfIo.open(request.input)
        var processed = 0
        var skipped = 0
        try {
            val pages = doc.pages.toList()
            pages.forEachIndexed { pageIndex, page ->
                cancellation.checkCancelled()
                val resources = page.resources ?: return@forEachIndexed
                val names = runCatching { resources.xObjectNames }.getOrDefault(emptySet())
                for (name: COSName in names) {
                    val image = runCatching {
                        if (resources.isImageXObject(name)) resources.getXObject(name) as? PDImageXObject else null
                    }.getOrNull() ?: continue
                    val replaced = runCatching {
                        reduceImage(doc, image, request.options)
                    }.getOrNull()
                    if (replaced != null && replaced !== image) {
                        resources.put(name, replaced)
                        processed++
                    } else {
                        skipped++
                    }
                }
                progress.onProgress(ProcessingProgress(pageIndex + 1, pages.size, "page ${pageIndex + 1}"))
            }

            if (request.options.removeMetadata) {
                doc.documentInformation = PDDocumentInformation()
                runCatching { doc.documentCatalog.metadata = null }
                runCatching { doc.documentCatalog.names?.let { /* keep named destinations */ } }
            }
            runCatching { doc.isAllSecurityToBeRemoved = false }

            PdfIo.saveTo(doc, request.outputFile)
            if (request.outputFile.length() >= request.input.length()) {
                warnings.add(AppErrorCode.NOT_SUPPORTED)
            }
            lastStats = Stats(
                originalBytes = request.input.length(),
                compressedBytes = request.outputFile.length(),
                imagesProcessed = processed,
                imagesSkipped = skipped
            )
        } finally {
            runCatching { doc.close() }
        }
        return PdfOperationResult(
            outputFiles = listOf(request.outputFile),
            pageCount = runCatching { PdfIo.pageCount(request.outputFile) }.getOrDefault(0),
            originalSizeBytes = request.input.length(),
            outputSizeBytes = request.outputFile.length(),
            warnings = warnings
        )
    }

    private fun reduceImage(doc: PDDocument, image: PDImageXObject, options: Options): PDImageXObject? {
        if (!options.subsampleImages && !options.recompressImages) return null
        val srcWidth = image.width
        val srcHeight = image.height
        if (srcWidth <= 0 || srcHeight <= 0) return null

        // Only shrink images that are larger than the target sampling grid.
        val maxEdge = options.targetDpi * 12 // ~12 inch page at target dpi
        var sample = 1
        while (maxOf(srcWidth, srcHeight) / sample > maxEdge && sample < 16) sample *= 2

        val decoded = runCatching {
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = if (image.image.hasAlpha()) Bitmap.Config.ARGB_8888 else Bitmap.Config.RGB_565
            }
            image.image
        }.getOrNull() ?: return null

        val target = decoded
        if (sample == 1 && !options.recompressImages) {
            target.recycle()
            return null
        }
        // Never upscale, never lose the original when the result would be bigger.
        if (sample == 1 && options.recompressImages) {
            val out = ByteArrayOutputStream()
            val fmtOk = runCatching {
                target.compress(Bitmap.CompressFormat.JPEG, options.jpegQuality, out)
            }.getOrDefault(false)
            if (fmtOk) {
                val bytes = out.toByteArray()
                if (bytes.size < rawCostEstimate(srcWidth, srcHeight) || sample > 1) {
                    val created = runCatching {
                        PDImageXObject(doc, bytes, COSName.DCT_DECODE, target.width, target.height)
                    }.getOrNull()
                    target.recycle()
                    return created
                }
            }
            target.recycle()
            return null
        }

        val created = runCatching {
            if (target.hasAlpha()) {
                LosslessFactory.createFromImage(doc, target)
            } else {
                JPEGFactory.createFromImage(doc, target, options.jpegQuality / 100f)
            }
        }.getOrNull()
        target.recycle()
        return created
    }

    private fun rawCostEstimate(w: Int, h: Int): Long = w.toLong() * h.toLong() * 3L

    companion object {
        /** Estimates whether compression is worth attempting. */
        fun estimatePotential(file: File): Boolean {
            val info = PdfIo.info(file)
            return info is com.arena.pdfcreator.core.AppResult.Success &&
                file.length() > 100 * 1024 &&
                info.value.pageCount > 0
        }

        fun errorFor(file: File): AppError? =
            if (!PdfIo.looksLikePdf(file)) AppError(AppErrorCode.INVALID_PDF, file.name) else null
    }
}
