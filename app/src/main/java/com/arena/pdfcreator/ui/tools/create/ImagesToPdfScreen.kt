package com.arena.pdfcreator.ui.tools.create

import android.annotation.SuppressLint
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.RotateLeft
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.arena.pdfcreator.core.image.ImageAlignment
import com.arena.pdfcreator.core.image.ImageFitMode
import com.arena.pdfcreator.core.image.ImageThumbnails
import com.arena.pdfcreator.core.pdf.Orientation
import com.arena.pdfcreator.core.pdf.PageSizeMm
import com.arena.pdfcreator.ui.designsystem.AppCard
import com.arena.pdfcreator.ui.designsystem.LabeledValue
import com.arena.pdfcreator.ui.designsystem.PrimaryButton
import com.arena.pdfcreator.ui.designsystem.ProgressDialog
import com.arena.pdfcreator.ui.designsystem.ScreenHeader
import com.arena.pdfcreator.ui.designsystem.SecondaryButton
import com.arena.pdfcreator.ui.designsystem.rememberImageThumbnail
import com.arena.pdfcreator.ui.filemanager.formatSize
import com.arena.pdfcreator.ui.tools.GridDragState
import com.arena.pdfcreator.ui.tools.rememberGridDragState
import com.arena.pdfcreator.ui.i18n.AppStrings
import com.arena.pdfcreator.ui.theme.LocalPdfColors
import com.arena.pdfcreator.ui.theme.PdfType
import com.arena.pdfcreator.ui.theme.ScreenPadding
import com.arena.pdfcreator.ui.theme.SmallRadius
import kotlin.math.roundToInt

/** Columns of the uploaded-image grid. Two, as in the approved design reference. */
private const val IMAGE_GRID_COLUMNS = 2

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
    var showSettings by rememberSaveable { mutableStateOf(false) }

    // No app-imposed batch limit. On Android 13+ the photo picker enforces its own
    // platform maximum (MediaStore.getPickImagesMaxLimit()); we ask for exactly
    // that. Below 13 the picker is not available with a maximum we may query, so
    // the gallery button routes to the SAF picker instead, which has no cap at all.
    val galleryPickerLimit = rememberGalleryPickerLimit()
    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(galleryPickerLimit)
    ) { uris -> if (uris.isNotEmpty()) viewModel.addUris(uris) }

    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris -> if (uris.isNotEmpty()) viewModel.addUris(uris) }

    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? -> if (uri != null) viewModel.addFolder(uri) }

    val launchFiles: () -> Unit = { filePicker.launch(arrayOf("image/*")) }
    val launchFolder: () -> Unit = { folderPicker.launch(null) }
    val launchGallery: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        } else {
            launchFiles()
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(title = "Images to PDF", onBack = onBack, onHome = onHome)

        ImagesGridContent(
            state = state,
            strings = strings,
            showSettings = showSettings,
            onToggleSettings = { showSettings = !showSettings },
            onAddImages = launchGallery,
            onAddFiles = launchFiles,
            onAddFolder = launchFolder,
            onCancelImport = viewModel::cancelImport,
            onRemove = viewModel::remove,
            onRotate = viewModel::rotate,
            onMove = viewModel::move,
            viewModel = viewModel,
            modifier = Modifier.weight(1f)
        )

        Column(modifier = Modifier.padding(horizontal = ScreenPadding, vertical = 10.dp)) {
            PrimaryButton(
                text = if (state.images.isEmpty()) strings.createPdf else "${strings.createPdf} · ${state.images.size}",
                icon = Icons.Filled.ArrowForward,
                enabled = state.images.isNotEmpty() && !toolState.busy && !state.importing,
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
            text = { Text(errorText(error.code.name, error.detail)) },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { viewModel.clearError() }) { Text(strings.done) }
            }
        )
    }
}

