package com.universalai.agentbuilder.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.AltRoute
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PendingActions
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material.icons.rounded.Workspaces
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.universalai.agentbuilder.ui.components.UaAvatar
import com.universalai.agentbuilder.ui.components.UaSectionHeader
import com.universalai.agentbuilder.ui.components.UaTopAppBar
import com.universalai.agentbuilder.ui.navigation.Routes
import com.universalai.agentbuilder.ui.theme.Dimens
import com.universalai.agentbuilder.ui.theme.UaColors

/** More tab — the reference's overflow hub into every other module. */
@Composable
fun MoreHubScreen(
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(topBar = { UaTopAppBar(title = "More") }, containerColor = UaColors.Background, modifier = modifier) { padding ->
        Column(
            modifier = Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = Dimens.ScreenH, vertical = Dimens.ScreenV),
            verticalArrangement = Arrangement.spacedBy(Dimens.Md),
        ) {
            Surface(color = UaColors.Surface, shape = androidx.compose.material3.MaterialTheme.shapes.large, border = androidx.compose.foundation.BorderStroke(1.dp, UaColors.Border)) {
                androidx.compose.foundation.layout.Row(Modifier.padding(Dimens.Lg), horizontalArrangement = Arrangement.spacedBy(Dimens.Lg), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    UaAvatar(initials = "U", size = Dimens.AvatarLg)
                    Column {
                        Text("Universal AI Workspace", style = androidx.compose.material3.MaterialTheme.typography.titleMedium)
                        Text("Owner profile & sign-in in Phase 2", style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
                    }
                }
            }

            UaSectionHeader("Build")
            FoundationListRow(Icons.Rounded.AltRoute, "Workflow Builder", "Node-based automation graphs", "Phase 4", { onNavigate(Routes.WORKFLOW_BUILDER) })
            FoundationListRow(Icons.Rounded.Workspaces, "Collaborative Studio", "Multi-agent canvas & review", "Phase 3", { onNavigate(Routes.STUDIO) })
            FoundationListRow(Icons.Rounded.Code, "Code Workspace", "Diffs & approved apply-patches", "Phase 4", { onNavigate(Routes.CODE_WORKSPACE) })

            UaSectionHeader("Intelligence")
            FoundationListRow(Icons.Rounded.Memory, "Memory", "Durable, user-scoped memories", "Phase 2", { onNavigate(Routes.MEMORY) })
            FoundationListRow(Icons.Rounded.MenuBook, "Knowledge Base", "R2-backed documents & retrieval", "Phase 4", { onNavigate(Routes.KNOWLEDGE) })
            FoundationListRow(Icons.Rounded.Bolt, "Tools & Integrations", "Permission-gated tool registry", "Phase 2+", { onNavigate(Routes.TOOLS) })

            UaSectionHeader("Operate")
            FoundationListRow(Icons.Rounded.TaskAlt, "Tasks", "Durable runs with checkpoints", "Phase 3", { onNavigate(Routes.TASKS) })
            FoundationListRow(Icons.Rounded.PendingActions, "Approvals", "Level-3 always needs fresh sign-off", "Phase 2", { onNavigate(Routes.APPROVALS) })
            FoundationListRow(Icons.Rounded.QueryStats, "Activity Monitor", "Live run & audit timeline", "Phase 3", { onNavigate(Routes.ACTIVITY) })
            FoundationListRow(Icons.Rounded.Assessment, "Usage Analytics", "Real spend vs. budget", "Phase 2", { onNavigate(Routes.USAGE) })
            FoundationListRow(Icons.Rounded.Notifications, "Notifications", "Approvals, tasks & budget alerts", "Phase 2", { onNavigate(Routes.NOTIFICATIONS) })

            UaSectionHeader("You")
            FoundationListRow(Icons.Rounded.Person, "Profile & Settings", "Account, security, appearance", "Phase 2", { onNavigate(Routes.PROFILE) })
        }
    }
}
