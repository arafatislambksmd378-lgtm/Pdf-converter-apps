package com.arena.pdfcreator.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SettingsSuggest
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arena.pdfcreator.BuildConfig
import com.arena.pdfcreator.datastore.AppTheme
import com.arena.pdfcreator.file.FileStore
import com.arena.pdfcreator.ui.AppViewModel
import com.arena.pdfcreator.ui.designsystem.AppCard
import com.arena.pdfcreator.ui.designsystem.ScreenHeader
import com.arena.pdfcreator.ui.filemanager.formatSize
import com.arena.pdfcreator.ui.i18n.AppStrings
import com.arena.pdfcreator.ui.i18n.supportedLanguages
import com.arena.pdfcreator.ui.theme.CardRadius
import com.arena.pdfcreator.ui.theme.LocalPdfColors
import com.arena.pdfcreator.ui.theme.PdfType
import com.arena.pdfcreator.ui.theme.ScreenPadding
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    appViewModel: AppViewModel,
    strings: AppStrings,
    onBack: () -> Unit,
    onHome: () -> Unit,
    onOpenLanguage: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenPrivacy: () -> Unit
) {
    val state by appViewModel.state.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val fileStore = remember { FileStore(context) }
    var cacheSize by remember { mutableStateOf(fileStore.cacheSizeBytes()) }
    var showCacheDialog by remember { mutableStateOf(false) }
    val languages = supportedLanguages
    val currentLanguage = languages.firstOrNull { it.code == state.settings.language } ?: languages.first()

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(title = strings.settings, onBack = onBack, onHome = onHome)
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = ScreenPadding),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SettingsGroup {
                SettingsRow(
                    icon = Icons.Filled.Language,
                    title = strings.language,
                    subtitle = "${currentLanguage.nativeLabel} · ${currentLanguage.label}",
                    onClick = onOpenLanguage
                )
                SettingsRow(
                    icon = Icons.Filled.SettingsSuggest,
                    title = strings.defaultPageSize,
                    subtitle = state.settings.defaultPageSize,
                    onClick = {
                        val sizes = listOf("A4", "A3", "A5", "Letter", "Legal")
                        val next = sizes[(sizes.indexOf(state.settings.defaultPageSize) + 1) % sizes.size]
                        appViewModel.setPageSize(next)
                    }
                )
                SettingsRow(
                    icon = Icons.Filled.PictureAsPdf,
                    title = strings.defaultDpi,
                    subtitle = "${state.settings.defaultDpi} DPI",
                    onClick = {
                        val dpis = listOf(72, 96, 150, 200, 300, 600)
                        val next = dpis[(dpis.indexOf(state.settings.defaultDpi).coerceAtLeast(0) + 1) % dpis.size]
                        appViewModel.setDpi(next)
                    }
                )
                SettingsRow(
                    icon = Icons.Filled.Storage,
                    title = strings.defaultMargin,
                    subtitle = if (state.settings.defaultMarginMm == 0) strings.noMargin else "${state.settings.defaultMarginMm} mm",
                    onClick = {
                        val margins = listOf(0, 5, 10, 15, 20, 25)
                        val next = margins[(margins.indexOf(state.settings.defaultMarginMm).coerceAtLeast(0) + 1) % margins.size]
                        appViewModel.setMargin(next)
                    }
                )
            }

            SettingsGroup {
                SettingsRow(
                    icon = Icons.Filled.DarkMode,
                    title = strings.darkTheme,
                    subtitle = when (state.settings.theme) {
                        AppTheme.LIGHT -> strings.light
                        AppTheme.DARK -> strings.dark
                        AppTheme.SYSTEM -> strings.systemDefault
                    },
                    onClick = onOpenAppearance
                )
                SettingsSwitchRow(
                    icon = Icons.Filled.Star,
                    title = strings.keepHistory,
                    checked = state.settings.keepHistory,
                    onCheckedChange = appViewModel::setKeepHistory
                )
                SettingsSwitchRow(
                    icon = Icons.Filled.Security,
                    title = strings.originalQuality,
                    checked = state.settings.originalQualityByDefault,
                    onCheckedChange = appViewModel::setOriginalQuality
                )
            }

            SettingsGroup {
                SettingsRow(
                    icon = Icons.Filled.Storage,
                    title = strings.cache,
                    subtitle = formatSize(cacheSize),
                    onClick = { showCacheDialog = true }
                )
                SettingsRow(icon = Icons.Filled.Lock, title = strings.privacy, onClick = onOpenPrivacy)
                SettingsRow(
                    icon = Icons.Filled.Info,
                    title = strings.about,
                    subtitle = "${strings.version} ${BuildConfig.VERSION_NAME}",
                    onClick = onOpenAbout
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (showCacheDialog) {
        AlertDialog(
            onDismissRequest = { showCacheDialog = false },
            title = { Text(strings.cache) },
            text = { Text("${strings.cache}: ${formatSize(cacheSize)}\n\nTemporary working copies are deleted. Your generated PDFs are kept.") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        fileStore.clearTemp()
                        cacheSize = fileStore.cacheSizeBytes()
                    }
                    showCacheDialog = false
                }) { Text(strings.clearCache) }
            },
            dismissButton = { TextButton(onClick = { showCacheDialog = false }) { Text(strings.cancel) } }
        )
    }
}

