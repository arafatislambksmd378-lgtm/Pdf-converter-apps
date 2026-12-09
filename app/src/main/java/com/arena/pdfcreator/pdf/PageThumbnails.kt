package com.arena.pdfcreator.pdf

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import java.io.File

/**
 * Bounded cache of rendered PDF page previews.
 *
 * Page grids (Organize pages, Manage PDF pages) show one thumbnail per page. The
 * naive version of that keeps every rendered bitmap in ViewModel state, which
 * grows with the document and blows the memory budget of a 3 GB device on a
 * 200-page file. Here the renders live in one shared [LruCache] with a byte
 * budget, are produced off the main thread, and are requested only for pages the
 * grid actually displays.
 *
 * Rendering uses the platform [PdfRenderer] at display quality. It is a preview
 * only — no engine ever re-encodes page content from these bitmaps.
 */
object PageThumbnails {

    private const val HARD_BUDGET_BYTES = 16L * 1024 * 1024
    private const val MIN_BUDGET_BYTES = 4L * 1024 * 1024

    /** Longest edge a preview is ever rendered at, regardless of the cell size. */
    const val MAX_PREVIEW_WIDTH_PX = 640

    private fun budgetBytes(): Int {
        val heap = runCatching { Runtime.getRuntime().maxMemory() }.getOrDefault(64L * 1024 * 1024)
        return (heap / 6).coerceIn(MIN_BUDGET_BYTES, HARD_BUDGET_BYTES).toInt()
    }

    private val cache = object : LruCache<String, Bitmap>(budgetBytes()) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun keyFor(file: File, pageIndex: Int, widthPx: Int): String =
        "${file.absolutePath}|${file.length()}|$pageIndex|$widthPx"

    /**
     * Returns a cached preview of [pageIndex], rendering it when absent.
     * Background thread only. Null means "could not render" (encrypted, corrupt
     * or unreadable page) and the caller shows the page number instead.
     */
    fun get(file: File, pageIndex: Int, widthPx: Int): Bitmap? {
        val width = widthPx.coerceIn(48, MAX_PREVIEW_WIDTH_PX)
        val key = keyFor(file, pageIndex, width)
        cache.get(key)?.let { cached ->
            if (!cached.isRecycled) return cached
            cache.remove(key)
        }
        val rendered = render(file, pageIndex, width) ?: return null
        runCatching { cache.put(key, rendered) }
        return rendered
    }

    /**
     * Renders several pages with a single [PdfRenderer] instance, which is far
     * cheaper than opening the document once per page. Results go into the cache;
     * [onDone] reports progress so callers can show it. Background thread only.
     */
    fun preload(
        file: File,
        pages: List<Int>,
        widthPx: Int,
        onDone: (done: Int, total: Int) -> Unit = { _, _ -> }
    ) {
        if (pages.isEmpty()) return
        val width = widthPx.coerceIn(48, MAX_PREVIEW_WIDTH_PX)
        val pfd = runCatching {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        }.getOrNull() ?: return
        try {
            PdfRenderer(pfd).use { renderer ->
                pages.forEachIndexed { position, pageIndex ->
                    if (pageIndex !in 0 until renderer.pageCount) return@forEachIndexed
                    val key = keyFor(file, pageIndex, width)
                    val cached = cache.get(key)
                    if (cached != null && !cached.isRecycled) {
                        onDone(position + 1, pages.size)
                        return@forEachIndexed
                    }
                    val bitmap = renderPage(renderer, pageIndex, width) ?: run {
                        onDone(position + 1, pages.size)
                        return@forEachIndexed
                    }
                    runCatching { cache.put(key, bitmap) }
                    onDone(position + 1, pages.size)
                }
            }
        } catch (e: Exception) {
            // Previews are best effort; a failure here must never abort the tool.
        } finally {
            runCatching { pfd.close() }
        }
    }

    private fun render(file: File, pageIndex: Int, widthPx: Int): Bitmap? {
        val pfd = runCatching {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        }.getOrNull() ?: return null
        return try {
            PdfRenderer(pfd).use { renderer ->
                if (pageIndex !in 0 until renderer.pageCount) null else renderPage(renderer, pageIndex, widthPx)
            }
        } catch (e: Exception) {
            null
        } catch (e: OutOfMemoryError) {
            null
        } finally {
            runCatching { pfd.close() }
        }
    }

    private fun renderPage(renderer: PdfRenderer, pageIndex: Int, widthPx: Int): Bitmap? {
        return try {
            renderer.openPage(pageIndex).use { page ->
                val scale = widthPx.toFloat() / page.width.toFloat().coerceAtLeast(1f)
                val w = widthPx.coerceAtLeast(1)
                val h = (page.height * scale).toInt().coerceAtLeast(1)
                val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                Canvas(bitmap).drawColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmap
            }
        } catch (e: Exception) {
            null
        } catch (e: OutOfMemoryError) {
            clear()
            null
        }
    }

    fun evict(file: File) {
        val path = file.absolutePath
        runCatching {
            cache.snapshot().keys.filter { it.startsWith("$path|") }.forEach { cache.remove(it) }
        }
    }

    fun clear() = runCatching { cache.evictAll() }

    fun sizeBytes(): Int = cache.size()
}
