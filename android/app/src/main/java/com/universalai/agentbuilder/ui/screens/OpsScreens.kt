package com.universalai.agentbuilder.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AssignmentTurnedIn
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PendingActions
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.universalai.agentbuilder.ui.components.UaAvatar
import com.universalai.agentbuilder.ui.components.UaDangerButton
import com.universalai.agentbuilder.ui.components.UaFoundationTag
import com.universalai.agentbuilder.ui.components.UaSectionHeader
import com.universalai.agentbuilder.ui.components.UaStatus
import com.universalai.agentbuilder.ui.components.UaStatusChip
import com.universalai.agentbuilder.ui.components.UaTopAppBar
import com.universalai.agentbuilder.ui.theme.Dimens
import com.universalai.agentbuilder.ui.theme.UaColors

/** Task Manager — honest empty state; tasks execute as durable jobs in Phase 3/4. */
@Composable
fun TaskManagerScreen(
    onBack: () -> Unit,
    onOpenApprovals: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FoundationScreen(
        title = "Tasks",
        icon = Icons.Rounded.AssignmentTurnedIn,
        headline = "No tasks yet",
        body = "Durable tasks with checkpoints, bounded retries and cancellation arrive with the execution engine. Anything pending your approval shows up in the approval center.",
        onBack = onBack,
        modifier = modifier,
        action = { com.universalai.agentbuilder.ui.components.UaSecondaryButton(text = "Open approval center", onClick = onOpenApprovals) },
        extra = {
            UaSectionHeader("Task states")
            listOf("queued", "running", "approval_required", "retry_scheduled", "completed · failed · cancelled").forEach {
                Surface(color = UaColors.Surface, shape = MaterialTheme.shapes.medium, border = androidx.compose.foundation.BorderStroke(1.dp, UaColors.Border)) {
                    Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(Dimens.Md).fillMaxWidth())
                }
            }
        },
    )
}

/** Approval Center — Level-3 always fresh; foundation shows the policy, never fake requests. */
@Composable
fun ApprovalCenterScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    FoundationScreen(
        title = "Approvals",
        icon = Icons.Rounded.PendingActions,
        headline = "Nothing awaiting approval",
        body = "Approvals appear when an agent proposes a gated action. Level-3 actions (spending, destructive writes, account changes) always require a fresh decision — they are never pre-approved.",
        onBack = onBack,
        modifier = modifier,
        extra = {
            UaSectionHeader("Approval policy")
            listOf("Level 1 · read-only, auto-allowed", "Level 2 · standard actions, one-shot grant", "Level 3 · always fresh approval, never remembered").forEach {
                Surface(color = UaColors.Surface, shape = MaterialTheme.shapes.medium, border = androidx.compose.foundation.BorderStroke(1.dp, UaColors.Border)) {
                    Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(Dimens.Md).fillMaxWidth())
                }
            }
        },
    )
}

/** Activity Monitor — live event stream foundation; audit feed lands with execution. */
@Composable
fun ActivityMonitorScreen(onBack: () -> Unit, modifier: Modifier = Modifier) = FoundationScreen(
    title = "Activity",
    icon = Icons.Rounded.Bolt,
    headline = "Activity monitor",
    body = "A chronological feed of agent runs, tool calls, approvals and spend is written to the audit log and streamed here from Phase 3 onward. No synthetic events are shown.",
    onBack = onBack,
    modifier = modifier,
)

/** Usage Analytics — reference-styled stats; values render honest zeros until the provider is configured. */
@Composable
fun UsageAnalyticsScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    Scaffold(topBar = { UaTopAppBar(title = "Usage Analytics", onBack = onBack) }, containerColor = UaColors.Background, modifier = modifier) { padding ->
        Column(
            modifier = Modifier.fillMaxWidth().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = Dimens.ScreenH, vertical = Dimens.ScreenV),
            verticalArrangement = Arrangement.spacedBy(Dimens.Md),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(Dimens.Md)) {
                com.universalai.agentbuilder.ui.components.UaStatCard(value = "$0.00", label = "Spent this month", modifier = Modifier.weight(1f), icon = Icons.Rounded.BarChart)
                com.universalai.agentbuilder.ui.components.UaStatCard(value = "0", label = "AI requests", modifier = Modifier.weight(1f), icon = Icons.Rounded.Bolt)
            }
            Surface(color = UaColors.Surface, shape = MaterialTheme.shapes.large, border = androidx.compose.foundation.BorderStroke(1.dp, UaColors.Border)) {
                Column(Modifier.padding(Dimens.Lg), verticalArrangement = Arrangement.spacedBy(Dimens.Sm)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Md)) {
                        CircularProgressIndicator(progress = { 0f }, modifier = Modifier.size(56.dp), strokeWidth = 6.dp, color = UaColors.Primary, trackColor = UaColors.LightGreen)
                        Column {
                            Text("Monthly budget", style = MaterialTheme.typography.titleSmall)
                            Text("\$0.00 of \$5.00 · provider not configured", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Text("Spend is real: with GEMINI_API_KEY unset the backend makes zero AI calls, so everything above is genuinely zero.", style = MaterialTheme.typography.bodySmall, color = UaColors.SecondaryText)
                }
            }
            UaFoundationTag("LIVE USAGE IN PHASE 2")
        }
    }
}

/** Notifications — reference layout; rows render once notification sources exist. */
@Composable
fun NotificationsScreen(onBack: () -> Unit, modifier: Modifier = Modifier) = FoundationScreen(
    title = "Notifications",
    icon = Icons.Rounded.Notifications,
    headline = "You're all caught up",
    body = "Approval requests, task completions and budget warnings will land here. The backend serves an authenticated, initially empty feed (GET /api/v1/notifications).",
    onBack = onBack,
    modifier = modifier,
)

/** Profile & Settings — reference-styled settings list; auth arrives with Firebase in Phase 2. */
@Composable
fun ProfileSettingsScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    Scaffold(topBar = { UaTopAppBar(title = "Profile & Settings", onBack = onBack) }, containerColor = UaColors.Background, modifier = modifier) { padding ->
        Column(modifier = Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = Dimens.ScreenH, vertical = Dimens.ScreenV), verticalArrangement = Arrangement.spacedBy(Dimens.Md)) {
            Surface(color = UaColors.Surface, shape = MaterialTheme.shapes.large, border = androidx.compose.foundation.BorderStroke(1.dp, UaColors.Border)) {
                Row(Modifier.padding(Dimens.Lg), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Lg)) {
                    UaAvatar(initials = "U", size = Dimens.AvatarLg)
                    Column {
                        Text("Arafat", style = MaterialTheme.typography.titleMedium)
                        Text("Owner · sign-in arrives with Firebase Auth in Phase 2", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            UaSectionHeader("Account")
            listOf("Profile details · Phase 2", "Security & sessions · Phase 2", "Budget & limits · view default in Settings", "Appearance · light (dark prepared)").forEach {
                Surface(color = UaColors.Surface, shape = MaterialTheme.shapes.medium, border = androidx.compose.foundation.BorderStroke(1.dp, UaColors.Border)) {
                    Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(Dimens.Md).fillMaxWidth())
                }
            }
            UaDangerButton(text = "Log out", onClick = {}, leadingIcon = Icons.Rounded.Logout, modifier = Modifier.fillMaxWidth())
        }
    }
}
