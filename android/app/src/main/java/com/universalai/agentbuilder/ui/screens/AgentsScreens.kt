package com.universalai.agentbuilder.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.PersonSearch
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.universalai.agentbuilder.ui.components.UaAvatar
import com.universalai.agentbuilder.ui.components.UaEmptyState
import com.universalai.agentbuilder.ui.components.UaFoundationTag
import com.universalai.agentbuilder.ui.components.UaPrimaryButton
import com.universalai.agentbuilder.ui.components.UaSearchBar
import com.universalai.agentbuilder.ui.components.UaSectionHeader
import com.universalai.agentbuilder.ui.components.UaStatus
import com.universalai.agentbuilder.ui.components.UaStatusChip
import com.universalai.agentbuilder.ui.components.UaTopAppBar
import com.universalai.agentbuilder.ui.theme.Dimens
import com.universalai.agentbuilder.ui.theme.UaColors

/** Agent Discovery — reference shows Popular/Trending/New; honest empty state until agents exist. */
@Composable
fun AgentDiscoveryScreen(
    onCreateAgent: () -> Unit,
    onOpenAgent: () -> Unit,
    onConfigureAgent: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(topBar = { UaTopAppBar(title = "Discover Agents") }, containerColor = UaColors.Background, modifier = modifier) { padding ->
        Column(
            modifier = Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = Dimens.ScreenH, vertical = Dimens.ScreenV),
            verticalArrangement = Arrangement.spacedBy(Dimens.Md),
        ) {
            UaSearchBar(query = "", onQueryChange = {}, placeholder = "Search agents, skills, tools...")
            UaSectionHeader("Popular", actionText = "See all", onAction = {})
            UaEmptyState(
                icon = Icons.Rounded.PersonSearch,
                title = "No agents yet",
                body = "Agent discovery goes live in Phase 2 with the Gemini provider and real templates. Nothing is fabricated here — create your first agent to get started.",
                action = { UaPrimaryButton(text = "Create your first agent", onClick = onCreateAgent, trailingIcon = Icons.Rounded.Add) },
            )
            UaSectionHeader("Templates", actionText = "See all", onAction = {})
            UaFoundationTag("TEMPLATES IN PHASE 2")
            Text(
                "Reference designs show starter agents such as Content Writer, Research Analyst and Data Analyst. They will appear here once the backend provider is connected.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

/** Create New Agent — foundation form matching the reference's two-column config feel. */
@Composable
fun CreateAgentScreen(
    onBack: () -> Unit,
    onCreated: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        topBar = { UaTopAppBar(title = "Create New Agent", onBack = onBack) },
        containerColor = UaColors.Background,
        bottomBar = {
            Surface(color = UaColors.Surface, shadowElevation = 8.dp) {
                Column(Modifier.padding(Dimens.Lg)) {
                    UaPrimaryButton(text = "Save Agent", onClick = onCreated, modifier = Modifier.fillMaxWidth(), trailingIcon = null)
                }
            }
        },
        modifier = modifier,
    ) { padding ->
        Column(
            modifier = Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = Dimens.ScreenH, vertical = Dimens.ScreenV),
            verticalArrangement = Arrangement.spacedBy(Dimens.Md),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(Dimens.Md), verticalAlignment = Alignment.CenterVertically) {
                UaAvatar(initials = "AI", size = Dimens.AvatarLg)
                Column {
                    Text("New Agent", style = MaterialTheme.typography.titleMedium)
                    Text("Foundation form · fields save in Phase 2", style = MaterialTheme.typography.bodySmall)
                }
            }
            com.universalai.agentbuilder.ui.components.UaTextField(value = "", onValueChange = {}, label = "Agent name", modifier = Modifier.fillMaxWidth())
            com.universalai.agentbuilder.ui.components.UaTextField(value = "", onValueChange = {}, label = "Role / headline", modifier = Modifier.fillMaxWidth())
            com.universalai.agentbuilder.ui.components.UaTextField(value = "", onValueChange = {}, label = "Description", singleLine = false, modifier = Modifier.fillMaxWidth())
            com.universalai.agentbuilder.ui.components.UaTextField(value = "", onValueChange = {}, label = "System instructions / personality", singleLine = false, modifier = Modifier.fillMaxWidth())
            UaFoundationTag("SAVES IN PHASE 2")
            Text(
                "The full builder — tools, permissions and model selection — arrives with the agent service in Phase 2. This screen locks in the layout, spacing and controls.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

/** Agent Configuration — tabbed config shell (Basic / Advanced / Tools), foundation state. */
@Composable
fun AgentConfigurationScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        topBar = { UaTopAppBar(title = "Agent Configuration", onBack = onBack) },
        containerColor = UaColors.Background,
        modifier = modifier,
    ) { padding ->
        Column(
            modifier = Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = Dimens.ScreenH, vertical = Dimens.ScreenV),
            verticalArrangement = Arrangement.spacedBy(Dimens.Md),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Md)) {
                UaAvatar(initials = "RA", size = Dimens.AvatarLg)
                Column {
                    Text("Research Analyst", style = MaterialTheme.typography.titleMedium)
                    Text("Gemini 2.5 Flash · Default", style = MaterialTheme.typography.bodySmall)
                    UaStatusChip(UaStatus.IDLE)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Dimens.Sm)) {
                listOf("Basic", "Advanced", "Tools").forEachIndexed { i, label ->
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = if (i == 0) UaColors.Primary else UaColors.LightGreen,
                    ) {
                        Text(
                            label,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (i == 0) UaColors.Surface else UaColors.PrimaryDeep,
                            modifier = Modifier.padding(horizontal = Dimens.Lg, vertical = Dimens.Sm),
                        )
                    }
                }
            }
            UaFoundationTag("CONFIG SAVES IN PHASE 2")
            Text("Model and tools are read-only in Phase 1. The backend seeds the Gemini provider as disabled until a key is configured server-side.", style = MaterialTheme.typography.bodySmall)
            listOf("Temperature · 0.7", "Max output tokens · 2048", "Context window · provider default", "Approval level · Level 2 (spending actions always need approval)").forEach {
                Surface(color = UaColors.Surface, shape = MaterialTheme.shapes.medium, border = BorderStroke(1.dp, UaColors.Border)) {
                    Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(Dimens.Md).fillMaxWidth())
                }
            }
        }
    }
}