private fun errorText(code: String, detail: String?): String {
    val base = when (code) {
        "INSUFFICIENT_STORAGE" -> "Not enough free storage for this batch."
        "OUT_OF_MEMORY" -> "Not enough memory to embed an image at original quality."
        "UNSUPPORTED_FORMAT" -> "That file is not a supported image."
        "CANCELLED" -> "Cancelled."
        else -> null
    } ?: return detail ?: code
    return if (detail.isNullOrBlank()) base else "$base\n\n$detail"
}

@SuppressLint("NewApi") // guarded by the SDK_INT check below
@Composable
private fun rememberGalleryPickerLimit(): Int = remember {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        maxOf(2, MediaStore.getPickImagesMaxLimit())
    } else {
        // Never launched below API 33 (see launchGallery): the SAF picker is used
        // instead because it has no selection cap.
        Int.MAX_VALUE
    }
}

/**
 * Two-column, vertically scrollable grid of uploaded images.
 *
 * The grid is the only scrollable surface on the screen: the batch summary, the
 * image cards, the "add" tile and the page-settings panel are all items of the
 * same [LazyVerticalGrid] (full-width items span both columns). Cards are
 * therefore recycled, and 50, 100 or 500 images scroll as smoothly as ten.
 *
 * Reordering is delegated to [rememberGridDragState], the shared long-press drag
 * controller for multi-column grids.
 */
@Composable
private fun ImagesGridContent(
    state: ImagesToPdfState,
    strings: AppStrings,
    showSettings: Boolean,
    onToggleSettings: () -> Unit,
    onAddImages: () -> Unit,
    onAddFiles: () -> Unit,
    onAddFolder: () -> Unit,
    onCancelImport: () -> Unit,
    onRemove: (Int) -> Unit,
    onRotate: (Int, Int) -> Unit,
    onMove: (Int, Int) -> Unit,
    viewModel: ImagesToPdfViewModel,
    modifier: Modifier = Modifier
) {
    val images = state.images
    val gridState = rememberLazyGridState()
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val spacing = 10.dp

    // Previews are decoded at the size they are shown at, never at source
    // resolution: half the available width minus padding, capped for memory.
    val cellEdgePx = with(density) {
        ((configuration.screenWidthDp.dp - ScreenPadding * 2 - spacing) / 2f).toPx()
    }.roundToInt().coerceIn(160, ImageThumbnails.MAX_PREVIEW_EDGE_PX)
    val cellEdgeDp = (cellEdgePx / density.density).dp

    var selectedId by rememberSaveable { mutableStateOf(-1L) }

    // Full-width items rendered before the first image card: the batch summary,
    // which only exists while there are images (and a drag needs images).
    val headerItems = if (images.isEmpty()) 0 else 1
    val drag = rememberGridDragState(
        gridState = gridState,
        itemCount = images.size,
        onMove = onMove,
        columns = IMAGE_GRID_COLUMNS,
        headerItems = headerItems,
        spacing = spacing,
        fallbackCellWidth = cellEdgeDp,
        fallbackCellHeight = cellEdgeDp + 78.dp
    )

    LazyVerticalGrid(
        columns = GridCells.Fixed(IMAGE_GRID_COLUMNS),
        state = gridState,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = ScreenPadding)
            .testTag("images_grid"),
        contentPadding = PaddingValues(top = 2.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(spacing),
        verticalArrangement = Arrangement.spacedBy(spacing)
    ) {
        if (images.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "drop_zone") {
                DropZone(
                    strings = strings,
                    importing = state.importing,
                    importMessage = state.importMessage,
                    importedCount = state.importedCount,
                    importTotal = state.importTotal,
                    onGallery = onAddImages,
                    onFiles = onAddFiles,
                    onFolder = onAddFolder,
                    onCancelImport = onCancelImport
                )
            }
        } else {
            item(span = { GridItemSpan(maxLineSpan) }, key = "summary") {
                BatchSummaryCard(
                    state = state,
                    onAddImages = onAddImages,
                    onAddFiles = onAddFiles,
                    onAddFolder = onAddFolder,
                    onCancelImport = onCancelImport,
                    onClear = {
                        selectedId = -1L
                        viewModel.clear()
                    }
                )
            }
            imageCards(
                images = images,
                drag = drag,
                previewEdgePx = cellEdgePx,
                selectedId = selectedId,
                onSelect = { id -> selectedId = if (selectedId == id) -1L else id },
                onRemove = { index ->
                    val removed = images.getOrNull(index)
                    if (removed != null && selectedId == removed.id) selectedId = -1L
                    onRemove(index)
                },
                onRotate = onRotate,
                onMove = onMove
            )
            item(key = "add_tile") {
                AddTile(onClick = onAddImages, enabled = !state.importing)
            }
        }

        item(span = { GridItemSpan(maxLineSpan) }, key = "options") {
            OptionsSummaryCard(
                state = state,
                strings = strings,
                showSettings = showSettings,
                onToggleSettings = onToggleSettings
            )
        }
        if (showSettings) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "settings") {
                PageSettingsPanel(strings = strings, state = state, viewModel = viewModel)
            }
        }
    }
}

