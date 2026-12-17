package com.arena.pdfcreator.pdf

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Rect
import androidx.exifinterface.media.ExifInterface
import com.arena.pdfcreator.core.AppError
import com.arena.pdfcreator.core.AppErrorCode
import com.arena.pdfcreator.core.image.OrientationInfo
import java.io.File
import java.io.FileInputStream
import java.io.IOException

/**
 * Image inspection and lossless embedding helpers.
 *
 * Design rules (see ImageQuality.md):
 *  - JPEG is embedded as its original DCT stream whenever possible: the bytes in
 *    the PDF are literally the bytes of the source file.
 *  - PNG (and other formats) are embedded as Flate compressed pixel data with an
 *    SMask for transparency. Pixels are preserved exactly, dimensions are never
 *    reduced.
 *  - Very large images are embedded in horizontal strips of full width so that a
 *    single Bitmap never has to hold the whole image. Resolution is untouched.
 */
object ImageCodec {

    const val STRIP_HEIGHT = 1024

    /**
     * Hard ceiling for operations that require a whole-image ARGB bitmap (for
     * example, applying a pixel transform). Untransformed large PNG/WebP/GIF
     * images use [writeFileStreamed] and are not subject to this decode limit.
     * Images that cannot fit a required full-image transform are rejected rather
     * than silently downsampled.
     */
    const val MAX_FULL_DECODE_PIXELS = 120_000_000L

    data class Dimensions(val width: Int, val height: Int, val mime: String)

