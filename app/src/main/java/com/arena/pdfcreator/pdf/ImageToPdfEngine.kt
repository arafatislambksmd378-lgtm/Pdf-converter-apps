package com.arena.pdfcreator.pdf

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import com.arena.pdfcreator.core.AppErrorCode
import com.arena.pdfcreator.core.CancellationToken
import com.arena.pdfcreator.core.image.ImageAlignment
import com.arena.pdfcreator.core.image.ImageFitMode
import com.arena.pdfcreator.core.image.ImageSource
import com.arena.pdfcreator.core.image.ImageToPdfOptions
import com.arena.pdfcreator.core.pdf.Orientation
import com.arena.pdfcreator.core.pdf.PageSizePt
import com.arena.pdfcreator.core.pdf.PdfOperationResult
import com.arena.pdfcreator.core.ProgressListener
import com.arena.pdfcreator.core.ProcessingProgress
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDDeviceGray
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDDeviceRGB
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import java.io.File

/**
 * Lossless-first "Images to PDF" engine.
 *
 * Quality contract (verified by ImageToPdfQualityTest):
 *  1. Source pixel dimensions are preserved. No downsampling happens in
 *     ORIGINAL_QUALITY mode.
 *  2. JPEG sources are embedded with their original DCT encoded bytes. The
 *     embedded stream is byte identical to the source file.
 *  3. PNG sources keep their alpha channel through an SMask and are Flate
 *     compressed (lossless) with no colour conversion to JPEG.
 *  4. EXIF orientation is honoured without touching the stored pixels when the
 *     PDF has no rotation primitive available, and via a clean transform when it
 *     does.
 *  5. DPI only chooses the physical page footprint, never the pixel count.
 */
class ImageToPdfEngine {

    data class Request(
        val images: List<ImageSource>,
        val options: ImageToPdfOptions,
        val outputFile: File
    )

    fun create(
        request: Request,
        progress: ProgressListener = ProgressListener { },
        cancellation: CancellationToken = CancellationToken()
    ): PdfOperationResult {
        require(request.images.isNotEmpty()) { "No images selected" }
        request.images.forEach { image ->
            ImageCodec.verifyImage(image.file)?.let { throw IllegalArgumentException(it.detail ?: "Unreadable image") }
        }

        val options = request.options
        // Bounded memory: every embedded image stream above the budget is buffered
        // in a PDFBox scratch file instead of the heap, so a batch of hundreds of
        // images costs roughly the image being processed right now, not the sum of
        // all of them. The exported bytes are unaffected.
        val doc = PdfIo.newDocument()
        // Grouping decides how many PDF pages are produced. One image per page
        // yields N pages; "imagesPerPage" groups them so the page count is the
        // number of groups (including a possibly incomplete final group), NOT the
        // number of source images.
        val groups = if (options.oneImagePerPage) request.images.map { listOf(it) }
        else request.images.chunked(options.imagesPerPage.coerceAtLeast(1))
        try {
            doc.documentInformation.title = request.outputFile.nameWithoutExtension
            doc.documentInformation.creator = "PDF Creator"

            var completed = 0
            groups.forEach { group ->
                cancellation.checkCancelled()
                addPageForGroup(doc, group, options)
                completed++
                progress.onProgress(
                    ProcessingProgress(completed, groups.size, "page $completed/${groups.size}")
                )
            }

            PdfIo.saveTo(doc, request.outputFile)
        } finally {
            runCatching { doc.close() }
        }

        return PdfOperationResult(
            outputFiles = listOf(request.outputFile),
            pageCount = groups.size,
            originalSizeBytes = request.images.sumOf { it.file.length() },
            outputSizeBytes = request.outputFile.length()
        )
    }

    private fun addPageForGroup(doc: PDDocument, group: List<ImageSource>, options: ImageToPdfOptions) {
        if (group.size == 1) {
            addSingleImagePage(doc, group.first(), options)
        } else {
            addMultiImagePage(doc, group, options)
        }
    }

