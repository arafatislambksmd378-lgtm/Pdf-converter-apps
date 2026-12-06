package com.arena.pdfcreator.ui.preview

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.arena.pdfcreator.database.DocumentEntity
import com.arena.pdfcreator.datastore.SettingsRepository
import com.arena.pdfcreator.domain.DocumentRepository
import com.arena.pdfcreator.ui.designsystem.AppCard
import com.arena.pdfcreator.ui.designsystem.LabeledValue
import com.arena.pdfcreator.ui.designsystem.SecondaryButton
import com.arena.pdfcreator.ui.designsystem.ScreenHeader
import com.arena.pdfcreator.ui.filemanager.formatSize
import com.arena.pdfcreator.ui.i18n.AppStrings
import com.arena.pdfcreator.ui.theme.PdfType
import com.arena.pdfcreator.ui.theme.ScreenPadding
import dagger.hilt.android.lifecycle.HiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.arena.pdfcreator.pdf.PdfToImagesEngine
import java.io.File
import javax.inject.Inject

data class PreviewState(
    val document: DocumentEntity? = null,
    val pageCount: Int = 0,
    val renderedPages: List<android.graphics.Bitmap> = emptyList(),
    val loading: Boolean = true,
    val error: String? = null
)

@HiltViewModel
class PdfPreviewViewModel @Inject constructor(
    private val repository: DocumentRepository,
    private val renderer: PdfToImagesEngine
) : ViewModel() {
    private val _state = MutableStateFlow(PreviewState())
    val state: StateFlow<PreviewState> = _state

    fun load(documentId: Long) {
        viewModelScope.launch {
            _state.value = PreviewState(loading = true)
            val docs = (repository.observeAll() as? kotlinx.coroutines.flow.Flow<*>) // not used
            val entity = withContext(Dispatchers.IO) {
                // read directly through DAO-backed repo
                repositoryDocument(documentId)
            }
            if (entity == null) {
                _state.value = PreviewState(loading = false, error = "Document not found")
                return@launch
            }
            val file = File(entity.uri)
            if (!file.exists()) {
                _state.value = PreviewState(loading = false, error = "File is missing on disk")
                return@launch
            }
            val bitmaps = withContext(Dispatchers.IO) {
                val total = entity.pageCount.coerceAtLeast(1).coerceAtMost(6)
                (0 until total).mapNotNull { index -> renderer.renderPageBitmap(file, index, 420) }
            }
            _state.value = PreviewState(
                document = entity,
                pageCount = entity.pageCount,
                renderedPages = bitmaps,
                loading = false
            )
            repository.touchOpened(documentId)
        }
    }

    private suspend fun repositoryDocument(id: Long): DocumentEntity? = repository.documentById(id)
}

@Composable
fun PdfPreviewScreen(
    documentId: Long,
    strings: AppStrings,
    onBack: () -> Unit,
    onHome: () -> Unit,
    viewModel: PdfPreviewViewModel = androidx.hilt.navigation.compose.hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycleCompat()
    val context = LocalContext.current
    LaunchedEffect(documentId) { viewModel.load(documentId) }

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(title = state.document?.displayName ?: "PDF", onBack = onBack, onHome = onHome)
        if (state.loading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Column
        }
        if (state.error != null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(state.error ?: "", style = PdfType.body, color = MaterialTheme.colorScheme.error)
            }
            return@Column
        }
        state.document?.let { doc ->
            Column(modifier = Modifier.padding(horizontal = ScreenPadding)) {
                AppCard(modifier = Modifier.fillMaxWidth()) {
                    Column {
                        LabeledValue(strings.fileSize, formatSize(doc.sizeBytes))
                        LabeledValue(strings.pageCount, doc.pageCount.toString())
                        LabeledValue("Source", doc.source.replaceFirstChar { it.uppercase() })
                    }
                }
                Spacer(Modifier.height(12.dp))
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(vertical = 4.dp)
                ) {
                    items(state.renderedPages) { bitmap ->
                        Box(
                            modifier = Modifier
                                .width(210.dp)
                                .height(290.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White)
                        ) {
                            androidx.compose.foundation.Image(
                                bitmap = bitmap.asImageBitmap(),
                                contentDescription = "Page preview",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = androidx.compose.ui.layout.ContentScale.Fit
                            )
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                androidx.compose.foundation.layout.Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SecondaryButton(
                        text = strings.open,
                        icon = Icons.Filled.OpenInNew,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            val file = File(doc.uri)
                            if (file.exists()) {
                                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                                val intent = Intent(Intent.ACTION_VIEW).apply {
                                    setDataAndType(uri, "application/pdf")
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                runCatching { context.startActivity(intent) }
                            }
                        }
                    )
                    SecondaryButton(
                        text = strings.share,
                        icon = Icons.Filled.Share,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            val file = File(doc.uri)
                            if (file.exists()) {
                                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "application/pdf"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(intent, "Share PDF"))
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun <T> StateFlow<T>.collectAsStateWithLifecycleCompat(): androidx.compose.runtime.State<T> =
    androidx.compose.runtime.collectAsState(this, this.value)
