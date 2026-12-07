package com.arena.pdfcreator.core.image

import java.io.File

/**
 * Description of a source image as the user selected it. The original bytes are
 * never modified; every engine reads from [file] (either a user granted document
 * path that has been copied into the app cache, or an app owned file).
 */
data class ImageSource(
    val file: File,
    val displayName: String,
    val mimeType: String,
    val width: Int = 0,
    val height: Int = 0,
    val sizeBytes: Long = 0L,
    val rotationDegrees: Int = 0
) {
    val isJpeg: Boolean
        get() = mimeType.equals("image/jpeg", true) || mimeType.equals("image/jpg", true) ||
            file.name.endsWith(".jpg", true) || file.name.endsWith(".jpeg", true)

    val isPng: Boolean
        get() = mimeType.equals("image/png", true) || file.name.endsWith(".png", true)

    val isWebp: Boolean
        get() = mimeType.equals("image/webp", true) || file.name.endsWith(".webp", true)
}

/** How the user wants images placed on the page. */
enum class ImageFitMode {
    /** Image pixel dimensions retained, page grows to image aspect at target DPI. */
    ORIGINAL_QUALITY,

    /** Page size fixed, image scaled to fit inside margins keeping aspect ratio. */
    FIT_IMAGE_TO_PAGE,

    /** Page size fixed, image scaled to fill/crop the page. */
    FIT_PAGE_TO_IMAGE,

    /** One image per page, stretched to the content box (aspect ratio not preserved). */
    STRETCH,
}

enum class ImageAlignment { TOP_LEFT, TOP_CENTER, TOP_RIGHT, CENTER_LEFT, CENTER, CENTER_RIGHT, BOTTOM_LEFT, BOTTOM_CENTER, BOTTOM_RIGHT }

/**
 * Complete settings object for the Images to PDF engine. Defaults follow the
 * project mandate: lossless, original resolution, original encoded data.
 */
data class ImageToPdfOptions(
    val pageSize: com.arena.pdfcreator.core.pdf.PageSizeMm = com.arena.pdfcreator.core.pdf.PageSizeMm.A4,
    val orientation: com.arena.pdfcreator.core.pdf.Orientation = com.arena.pdfcreator.core.pdf.Orientation.AUTO,
    val dpi: Int = 150,
    val marginMm: Float = 0f,
    val customPageWidthMm: Float? = null,
    val customPageHeightMm: Float? = null,
    val fitMode: ImageFitMode = ImageFitMode.ORIGINAL_QUALITY,
    val maintainAspectRatio: Boolean = true,
    val oneImagePerPage: Boolean = true,
    val imagesPerPage: Int = 1,
    val backgroundColorArgb: Int = 0xFFFFFFFF.toInt(),
    val alignment: ImageAlignment = ImageAlignment.CENTER,
    /** Keep original encoded JPEG/PNG bytes (lossless). */
    val preserveOriginalData: Boolean = true,
    /** Only applied when the user explicitly chooses a lossy custom mode. */
    val jpegQuality: Int = 95
) {
    /** True when no re-encoding / downsampling is allowed at all. */
    val isLossless: Boolean get() = preserveOriginalData && fitMode != ImageFitMode.STRETCH
}

/** EXIF orientation values normalised to a rotation + flip. */
data class OrientationInfo(val rotationDegrees: Int, val flipHorizontal: Boolean, val flipVertical: Boolean)
