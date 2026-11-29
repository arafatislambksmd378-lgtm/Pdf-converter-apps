package com.universalai.agentbuilder.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.universalai.agentbuilder.ui.components.UaFoundationTag
import com.universalai.agentbuilder.ui.components.UaTopAppBar
import com.universalai.agentbuilder.ui.theme.Dimens
import com.universalai.agentbuilder.ui.theme.UaColors
import androidx.compose.foundation.verticalScroll

/**
 * Shared shell for foundation screens: top bar with back, FOUNDATION tag, a headline and an
 * honest explanation of what is real today vs. planned. Keeps 21 screens visually consistent
 * without faking functionality.
 */
@Composable
fun FoundationScreen(
    title: String,
    icon: ImageVector,
    headline: String,
    body: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
    extra: (@Composable ColumnScope.() -> Unit)? = null,
) {
    Scaffold(
        topBar = { UaTopAppBar(title = title, onBack = onBack) },
        containerColor = UaColors.Background,
        modifier = modifier,
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Dimens.ScreenH, vertical = Dimens.ScreenV)
                .padding(bottom = Dimens.Xxl),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Dimens.Lg),
        ) {
            Row { UaFoundationTag() }
            Box(
                modifier = Modifier
                    .size(88.dp)
                    .background(UaColors.LightGreen, MaterialTheme.shapes.extraLarge),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = UaColors.PrimaryDeep, modifier = Modifier.size(44.dp))
            }
            Text(headline, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = UaColors.SecondaryText, textAlign = TextAlign.Center)
            if (action != null) {
                Box(modifier = Modifier.padding(top = Dimens.Sm)) { action() }
            }
            if (extra != null) extra()
        }
    }
}