    private fun addSingleImagePage(doc: PDDocument, source: ImageSource, options: ImageToPdfOptions) {
        val dims = ImageCodec.dimensions(source.file)
        val orientation = ImageCodec.orientation(source.file)
        val extraRotation = source.rotationDegrees
        val matrix = ImageCodec.matrixFor(orientation, extraRotation)
        val transformed = ImageCodec.needsTransform(orientation, extraRotation)
        val rotatedAxesSwap = ((orientation.rotationDegrees + extraRotation) % 180) != 0

        val pixelWidth = if (rotatedAxesSwap) dims.height else dims.width
        val pixelHeight = if (rotatedAxesSwap) dims.width else dims.height

        val image = embedImage(doc, source, matrix, transformed)

        val pageRect = pageRectFor(pixelWidth, pixelHeight, options)
        val page = PDPage(pageRect)
        doc.addPage(page)

        val contentBox = contentBox(pageRect, options)
        val placed = placedRect(pixelWidth, pixelHeight, contentBox, options)

        PDPageContentStream(doc, page).use { cs ->
            if (options.backgroundColorArgb != Color.WHITE) {
                cs.setNonStrokingColor(options.backgroundColorArgb shr 16 and 0xFF, options.backgroundColorArgb shr 8 and 0xFF, options.backgroundColorArgb and 0xFF)
                cs.addRect(pageRect.lowerLeftX, pageRect.lowerLeftY, pageRect.width, pageRect.height)
                cs.fill()
            }
            cs.drawImage(image, placed.left, placed.bottom, placed.width, placed.height)
        }
    }

    private fun addMultiImagePage(doc: PDDocument, group: List<ImageSource>, options: ImageToPdfOptions) {
        val pageRect = pageRectFor(1200, 1600, options.copy(fitMode = ImageFitMode.FIT_IMAGE_TO_PAGE))
        val page = PDPage(pageRect)
        doc.addPage(page)
        val box = contentBox(pageRect, options)
        val rows = group.size
        val rowHeight = box.height / rows
        PDPageContentStream(doc, page).use { cs ->
            cs.setNonStrokingColor(1f, 1f, 1f)
            cs.addRect(pageRect.lowerLeftX, pageRect.lowerLeftY, pageRect.width, pageRect.height)
            cs.fill()
            group.forEachIndexed { index, source ->
                val dims = ImageCodec.dimensions(source.file)
                val orientation = ImageCodec.orientation(source.file)
                val matrix = ImageCodec.matrixFor(orientation, source.rotationDegrees)
                val swap = ((orientation.rotationDegrees + source.rotationDegrees) % 180) != 0
                val pw = if (swap) dims.height else dims.width
                val ph = if (swap) dims.width else dims.height
                val image = embedImage(doc, source, matrix, ImageCodec.needsTransform(orientation, source.rotationDegrees))
                val cell = PdfRect(
                    box.left,
                    box.bottom + box.height - rowHeight * (index + 1),
                    box.width,
                    rowHeight
                )
                val placed = placedRect(pw, ph, cell, options)
                cs.drawImage(image, placed.left, placed.bottom, placed.width, placed.height)
            }
        }
    }

    /**
     * Above this pixel count the embed uses the streaming writer instead of
     * LosslessFactory. LosslessFactory builds a full-image RGB byte[] plus an
     * alpha byte[] and then a full-size Deflater output on top, which for a large
     * image is several times the bitmap itself. The streaming writer keeps a single
     * row buffer alive and spills compressed bytes to the PDF scratch file, so large
     * images export with a fraction of the peak memory. Resolution is unchanged.
     */
    private val streamingThresholdPixels = 6_000_000L

    private fun embedImage(
        doc: PDDocument,
        source: ImageSource,
        matrix: android.graphics.Matrix,
        transformed: Boolean
    ): PDImageXObject {
        // Fast path: JPEG with no transform needs -> original DCT bytes, bit for bit.
        // The embedded stream is literally the source file (see JPEGFactory).
        if (source.isJpeg && !transformed) {
            return runCatching { source.file.inputStream().use { JPEGFactory.createFromStream(doc, it) } }
                .getOrElse { losslessFromFile(doc, source.file) }
        }
        // PNG (and every non-JPEG) without a transform, plus every transformed
        // image, go through the full-resolution lossless path. PNG alpha is kept
        // by LosslessFactory's SMask; rotation/flip are applied at full resolution
        // and never subsampled.
        return losslessFromFile(doc, source.file, if (transformed) matrix else null)
    }

