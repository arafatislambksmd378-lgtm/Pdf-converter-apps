package com.universalai.agentbuilder.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

val UaShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/** Central spacing scale — do not hardcode ad-hoc paddings in screens. */
object Dimens {
    val Xs = 4.dp
    val Sm = 8.dp
    val Md = 12.dp
    val Lg = 16.dp
    val Xl = 20.dp
    val Xxl = 28.dp

    val ScreenH = 20.dp
    val ScreenV = 16.dp
    val CardPadding = 16.dp
    val ButtonHeight = 52.dp
    val SearchHeight = 48.dp
    val IconButton = 40.dp
    val AvatarSm = 36.dp
    val AvatarMd = 48.dp
    val AvatarLg = 72.dp
    val BottomBarHeight = 64.dp
}
