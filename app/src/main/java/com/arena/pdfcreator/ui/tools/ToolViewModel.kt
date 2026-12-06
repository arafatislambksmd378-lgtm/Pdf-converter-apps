package com.arena.pdfcreator.ui.tools

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arena.pdfcreator.core.AppError
import com.arena.pdfcreator.core.CancellationToken
import com.arena.pdfcreator.core.ProgressListener
import com.arena.pdfcreator.domain.DocumentRepository
import com.arena.pdfcreator.file.FileStore
import com.arena.pdfcreator.pdf.PdfIo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Common state for every tool screen. */
data class ToolUiState(
    val busy: Boolean = false,
    val progress: Float? = null,
    val progressMessage: String? = null,
    val result: ToolResult? = null,
    val error: AppError? = null,
    val warnings: List<String> = emptyList()
)

data class ToolResult(
    val files: List<String>,
    val pageCount: Int = 0,
    val originalBytes: Long = 0,
    val outputBytes: Long = 0,
    val primaryDocumentId: Long? = null,
    val summary: String = "",
    val directory: String? = null
)

/** Base class that wires progress, cancellation, history and error mapping. */
abstract class BaseToolViewModel(
    protected val fileStore: FileStore,
    protected val repository: DocumentRepository
) : ViewModel() {

    private val _state = MutableStateFlow(ToolUiState())
    val state: StateFlow<ToolUiState> = _state

    protected var cancellation = CancellationToken()

    protected val progressListener = ProgressListener { progress ->
        _state.update {
            it.copy(progress = progress.fraction, progressMessage = progress.message)
        }
    }

    fun cancel() {
        cancellation.cancel()
    }

    protected fun resetState() {
        _state.value = ToolUiState()
        cancellation = CancellationToken()
    }

    protected fun clearError() = _state.update { it.copy(error = null) }

    /**
     * Runs [block] off the main thread with progress reporting and a guaranteed
     * cancellation token. Failures are mapped to domain errors, never thrown.
     */
    protected fun <T> runTool(
        toolId: String,
        summary: String,
        block: suspend () -> T,
        onSuccess: suspend (T) -> ToolResult
    ) {
        viewModelScope.launch {
            cancellation = CancellationToken()
            _state.update {
                it.copy(
                    busy = true,
                    error = null,
                    result = null,
                    progress = null,
                    progressMessage = null,
                    warnings = emptyList()
                )
            }
            try {
                val value = withContext(Dispatchers.IO) { block() }
                val result = withContext(Dispatchers.IO) { onSuccess(value) }
                _state.update { it.copy(busy = false, progress = 1f, result = result) }
                if (keepHistory()) {
                    repository.recordHistory(toolId, summary, "ok", result.files, success = true)
                }
            } catch (e: com.arena.pdfcreator.core.CancelledException) {
                _state.update { it.copy(busy = false, progress = null, error = null) }
            } catch (e: OutOfMemoryError) {
                _state.update { it.copy(busy = false, progress = null, error = AppError(com.arena.pdfcreator.core.AppErrorCode.OUT_OF_MEMORY, e.message, e)) }
            } catch (e: Throwable) {
                val error = com.arena.pdfcreator.core.toAppError(e).let { mapped ->
                    AppError(mapped.code, e.message ?: mapped.detail, e)
                }
                _state.update { it.copy(busy = false, progress = null, error = error) }
                if (keepHistory()) {
                    repository.recordHistory(toolId, summary, "failed", emptyList(), success = false, errorCode = error.code.name)
                }
            }
        }
    }

    protected open fun keepHistory(): Boolean = true

    /** Copies a SAF PDF into app storage and returns its local file. */
    protected suspend fun importPdf(uri: Uri): File = withContext(Dispatchers.IO) {
        when (val result = fileStore.cachePdf(uri)) {
            is com.arena.pdfcreator.core.AppResult.Success -> result.value
            is com.arena.pdfcreator.core.AppResult.Failure -> throw ToolFailure(result.error)
        }
    }

    protected suspend fun importImage(uri: Uri): File = withContext(Dispatchers.IO) {
        when (val result = fileStore.cacheImageFor(uri)) {
            is com.arena.pdfcreator.core.AppResult.Success -> result.value
            is com.arena.pdfcreator.core.AppResult.Failure -> throw ToolFailure(result.error)
        }
    }

    /** Registers a produced PDF so the file manager shows it, then returns its id. */
    protected suspend fun publish(
        file: File,
        originTool: String,
        source: String = "created"
    ): Pair<File, Long> = withContext(Dispatchers.IO) {
        val published = when (val result = fileStore.publish(file)) {
            is com.arena.pdfcreator.core.AppResult.Success -> result.value
            is com.arena.pdfcreator.core.AppResult.Failure -> file
        }
        val id = repository.registerFile(published, source = source, originTool = originTool)
        published to id
    }

    protected fun pdfPageCount(file: File): Int = runCatching { PdfIo.pageCount(file) }.getOrDefault(0)
}

class ToolFailure(val error: AppError) : IllegalStateException(error.detail ?: error.code.name)
