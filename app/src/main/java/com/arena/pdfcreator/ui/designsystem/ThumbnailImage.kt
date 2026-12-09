package com.arena.pdfcreator.ui.designsystem

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import com.arena.pdfcreator.core.image.ImageThumbnails
import com.arena.pdfcreator.pdf.PageThumbnails
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Loads a downsampled image preview from [ImageThumbnails] without blocking the
 * composition thread. Returns null until the decode finishes (and for files that
 * cannot be decoded), so callers render a placeholder instead of an empty box.
 */
@Composable
fun rememberImageThumbnail(file: File, targetEdgePx: Int): Bitmap? {
    val path = file.absolutePath
    val state = produceState<Bitmap?>(initialValue = null, key1 = path, key2 = targetEdgePx) {
        value = withContext(Dispatchers.IO) { ImageThumbnails.get(file, targetEdgePx) }
    }
    return state.value
}

/**
 * Loads a rendered PDF page preview from [PageThumbnails] off the main thread.
 * Only pages the grid actually composes are rendered, which is what keeps a
 * 200-page document scrollable on a low-memory device.
 */
@Composable
fun rememberPageThumbnail(file: File, pageIndex: Int, widthPx: Int): Bitmap? {
    val path = file.absolutePath
    val state = produceState<Bitmap?>(initialValue = null, key1 = path, key2 = pageIndex, key3 = widthPx) {
        value = withContext(Dispatchers.IO) { PageThumbnails.get(file, pageIndex, widthPx) }
    }
    return state.value
}