/**
 * The reorderable image cells of the grid, shared by the screen and by the
 * instrumented drag test so both exercise exactly the same code.
 *
 * Keys are the stable per-image ids, never positions: a reorder must not make
 * Compose treat every card as a new item.
 */
internal fun LazyGridScope.imageCards(
    images: List<SelectedImage>,
    drag: GridDragState,
    previewEdgePx: Int,
    selectedId: Long,
    onSelect: (Long) -> Unit,
    onRemove: (Int) -> Unit,
    onRotate: (Int, Int) -> Unit,
    onMove: (Int, Int) -> Unit
) {
    itemsIndexed(images, key = { _, item -> item.id }) { index, item ->
        val isDragging = drag.isDragging(index)
        Box(
            modifier = Modifier
                .testTag("image_tile_$index")
                .then(drag.itemModifier(index))
        ) {
            ImageCard(
                item = item,
                position = index + 1,
                previewEdgePx = previewEdgePx,
                isSelected = selectedId == item.id,
                isDragging = isDragging,
                dropPosition = if (isDragging) drag.dropPosition() else null,
                onSelect = { onSelect(item.id) },
                onRemove = { onRemove(index) },
                onRotateLeft = { onRotate(index, -90) },
                onRotateRight = { onRotate(index, 90) },
                onMoveLeft = { if (index > 0) onMove(index, index - 1) },
                onMoveRight = { if (index < images.lastIndex) onMove(index, index + 1) }
            )
        }
    }
}

/**
 * Self-contained two-column grid of uploaded image cards with long-press drag
 * reordering and an "add images" tile at the end. This is the arrangement the
 * design reference asks for; [ImagesToPdfScreen] renders the same cells inside a
 * grid that also carries the batch summary and the page settings.
 */
@Composable
internal fun ReorderableImageGrid(
    images: List<SelectedImage>,
    onRemove: (Int) -> Unit,
    onRotate: (Int, Int) -> Unit,
    onMove: (Int, Int) -> Unit,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier,
    previewEdgePx: Int = 480
) {
    val gridState = rememberLazyGridState()
    var selectedId by remember { mutableStateOf(-1L) }
    val drag = rememberGridDragState(
        gridState = gridState,
        itemCount = images.size,
        onMove = onMove,
        columns = IMAGE_GRID_COLUMNS,
        headerItems = 0,
        spacing = 10.dp
    )
    LazyVerticalGrid(
        columns = GridCells.Fixed(IMAGE_GRID_COLUMNS),
        state = gridState,
        modifier = modifier.fillMaxSize().testTag("images_grid"),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        imageCards(
            images = images,
            drag = drag,
            previewEdgePx = previewEdgePx,
            selectedId = selectedId,
            onSelect = { id -> selectedId = if (selectedId == id) -1L else id },
            onRemove = onRemove,
            onRotate = onRotate,
            onMove = onMove
        )
        item(key = "add_tile") { AddTile(onClick = onAdd) }
    }
}

