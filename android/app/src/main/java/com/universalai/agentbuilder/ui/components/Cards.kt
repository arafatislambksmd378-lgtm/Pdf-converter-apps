package com.universalai.agentbuilder.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.universalai.agentbuilder.ui.theme.Dimens
import com.universalai.agentbuilder.ui.theme.UaColors

/** Base card: white surface, 1dp border, soft shadow — matches reference card geometry. */
@Composable
fun UaCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val clickable = if (onClick != null) modifier.clickable(onClick = onClick) else modifier
    Card(
        modifier = clickable,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = UaColors.Surface),
        border = BorderStroke(1.dp, UaColors.Border),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(modifier = Modifier.padding(Dimens.CardPadding), content = content)
    }
}

/** Count tile: big number + label, used for "Total Agents" etc. Honest zeros, never fabricated. */
@Composable
fun UaStatCard(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    progress: Float? = null,
) {
    UaCard(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Column {
                Text(value, style = MaterialTheme.typography.titleLarge, color = UaColors.MainText)
                Text(label, style = MaterialTheme.typography.bodySmall, color = UaColors.SecondaryText)
            }
            val iconMod = Modifier.size(44.dp)
            if (progress != null) {
                Box(contentAlignment = Alignment.Center, modifier = iconMod) {
                    CircularProgressIndicator(
                        progress = { progress.coerceIn(0f, 1f) },
                        modifier = Modifier.size(44.dp),
                        strokeWidth = 4.dp,
                        color = UaColors.Primary,
                        trackColor = UaColors.LightGreen,
                    )
                    if (icon != null) Icon(icon, contentDescription = null, tint = UaColors.PrimaryDeep, modifier = Modifier.size(20.dp))
                }
            } else if (icon != null) {
                Box(
                    modifier = iconMod.clip(CircleShape).border(1.dp, UaColors.Border, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, contentDescription = null, tint = UaColors.PrimaryDeep, modifier = Modifier.size(22.dp))
                }
            }
        }
    }
}

/** Status pill: Ready / Idle / Running / Pending etc. */
enum class UaStatus(val label: String) {
    READY("Ready"),
    IDLE("Idle"),
    RUNNING("Running"),
    PENDING("Pending"),
    DONE("Done"),
    FAILED("Failed"),
    APPROVAL("Approval needed"),
}

@Composable
fun UaStatusChip(status: UaStatus, modifier: Modifier = Modifier) {
    val (bg, fg) = when (status) {
        UaStatus.READY, UaStatus.DONE -> UaColors.LightGreen to UaColors.PrimaryDeep
        UaStatus.IDLE -> Color(0xFFF0F3EE) to UaColors.SecondaryText
        UaStatus.RUNNING -> Color(0xFFE7F0FE) to UaColors.AccentBlue
        UaStatus.PENDING, UaStatus.APPROVAL -> UaColors.SoftYellow to Color(0xFF8A6D00)
        UaStatus.FAILED -> Color(0xFFFDE8E7) to UaColors.Danger
    }
    Surface(shape = RoundedCornerShape(50), color = bg, modifier = modifier) {
        Text(
            status.label,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            maxLines = 1,
        )
    }
}

/** Initials avatar in a soft-tinted circle. */
@Composable
fun UaAvatar(
    initials: String,
    modifier: Modifier = Modifier,
    size: Dp = Dimens.AvatarMd,
    tint: Color = UaColors.LightGreen,
    textColor: Color = UaColors.PrimaryDeep,
) {
    Box(
        modifier = modifier.size(size).clip(CircleShape).border(1.dp, UaColors.Border, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Surface(shape = CircleShape, color = tint, modifier = Modifier.size(size - 2.dp)) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(size - 2.dp)) {
                Text(
                    initials.take(2).uppercase(),
                    style = MaterialTheme.typography.titleSmall,
                    color = textColor,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

/** Small yellow "FOUNDATION" tag — visually marks non-functional scaffolding. */
@Composable
fun UaFoundationTag(text: String = "FOUNDATION", modifier: Modifier = Modifier) {
    Surface(shape = RoundedCornerShape(6.dp), color = UaColors.SoftYellow, modifier = modifier) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFF8A6D00),
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
            maxLines = 1,
        )
    }
}

/** Honest full-screen empty state: icon, headline, support line, optional action. */
@Composable
fun UaEmptyState(
    icon: ImageVector,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier = modifier.padding(Dimens.Xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Dimens.Md, Alignment.CenterVertically),
    ) {
        Box(
            modifier = Modifier.size(88.dp).clip(CircleShape).border(1.dp, UaColors.Border, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = UaColors.Primary, modifier = Modifier.size(40.dp))
        }
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text(body, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, maxLines = 4, overflow = TextOverflow.Ellipsis)
        action?.invoke()
    }
}

/** Error state with retry, used by every async screen. */
@Composable
fun UaErrorState(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(Dimens.Xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Dimens.Md, Alignment.CenterVertically),
    ) {
        Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = UaColors.Danger, modifier = Modifier.size(48.dp))
        Text("Something went wrong", style = MaterialTheme.typography.titleMedium)
        Text(message, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
        UaSecondaryButton(text = "Try again", onClick = onRetry)
    }
}
