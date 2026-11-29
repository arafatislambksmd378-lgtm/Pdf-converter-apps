package com.universalai.agentbuilder.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Universal AI design tokens, matched to the supplied reference images.
 * Primary identity: confident green on white/near-white surfaces with soft
 * yellow and light-green accents. Dark scheme mirrors the same hues.
 */
object UaColors {
    // Reference palette (light)
    val Primary = Color(0xFF168B35)
    val PrimaryDeep = Color(0xFF086D27)
    val LightGreen = Color(0xFFE9F7E8)
    val SoftYellow = Color(0xFFFFF6C9)
    val Surface = Color(0xFFFFFFFF)
    val Background = Color(0xFFF8FBF5)
    val MainText = Color(0xFF18251B)
    val SecondaryText = Color(0xFF718074)
    val Border = Color(0xFFE3EAE1)

    // Extended accents used by charts, chips and avatar hues
    val AccentBlue = Color(0xFF2F6FED)
    val AccentPurple = Color(0xFF7C3AED)
    val AccentAmber = Color(0xFFF2A93B)
    val AccentTeal = Color(0xFF0E9F8A)
    val Danger = Color(0xFFD64541)

    // Dark scheme (architecture prepared; light is the shipping identity)
    val DarkBackground = Color(0xFF0F1712)
    val DarkSurface = Color(0xFF16241B)
    val DarkSurfaceVariant = Color(0xFF1E3126)
    val DarkPrimary = Color(0xFF3EAE61)
    val DarkOnSurface = Color(0xFFE7F0E8)
    val DarkSecondaryText = Color(0xFFA4B5A9)
    val DarkBorder = Color(0xFF2B3E31)
}
