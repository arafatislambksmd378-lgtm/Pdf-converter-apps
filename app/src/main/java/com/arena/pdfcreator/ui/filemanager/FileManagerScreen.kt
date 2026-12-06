package com.arena.pdfcreator.ui.filemanager

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.arena.pdfcreator.database.DocumentEntity
import com.arena.pdfcreator.ui.designsystem.EmptyState
import com.arena.pdfcreator.ui.designsystem.ScreenHeader
import com.arena.pdfcreator.ui.i18n.AppStrings
import com.arena.pdfcreator.ui.theme.CardRadius
import com.arena.pdfcreator.ui.theme.LocalPdfColors
import com.arena.pdfcreator.ui.theme.PdfType
import com.arena.pdfcreator.ui.theme.ScreenPadding
import java.io.File

private enum class SortMode { DATE, NAME, SIZE }

@Composable
fun FileManagerScreen(
    title: String,
    documents: List<DocumentEntity>,
    strings: AppStrings,
    onBack: () -> Unit,
    onHome: () -> Unit,
    onOpenDocument: (DocumentEntity) -> Unit,
    onDelete: (List<Long>) -> Unit,
    onRename: (Long, String) -> Unit,
    onToggleFavorite: (Long, Boolean) -> Unit,
    bottomBar: @Composable () -> Unit,
    showTabs: Boolean = true,
    emptyTitle: String = "",
    emptyMessage: String = ""
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var sort by remember { mutableStateOf(SortMode.DATE) }
    var sortMenu by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(setOf<Long>()) }
    var renameTarget by remember { mutableStateOf<DocumentEntity?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    val filtered = remember(documents, query, sort) {
        documents
            .filter { query.isBlank() || it.displayName.contains(query, true) }
            .sortedWith(
                when (sort) {
                    SortMode.DATE -> compareByDescending<DocumentEntity> { it.modifiedAt }
                    SortMode.NAME -> compareBy { it.displayName.lowercase() }
                    SortMode.SIZE -> compareByDescending { it.sizeBytes }
                }
            )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(
            title = title,
            onBack = onBack,
            onHome = onHome,
            actions = {
                Box {
                    IconButton(onClick = { sortMenu = true }) {
                        Icon(Icons.Filled.Search, contentDescription = strings.sortBy, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                        DropdownMenuItem(text = { Text(strings.date) }, onClick = { sort = SortMode.DATE; sortMenu = false })
                        DropdownMenuItem(text = { Text(strings.name) }, onClick = { sort = SortMode.NAME; sortMenu = false })
                        DropdownMenuItem(text = { Text(strings.size) }, onClick = { sort = SortMode.SIZE; sortMenu = false })
                    }
                }
            }
        )

        SearchField(query, strings.search) { query = it }

        if (selected.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = ScreenPadding, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("${selected.size} selected", style = PdfType.label, color = MaterialTheme.colorScheme.primary)
                Row {
                    TextButton(onClick = { selected = emptySet() }) { Text(strings.cancel) }
                    TextButton(onClick = { confirmDelete = true }) {
                        Text(strings.delete, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                EmptyState(
                    icon = Icons.Filled.FolderOpen,
                    title = emptyTitle.ifBlank { strings.noFilesYet },
                    message = emptyMessage.ifBlank { strings.noFilesMessage }
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = ScreenPadding, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filtered, key = { it.id }) { doc ->
                    DocumentRow(
                        doc = doc,
                        strings = strings,
                        selected = selected.contains(doc.id),
                        onToggleSelect = {
                            selected = if (selected.contains(doc.id)) selected - doc.id else selected + doc.id
                        },
                        onOpen = { onOpenDocument(doc) },
                        onShare = { shareDocument(context, File(doc.uri)) },
                        onFavorite = { onToggleFavorite(doc.id, !doc.isFavorite) },
                        onRename = { renameTarget = doc }
                    )
                }
            }
        }
        bottomBar()
    }

    renameTarget?.let { doc ->
        var value by remember(doc.id) { mutableStateOf(doc.displayName) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text(strings.rename) },
            text = {
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    singleLine = true,
                    label = { Text(strings.name) }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (value.isNotBlank()) onRename(doc.id, value.trim())
                    renameTarget = null
                }) { Text(strings.save) }
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text(strings.cancel) } }
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(strings.delete) },
            text = { Text("This removes the generated file from the app. Source files you imported are never deleted.") },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(selected.toList())
                    selected = emptySet()
                    confirmDelete = false
                }) { Text(strings.delete, color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(strings.cancel) } }
        )
    }
}