    private val PNG_MAGIC = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    private val JPEG_MAGIC = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())
    private val WEBP_MAGIC_RIFF = "RIFF".toByteArray(Charsets.US_ASCII)
    private val WEBP_MAGIC = "WEBP".toByteArray(Charsets.US_ASCII)
    private val GIF_MAGIC = "GIF8".toByteArray(Charsets.US_ASCII)
    private val BMP_MAGIC = byteArrayOf(0x42, 0x4D)

    fun sniffMime(file: File): String {
        val header = ByteArray(12)
        val read = try {
            FileInputStream(file).use { it.read(header) }
        } catch (e: IOException) {
            return "application/octet-stream"
        }
        if (read >= 8 && header.copyOfRange(0, 8).contentEquals(PNG_MAGIC)) return "image/png"
        if (read >= 3 && header.copyOfRange(0, 3).contentEquals(JPEG_MAGIC)) return "image/jpeg"
        if (read >= 12 && header.copyOfRange(0, 4).contentEquals(WEBP_MAGIC_RIFF) &&
            header.copyOfRange(8, 12).contentEquals(WEBP_MAGIC)
        ) return "image/webp"
        if (read >= 4 && header.copyOfRange(0, 4).contentEquals(GIF_MAGIC)) return "image/gif"
        if (read >= 2 && header.copyOfRange(0, 2).contentEquals(BMP_MAGIC)) return "image/bmp"
        return "application/octet-stream"
    }

    fun isSupported(mime: String): Boolean =
        mime in setOf("image/jpeg", "image/png", "image/webp", "image/gif", "image/bmp")

    /** Reads pixel dimensions without decoding the bitmap. */
    fun dimensions(file: File): Dimensions {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, opts)
        if (opts.outWidth <= 0 || opts.outHeight <= 0) {
            throw PdfFileException(AppErrorCode.UNSUPPORTED_FORMAT, file.name)
        }
        return Dimensions(opts.outWidth, opts.outHeight, sniffMime(file))
    }

    /** EXIF orientation for JPEG / PNG (Android ExifInterface also reads PNG). */
    fun orientation(file: File): OrientationInfo {
        return try {
            FileInputStream(file).use { stream ->
                val exif = ExifInterface(stream)
                when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> OrientationInfo(90, false, false)
                    ExifInterface.ORIENTATION_ROTATE_180 -> OrientationInfo(180, false, false)
                    ExifInterface.ORIENTATION_ROTATE_270 -> OrientationInfo(270, false, false)
                    ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> OrientationInfo(0, true, false)
                    ExifInterface.ORIENTATION_FLIP_VERTICAL -> OrientationInfo(0, false, true)
                    ExifInterface.ORIENTATION_TRANSPOSE -> OrientationInfo(90, true, false)
                    ExifInterface.ORIENTATION_TRANSVERSE -> OrientationInfo(270, true, false)
                    else -> OrientationInfo(0, false, false)
                }
            }
        } catch (e: Exception) {
            OrientationInfo(0, false, false)
        }
    }

    fun matrixFor(info: OrientationInfo, extraRotation: Int = 0): Matrix {
        val matrix = Matrix()
        if (info.flipHorizontal) matrix.postScale(-1f, 1f)
        if (info.flipVertical) matrix.postScale(1f, -1f)
        matrix.postRotate((info.rotationDegrees + extraRotation).toFloat() % 360f)
        return matrix
    }

    fun needsTransform(info: OrientationInfo, extraRotation: Int = 0): Boolean =
        info.rotationDegrees != 0 || info.flipHorizontal || info.flipVertical || extraRotation % 360 != 0

    /**
     * Decodes a horizontal strip of the image at full resolution. Region decoding
     * keeps peak memory at strip size instead of image size.
     */
    fun decodeStrip(file: File, top: Int, height: Int, width: Int): Bitmap? {
        return try {
            val decoder = BitmapRegionDecoder.newInstance(file.absolutePath, false)
            val bmp = decoder.decodeRegion(Rect(0, top, width, top + height), BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
            })
            decoder.recycle()
            bmp
        } catch (e: IOException) {
            null
        } catch (e: OutOfMemoryError) {
            null
        }
    }

    /**
     * Full-resolution decode. Used for PNG embedding and for any image that needs
     * a transform (rotation / flip) before embedding.
     *
     * Quality contract:
     *  - NEVER subsamples. If the image is larger than [maxPixels] it cannot be
     *    embedded at Original Quality on this device, so a clear [PdfFileException]
     *    (OUT_OF_MEMORY) is thrown instead of silently reducing the resolution.
     *    The caller surfaces this to the user rather than degrading the image.
     *  - Peak memory is bounded by the strip fallback in [decodeStripsAssembled]:
     *    only one strip bitmap is alive at a time alongside the preallocated
     *    output, instead of holding a second full copy of the image.
     */
    fun decodeFull(
        file: File,
        maxPixels: Long = MAX_FULL_DECODE_PIXELS,
        forCanvas: Boolean = false
    ): Bitmap {
        val dims = dimensions(file)
        val pixels = dims.width.toLong() * dims.height.toLong()
        val mayHaveAlpha = dims.mime in ALPHA_CAPABLE_MIME
        if (pixels > maxPixels) {
            throw PdfFileException(
                AppErrorCode.OUT_OF_MEMORY,
                "Image ${file.name} (${dims.width}×${dims.height}, ${pixels / 1_000_000} MP) exceeds the " +
                    "${maxPixels / 1_000_000} MP lossless decode limit. It cannot be embedded at " +
                    "Original Quality without downsampling, which would break the quality guarantee. " +
                    "Use a smaller source image."
            )
        }
        // Fast path: a single whole-image decode keeps real pixel data under both
        // Robolectric (AWT ImageIO) and the on-device decoder, and is the cheapest
        // option for the common case.
        val opts = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            // Bitmap.createBitmap(matrix) uses Canvas, which rejects straight
            // alpha. Decode premultiplied for drawing only; don't relabel raw
            // pixels or change untransformed exports. Both paths keep alpha.
            inPremultiplied = forCanvas
            inScaled = false
        }
        val decoded = runCatching { BitmapFactory.decodeFile(file.absolutePath, opts) }.getOrNull()
        if (decoded != null && decoded.width == dims.width && decoded.height == dims.height) {
            ensureAlphaFor(decoded, mayHaveAlpha)
            return decoded
        }
        decoded?.recycle()
        // Memory-bounded fallback: assemble full-resolution strips so the decoder
        // never holds the whole image at once. Source resolution is preserved.
        return (decodeStripsAssembled(file, dims.width, dims.height)
            ?: throw PdfFileException(AppErrorCode.UNSUPPORTED_FORMAT, file.name))
            .also { ensureAlphaFor(it, mayHaveAlpha) }
    }

    /**
     * Makes sure an alpha-capable source keeps a soft mask.
     *
     * BitmapFactory can return an opaque ARGB_8888 bitmap for a transparent PNG or
     * WebP (the config alone does not guarantee alpha is reported). Without this
     * the embedder would write an opaque image and transparency would be lost, so
     * the bitmaps for alpha-capable formats are marked as having alpha before they
     * reach the PDF encoder.
     */
    private fun ensureAlphaFor(bitmap: Bitmap, mayHaveAlpha: Boolean) {
        if (!mayHaveAlpha) return
        if (!bitmap.hasAlpha() && bitmap.config == Bitmap.Config.ARGB_8888) {
            runCatching { bitmap.setHasAlpha(true) }
        }
    }

    private val ALPHA_CAPABLE_MIME = setOf("image/png", "image/webp", "image/gif")

    /**
     * Decodes [file] region-by-region into one preallocated full-resolution
     * ARGB_8888 bitmap. Only one strip bitmap is alive at a time, so peak memory
     * is roughly (full output) + (one strip) instead of (full output) + (decoder
     * working set for the entire image). Resolution is never reduced.
     *
     * Integrated into the export pipeline through [decodeFull]: it runs whenever a
     * single whole-image decode fails (for example an on-device OOM on a large but
     * still in-budget image), keeping the lossless guarantee intact. Returns null
     * only if the image cannot be decoded at all, which the caller reports as a
     * clear error rather than a silent degradation.
     */
    fun decodeStripsAssembled(
        file: File,
        width: Int,
        height: Int,
        stripHeight: Int = STRIP_HEIGHT
    ): Bitmap? {
        val decoder = try {
            BitmapRegionDecoder.newInstance(file.absolutePath, false)
        } catch (e: IOException) {
            return null
        } catch (e: OutOfMemoryError) {
            return null
        } ?: return null
        val target = try {
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        } catch (e: OutOfMemoryError) {
            decoder.recycle()
            return null
        }
        val canvas = Canvas(target)
        var top = 0
        while (top < height) {
            val sh = minOf(stripHeight, height - top)
            val strip = try {
                decoder.decodeRegion(
                    Rect(0, top, width, top + sh),
                    BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
                )
            } catch (e: Exception) {
                null
            } catch (e: OutOfMemoryError) {
                null
            }
            if (strip == null) {
                decoder.recycle()
                target.recycle()
                return null
            }
            canvas.drawBitmap(strip, 0f, top.toFloat(), null)
            strip.recycle()
            top += sh
        }
        decoder.recycle()
        return target
    }

    /** True when [decodeFull] can run without exceeding [maxPixels]. */
    fun canDecodeFull(file: File, maxPixels: Long = MAX_FULL_DECODE_PIXELS): Boolean =
        runCatching {
            val dims = dimensions(file)
            dims.width.toLong() * dims.height.toLong() <= maxPixels
        }.getOrDefault(false)

    fun applyTransform(bitmap: Bitmap, matrix: Matrix): Bitmap {
        if (matrix.isIdentity) return bitmap
        val out = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (out !== bitmap) bitmap.recycle()
        return out
    }

    fun hasAlpha(bitmap: Bitmap): Boolean = bitmap.hasAlpha()

    /** Builds a solid background bitmap used for pages with alpha or letterboxing. */
    fun fillBackground(width: Int, height: Int, argb: Int): Bitmap {
        val bmp = Bitmap.createBitmap(width.coerceAtLeast(1), height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        Canvas(bmp).drawColor(argb)
        return bmp
    }

    fun verifyImage(file: File): AppError? {
        if (!file.exists() || file.length() == 0L) {
            return AppError(AppErrorCode.FILE_NOT_FOUND, file.name)
        }
        val mime = sniffMime(file)
        if (!isSupported(mime)) return AppError(AppErrorCode.UNSUPPORTED_FORMAT, mime)
        return try {
            dimensions(file)
            null
        } catch (e: Exception) {
            AppError(AppErrorCode.UNSUPPORTED_FORMAT, file.name)
        }
    }

    /**
     * Streams the full-resolution pixels of [bitmap] into [rgbStream] as Flate
     * compressed DeviceRGB, and its alpha channel into [alphaStream] when the
     * bitmap has alpha.
     *
     * This is the genuinely memory-efficient embed path: only one row buffer is
     * alive at a time (instead of a whole-image RGB byte[] plus an alpha byte[]),
     * and the compressed output goes straight into the PDF's scratch file.
     * Source resolution is untouched; only the write layout differs.
     *
     * The caller owns [bitmap] and the streams.
     *
     * @return false when the pixels could not be written (the caller then reports
     *         a clear error rather than embedding a degraded image).
     */
    fun writeStreamed(
        bitmap: Bitmap,
        rgbStream: com.tom_roush.pdfbox.cos.COSStream,
        alphaStream: com.tom_roush.pdfbox.cos.COSStream? = null
    ): Boolean {
        val width = bitmap.width
        val height = bitmap.height
        if (width <= 0 || height <= 0) return false
        return try {
            val rowInts = IntArray(width)
            val rgbRow = ByteArray(width * 3)
            java.util.zip.DeflaterOutputStream(rgbStream.createRawOutputStream()).use { deflater ->
                for (y in 0 until height) {
                    bitmap.getPixels(rowInts, 0, width, 0, y, width, 1)
                    var o = 0
                    for (pixel in rowInts) {
                        rgbRow[o++] = ((pixel shr 16) and 0xFF).toByte()
                        rgbRow[o++] = ((pixel shr 8) and 0xFF).toByte()
                        rgbRow[o++] = (pixel and 0xFF).toByte()
                    }
                    deflater.write(rgbRow, 0, rgbRow.size)
                }
            }
            if (bitmap.hasAlpha() && alphaStream != null) {
                val alphaRow = ByteArray(width)
                java.util.zip.DeflaterOutputStream(alphaStream.createRawOutputStream()).use { deflater ->
                    for (y in 0 until height) {
                        bitmap.getPixels(rowInts, 0, width, 0, y, width, 1)
                        for (x in 0 until width) {
                            alphaRow[x] = ((rowInts[x] ushr 24) and 0xFF).toByte()
                        }
                        deflater.write(alphaRow, 0, alphaRow.size)
                    }
                }
            }
            true
        } catch (e: IOException) {
            false
        } catch (e: OutOfMemoryError) {
            false
        }
    }

    /**
     * Decodes and embeds an image in bounded horizontal regions. Unlike
     * [writeStreamed], this never allocates a bitmap for the whole source image:
     * only one region, one pixel row and the output streams are live at a time.
     * Pixel dimensions and alpha values are written unchanged.
     */
    fun writeFileStreamed(
        file: File,
        rgbStream: com.tom_roush.pdfbox.cos.COSStream,
        alphaStream: com.tom_roush.pdfbox.cos.COSStream? = null
    ) {
        val dims = dimensions(file)
        val decoder = try {
            BitmapRegionDecoder.newInstance(file.absolutePath, false)
        } catch (e: OutOfMemoryError) {
            throw PdfFileException(AppErrorCode.OUT_OF_MEMORY, "Not enough memory to decode ${file.name} at full resolution")
        } catch (e: Exception) {
            throw PdfFileException(AppErrorCode.UNSUPPORTED_FORMAT, "Could not decode ${file.name} at full resolution")
        } ?: throw PdfFileException(AppErrorCode.UNSUPPORTED_FORMAT, "Could not decode ${file.name} at full resolution")

        try {
            val rowPixels = try {
                IntArray(dims.width)
            } catch (e: OutOfMemoryError) {
                throw PdfFileException(AppErrorCode.OUT_OF_MEMORY, "Not enough memory to process ${file.name} at full resolution")
            }
            val rgbRow = try {
                ByteArray(Math.multiplyExact(dims.width, 3))
            } catch (e: OutOfMemoryError) {
                throw PdfFileException(AppErrorCode.OUT_OF_MEMORY, "Not enough memory to process ${file.name} at full resolution")
            } catch (e: ArithmeticException) {
                throw PdfFileException(AppErrorCode.OUT_OF_MEMORY, "Image ${file.name} is too wide to process at full resolution")
            }
            val alphaRow = if (alphaStream != null) ByteArray(dims.width) else null
            // Keep each region near 1 MiB even for unusually wide panoramas.
            val regionHeight = (1_048_576 / dims.width.coerceAtLeast(1)).coerceIn(1, STRIP_HEIGHT)
            val options = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inPremultiplied = false
                inScaled = false
            }

            java.util.zip.DeflaterOutputStream(rgbStream.createRawOutputStream()).use { rgbOutput ->
                val alphaOutput = alphaStream?.createRawOutputStream()?.let { java.util.zip.DeflaterOutputStream(it) }
                try {
                    var top = 0
                    while (top < dims.height) {
                        val height = minOf(regionHeight, dims.height - top)
                        val region = try {
                            decoder.decodeRegion(Rect(0, top, dims.width, top + height), options)
                        } catch (e: OutOfMemoryError) {
                            throw PdfFileException(AppErrorCode.OUT_OF_MEMORY, "Not enough memory to process ${file.name} at full resolution")
                        } ?: throw PdfFileException(AppErrorCode.UNSUPPORTED_FORMAT, "Could not decode ${file.name} at full resolution")
                        try {
                            for (y in 0 until height) {
                                region.getPixels(rowPixels, 0, dims.width, 0, y, dims.width, 1)
                                var offset = 0
                                for (pixel in rowPixels) {
                                    rgbRow[offset++] = (pixel ushr 16).toByte()
                                    rgbRow[offset++] = (pixel ushr 8).toByte()
                                    rgbRow[offset++] = pixel.toByte()
                                }
                                rgbOutput.write(rgbRow)
                                if (alphaOutput != null && alphaRow != null) {
                                    for (x in rowPixels.indices) alphaRow[x] = (rowPixels[x] ushr 24).toByte()
                                    alphaOutput.write(alphaRow)
                                }
                            }
                        } finally {
                            region.recycle()
                        }
                        top += height
                    }
                } finally {
                    alphaOutput?.close()
                }
            }
        } finally {
            decoder.recycle()
        }
    }

    fun transparentColor(): Int = Color.TRANSPARENT

    /** Pure-Java container sniffing, unit testable without Android runtime. */
    fun looksLikePngForTests(bytes: ByteArray): Boolean =
        bytes.size > 8 && bytes.copyOfRange(0, 8).contentEquals(PNG_MAGIC)

    fun looksLikeJpegForTests(bytes: ByteArray): Boolean =
        bytes.size > 3 && bytes.copyOfRange(0, 3).contentEquals(JPEG_MAGIC)
}
