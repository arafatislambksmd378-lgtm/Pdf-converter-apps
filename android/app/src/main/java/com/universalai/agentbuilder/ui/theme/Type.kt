package com.universalai.agentbuilder.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.universalai.agentbuilder.ui.theme.UaColors

/** System sans-serif with weight-forward hierarchy, matching the reference's friendly geometric type. */
private val Default = FontFamily.Default

val UaTypography = Typography(
    headlineSmall = TextStyle(fontFamily = Default, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 30.sp, color = UaColors.MainText),
    titleLarge = TextStyle(fontFamily = Default, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 26.sp, color = UaColors.MainText),
    titleMedium = TextStyle(fontFamily = Default, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 22.sp, color = UaColors.MainText),
    titleSmall = TextStyle(fontFamily = Default, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 19.sp, color = UaColors.MainText),
    bodyLarge = TextStyle(fontFamily = Default, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 23.sp, color = UaColors.MainText),
    bodyMedium = TextStyle(fontFamily = Default, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp, color = UaColors.MainText),
    bodySmall = TextStyle(fontFamily = Default, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 17.sp, color = UaColors.SecondaryText),
    labelLarge = TextStyle(fontFamily = Default, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp, color = UaColors.MainText),
    labelMedium = TextStyle(fontFamily = Default, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, color = UaColors.MainText),
    labelSmall = TextStyle(fontFamily = Default, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp, color = UaColors.SecondaryText),
)
