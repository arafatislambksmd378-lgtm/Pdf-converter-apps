package com.arena.pdfcreator.ui.home

import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arena.pdfcreator.ui.designsystem.AppCard
import com.arena.pdfcreator.ui.i18n.LocalStrings
import com.arena.pdfcreator.ui.i18n.AppStrings
import com.arena.pdfcreator.ui.navigation.Tool
import com.arena.pdfcreator.ui.navigation.ToolCatalog
import com.arena.pdfcreator.ui.navigation.ToolCategory
import com.arena.pdfcreator.ui.theme.CardRadius
import com.arena.pdfcreator.ui.theme.LocalPdfColors
import com.arena.pdfcreator.ui.theme.PdfType

@Composable
fun DashboardScreen(
    strings: AppStrings,
    favoriteToolIds: Set<String>,
    onOpenTool: (Tool) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAllTools: () -> Unit,
    bottomBar: @Composable () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val visible = remember(query) {
        if (query.isBlank()) ToolCatalog.primary else ToolCatalog.search(query)
    }
    val colors = LocalPdfColors.current

    Column(modifier = Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier.weight(1f).testTag("dashboard_grid"),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                DashboardHeader(strings = strings, onOpenSettings = onOpenSettings)
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                SearchBar(
                    value = query,
                    placeholder = strings.searchTools,
                    onValueChange = { query = it }
                )
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (query.isBlank()) strings.primaryTools else strings.results,
                        style = PdfType.cardTitle.copy(fontSize = 15.sp),
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = strings.allTools,
                        style = PdfType.caption.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable { onOpenAllTools() }.padding(4.dp)
                    )
                }
            }
            items(visible, key = { it.id }) { tool ->
                ToolCard(
                    tool = tool,
                    title = toolTitle(tool, strings),
                    isFavorite = favoriteToolIds.contains(tool.id),
                    onClick = { onOpenTool(tool) },
                    onToggleFavorite = { onToggleFavorite(tool.id) }
                )
            }
            if (visible.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Box(modifier = Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                        Text(
                            text = strings.search + " · " + query,
                            style = PdfType.caption,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                OfflineBanner(strings)
            }
        }
        bottomBar()
    }
}

@Composable
private fun DashboardHeader(strings: AppStrings, onOpenSettings: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(Brush.linearGradient(listOf(Color(0xFF2E8BF0), Color(0xFF1677E8))))
                .shadow(6.dp, RoundedCornerShape(13.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text("PDF", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(strings.appName, style = PdfType.title.copy(fontSize = 20.sp), color = MaterialTheme.colorScheme.onBackground)
            Text(strings.tagline, style = PdfType.caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        IconButton(onClick = onOpenSettings, modifier = Modifier.testTag("settings")) {
            Icon(Icons.Filled.Settings, contentDescription = strings.settings, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SearchBar(value: String, placeholder: String, onValueChange: (String) -> Unit) {
    val colors = LocalPdfColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(colors.cardBackground)
            .border(1.dp, colors.border, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Box(modifier = Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text(placeholder, style = PdfType.body, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = LocalTextStyle.current.merge(PdfType.body.copy(color = MaterialTheme.colorScheme.onBackground)),
                modifier = Modifier.fillMaxWidth().testTag("search_field")
            )
        }
    }
}

@Composable
fun ToolCard(
    tool: Tool,
    title: String,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalPdfColors.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1.05f)
            .shadow(6.dp, RoundedCornerShape(CardRadius), ambientColor = Color(0x14182235), spotColor = Color(0x14182235))
            .clip(RoundedCornerShape(CardRadius))
            .background(colors.cardBackground)
            .border(1.dp, colors.border, RoundedCornerShape(CardRadius))
            .clickable { onClick() }
            .padding(14.dp)
            .testTag("tool_${tool.id}")
    ) {
        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(tool.accent.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(tool.icon, contentDescription = title, tint = tool.accent, modifier = Modifier.size(28.dp))
            }
            Text(
                text = title,
                style = PdfType.cardTitle,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Start
            )
        }
        IconButton(
            onClick = onToggleFavorite,
            modifier = Modifier.align(Alignment.TopEnd).size(28.dp)
        ) {
            val tint by animateColorAsState(
                if (isFavorite) Color(0xFFF59E0B) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                label = "star"
            )
            Icon(
                imageVector = if (isFavorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                contentDescription = if (isFavorite) "Remove favorite" else "Add favorite",
                tint = tint,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun OfflineBanner(strings: AppStrings) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(8.dp).clip(CircleShape).background(LocalPdfColors.current.success)
        )
        Spacer(Modifier.width(10.dp))
        Column {
            Text(strings.offlineNotice, style = PdfType.label, color = MaterialTheme.colorScheme.onSurface)
            Text(
                strings.privacyNotice,
                style = PdfType.caption.copy(fontSize = 11.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

fun toolTitle(tool: Tool, strings: AppStrings): String = when (tool.id) {
    "images_to_pdf" -> "Images to PDF"
    "merge" -> "Merge PDF"
    "split" -> "Split PDF"
    "compress" -> "Compress PDF"
    "edit" -> "Edit PDF"
    "pdf_to_images" -> "PDF to Images"
    "text_to_pdf" -> "Text to PDF"
    "manage_pages" -> "Manage PDF Pages"
    "reorder_pages" -> "Organize Pages"
    "rotate_pages" -> "Rotate Pages"
    "insert_pages" -> "Insert Pages"
    "optimize" -> "Optimize PDF"
    "flatten" -> "Flatten PDF"
    "add_text" -> "Add Text"
    "add_image" -> "Add Image"
    "watermark" -> "Watermark"
    "sign" -> "Sign PDF"
    "page_numbers" -> "Page Numbers"
    "header_footer" -> "Header & Footer"
    "redact" -> "Redact PDF"
    "pdf_to_text" -> "PDF to Text"
    "extract_images" -> "Extract Images"
    "protect" -> "Protect PDF"
    "unlock" -> "Unlock PDF"
    "metadata" -> "Edit Metadata"
    "remove_metadata" -> "Remove Metadata"
    "pdf_info" -> "PDF Information"
    "bookmarks" -> "Bookmarks"
    "compare" -> "Compare PDFs"
    "linearize" -> "Linearize PDF"
    "form_fill" -> "Form Filling"
    "overlay" -> "Overlay PDFs"
    "crop" -> "Crop PDF"
    "page_size" -> "Page Size"
    "duplicate_pages" -> "Duplicate Pages"
    else -> tool.titleKey.removePrefix("tool_").replace('_', ' ')
        .replaceFirstChar { it.uppercase() }
}

val categoryTitle: (ToolCategory, AppStrings) -> String = { category, strings ->
    when (category) {
        ToolCategory.CREATE -> strings.create
        ToolCategory.ORGANIZE -> strings.organize
        ToolCategory.OPTIMIZE -> strings.optimize
        ToolCategory.EDIT -> strings.edit
        ToolCategory.CONVERT -> strings.convert
        ToolCategory.SECURE -> strings.secure
        ToolCategory.ADVANCED -> strings.advanced
    }
}
