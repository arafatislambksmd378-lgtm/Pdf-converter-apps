package com.arena.pdfcreator.ui.tools.create

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arena.pdfcreator.datastore.SettingsRepository
import com.arena.pdfcreator.domain.DocumentRepository
import com.arena.pdfcreator.file.FileStore
import com.arena.pdfcreator.pdf.PdfToImagesEngine
import com.arena.pdfcreator.ui.designsystem.AppCard
import com.arena.pdfcreator.ui.designsystem.PrimaryButton
import com.arena.pdfcreator.ui.designsystem.SecondaryButton
import com.arena.pdfcreator.ui.designsystem.ScreenHeader
import com.arena.pdfcreator.ui.filemanager.formatSize
import com.arena.pdfcreator.ui.i18n.AppStrings
import com.arena.pdfcreator.ui.theme.LocalPdfColors
import com.arena.pdfcreator.ui.theme.PdfType
import com.arena.pdfcreator.ui.theme.ScreenPadding
import com.arena.pdfcreator.ui.tools.openFile
import com.arena.pdfcreator.ui.tools.shareFile
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

data class SuccessState(
    val loading: Boolean = true,
    val file: String? = null,
    val thumbnail: android.graphics.Bitmap? = null,
    val missing: Boolean = false
)

@HiltViewModel
class SuccessViewModel @Inject constructor(
    private val repository: DocumentRepository,
    private val renderer: PdfToImagesEngine,
    private val fileStore: FileStore
) : ViewModel() {

    private val _state = MutableStateFlow(SuccessState())
    val state: StateFlow<SuccessState> = _state

    fun load(documentId: Long) {
        viewModelScope.launch {
            val entity = repository.documentById(documentId)
            if (entity == null) {
                _state.value = SuccessState(loading = false, missing = true)
                return@launch
            }
            val file = File(entity.uri)
            if (!file.exists() || file.length() == 0L) {
                _state.value = SuccessState(loading = false, missing = true)
                return@launch
            }
            val thumb = withContext(Dispatchers.IO) { renderer.renderPageBitmap(file, 0, 640) }
            _state.value = SuccessState(loading = false, file = file.absolutePath, thumbnail = thumb)
        }
    }

    fun documentName(documentId: Long, onName: (String) -> Unit) {
        viewModelScope.launch {
            onName(repository.documentById(documentId)?.displayName ?: "document.pdf")
        }
    }
}

@Composable
fun ImagesToPdfSuccessScreen(
    documentId: Long,
    strings: AppStrings,
    onBack: () -> Unit,
    onHome: () -> Unit,
    onCreateAnother: () -> Unit,
    viewModel: SuccessViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    var documentName by remember { mutableStateOf("") }
    LaunchedEffect(documentId) {
        viewModel.load(documentId)
        viewModel.documentName(documentId) { documentName = it }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(title = strings.pdfCreated, onBack = onBack, onHome = onHome)
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = ScreenPadding),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (state.loading) {
                CircularProgressIndicator(modifier = Modifier.padding(40.dp))
                return@Column
            }
            if (state.missing) {
                Text(
                    "The generated file could not be found.",
                    style = PdfType.body,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(24.dp)
                )
                return@Column
            }
            val file = state.file?.let { File(it) }
            Box(
                modifier = Modifier
                    .padding(top = 6.dp)
                    .size(96.dp)
                    .clip(CircleShape)
                    .background(LocalPdfColors.current.success.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Filled.CheckCircle,
                    contentDescription = null,
                    tint = LocalPdfColors.current.success,
                    modifier = Modifier.size(54.dp)
                )
            }
            Spacer(Modifier.height(14.dp))
            Text(
                strings.pdfCreated,
                style = PdfType.display.copy(fontSize = 20.sp),
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(4.dp))
            Text(documentName, style = PdfType.caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                "${formatSize(file?.length() ?: 0)} · ${viewPageCount(file)} pages",
                style = PdfType.caption,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(16.dp))
            AppCard(modifier = Modifier.fillMaxWidth(), padding = 12) {
                val thumb = state.thumbnail
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1.45f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFFEDF1F7)),
                    contentAlignment = Alignment.Center
                ) {
                    if (thumb != null) {
                        androidx.compose.foundation.Image(
                            bitmap = thumb.asImageBitmap(),
                            contentDescription = "First page preview",
                            modifier = Modifier.fillMaxSize().padding(6.dp),
                            contentScale = androidx.compose.ui.layout.ContentScale.Fit
                        )
                    } else {
                        Text("PDF", style = PdfType.title, color = Color(0xFFB5C0CF))
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            PrimaryButton(
                text = strings.saveToDevice,
                icon = Icons.Filled.Download,
                onClick = {
                    file?.let {
                        val share = Intent(Intent.ACTION_SEND).apply {
                            type = "application/pdf"
                            putExtra(
                                Intent.EXTRA_STREAM,
                                androidx.core.content.FileProvider.getUriForFile(
                                    context, "${context.packageName}.fileprovider", it
                                )
                            )
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        runCatching {
                            context.startActivity(Intent.createChooser(share, "Save PDF"))
                        }
                    }
                }
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                SecondaryButton(strings.share, {
                    file?.let { shareFile(context, it) }
                }, Modifier.weight(1f), icon = Icons.Filled.Share)
                SecondaryButton(strings.open, {
                    file?.let { openFile(context, it) }
                }, Modifier.weight(1f), icon = Icons.Filled.OpenInNew)
            }
            Spacer(Modifier.height(8.dp))
            SecondaryButton(strings.createAnother, onCreateAnother, Modifier.fillMaxWidth())
            Spacer(Modifier.height(20.dp))
        }
    }
}

private fun viewPageCount(file: File?): Int {
    if (file == null || !file.exists()) return 0
    return runCatching { com.arena.pdfcreator.pdf.PdfIo.pageCount(file) }.getOrDefault(0)
}
