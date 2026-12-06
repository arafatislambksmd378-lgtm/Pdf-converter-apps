package com.arena.pdfcreator.pdf

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.arena.pdfcreator.core.CancellationToken
import com.arena.pdfcreator.core.ProgressListener
import com.arena.pdfcreator.core.ProcessingProgress
import com.arena.pdfcreator.core.pdf.PageRange
import com.arena.pdfcreator.core.pdf.PdfOperationResult
import java.io.File
import java.io.FileOutputStream

/** Renders PDF pages to raster images with the platform PdfRenderer. */
class PdfToImagesEngine {

    enum class Format(val extension: String, val mime: String) {
        JPG("jpg", "image/jpeg"),
        PNG("png", "image/png"),
        WEBP("webp", "image/webp")
    }

    data class Request(
        val input: File,
        val outputDir: File,
        val format: Format = Format.JPG,
        val dpi: Int = 150,
        val quality: Int = 90,
        val pages: List<Int> = emptyList(),
        val baseName: String = ""
    )

    fun convert(
        request: Request,
        progress: ProgressListener = ProgressListener { },
        cancellation: CancellationToken = CancellationToken()
    ): PdfOperationResult {
        val pfd = ParcelFileDescriptor.open(request.input, ParcelFileDescriptor.MODE_READ_ONLY)
        val outputs = mutableListOf<File>()
        try {
            PdfRenderer(pfd).use { renderer ->
                val total = renderer.pageCount
                val pages = request.pages.ifEmpty { PageRange.all(total) }.filter { it in 0 until total }
                require(pages.isNotEmpty()) { "No pages selected" }
                val base = request.baseName.ifBlank { request.input.nameWithoutExtension }
                request.outputDir.mkdirs()
                pages.forEachIndexed { i, index ->
                    cancellation.checkCancelled()
                    renderer.openPage(index).use { page ->
                        val scale = request.dpi.coerceIn(36, 1200) / 72f
                        val width = (page.width * scale).toInt().coerceIn(1, 20000)
                        val height = (page.height * scale).toInt().coerceIn(1, 20000)
                        // PdfRenderer draws into a white background; alpha formats get explicit white.
                        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                        Canvas(bitmap).drawColor(if (request.format == Format.JPG) Color.WHITE else Color.TRANSPARENT)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                        val file = OutputNaming.uniqueFile(
                            request.outputDir,
                            "${base}_page_${index + 1}",
                            request.format.extension
                        )
                        FileOutputStream(file).use { out ->
                            val compress = when (request.format) {
                                Format.JPG -> Bitmap.CompressFormat.JPEG
                                Format.PNG -> Bitmap.CompressFormat.PNG
                                Format.WEBP -> if (android.os.Build.VERSION.SDK_INT >= 30) {
                                    Bitmap.CompressFormat.WEBP_LOSSLESS
                                } else {
                                    @Suppress("DEPRECATION")
                                    Bitmap.CompressFormat.WEBP
                                }
                            }
                            bitmap.compress(compress, request.quality.coerceIn(1, 100), out)
                        }
                        bitmap.recycle()
                        outputs.add(file)
                    }
                    progress.onProgress(ProcessingProgress(i + 1, pages.size, "page ${index + 1}"))
                }
            }
        } finally {
            runCatching { pfd.close() }
        }
        return PdfOperationResult(
            outputFiles = outputs,
            pageCount = outputs.size,
            originalSizeBytes = request.input.length(),
            outputSizeBytes = outputs.sumOf { it.length() }
        )
    }

    /** Renders a single page as a bitmap for previews. Caller recycles. */
    fun renderPageBitmap(file: File, index: Int, targetWidth: Int): Bitmap? {
        val pfd = runCatching { ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY) }.getOrNull() ?: return null
        return try {
            PdfRenderer(pfd).use { renderer ->
                if (index !in 0 until renderer.pageCount) return null
                renderer.openPage(index).use { page ->
                    val scale = targetWidth.toFloat() / page.width.toFloat()
                    val w = targetWidth.coerceAtLeast(1)
                    val h = (page.height * scale).toInt().coerceAtLeast(1)
                    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    Canvas(bmp).drawColor(Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bmp
                }
            }
        } catch (e: Exception) {
            null
        } finally {
            runCatching { pfd.close() }
        }
    }
}
