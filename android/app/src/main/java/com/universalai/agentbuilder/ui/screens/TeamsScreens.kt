package com.universalai.agentbuilder.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.universalai.agentbuilder.ui.components.UaAvatar
import com.universalai.agentbuilder.ui.components.UaEmptyState
import com.universalai.agentbuilder.ui.components.UaFoundationTag
import com.universalai.agentbuilder.ui.components.UaPrimaryButton
import com.universalai.agentbuilder.ui.components.UaSectionHeader
import com.universalai.agentbuilder.ui.components.UaTopAppBar
import com.universalai.agentbuilder.ui.theme.Dimens
import com.universalai.agentbuilder.ui.theme.UaColors

/** Teams list — honest empty state; team orchestration lands in Phase 3. */
@Composable
fun TeamsScreen(
    onOpenTeam: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(topBar = { UaTopAppBar(title = "My Teams") }, containerColor = UaColors.Background, modifier = modifier) { padding ->
        Column(
            modifier = Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = Dimens.ScreenH, vertical = Dimens.ScreenV),
            verticalArrangement = Arrangement.spacedBy(Dimens.Md),
        ) {
            UaEmptyState(
                icon = Icons.Rounded.Groups,
                title = "No teams yet",
                body = "Agent teams, shared workspaces and collaborative runs arrive with orchestration in Phase 3. The list below will show your real teams once they exist.",
                action = { UaPrimaryButton(text = "Create a team (Phase 3)", onClick = onOpenTeam, enabled = false, trailingIcon = null) },
            )
            UaFoundationTag("ORCHESTRATION IN PHASE 3")
        }
    }
}

/** Team Workspace — members, roles, shared context; foundation layout only. */
@Composable
fun TeamWorkspaceScreen(
    onBack: () -> Unit,
    onOpenChat: () -> Unit,
    onOpenStudio: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FoundationScreen(
        title = "Team Workspace",
        icon = Icons.Rounded.Groups,
        headline = "Team workspace",
        body = "Members, roles, shared memory and workflow status will render here once team orchestration is implemented. This screen fixes the information architecture and component choices.",
        onBack = onBack,
        action = { UaPrimaryButton(text = "Open collaborative chat", onClick = onOpenChat, trailingIcon = Icons.Rounded.Send) },
        extra = {
            UaSectionHeader("Workspace modules")
            FoundationListRow(Icons.Rounded.Send, "Collaborative chat", "Shared thread with the whole team", "Phase 3", onOpenChat)
            FoundationListRow(Icons.Rounded.GraphicEq, "Collaborative studio", "Multi-agent canvas & review", "Phase 3", onOpenStudio)
        },
    )
}

/** Collaborative Chat — foundation thread surface. */
@Composable
fun CollaborativeChatScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FoundationScreen(
        title = "Collaborative Chat",
        icon = Icons.Rounded.Send,
        headline = "Collaborative chat",
        body = "Multi-agent conversations with per-message attribution, approval gates and run replay are delivered with the orchestration engine in Phase 3.",
        onBack = onBack,
        action = null,
        extra = {
            Surface(color = UaColors.Surface, shape = MaterialTheme.shapes.medium, border = androidx.compose.foundation.BorderStroke(1.dp, UaColors.Border)) {
                Column(Modifier.padding(Dimens.Md)) {
                    Text("Message stream", style = MaterialTheme.typography.titleSmall)
                    Text("Empty in Phase 1 · no fabricated agent messages", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
    )
}

/** Collaborative Studio — multi-agent canvas foundation. */
@Composable
fun CollaborativeStudioScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FoundationScreen(
        title = "Collaborative Studio",
        icon = Icons.Rounded.GraphicEq,
        headline = "Collaborative studio",
        body = "The studio canvas — agents as nodes, shared artifacts, inline review and run controls — is reserved for Phase 3 alongside the workflow engine.",
        onBack = onBack,
        extra = {
            listOf("Node canvas · Phase 3", "Shared artifacts · Phase 3", "Inline review & comments · Phase 3", "Run replay · Phase 3").forEach {
                Surface(color = UaColors.Surface, shape = MaterialTheme.shapes.medium, border = androidx.compose.foundation.BorderStroke(1.dp, UaColors.Border)) {
                    Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(Dimens.Md).fillMaxWidth())
                }
            }
        },
    )
}