/** Agent Chat — foundation chat surface; messages arrive with the chat service in Phase 2. */
@Composable
fun AgentChatScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        topBar = {
            UaTopAppBar(title = "Chat · Research Analyst", onBack = onBack)
        },
        containerColor = UaColors.Background,
        bottomBar = {
            Surface(color = UaColors.Surface, shadowElevation = 8.dp) {
                Row(modifier = Modifier.padding(Dimens.Md), verticalAlignment = Alignment.CenterVertically) {
                    com.universalai.agentbuilder.ui.components.UaTextField(value = "", onValueChange = {}, label = "Message…", modifier = Modifier.weight(1f))
                    UaAvatar(initials = "U", size = Dimens.AvatarSm, modifier = Modifier.padding(start = Dimens.Sm))
                }
            }
        },
        modifier = modifier,
    ) { padding ->
        Column(
            modifier = Modifier.padding(padding).padding(Dimens.ScreenH),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            UaEmptyState(
                icon = Icons.Rounded.ChatBubbleOutline,
                title = "No messages yet",
                body = "Chat turns are delivered by the backend chat service in Phase 2. When live, replies stream in this thread; history is stored server-side per user.",
            )
        }
    }
}

/** Placeholder row used by list-style foundation screens. */
@Composable
fun FoundationListRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    trailing: String,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .background(UaColors.Surface, MaterialTheme.shapes.medium)
            .border(1.dp, UaColors.Border, MaterialTheme.shapes.medium)
            .padding(Dimens.Md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Dimens.Md),
    ) {
        Box(
            modifier = Modifier.size(44.dp).clip(CircleShape).background(UaColors.LightGreen),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = UaColors.PrimaryDeep)
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, maxLines = 2)
        }
        Text(trailing, style = MaterialTheme.typography.labelMedium, color = UaColors.SecondaryText)
    }
}
