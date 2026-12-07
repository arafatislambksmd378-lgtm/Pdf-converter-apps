package com.arena.pdfcreator.ui.tools.create

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.RotateLeft
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.arena.pdfcreator.core.image.ImageAlignment
import com.arena.pdfcreator.core.image.ImageFitMode
import com.arena.pdfcreator.core.pdf.Orientation
import com.arena.pdfcreator.core.pdf.PageSizeMm
import com.arena.pdfcreator.ui.designsystem.AppCard
import com.arena.pdfcreator.ui.designsystem.LabeledValue
import com.arena.pdfcreator.ui.designsystem.PrimaryButton
import com.arena.pdfcreator.ui.designsystem.ProgressDialog
import com.arena.pdfcreator.ui.designsystem.ScreenHeader
import com.arena.pdfcreator.ui.designsystem.SecondaryButton
import com.arena.pdfcreator.ui.filemanager.formatSize
import com.arena.pdfcreator.ui.i18n.AppStrings
import com.arena.pdfcreator.ui.theme.LocalPdfColors
import com.arena.pdfcreator.ui.theme.PdfType
import com.arena.pdfcreator.ui.theme.ScreenPadding
import com.arena.pdfcreator.ui.theme.SmallRadius

@Composable
fun ImagesToPdfScreen(
    strings: AppStrings,
    onBack: () -> Unit,
    onHome: () -> Unit,
    bottomBar: @Composable () -> Unit,
    viewModel: ImagesToPdfViewModel = hiltViewModel(),
    onCreated: (Long) -> Unit
) {
    val state by viewModel.imagesState.collectAsState()
    val toolState by viewModel.state.collectAsState()
    val context = LocalContext.current
    var showSettings by remember { mutableStateOf(false) }

    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(50)
    ) { uris -> if (uris.isNotEmpty()) viewModel.addUris(uris) }

    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris -> if (uris.isNotEmpty()) viewModel.addUris(uris) }

    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? -> if (uri != null) viewModel.addUris(listOf(uri)) }

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(title = "Images to PDF", onBack = onBack, onHome = onHome)
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = ScreenPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (state.images.isEmpty()) {
                DropZone(
                    strings = strings,
                    importing = state.importing,
                    onGallery = {
                        photoPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onFiles = { filePicker.launch(arrayOf("image/*")) }
                )
            } else {
                AppCard(modifier = Modifier.fillMaxWidth(), padding = 12) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Text(
                                "${state.images.size} ${strings.pages.replace("Pages", "images")}",
                                style = PdfType.cardTitle,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Spacer(Modifier.weight(1f))
                            Text(formatSize(state.totalBytes), style = PdfType.caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(Modifier.height(10.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            itemsIndexed(state.images) { index, item ->
                                ImageTile(
                                    item = item,
                                    onRemove = { viewModel.remove(index) },
                                    onRotateLeft = { viewModel.rotate(index, -90) },
                                    onRotateRight = { viewModel.rotate(index, 90) },
                                    onMoveLeft = { if (index > 0) viewModel.move(index, index - 1) },
                                    onMoveRight = { if (index < state.images.lastIndex) viewModel.move(index, index + 1) }
                                )
                            }
                            item {
                                AddTile {
                                    photoPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            AppCard(modifier = Modifier.fillMaxWidth()) {
                Column {
                    Text(
                        if (state.options.fitMode == ImageFitMode.ORIGINAL_QUALITY) strings.originalQuality else strings.customLayout,
                        style = PdfType.cardTitle,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        if (state.options.fitMode == ImageFitMode.ORIGINAL_QUALITY) strings.originalQualityDescription
                        else "Page size, DPI, margins and alignment are applied to every image.",
                        style = PdfType.caption,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    LabeledValue(strings.pageSize, if (state.options.fitMode == ImageFitMode.ORIGINAL_QUALITY) "Original size" else state.options.pageSize.label)
                    LabeledValue(strings.orientation, state.options.orientation.name.lowercase().replaceFirstChar { it.uppercase() })
                    LabeledValue(strings.dpi, "${state.options.dpi} DPI")
                    LabeledValue(strings.margins, if (state.options.marginMm == 0f) strings.noMargin else "${state.options.marginMm.toInt()} mm")
                    Spacer(Modifier.height(10.dp))
                    SecondaryButton(
                        text = if (showSettings) "Hide options" else strings.moreOptions,
                        onClick = { showSettings = !showSettings },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            if (showSettings) {
                PageSettingsPanel(
                    strings = strings,
                    state = state,
                    viewModel = viewModel
                )
            }
        }

        Column(modifier = Modifier.padding(horizontal = ScreenPadding, vertical = 10.dp)) {
            PrimaryButton(
                text = strings.createPdf,
                icon = Icons.Filled.ArrowForward,
                enabled = state.images.isNotEmpty() && !toolState.busy,
                testTag = "create_pdf",
                onClick = {
                    viewModel.createPdf("Images_${System.currentTimeMillis()}", onCreated)
                }
            )
        }
        bottomBar()
    }

    if (toolState.busy) {
        ProgressDialog(
            title = strings.creatingPdf,
            progress = toolState.progress,
            message = toolState.progressMessage ?: strings.processingMessage,
            onCancel = { viewModel.cancel() }
        )
    }
    toolState.error?.let { error ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { viewModel.clearError() },
            title = { Text(strings.failed) },
            text = { Text(error.detail ?: error.code.name) },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { viewModel.clearError() }) { Text(strings.done) }
            }
        )
    }
}

@Composable
private fun DropZone(
    strings: AppStrings,
    importing: Boolean,
    onGallery: () -> Unit,
    onFiles: () -> Unit
) {
    val colors = LocalPdfColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f), RoundedCornerShape(18.dp))
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.size(62.dp).clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center
        ) {
            if (importing) CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(26.dp))
            else Icon(Icons.Filled.Upload, contentDescription = null, tint = Color.White, modifier = Modifier.size(30.dp))
        }
        Spacer(Modifier.height(12.dp))
        Text(strings.selectImages, style = PdfType.label.copy(fontSize = 15.sp), color = MaterialTheme.colorScheme.onBackground)
        Text("or drag and drop", style = PdfType.caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            SecondaryButton(text = "Gallery", onClick = onGallery, modifier = Modifier.weight(1f), icon = Icons.Filled.PhotoLibrary)
            SecondaryButton(text = "Files", onClick = onFiles, modifier = Modifier.weight(1f), icon = Icons.Filled.Folder)
        }
    }
}

@Composable
private fun ImageTile(
    item: SelectedImage,
    onRemove: () -> Unit,
    onRotateLeft: () -> Unit,
    onRotateRight: () -> Unit,
    onMoveLeft: () -> Unit,
    onMoveRight: () -> Unit
) {
    val bitmap = remember(item.source.file.absolutePath) {
        val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = 6 }
        android.graphics.BitmapFactory.decodeFile(item.source.file.absolutePath, opts)
    }
    Column(modifier = Modifier.width(104.dp)) {
        Box(
            modifier = Modifier
                .width(104.dp)
                .height(104.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFFEDF1F7))
        ) {
            if (bitmap != null) {
                androidx.compose.foundation.Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = item.source.displayName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .rotate(item.rotation.toFloat())
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .size(22.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.45f))
                    .clickable { onRemove() },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.Close, contentDescription = "Remove", tint = Color.White, modifier = Modifier.size(13.dp))
            }
            Text(
                text = "${item.source.width}×${item.source.height}",
                style = PdfType.caption.copy(fontSize = 9.sp),
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(4.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.Black.copy(alpha = 0.45f))
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            IconButton(onClick = onRotateLeft, modifier = Modifier.size(24.dp)) {
                Icon(Icons.Filled.RotateLeft, contentDescription = "Rotate left", modifier = Modifier.size(14.dp))
            }
            IconButton(onClick = onMoveLeft, modifier = Modifier.size(24.dp)) {
                Icon(Icons.Filled.ArrowForward, contentDescription = "Move", modifier = Modifier.size(13.dp).rotate(180f))
            }
            IconButton(onClick = onMoveRight, modifier = Modifier.size(24.dp)) {
                Icon(Icons.Filled.ArrowForward, contentDescription = "Move", modifier = Modifier.size(13.dp))
            }
            IconButton(onClick = onRotateRight, modifier = Modifier.size(24.dp)) {
                Icon(Icons.Filled.RotateRight, contentDescription = "Rotate right", modifier = Modifier.size(14.dp))
            }
        }
    }
}

