package com.arena.pdfcreator.ui.tools.optimize

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.viewModelScope
import com.arena.pdfcreator.core.pdf.PdfOperationResult
import com.arena.pdfcreator.domain.DocumentRepository
import com.arena.pdfcreator.file.FileStore
import com.arena.pdfcreator.pdf.CompressEngine
import com.arena.pdfcreator.ui.designsystem.AppCard
import com.arena.pdfcreator.ui.i18n.AppStrings
import com.arena.pdfcreator.ui.theme.LocalPdfColors
import com.arena.pdfcreator.ui.theme.PdfType
import com.arena.pdfcreator.ui.tools.InfoNote
import com.arena.pdfcreator.ui.tools.PdfPickerCard
import com.arena.pdfcreator.ui.tools.SinglePdfToolViewModel
import com.arena.pdfcreator.ui.tools.ToolFeedback
import com.arena.pdfcreator.ui.tools.ToolResult
import com.arena.pdfcreator.ui.tools.ToolScreenLayout
import com.arena.pdfcreator.ui.tools.rememberPdfPicker
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject

data class CompressState(
    val level: CompressEngine.Level = CompressEngine.Level.MEDIUM,
    val custom: CompressEngine.Options = CompressEngine.Options.of(CompressEngine.Level.CUSTOM),
    val removeMetadata: Boolean = false
) {
    fun toOptions(): CompressEngine.Options = when (level) {
        CompressEngine.Level.CUSTOM -> custom.copy(removeMetadata = removeMetadata)
        else -> CompressEngine.Options.of(level).copy(removeMetadata = removeMetadata)
    }
}

@HiltViewModel
class CompressPdfViewModel @Inject constructor(
    fileStore: FileStore,
    repository: DocumentRepository,
    private val engine: CompressEngine
) : SinglePdfToolViewModel(fileStore, repository) {

    private val _compress = MutableStateFlow(CompressState())
    val compress: StateFlow<CompressState> = _compress

    fun setLevel(level: CompressEngine.Level) = _compress.update { it.copy(level = level) }
    fun setRemoveMetadata(enabled: Boolean) = _compress.update { it.copy(removeMetadata = enabled) }
    fun setCustomDpi(dpi: Int) = _compress.update { it.copy(custom = it.custom.copy(targetDpi = dpi)) }
    fun setCustomQuality(quality: Int) = _compress.update { it.copy(custom = it.custom.copy(jpegQuality = quality)) }
    fun setSubsample(enabled: Boolean) = _compress.update { it.copy(custom = it.custom.copy(subsampleImages = enabled)) }
    fun setRecompress(enabled: Boolean) = _compress.update { it.copy(custom = it.custom.copy(recompressImages = enabled)) }

    fun compressPdf() {
        val input = _input.value ?: return
        val options = _compress.value.toOptions()
        runTool(
            toolId = "compress",
            summary = input.displayName,
            block = {
                val output = fileStore.newDocumentPath("${input.displayName.substringBeforeLast('.')}_compressed")
                engine.compress(
                    CompressEngine.Request(input.local, output, options),
                    progressListener,
                    cancellation
                )
            },
            onSuccess = { result: PdfOperationResult ->
                val stats = engine.lastStats
                val (published, id) = publish(result.primary, "compress")
                ToolResult(
                    files = listOf(published.absolutePath),
                    pageCount = result.pageCount,
                    originalBytes = result.originalSizeBytes,
                    outputBytes = published.length(),
                    primaryDocumentId = id,
                    summary = stats?.let { "${it.savingsPercent}% smaller" } ?: "compressed"
                )
            }
        )
    }
}

