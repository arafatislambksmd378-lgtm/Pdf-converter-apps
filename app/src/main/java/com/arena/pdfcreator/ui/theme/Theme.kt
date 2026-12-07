package com.arena.pdfcreator.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arena.pdfcreator.datastore.AppTheme

private val LightColors = lightColorScheme(
    primary = PrimaryBlue,
    onPrimary = Color.White,
    primaryContainer = SecondaryBlue,
    onPrimaryContainer = PrimaryBlueDark,
    secondary = AccentImagesOut,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE8F1FF),
    onSecondaryContainer = PrimaryBlueDark,
    tertiary = AccentSplit,
    background = BackgroundLight,
    onBackground = TextPrimaryLight,
    surface = SurfaceLight,
    onSurface = TextPrimaryLight,
    surfaceVariant = Color(0xFFF1F4F9),
    onSurfaceVariant = TextSecondaryLight,
    outline = BorderLight,
    outlineVariant = BorderLight,
    error = ErrorRed,
    onError = Color.White,
    surfaceTint = PrimaryBlue
)

private val DarkColors = darkColorScheme(
    primary = PrimaryBlueOnDark,
    onPrimary = Color(0xFF04121F),
    primaryContainer = Color(0xFF14304F),
    onPrimaryContainer = Color(0xFFD3E5FF),
    secondary = Color(0xFF7FC4FF),
    onSecondary = Color(0xFF03202F),
    secondaryContainer = SurfaceVariantDark,
    onSecondaryContainer = TextPrimaryDark,
    tertiary = Color(0xFFB79CFF),
    background = BackgroundDark,
    onBackground = TextPrimaryDark,
    surface = SurfaceDark,
    onSurface = TextPrimaryDark,
    surfaceVariant = SurfaceVariantDark,
    onSurfaceVariant = TextSecondaryDark,
    outline = BorderDark,
    outlineVariant = BorderDark,
    error = Color(0xFFF87171),
    onError = Color(0xFF1A0505),
    surfaceTint = PrimaryBlueOnDark
)

/** Extra tokens that are not part of MaterialColorScheme. */
data class PdfCreatorColors(
    val success: Color = Success,
    val border: Color = BorderLight,
    val cardBackground: Color = SurfaceLight,
    val mutedBackground: Color = BackgroundLight,
    val warning: Color = AccentCompress,
    val isDark: Boolean = false
)

val LocalPdfColors = staticCompositionLocalOf { PdfCreatorColors() }

object PdfType {
    val display: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        letterSpacing = (-0.4).sp
    )
    val title: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp
    )
    val cardTitle: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp
    )
    val body: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp
    )
    val caption: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp
    )
    val label: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp
    )
}

val ScreenPadding = 20.dp
val CardRadius = 18.dp
val SmallRadius = 12.dp

@Composable
fun PdfCreatorTheme(
    theme: AppTheme = AppTheme.SYSTEM,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val dark = when (theme) {
        AppTheme.LIGHT -> false
        AppTheme.DARK -> true
        AppTheme.SYSTEM -> isSystemInDarkTheme()
    }
    val context = LocalContext.current
    val scheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> DarkColors
        else -> LightColors
    }
    val pdfColors = PdfCreatorColors(
        success = if (dark) Color(0xFF4ADE80) else Success,
        border = if (dark) BorderDark else BorderLight,
        cardBackground = if (dark) SurfaceDark else SurfaceLight,
        mutedBackground = if (dark) BackgroundDark else BackgroundLight,
        warning = if (dark) Color(0xFFFBBF24) else AccentCompress,
        isDark = dark
    )
    CompositionLocalProvider(LocalPdfColors provides pdfColors) {
        MaterialTheme(
            colorScheme = scheme,
            typography = MaterialTheme.typography.copy(
                headlineMedium = PdfType.display,
                titleLarge = PdfType.title,
                titleMedium = PdfType.cardTitle,
                bodyMedium = PdfType.body,
                bodySmall = PdfType.caption,
                labelLarge = PdfType.label
            ),
            content = content
        )
    }
}