@Composable
private fun SettingsGroup(content: @Composable () -> Unit) {
    AppCard(modifier = Modifier.fillMaxWidth(), padding = 4) {
        Column { content() }
    }
}

@Composable
private fun SettingsRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Column(modifier = Modifier.weight(1f).padding(start = 14.dp)) {
            Text(title, style = PdfType.label.copy(fontSize = 14.sp), color = MaterialTheme.colorScheme.onBackground)
            if (subtitle != null) {
                Text(subtitle, style = PdfType.caption.copy(fontSize = 11.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f), modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun SettingsSwitchRow(
    icon: ImageVector,
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Text(
            title,
            style = PdfType.label.copy(fontSize = 14.sp),
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f).padding(start = 14.dp)
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
fun LanguageScreen(appViewModel: AppViewModel, strings: AppStrings, onBack: () -> Unit) {
    val state by appViewModel.state.collectAsState()
    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(title = strings.language, onBack = onBack)
        Column(
            modifier = Modifier.padding(horizontal = ScreenPadding),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AppCard(modifier = Modifier.fillMaxWidth(), padding = 4) {
                Column {
                    supportedLanguages.forEach { language ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { appViewModel.setLanguage(language.code) }
                                .padding(horizontal = 14.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(language.flag, fontSize = 20.sp)
                            Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(language.nativeLabel, style = PdfType.label, color = MaterialTheme.colorScheme.onBackground)
                                Text(language.label, style = PdfType.caption.copy(fontSize = 11.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (state.settings.language == language.code) {
                                Icon(Icons.Filled.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clip(CircleShape)
                                        .border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                )
                            }
                        }
                    }
                }
            }
            Text(
                "The interface updates immediately. Your files and settings are kept.",
                style = PdfType.caption,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
            )
        }
    }
}

@Composable
fun AppearanceScreen(appViewModel: AppViewModel, strings: AppStrings, onBack: () -> Unit) {
    val state by appViewModel.state.collectAsState()
    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(title = strings.darkTheme, onBack = onBack)
        Row(
            modifier = Modifier.padding(horizontal = ScreenPadding),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ThemeOption(
                modifier = Modifier.weight(1f),
                title = strings.light,
                icon = Icons.Filled.LightMode,
                selected = state.settings.theme == AppTheme.LIGHT,
                background = Color(0xFFF7F9FC),
                foreground = Color(0xFF182235),
                onClick = { appViewModel.setTheme(AppTheme.LIGHT) }
            )
            ThemeOption(
                modifier = Modifier.weight(1f),
                title = strings.dark,
                icon = Icons.Filled.DarkMode,
                selected = state.settings.theme == AppTheme.DARK,
                background = Color(0xFF0E1520),
                foreground = Color(0xFFF2F5FA),
                onClick = { appViewModel.setTheme(AppTheme.DARK) }
            )
        }
        TextButton(
            onClick = { appViewModel.setTheme(AppTheme.SYSTEM) },
            modifier = Modifier.padding(start = 12.dp)
        ) {
            Text(
                (if (state.settings.theme == AppTheme.SYSTEM) "✓ " else "") + strings.systemDefault,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun ThemeOption(
    modifier: Modifier,
    title: String,
    icon: ImageVector,
    selected: Boolean,
    background: Color,
    foreground: Color,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .aspectRatio(0.95f)
            .clip(RoundedCornerShape(CardRadius))
            .background(background)
            .border(
                if (selected) 2.dp else 1.dp,
                if (selected) MaterialTheme.colorScheme.primary else LocalPdfColors.current.border,
                RoundedCornerShape(CardRadius)
            )
            .clickable { onClick() }
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(icon, contentDescription = title, tint = if (selected) Color(0xFFF59E0B) else foreground, modifier = Modifier.size(44.dp))
        Spacer(Modifier.height(14.dp))
        Text(title, style = PdfType.label.copy(fontWeight = FontWeight.SemiBold), color = foreground)
    }
}

@Composable
fun AboutScreen(strings: AppStrings, onBack: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(title = strings.about, onBack = onBack)
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = ScreenPadding),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(88.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center
            ) {
                Text("PDF", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 24.sp)
            }
            Spacer(Modifier.height(14.dp))
            Text(strings.appName, style = PdfType.title.copy(fontSize = 22.sp))
            Text("v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", style = PdfType.caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(16.dp))
            AppCard(modifier = Modifier.fillMaxWidth()) {
                Column {
                    Text(strings.description, style = PdfType.cardTitle)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "PDF Creator is a fully offline PDF toolkit. Create PDFs from images and text, merge, split, compress, edit, convert, protect and inspect your documents. Nothing is uploaded anywhere.",
                        style = PdfType.caption,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(strings.features, style = PdfType.cardTitle)
                    Spacer(Modifier.height(6.dp))
                    listOf(
                        "40+ PDF tools across create, organize, optimize, edit, convert and secure",
                        "Original quality image to PDF (no downsampling, original JPEG bytes)",
                        "Real redaction, real compression, real page surgery",
                        "Dark mode, 6 languages, persistent defaults",
                        "No network permission, no accounts, no trackers"
                    ).forEach {
                        Text("•  $it", style = PdfType.caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            AppCard(modifier = Modifier.fillMaxWidth()) {
                Column {
                    Text(strings.licenses, style = PdfType.cardTitle)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Apache PDFBox-Android (Apache 2.0) · AndroidX Compose (Apache 2.0) · Kotlin (Apache 2.0) · Hilt (Apache 2.0) · Room (Apache 2.0)",
                        style = PdfType.caption,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
fun PrivacyScreen(strings: AppStrings, onBack: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(title = strings.privacy, onBack = onBack)
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()).padding(horizontal = ScreenPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AppCard(modifier = Modifier.fillMaxWidth()) {
                Column {
                    Text(strings.privacyNotice, style = PdfType.cardTitle)
                    Spacer(Modifier.height(8.dp))
                    listOf(
                        "The app has no INTERNET permission. It physically cannot send data anywhere.",
                        "All PDF and image processing runs on your device using local libraries.",
                        "Documents are stored in app-private storage and can be exported or shared by you.",
                        "Passwords you set are used only to encrypt the generated file; they are never logged or stored.",
                        "History is kept locally so you can find previous results; it can be cleared in Settings.",
                        "No analytics, no advertising identifiers, no third party SDKs."
                    ).forEach {
                        Text("•  $it", style = PdfType.caption, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 3.dp))
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