/**
 * One uploaded image as a separate rounded card: the whole image is visible
 * (fitted, never cropped), its number and pixel size are readable, and every
 * control sits in its own row below the preview so nothing covers the image.
 */
@Composable
private fun ImageCard(
    item: SelectedImage,
    position: Int,
    previewEdgePx: Int,
    isSelected: Boolean,
    isDragging: Boolean,
    dropPosition: Int?,
    onSelect: () -> Unit,
    onRemove: () -> Unit,
    onRotateLeft: () -> Unit,
    onRotateRight: () -> Unit,
    onMoveLeft: () -> Unit,
    onMoveRight: () -> Unit
) {
    val preview = rememberImageThumbnail(item.source.file, previewEdgePx)
    val colors = LocalPdfColors.current
    val highlight = isSelected || isDragging

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.cardBackground)
            .border(
                width = if (highlight) 2.dp else 1.dp,
                color = if (highlight) MaterialTheme.colorScheme.primary else colors.border,
                shape = RoundedCornerShape(14.dp)
            )
            .clickable { onSelect() }
            .testTag("image_card_$position")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .background(Color(0xFFF4F6FA))
                .padding(6.dp),
            contentAlignment = Alignment.Center
        ) {
            if (preview != null) {
                androidx.compose.foundation.Image(
                    bitmap = preview.asImageBitmap(),
                    contentDescription = item.source.displayName,
                    // Fit: the complete image is always visible, aspect ratio kept.
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .rotate(item.rotation.toFloat())
                )
            } else {
                Icon(
                    Icons.Filled.Image,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.size(30.dp)
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(RoundedCornerShape(50))
                    .background(
                        if (highlight) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = (dropPosition ?: position).toString(),
                    style = PdfType.caption.copy(fontSize = 10.sp),
                    color = if (highlight) Color.White else MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center
                )
            }
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.source.displayName,
                    style = PdfType.caption.copy(fontSize = 11.sp),
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${item.source.width}×${item.source.height} · ${formatSize(item.source.sizeBytes)}",
                    style = PdfType.caption.copy(fontSize = 10.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
            if (isSelected) {
                Icon(
                    Icons.Filled.Check,
                    contentDescription = "Selected",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 2.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            CardAction("rotate_left_$position", Icons.Filled.RotateLeft, "Rotate left", onRotateLeft)
            CardAction("move_earlier_$position", Icons.Filled.KeyboardArrowLeft, "Move earlier", onMoveLeft)
            CardAction("drag_handle_$position", Icons.Filled.DragIndicator, "Drag to reorder", enabled = false)
            CardAction("move_later_$position", Icons.Filled.KeyboardArrowRight, "Move later", onMoveRight)
            CardAction("rotate_right_$position", Icons.Filled.RotateRight, "Rotate right", onRotateRight)
            CardAction(
                tag = "remove_$position",
                icon = Icons.Filled.Delete,
                description = "Remove image",
                onClick = onRemove,
                tint = MaterialTheme.colorScheme.error
            )
        }
    }
}

@Composable
private fun CardAction(
    tag: String,
    icon: ImageVector,
    description: String,
    onClick: () -> Unit = {},
    enabled: Boolean = true,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant
) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(30.dp).testTag(tag)) {
        Icon(icon, contentDescription = description, tint = tint, modifier = Modifier.size(16.dp))
    }
}

