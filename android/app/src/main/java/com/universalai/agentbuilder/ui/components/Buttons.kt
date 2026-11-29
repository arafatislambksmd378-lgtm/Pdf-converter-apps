package com.universalai.agentbuilder.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.universalai.agentbuilder.ui.theme.Dimens
import com.universalai.agentbuilder.ui.theme.UaColors

/** Solid deep-green primary action — the reference's "Save Agent" / "Next" button. */
@Composable
fun UaPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    trailingIcon: ImageVector? = Icons.Rounded.ArrowForward,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = Dimens.ButtonHeight),
        shape = MaterialTheme.shapes.large,
        colors = ButtonDefaults.buttonColors(
            containerColor = UaColors.Primary,
            contentColor = UaColors.Surface,
            disabledContainerColor = UaColors.Border,
            disabledContentColor = UaColors.SecondaryText,
        ),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 2.dp, pressedElevation = 1.dp),
    ) {
        Row(horizontalArrangement = Arrangement.Center) {
            Text(text, style = MaterialTheme.typography.labelLarge)
            if (trailingIcon != null) {
                Icon(trailingIcon, contentDescription = null, modifier = Modifier.padding(start = Dimens.Sm).size(20.dp))
            }
        }
    }
}

/** White button with green outline/text — secondary emphasis. */
@Composable
fun UaSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = Dimens.ButtonHeight),
        shape = MaterialTheme.shapes.large,
        colors = ButtonDefaults.outlinedButtonColors(
            contentColor = UaColors.PrimaryDeep,
            disabledContentColor = UaColors.SecondaryText,
        ),
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

/** Flat red-tinted destructive action (Log Out / Reject). */
@Composable
fun UaDangerButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
) {
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = Dimens.ButtonHeight),
        shape = MaterialTheme.shapes.large,
        colors = ButtonDefaults.buttonColors(
            containerColor = Color(0xFFFDE8E7),
            contentColor = UaColors.Danger,
        ),
    ) {
        Row(horizontalArrangement = Arrangement.Center) {
            if (leadingIcon != null) Icon(leadingIcon, contentDescription = null, modifier = Modifier.padding(end = Dimens.Sm).size(20.dp))
            Text(text, style = MaterialTheme.typography.labelLarge, color = UaColors.Danger)
        }
    }
}

@Composable
fun UaIconButton(
    imageVector: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    IconButton(onClick = onClick, modifier = modifier.size(Dimens.IconButton)) {
        Icon(imageVector, contentDescription = contentDescription, tint = UaColors.MainText)
    }
}
