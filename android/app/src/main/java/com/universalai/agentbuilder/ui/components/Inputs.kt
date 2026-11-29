package com.universalai.agentbuilder.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.universalai.agentbuilder.ui.theme.Dimens
import com.universalai.agentbuilder.ui.theme.UaColors

/** Rounded search bar from the reference ("Search agents..."). */
@Composable
fun UaSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "Search agents...",
) {
    Row(
        modifier = modifier
            .height(Dimens.SearchHeight)
            .clip(MaterialTheme.shapes.large)
            .background(UaColors.Surface)
            .padding(horizontal = Dimens.Lg),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Dimens.Sm),
    ) {
        Icon(Icons.Rounded.Search, contentDescription = null, tint = UaColors.SecondaryText, modifier = Modifier.size(22.dp))
        androidx.compose.foundation.text.BasicTextField(
            value = query,
            onValueChange = onQueryChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = UaColors.MainText),
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
                if (query.isEmpty()) Text(placeholder, style = MaterialTheme.typography.bodyLarge, color = UaColors.SecondaryText)
                inner()
            },
        )
    }
}

@Composable
fun UaTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    isError: Boolean = false,
    supportingText: String? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = singleLine,
        visualTransformation = visualTransformation,
        isError = isError,
        supportingText = supportingText?.let { { Text(it) } },
        shape = MaterialTheme.shapes.medium,
        modifier = modifier,
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = UaColors.Surface,
            unfocusedContainerColor = UaColors.Surface,
            focusedBorderColor = UaColors.Primary,
            unfocusedBorderColor = UaColors.Border,
            focusedTextColor = UaColors.MainText,
            unfocusedTextColor = UaColors.MainText,
            focusedLabelColor = UaColors.PrimaryDeep,
            unfocusedLabelColor = UaColors.SecondaryText,
        ),
    )
}

/** Section header with optional trailing action ("Recent Activity  See all"). */
@Composable
fun UaSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (actionText != null && onAction != null) {
            Text(
                actionText,
                style = MaterialTheme.typography.labelLarge,
                color = UaColors.PrimaryDeep,
                modifier = Modifier.clickable(onClick = onAction).padding(4.dp),
            )
        }
    }
}