@Composable
private fun AddTile(onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .width(104.dp)
            .height(104.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f))
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(Icons.Filled.Add, contentDescription = "Add images", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(30.dp))
    }
}

@Composable
private fun PageSettingsPanel(
    strings: AppStrings,
    state: ImagesToPdfState,
    viewModel: ImagesToPdfViewModel
) {
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Page Settings", style = PdfType.cardTitle)

            SettingRow(title = strings.pageSize) {
                OptionChips(
                    options = PageSizeMm.entries.map { it.label },
                    selected = state.options.pageSize.label,
                    onSelect = { label -> PageSizeMm.fromLabel(label)?.let(viewModel::setPageSize) }
                )
            }
            SettingRow(title = strings.orientation) {
                OptionChips(
                    options = listOf("Portrait", "Landscape", "Auto"),
                    selected = state.options.orientation.name.lowercase().replaceFirstChar { it.uppercase() },
                    onSelect = { label ->
                        viewModel.setOrientation(
                            when (label) {
                                "Portrait" -> Orientation.PORTRAIT
                                "Landscape" -> Orientation.LANDSCAPE
                                else -> Orientation.AUTO
                            }
                        )
                    }
                )
            }
            SettingRow(title = strings.dpi) {
                OptionChips(
                    options = listOf("72", "96", "150", "200", "300", "600"),
                    selected = state.options.dpi.toString(),
                    onSelect = { viewModel.setDpi(it.toInt()) }
                )
            }
            SettingRow(title = strings.margins) {
                OptionChips(
                    options = listOf("0", "5", "10", "15", "20", "25"),
                    selected = state.options.marginMm.toInt().toString(),
                    onSelect = { viewModel.setMargin(it.toFloat()) }
                )
            }
            SettingRow(title = "Fit mode") {
                OptionChips(
                    options = listOf("Original", "Fit to page", "Fill page"),
                    selected = when (state.options.fitMode) {
                        ImageFitMode.ORIGINAL_QUALITY -> "Original"
                        ImageFitMode.FIT_IMAGE_TO_PAGE -> "Fit to page"
                        ImageFitMode.FIT_PAGE_TO_IMAGE -> "Fill page"
                        else -> "Original"
                    },
                    onSelect = { label ->
                        viewModel.setFitMode(
                            when (label) {
                                "Fit to page" -> ImageFitMode.FIT_IMAGE_TO_PAGE
                                "Fill page" -> ImageFitMode.FIT_PAGE_TO_IMAGE
                                else -> ImageFitMode.ORIGINAL_QUALITY
                            }
                        )
                    }
                )
            }
            SettingRow(title = "Layout") {
                OptionChips(
                    options = listOf("1 / page", "2 / page", "4 / page"),
                    selected = if (state.options.oneImagePerPage) "1 / page" else "${state.options.imagesPerPage} / page",
                    onSelect = { label ->
                        val count = label.substringBefore(" ").toIntOrNull() ?: 1
                        if (count <= 1) viewModel.setOneImagePerPage(true) else viewModel.setImagesPerPage(count)
                    }
                )
            }
            SettingRow(title = "Alignment") {
                OptionChips(
                    options = listOf("Top left", "Center", "Top right", "Bottom center"),
                    selected = when (state.options.alignment) {
                        ImageAlignment.TOP_LEFT -> "Top left"
                        ImageAlignment.CENTER -> "Center"
                        ImageAlignment.TOP_RIGHT -> "Top right"
                        else -> "Bottom center"
                    },
                    onSelect = { label ->
                        viewModel.setAlignment(
                            when (label) {
                                "Top left" -> ImageAlignment.TOP_LEFT
                                "Top right" -> ImageAlignment.TOP_RIGHT
                                "Bottom center" -> ImageAlignment.BOTTOM_CENTER
                                else -> ImageAlignment.CENTER
                            }
                        )
                    }
                )
            }
        }
    }
}

@Composable
private fun SettingRow(title: String, content: @Composable () -> Unit) {
    Column {
        Text(title, style = PdfType.caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(6.dp))
        content()
    }
}

@Composable
private fun OptionChips(options: List<String>, selected: String, onSelect: (String) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(options) { option ->
            val isSelected = option == selected
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(SmallRadius))
                    .background(if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                    .clickable { onSelect(option) }
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            ) {
                Text(
                    option,
                    style = PdfType.caption,
                    color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

