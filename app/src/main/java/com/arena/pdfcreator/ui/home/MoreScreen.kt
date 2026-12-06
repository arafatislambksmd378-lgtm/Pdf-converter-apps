package com.arena.pdfcreator.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arena.pdfcreator.ui.designsystem.AppCard
import com.arena.pdfcreator.ui.designsystem.ScreenHeader
import com.arena.pdfcreator.ui.i18n.AppStrings
import com.arena.pdfcreator.ui.theme.PdfType
import com.arena.pdfcreator.ui.theme.ScreenPadding

@Composable
fun MoreScreen(
    strings: AppStrings,
    onOpenSettings: () -> Unit,
    onOpenFiles: () -> Unit,
    onOpenTools: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenPrivacy: () -> Unit,
    bottomBar: @Composable () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(title = strings.more)
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = ScreenPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            MoreRow(Icons.Filled.Settings, strings.settings, "Language, theme, defaults", onOpenSettings)
            MoreRow(Icons.Filled.Folder, strings.allFiles, "Browse generated PDFs", onOpenFiles)
            MoreRow(Icons.Filled.GridView, strings.allTools, "Complete tool directory", onOpenTools)
            MoreRow(Icons.Filled.Security, strings.privacy, "Everything stays on device", onOpenPrivacy)
            MoreRow(Icons.Filled.Info, strings.about, "Version, licenses", onOpenAbout)
            Spacer(Modifier.height(24.dp))
        }
        bottomBar()
    }
}

@Composable
private fun MoreRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    AppCard(modifier = Modifier.fillMaxWidth(), onClick = onClick, padding = 14) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
            Column(modifier = Modifier.weight(1f).padding(start = 14.dp)) {
                Text(title, style = PdfType.label.copy(fontSize = 15.sp), color = MaterialTheme.colorScheme.onBackground)
                Text(subtitle, style = PdfType.caption.copy(fontSize = 11.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
        }
    }
}

@Composable
fun ToolDirectoryScreen(
    strings: AppStrings,
    favoriteToolIds: Set<String>,
    onOpenTool: (com.arena.pdfcreator.ui.navigation.Tool) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onBack: () -> Unit,
    onHome: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(title = strings.allTools, onBack = onBack, onHome = onHome)
        androidx.compose.foundation.lazy.LazyColumn(
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = ScreenPadding, end = ScreenPadding, bottom = 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            com.arena.pdfcreator.ui.navigation.ToolCategory.entries.forEach { category ->
                val tools = com.arena.pdfcreator.ui.navigation.ToolCatalog.byCategory(category)
                if (tools.isEmpty()) return@forEach
                item { Text(
                    categoryTitle(category, strings),
                    style = PdfType.cardTitle.copy(fontSize = 15.sp),
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(top = 14.dp, bottom = 2.dp)
                ) }
                items(tools.size) { index ->
                    val tool = tools[index]
                    AppCard(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { onOpenTool(tool) },
                        padding = 12
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            androidx.compose.foundation.layout.Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .androidxClip(RoundedCornerShape(12.dp))
                                    .androidxBackground(tool.accent.copy(alpha = 0.12f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(tool.icon, contentDescription = null, tint = tool.accent, modifier = Modifier.size(22.dp))
                            }
                            Text(
                                toolTitle(tool, strings),
                                style = PdfType.label,
                                color = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.weight(1f).padding(start = 12.dp)
                            )
                            androidx.compose.material3.IconButton(onClick = { onToggleFavorite(tool.id) }) {
                                Icon(
                                    if (favoriteToolIds.contains(tool.id)) Icons.Filled.Star else Icons.Outlined.StarBorder,
                                    contentDescription = strings.favorites,
                                    tint = if (favoriteToolIds.contains(tool.id)) androidx.compose.ui.graphics.Color(0xFFF59E0B)
                                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun Modifier.androidxClip(shape: androidx.compose.ui.graphics.Shape) = androidx.compose.ui.draw.clip(this, shape)
private fun Modifier.androidxBackground(color: androidx.compose.ui.graphics.Color) = androidx.compose.foundation.background(this, color)