    private fun losslessFromFile(
        doc: PDDocument,
        file: File,
        matrix: android.graphics.Matrix? = null
    ): PDImageXObject {
        // Large images: streamed, lossless, full resolution.
        if (matrix == null && runCatching {
                ImageCodec.dimensions(file).let { it.width.toLong() * it.height > streamingThresholdPixels }
            }.getOrDefault(false)
        ) {
            return streamedLossless(doc, file)
        }
        // decodeFull never subsamples: it either returns full-resolution pixels or
        // throws a clear OUT_OF_MEMORY error. Strip assembly bounds peak memory.
        var bitmap = ImageCodec.decodeFull(file, forCanvas = matrix != null)
        return try {
            // applyTransform recycles the source when it creates a replacement.
            if (matrix != null) bitmap = ImageCodec.applyTransform(bitmap, matrix)
            LosslessFactory.createFromImage(doc, bitmap)
        } catch (e: OutOfMemoryError) {
            // The image fits the decode budget but the transform/embed step ran out
            // of memory. Surface a clear, actionable error instead of degrading.
            throw PdfFileException(
                AppErrorCode.OUT_OF_MEMORY,
                "Not enough memory to embed ${file.name} at full resolution. Use a smaller " +
                    "source image or close other apps and try again."
            )
        } finally {
            bitmap.recycle()
        }
    }

    /**
     * Embeds [file] at full resolution. Formats supported by Android's region
     * decoder never allocate a whole-image bitmap; other supported formats retain
     * the previous bitmap-based row writer.
     */
    private fun streamedLossless(doc: PDDocument, file: File): PDImageXObject {
        val dims = ImageCodec.dimensions(file)
        return try {
            fun imageStream(gray: Boolean): COSStream = doc.document.createCOSStream().apply {
                setInt(COSName.WIDTH, dims.width)
                setInt(COSName.HEIGHT, dims.height)
                setInt(COSName.BITS_PER_COMPONENT, 8)
                setItem(COSName.COLORSPACE, if (gray) PDDeviceGray.INSTANCE else PDDeviceRGB.INSTANCE)
                setItem(COSName.FILTER, COSName.FLATE_DECODE)
                setItem(COSName.SUBTYPE, COSName.IMAGE)
            }
            val rgb = imageStream(gray = false)
            // PNG/WebP sources may carry alpha; preserving it with an SMask does
            // not require holding the decoded pixels in memory.
            val mask = if (dims.mime in setOf("image/png", "image/webp", "image/gif")) imageStream(gray = true) else null
            if (dims.mime in REGION_DECODABLE_MIME_TYPES) {
                ImageCodec.writeFileStreamed(file, rgb, mask)
            } else {
                val bitmap = ImageCodec.decodeFull(file)
                try {
                    if (!ImageCodec.writeStreamed(bitmap, rgb, mask)) {
                        throw PdfFileException(
                            AppErrorCode.OUT_OF_MEMORY,
                            "Not enough memory to embed ${file.name} at full resolution."
                        )
                    }
                } finally {
                    bitmap.recycle()
                }
            }
            if (mask != null) rgb.setItem(COSName.SMASK, mask)
            PDImageXObject(PDStream(rgb), null)
        } catch (e: PdfFileException) {
            throw e
        } catch (e: OutOfMemoryError) {
            throw PdfFileException(
                AppErrorCode.OUT_OF_MEMORY,
                "Not enough memory to embed ${file.name} at full resolution. Use a smaller source image or close other apps and try again."
            )
        }
    }

    private companion object {
        val REGION_DECODABLE_MIME_TYPES = setOf("image/jpeg", "image/png", "image/webp")
    }

    data class PdfRect(val left: Float, val bottom: Float, val width: Float, val height: Float) {
        val top: Float get() = bottom + height
        val right: Float get() = left + width
    }

    private fun pageRectFor(pixelWidth: Int, pixelHeight: Int, options: ImageToPdfOptions): PDRectangle {
        val margins = options.marginMm * PageSizePt.POINTS_PER_MM * 2f
        if (options.fitMode == ImageFitMode.ORIGINAL_QUALITY) {
            val dpi = options.dpi.coerceIn(36, 1200).toFloat()
            val w = pixelWidth / dpi * PageSizePt.POINTS_PER_INCH + margins
            val h = pixelHeight / dpi * PageSizePt.POINTS_PER_INCH + margins
            return PDRectangle(w, h)
        }
        val (wMm, hMm) = options.customPageWidthMm?.let { cw ->
            (cw to (options.customPageHeightMm ?: cw))
        } ?: (options.pageSize.widthMm to options.pageSize.heightMm)

        var w = wMm * PageSizePt.POINTS_PER_MM
        var h = hMm * PageSizePt.POINTS_PER_MM
        when (options.orientation) {
            Orientation.PORTRAIT -> { if (w > h) { val t = w; w = h; h = t } }
            Orientation.LANDSCAPE -> { if (h > w) { val t = w; w = h; h = t } }
            Orientation.AUTO -> { if (pixelWidth > pixelHeight && h > w) { val t = w; w = h; h = t } }
        }
        return PDRectangle(w, h)
    }