@Composable
fun CompressPdfScreen(
    strings: AppStrings,
    onBack: () -> Unit,
    onHome: () -> Unit,
    bottomBar: @Composable () -> Unit,
    viewModel: CompressPdfViewModel = hiltViewModel()
) {
    val input by viewModel.input.collectAsState()
    val state by viewModel.compress.collectAsState()
    val tool by viewModel.state.collectAsState()
    val pick = rememberPdfPicker(viewModel::select)

    ToolScreenLayout(
        title = "Compress PDF",
        strings = strings,
        onBack = onBack,
        onHome = onHome,
        bottomBar = bottomBar,
        actionLabel = strings.compressPdf,
        actionEnabled = input != null && !tool.busy,
        onAction = viewModel::compressPdf
    ) {
        PdfPickerCard(input, strings, pick, viewModel::clearInput)

        AppCard(modifier = Modifier.fillMaxWidth()) {
            Column {
                Text(strings.compressionLevel, style = PdfType.cardTitle)
                Spacer(Modifier.height(6.dp))
                listOf(
                    CompressEngine.Level.LOW to strings.lowSmallSize,
                    CompressEngine.Level.MEDIUM to strings.mediumRecommended,
                    CompressEngine.Level.HIGH to strings.highBestQuality,
                    CompressEngine.Level.CUSTOM to "${strings.custom} (DPI + quality)"
                ).forEach { (level, label) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { viewModel.setLevel(level) }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = state.level == level, onClick = { viewModel.setLevel(level) })
                        Text(label, style = PdfType.body, color = MaterialTheme.colorScheme.onBackground)
                    }
                }

                if (state.level == CompressEngine.Level.CUSTOM) {
                    Spacer(Modifier.height(8.dp))
                    Text("Target DPI: ${state.custom.targetDpi}", style = PdfType.caption)
                    Slider(
                        value = state.custom.targetDpi.toFloat(),
                        onValueChange = { viewModel.setCustomDpi(it.toInt()) },
                        valueRange = 72f..300f,
                        steps = 5
                    )
                    Text("JPEG quality: ${state.custom.jpegQuality}", style = PdfType.caption)
                    Slider(
                        value = state.custom.jpegQuality.toFloat(),
                        onValueChange = { viewModel.setCustomQuality(it.toInt()) },
                        valueRange = 30f..95f
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = state.custom.subsampleImages, onCheckedChange = viewModel::setSubsample)
                        Text("Downsample large images", style = PdfType.body)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = state.custom.recompressImages, onCheckedChange = viewModel::setRecompress)
                        Text("Re-encode images", style = PdfType.body)
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                    Checkbox(checked = state.removeMetadata, onCheckedChange = viewModel::setRemoveMetadata)
                    Text("Remove metadata", style = PdfType.body)
                }
            }
        }

        AppCard(modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("ℹ", style = PdfType.title, color = MaterialTheme.colorScheme.primary)
                Text(
                    "Quality is maintained as much as possible. Downsampling and re-encoding reduce image fidelity — the original file is always kept.",
                    style = PdfType.caption,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 10.dp)
                )
            }
        }

        if (tool.result != null) {
            val result = tool.result!!
            AppCard(modifier = Modifier.fillMaxWidth()) {
                Column {
                    Text("Result", style = PdfType.cardTitle)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        Column {
                            Text(com.arena.pdfcreator.ui.filemanager.formatSize(result.originalBytes), style = PdfType.label)
                            Text("Before", style = PdfType.caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Column {
                            Text(com.arena.pdfcreator.ui.filemanager.formatSize(result.outputBytes), style = PdfType.label, color = LocalPdfColors.current.success)
                            Text("After", style = PdfType.caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (result.originalBytes > 0) {
                            Column {
                                val saved = ((1f - result.outputBytes.toFloat() / result.originalBytes) * 100).toInt()
                                Text("${saved.coerceAtLeast(0)}%", style = PdfType.label, color = LocalPdfColors.current.success)
                                Text("Saved", style = PdfType.caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
        InfoNote("Compression happens entirely on your device using local PDF re-encoding.")
    }

    ToolFeedback(tool, strings, viewModel::clearError, viewModel::cancel)
}

@Composable
fun OptimizePdfScreen(
    strings: AppStrings,
    onBack: () -> Unit,
    onHome: () -> Unit,
    onOpenCompress: () -> Unit,
    onOpenFlatten: () -> Unit,
    onOpenLinearize: () -> Unit,
    onOpenMetadata: () -> Unit
) {
    ToolScreenLayout(title = "Optimize PDF", strings = strings, onBack = onBack, onHome = onHome) {
        AppCard(modifier = Modifier.fillMaxWidth(), onClick = onOpenCompress) {
            Column {
                Text("Compress PDF", style = PdfType.cardTitle)
                Text("Reduce file size with real image resampling", style = PdfType.caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        AppCard(modifier = Modifier.fillMaxWidth(), onClick = onOpenFlatten) {
            Column {
                Text("Flatten PDF", style = PdfType.cardTitle)
                Text("Merge form fields and annotations into page content", style = PdfType.caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        AppCard(modifier = Modifier.fillMaxWidth(), onClick = onOpenLinearize) {
            Column {
                Text("Linearize PDF", style = PdfType.cardTitle)
                Text("Rewrite the document for fast sequential loading", style = PdfType.caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        AppCard(modifier = Modifier.fillMaxWidth(), onClick = onOpenMetadata) {
            Column {
                Text("Remove Metadata", style = PdfType.cardTitle)
                Text("Strip author, title and producer fields", style = PdfType.caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        InfoNote("All optimization runs locally. The source document is never modified.")
    }
}
