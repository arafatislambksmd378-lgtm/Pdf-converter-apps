package com.arena.pdfcreator.core

/**
 * A tiny result type used across the processing layer. Never throws across the
 * boundary between a PDF engine and the UI layer.
 */
sealed interface AppResult<out T> {
    data class Success<T>(val value: T) : AppResult<T>
    data class Failure(val error: AppError) : AppResult<Nothing>
}

/** Domain level error with a stable code that the UI layer can localize. */
data class AppError(
    val code: ErrorCode,
    val detail: String? = null,
    val cause: Throwable? = null
) {
    fun message(localizer: (ErrorCode) -> String): String =
        listOfNotNull(localizer(code), detail?.takeIf { it.isNotBlank() })
            .joinToString(separator = " ")
}

enum class AppErrorCode {
    FILE_NOT_FOUND,
    FILE_NOT_READABLE,
    UNSUPPORTED_FORMAT,
    INVALID_PDF,
    ENCRYPTED_PDF,
    WRONG_PASSWORD,
    NO_PAGES_SELECTED,
    EMPTY_SELECTION,
    OUTPUT_WRITE_FAILED,
    OUT_OF_MEMORY,
    INSUFFICIENT_STORAGE,
    CANCELLED,
    NOT_SUPPORTED,
    UNKNOWN
}

typealias ErrorCode = AppErrorCode

inline fun <T> runCatchingApp(block: () -> T): AppResult<T> =
    try {
        AppResult.Success(block())
    } catch (t: Throwable) {
        AppResult.Failure(t.toAppError())
    }

fun Throwable.toAppError(): AppError = toAppErrorOf(this)

fun toAppErrorOf(t: Throwable): AppError {
    val self = t
    val mapped = when (self) {
        is java.io.FileNotFoundException -> AppErrorCode.FILE_NOT_FOUND
        is SecurityException -> AppErrorCode.FILE_NOT_READABLE
        is OutOfMemoryError -> AppErrorCode.OUT_OF_MEMORY
        is java.io.IOException -> AppErrorCode.INVALID_PDF
        is IllegalArgumentException -> AppErrorCode.UNSUPPORTED_FORMAT
        else -> AppErrorCode.UNKNOWN
    }
    return AppError(mapped, self.message, self)
}

fun <T> AppResult<T>.getOrNull(): T? = (this as? AppResult.Success)?.value

fun <T> AppResult<T>.errorOrNull(): AppError? = (this as? AppResult.Failure)?.error