    private fun contentBox(page: PDRectangle, options: ImageToPdfOptions): PdfRect {
        val m = options.marginMm * PageSizePt.POINTS_PER_MM
        return PdfRect(m, m, (page.width - 2 * m).coerceAtLeast(1f), (page.height - 2 * m).coerceAtLeast(1f))
    }

    private fun placedRect(
        pixelWidth: Int,
        pixelHeight: Int,
        box: PdfRect,
        options: ImageToPdfOptions
    ): PdfRect {
        if (options.fitMode == ImageFitMode.ORIGINAL_QUALITY) {
            // The page was already sized to the image footprint; fill the content box.
            return box
        }
        val px = pixelWidth.toFloat().coerceAtLeast(1f)
        val py = pixelHeight.toFloat().coerceAtLeast(1f)
        val aspect = px / py
        return when {
            options.fitMode == ImageFitMode.STRETCH -> box
            options.fitMode == ImageFitMode.FIT_PAGE_TO_IMAGE -> {
                val boxAspect = box.width / box.height
                val w: Float
                val h: Float
                if (aspect > boxAspect) { w = box.width; h = w / aspect } else { h = box.height; w = h * aspect }
                PdfRect(box.left + (box.width - w) / 2f, box.bottom + (box.height - h) / 2f, w, h)
            }
            else -> {
                val w: Float
                val h: Float
                if (aspect > box.width / box.height) { w = box.width; h = w / aspect } else { h = box.height; w = h * aspect }
                val x = when (options.alignment) {
                    ImageAlignment.TOP_LEFT, ImageAlignment.CENTER_LEFT, ImageAlignment.BOTTOM_LEFT -> box.left
                    ImageAlignment.TOP_CENTER, ImageAlignment.CENTER, ImageAlignment.BOTTOM_CENTER -> box.left + (box.width - w) / 2f
                    else -> box.right - w
                }
                val y = when (options.alignment) {
                    ImageAlignment.TOP_LEFT, ImageAlignment.TOP_CENTER, ImageAlignment.TOP_RIGHT -> box.top - h
                    ImageAlignment.CENTER_LEFT, ImageAlignment.CENTER, ImageAlignment.CENTER_RIGHT -> box.bottom + (box.height - h) / 2f
                    else -> box.bottom
                }
                PdfRect(x, y, w, h)
            }
        }
    }

    /** Preview render helper: composes an image page onto a bitmap of [targetWidth]. */
    fun renderPagePreview(
        source: ImageSource,
        options: ImageToPdfOptions,
        targetWidth: Int
    ): Bitmap {
        val dims = ImageCodec.dimensions(source.file)
        val swap = ((ImageCodec.orientation(source.file).rotationDegrees + source.rotationDegrees) % 180) != 0
        val pw = if (swap) dims.height else dims.width
        val ph = if (swap) dims.width else dims.height
        val pageRect = pageRectFor(pw, ph, options)
        val scale = targetWidth / pageRect.width
        val bmp = Bitmap.createBitmap(targetWidth, (pageRect.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(options.backgroundColorArgb)
        val sample = maxOf(1, pw / targetWidth)
        val opts = android.graphics.BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bitmap = android.graphics.BitmapFactory.decodeFile(source.file.absolutePath, opts) ?: return bmp
        val box = contentBox(pageRect, options)
        val placed = placedRect(pw, ph, box, options)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val dst = Rect(
            (placed.left * scale).toInt(),
            ((pageRect.height - placed.top) * scale).toInt(),
            (placed.right * scale).toInt(),
            ((pageRect.height - placed.bottom) * scale).toInt()
        )
        canvas.drawBitmap(bitmap, null, dst, paint)
        bitmap.recycle()
        return bmp
    }
}