@Composable
private fun SearchField(query: String, placeholder: String, onChange: (String) -> Unit) {
    val colors = LocalPdfColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = ScreenPadding)
            .height(46.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(colors.cardBackground)
            .border(1.dp, colors.border, RoundedCornerShape(13.dp))
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        androidx.compose.foundation.text.BasicTextField(
            value = query,
            onValueChange = onChange,
            singleLine = true,
            textStyle = PdfType.body.copy(color = MaterialTheme.colorScheme.onBackground),
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
                Box {
                    if (query.isEmpty()) Text(placeholder, style = PdfType.body, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    inner()
                }
            }
        )
    }
}

@Composable
private fun DocumentRow(
    doc: DocumentEntity,
    strings: AppStrings,
    selected: Boolean,
    onToggleSelect: () -> Unit,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onFavorite: () -> Unit,
    onRename: () -> Unit
) {
    val colors = LocalPdfColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(CardRadius))
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f) else colors.cardBackground)
            .border(1.dp, colors.border, RoundedCornerShape(CardRadius))
            .clickable { onOpen() }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(44.dp).clip(RoundedCornerShape(12.dp))
                .background(Color(0xFFFFEEEC)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.Description, contentDescription = null, tint = Color(0xFFE23B2E), modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(doc.displayName, style = PdfType.label, color = MaterialTheme.colorScheme.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${formatSize(doc.sizeBytes)} · ${doc.pageCount} ${strings.pages} · ${formatDate(doc.modifiedAt)}",
                style = PdfType.caption,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = onFavorite, modifier = Modifier.size(34.dp)) {
            Icon(
                if (doc.isFavorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                contentDescription = strings.favorites,
                tint = if (doc.isFavorite) Color(0xFFF59E0B) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                modifier = Modifier.size(18.dp)
            )
        }
        IconButton(onClick = onShare, modifier = Modifier.size(34.dp)) {
            Icon(Icons.Filled.Share, contentDescription = strings.share, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(17.dp))
        }
        IconButton(onClick = onToggleSelect, modifier = Modifier.size(34.dp)) {
            Icon(Icons.Filled.Delete, contentDescription = strings.delete, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(17.dp))
        }
        IconButton(onClick = onRename, modifier = Modifier.size(34.dp)) {
            Icon(Icons.Filled.Edit, contentDescription = strings.rename, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(17.dp))
        }
    }
}

fun shareDocument(context: android.content.Context, file: File) {
    if (!file.exists()) return
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "application/pdf"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, "Share PDF"))
}

fun formatSize(bytes: Long): String = when {
    bytes >= 1024L * 1024 * 1024 -> String.format("%.2f GB", bytes / (1024.0 * 1024 * 1024))
    bytes >= 1024L * 1024 -> String.format("%.1f MB", bytes / (1024.0 * 1024))
    bytes >= 1024 -> String.format("%.0f KB", bytes / 1024.0)
    else -> "$bytes B"
}

fun formatDate(timestamp: Long): String {
    val cal = java.util.Calendar.getInstance().apply { timeInMillis = timestamp }
    val today = java.util.Calendar.getInstance()
    return if (cal.get(java.util.Calendar.YEAR) == today.get(java.util.Calendar.YEAR) &&
        cal.get(java.util.Calendar.DAY_OF_YEAR) == today.get(java.util.Calendar.DAY_OF_YEAR)
    ) {
        String.format("%02d:%02d", cal.get(java.util.Calendar.HOUR_OF_DAY), cal.get(java.util.Calendar.MINUTE))
    } else {
        String.format(
            "%d-%02d-%02d",
            cal.get(java.util.Calendar.YEAR),
            cal.get(java.util.Calendar.MONTH) + 1,
            cal.get(java.util.Calendar.DAY_OF_MONTH)
        )
    }
}
