package com.universalai.agentbuilder.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.universalai.agentbuilder.ui.theme.UaColors

private val LightScheme = lightColorScheme(
    primary = UaColors.Primary,
    onPrimary = UaColors.Surface,
    primaryContainer = UaColors.LightGreen,
    onPrimaryContainer = UaColors.PrimaryDeep,
    secondary = UaColors.PrimaryDeep,
    onSecondary = UaColors.Surface,
    secondaryContainer = UaColors.SoftYellow,
    onSecondaryContainer = UaColors.MainText,
    tertiary = UaColors.AccentTeal,
    background = UaColors.Background,
    onBackground = UaColors.MainText,
    surface = UaColors.Surface,
    onSurface = UaColors.MainText,
    surfaceVariant = UaColors.LightGreen,
    onSurfaceVariant = UaColors.SecondaryText,
    outline = UaColors.Border,
    outlineVariant = UaColors.Border,
    error = UaColors.Danger,
)

private val DarkScheme = darkColorScheme(
    primary = UaColors.DarkPrimary,
    onPrimary = UaColors.DarkBackground,
    primaryContainer = UaColors.DarkSurfaceVariant,
    onPrimaryContainer = UaColors.DarkOnSurface,
    secondary = UaColors.DarkPrimary,
    onSecondary = UaColors.DarkBackground,
    secondaryContainer = UaColors.DarkSurfaceVariant,
    onSecondaryContainer = UaColors.DarkOnSurface,
    background = UaColors.DarkBackground,
    onBackground = UaColors.DarkOnSurface,
    surface = UaColors.DarkSurface,
    onSurface = UaColors.DarkOnSurface,
    surfaceVariant = UaColors.DarkSurfaceVariant,
    onSurfaceVariant = UaColors.DarkSecondaryText,
    outline = UaColors.DarkBorder,
    outlineVariant = UaColors.DarkBorder,
    error = UaColors.Danger,
)

@Composable
fun UniversalAITheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val view = LocalView.current
    val scheme = if (darkTheme) DarkScheme else LightScheme
    if (!view.isInEditMode) {
        val window = (view.context as? Activity)?.window
        window?.let {
            WindowCompat.setDecorFitsSystemWindows(it, true)
            it.statusBarColor = scheme.background.toArgb()
            it.navigationBarColor = scheme.background.toArgb()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                WindowCompat.getInsetsController(it, view).isAppearanceLightStatusBars = !darkTheme
                WindowCompat.getInsetsController(it, view).isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }
    MaterialTheme(colorScheme = scheme, typography = UaTypography, shapes = UaShapes, content = content)
}