/** "Add images" tile at the end of the grid. */
@Composable
private fun AddTile(onClick: () -> Unit, enabled: Boolean = true) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(0.86f)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f))
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
            .clickable(enabled = enabled) { onClick() }
            .testTag("add_images_tile"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            Icons.Filled.Add,
            contentDescription = "Add images",
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(30.dp)
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "Add images",
            style = PdfType.caption.copy(fontSize = 11.sp),
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center
        )
        Text(
            "No limit",
            style = PdfType.caption.copy(fontSize = 10.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

/** Batch header: accurate counts, live import progress and the add actions. */
@Composable
private fun BatchSummaryCard(
    state: ImagesToPdfState,
    onAddImages: () -> Unit,
    onAddFiles: () -> Unit,
    onAddFolder: () -> Unit,
    onCancelImport: () -> Unit,
    onClear: () -> Unit
) {
    AppCard(modifier = Modifier.fillMaxWidth().testTag("batch_summary"), padding = 12) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(
                    "${state.images.size} ${if (state.images.size == 1) "image" else "images"}",
                    style = PdfType.cardTitle,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(Modifier.weight(1f))
                Text(
                    formatSize(state.totalBytes),
                    style = PdfType.caption,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                if (state.images.size > 1) "Long-press a card and drag to reorder · the PDF follows this order"
                else "Add more images, or long-press a card to reorder",
                style = PdfType.caption.copy(fontSize = 11.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (state.importing) {
                Spacer(Modifier.height(8.dp))
                val total = state.importTotal
                val done = state.importedCount
                if (total > 0) {
                    LinearProgressIndicator(
                        progress = { (done.toFloat() / total.toFloat()).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(6.dp)
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(6.dp))
                }
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        state.importMessage ?: "Importing $done of $total",
                        style = PdfType.caption.copy(fontSize = 11.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onCancelImport) { Text("Stop", style = PdfType.caption) }
                }
            }

            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                SummaryAction(Icons.Filled.Add, "Images", onAddImages, Modifier.weight(1f), state.importing)
                SummaryAction(Icons.Filled.PhotoLibrary, "Files", onAddFiles, Modifier.weight(1f), state.importing)
                SummaryAction(Icons.Filled.Folder, "Folder", onAddFolder, Modifier.weight(1f), state.importing)
                SummaryAction(Icons.Filled.Delete, "Clear", onClear, Modifier.weight(1f), state.importing)
            }
        }
    }
}

@Composable
private fun SummaryAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    busy: Boolean = false
) {
    TextButton(onClick = onClick, enabled = !busy, modifier = modifier.testTag("summary_$label")) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(4.dp))
        Text(label, style = PdfType.caption.copy(fontSize = 11.sp), maxLines = 1)
    }
}

@Composable
private fun OptionsSummaryCard(
    state: ImagesToPdfState,
    strings: AppStrings,
    showSettings: Boolean,
    onToggleSettings: () -> Unit
) {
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
                onClick = onToggleSettings,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun DropZone(
    strings: AppStrings,
    importing: Boolean,
    importMessage: String?,
    importedCount: Int,
    importTotal: Int,
    onGallery: () -> Unit,
    onFiles: () -> Unit,
    onFolder: () -> Unit,
    onCancelImport: () -> Unit
) {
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
        Text(
            "Select as many images as you like — there is no batch limit",
            style = PdfType.caption,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            SecondaryButton(text = "Gallery", onClick = onGallery, modifier = Modifier.weight(1f), icon = Icons.Filled.PhotoLibrary)
            SecondaryButton(text = "Files", onClick = onFiles, modifier = Modifier.weight(1f), icon = Icons.Filled.Image)
        }
        Spacer(Modifier.height(8.dp))
        SecondaryButton(
            text = "Import a whole folder",
            onClick = onFolder,
            modifier = Modifier.fillMaxWidth(),
            icon = Icons.Filled.Folder,
            enabled = !importing
        )
        if (importing) {
            Spacer(Modifier.height(10.dp))
            Text(
                importMessage ?: "Imported $importedCount of $importTotal",
                style = PdfType.caption,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            TextButton(onClick = onCancelImport) { Text("Stop importing") }
        }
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
                        ImageAlignment.TOP_RIGHT -> "Top right"
                        ImageAlignment.BOTTOM_CENTER -> "Bottom center"
                        else -> "Center"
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
