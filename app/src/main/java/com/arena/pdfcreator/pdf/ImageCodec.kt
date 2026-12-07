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

    /** Full decode, used only when a transform (rotation/flip) is required. */
    fun decodeFull(file: File, maxPixels: Long = 120_000_000L): Bitmap {
        val dims = dimensions(file)
        val pixels = dims.width.toLong() * dims.height.toLong()
        if (pixels > maxPixels) {
            throw PdfFileException(
                AppErrorCode.OUT_OF_MEMORY,
                "Image too large to rotate (${dims.width}x${dims.height})"
            )
        }
        var sample = 1
        // Guard: keep the decode under ~64MP by subsampling only if absolutely required.
        // This branch is never reached for the lossless path unless memory is exhausted.
        while ((dims.width / sample).toLong() * (dims.height / sample) > maxPixels) sample *= 2
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeFile(file.absolutePath, opts)
            ?: throw PdfFileException(AppErrorCode.UNSUPPORTED_FORMAT, file.name)
    }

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

    fun transparentColor(): Int = Color.TRANSPARENT

    /** Pure-Java container sniffing, unit testable without Android runtime. */
    fun looksLikePngForTests(bytes: ByteArray): Boolean =
        bytes.size > 8 && bytes.copyOfRange(0, 8).contentEquals(PNG_MAGIC)

    fun looksLikeJpegForTests(bytes: ByteArray): Boolean =
        bytes.size > 3 && bytes.copyOfRange(0, 3).contentEquals(JPEG_MAGIC)
}
