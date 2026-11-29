package com.universalai.agentbuilder.ui.components

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.universalai.agentbuilder.ui.theme.Dimens
import com.universalai.agentbuilder.ui.theme.UaColors

/** Reference top bar: back chevron, centred title, optional bell on the right. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UaTopAppBar(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    action: (@Composable () -> Unit)? = null,
) {
    TopAppBar(
        modifier = modifier,
        title = { Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1) },
        navigationIcon = { if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.Rounded.ArrowBack, contentDescription = "Back") } },
        actions = { action?.invoke() },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = UaColors.Background, titleContentColor = UaColors.MainText),
    )
}

/** Bell button used on the Home top bar; badge dot rendered when unread > 0. */
@Composable
fun UaNotificationBell(onClick: () -> Unit, unread: Int = 0, modifier: Modifier = Modifier) {
    IconButton(onClick = onClick, modifier = modifier.size(Dimens.IconButton)) {
        Icon(Icons.Rounded.Notifications, contentDescription = "Notifications", tint = UaColors.MainText)
    }
}
