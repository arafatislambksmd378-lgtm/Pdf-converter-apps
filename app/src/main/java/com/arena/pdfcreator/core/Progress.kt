package com.arena.pdfcreator.core

/**
 * Progress reported by every long running engine.
 *
 * @param step human readable stage identifier (already localized by the screen)
 * @param done units completed
 * @param total total units, 0 when indeterminate
 */
data class ProcessingProgress(
    val done: Int = 0,
    val total: Int = 0,
    val message: String? = null
) {
    val fraction: Float?
        get() = if (total > 0) (done.toFloat() / total.toFloat()).coerceIn(0f, 1f) else null

    companion object {
        val Indeterminate = ProcessingProgress()
    }
}

/** Callback used by engines. Implementations must be cheap and non blocking. */
fun interface ProgressListener {
    fun onProgress(progress: ProcessingProgress)
}

/** Cancellation support. Engines poll [checkCancelled] inside their loops. */
class CancellationToken {
    @Volatile
    var isCancelled: Boolean = false
        private set

    fun cancel() {
        isCancelled = true
    }

    fun checkCancelled() {
        if (isCancelled) throw CancelledException()
    }
}

class CancelledException : RuntimeException("Operation cancelled")
