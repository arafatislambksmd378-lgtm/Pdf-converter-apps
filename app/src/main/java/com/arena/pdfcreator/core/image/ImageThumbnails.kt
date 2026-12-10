package com.arena.pdfcreator.core.image

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import java.io.File
import kotlin.math.max

/**
 * Bounded in-memory cache of downsampled preview bitmaps.
 *
 * Why this exists: a two-column thumbnail grid can show hundreds of source
 * images, and decoding each preview at original resolution (or even decoding it
 * on the composition thread) is what made large batches crawl on low-memory
 * devices. Every preview here is
 *
 *  * decoded **off** the main thread by the caller (see the Compose helper),
 *  * subsampled to roughly the on-screen cell size, never larger, and
 *  * held in an [LruCache] bounded by a byte budget, so the cache can never grow
 *    with the number of selected images.
 *
 * This is a *preview* cache only. It never touches the source file: PDF export
 * still embeds the original pixels through [com.arena.pdfcreator.pdf.ImageCodec].
 */
object ImageThumbnails {

    /** Upper bound of the byte budget. The real budget also respects the heap. */
    private const val HARD_BUDGET_BYTES = 16L * 1024 * 1024
    private const val MIN_BUDGET_BYTES = 4L * 1024 * 1024

    /** Largest long edge we ever decode for a preview, whatever the cell size. */
    const val MAX_PREVIEW_EDGE_PX = 720

    private fun budgetBytes(): Int {
        val heap = runCatching { Runtime.getRuntime().maxMemory() }.getOrDefault(64L * 1024 * 1024)
        return (heap / 6).coerceIn(MIN_BUDGET_BYTES, HARD_BUDGET_BYTES).toInt()
    }

    private val cache = object : LruCache<String, Bitmap>(budgetBytes()) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    /**
     * Cache key. Length and last-modified are part of it so a file replaced under
     * the same path never shows a stale preview.
     */
    fun keyFor(file: File, targetEdgePx: Int): String =
        "${file.absolutePath}|${file.length()}|${file.lastModified()}|$targetEdgePx"

    /**
     * Returns a cached preview, decoding one if needed.
     *
     * Must be called from a background thread: it performs file IO and a bitmap
     * decode. Returns null for unreadable or unsupported files, which the UI
     * renders as an icon placeholder instead of failing the whole screen.
     */
    fun get(file: File, targetEdgePx: Int): Bitmap? {
        if (!file.isFile) return null
        val edge = targetEdgePx.coerceIn(32, MAX_PREVIEW_EDGE_PX)
        val key = keyFor(file, edge)
        cache.get(key)?.let { cached ->
            if (!cached.isRecycled) return cached
            cache.remove(key)
        }
        val decoded = decode(file, edge) ?: return null
        // LruCache.put rejects zero/negative sizes; byteCount is always > 0 here.
        runCatching { cache.put(key, decoded) }
        return decoded
    }

    private fun decode(file: File, targetEdgePx: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching { BitmapFactory.decodeFile(file.absolutePath, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSizeFor(bounds.outWidth, bounds.outHeight, targetEdgePx)
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inScaled = false
        }
        return try {
            BitmapFactory.decodeFile(file.absolutePath, options)
        } catch (e: OutOfMemoryError) {
            // A preview is never worth crashing for: drop the cache and retry once
            // at half the resolution before giving up.
            clear()
            options.inSampleSize = options.inSampleSize * 2
            runCatching { BitmapFactory.decodeFile(file.absolutePath, options) }.getOrNull()
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Power-of-two sample size that keeps the decoded long edge at or just above
     * [targetEdgePx]. Pure arithmetic so it can be unit tested without Android.
     */
    fun sampleSizeFor(width: Int, height: Int, targetEdgePx: Int): Int {
        if (targetEdgePx <= 0) return 1
        val longEdge = max(width, height)
        var sample = 1
        while (longEdge / (sample * 2) >= targetEdgePx) {
            sample *= 2
        }
        return sample
    }

    fun evict(file: File) {
        val path = file.absolutePath
        runCatching {
            cache.snapshot().keys.filter { it.startsWith("$path|") }.forEach { cache.remove(it) }
        }
    }

    fun clear() = runCatching { cache.evictAll() }

    /** Test/diagnostic helper: current cached bitmap bytes. */
    fun sizeBytes(): Int = cache.size()
}
