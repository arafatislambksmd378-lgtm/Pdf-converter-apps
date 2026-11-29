package com.universalai.agentbuilder.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.universalai.agentbuilder.ui.components.UaAvatar
import com.universalai.agentbuilder.ui.components.UaFoundationTag
import com.universalai.agentbuilder.ui.components.UaNotificationBell
import com.universalai.agentbuilder.ui.components.UaSearchBar
import com.universalai.agentbuilder.ui.components.UaSectionHeader
import com.universalai.agentbuilder.ui.components.UaStatCard
import com.universalai.agentbuilder.ui.components.UaStatus
import com.universalai.agentbuilder.ui.components.UaStatusChip
import com.universalai.agentbuilder.ui.theme.Dimens
import com.universalai.agentbuilder.ui.theme.UaColors
import com.universalai.agentbuilder.viewmodel.HomeViewModel
import org.koin.compose.viewmodel.koinViewModel

/**
 * Home Dashboard — the reference's flagship screen. Greeting + avatar + bell up top, search,
 * count tiles, AI budget card, weekly-activity bars and recent activity. Everything numeric is
 * honest: zeros and empty notes until the backend has real data.
 */
@Composable
fun HomeDashboardScreen(
    onOpenNotifications: () -> Unit,
    onSearchAgents: () -> Unit,
    onOpenUsage: () -> Unit,
    onOpenTasks: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val usage = state.live?.aiUsage
    val monthBudgetDollars = usage?.monthlyLimitCents?.let { it / 100.0 }
    val spentDollars = usage?.monthToDateCents?.let { it / 100.0 }
    val utilization = ((usage?.utilizationPct ?: 0) / 100f).coerceIn(0f, 1f)

    Scaffold(containerColor = UaColors.Background, modifier = modifier) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Dimens.ScreenH, vertical = Dimens.ScreenV)
                .padding(bottom = Dimens.Xxl),
            verticalArrangement = Arrangement.spacedBy(Dimens.Lg),
        ) {
            // ── Masthead: greeting + avatar + bell ─────────────────────────────
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Md)) {
                    UaAvatar(initials = state.userName.take(2), size = Dimens.AvatarMd)
                    Column {
                        Text("Good morning,", style = MaterialTheme.typography.bodySmall)
                        Text(state.userName, style = MaterialTheme.typography.titleLarge)
                    }
                }
                UaNotificationBell(onClick = onOpenNotifications, unread = 0)
            }

            // ── Search ──────────────────────────────────────────────────────────
            UaSearchBar(query = "", onQueryChange = { onSearchAgents() }, placeholder = "Search agents...")

            // ── Count tiles (honest zeros) ──────────────────────────────────────
            Row(horizontalArrangement = Arrangement.spacedBy(Dimens.Md)) {
                UaStatCard(value = (state.live?.agents?.total ?: 0).toString(), label = "Total Agents", icon = Icons.Rounded.SmartToy, modifier = Modifier.weight(1f))
                UaStatCard(value = (state.live?.teams?.total ?: 0).toString(), label = "Total Teams", icon = Icons.Rounded.Groups, modifier = Modifier.weight(1f))
                UaStatCard(value = ((state.live?.tasks?.running ?: 0) + (state.live?.tasks?.queued ?: 0)).toString(), label = "Active Tasks", icon = Icons.Rounded.TaskAlt, modifier = Modifier.weight(1f))
            }

            // ── AI usage / budget card ─────────────────────────────────────────
            Surface(color = UaColors.Surface, shape = MaterialTheme.shapes.large, border = androidx.compose.foundation.BorderStroke(1.dp, UaColors.Border)) {
                Column(Modifier.padding(Dimens.Lg), verticalArrangement = Arrangement.spacedBy(Dimens.Md)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Sm)) {
                            Icon(Icons.Rounded.Bolt, contentDescription = null, tint = UaColors.PrimaryDeep)
                            Text("AI Usage This Month", style = MaterialTheme.typography.titleSmall)
                        }
                        UaFoundationTag(if (usage?.providerConfigured == true) "LIVE" else "NO PROVIDER")
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Lg)) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(72.dp)) {
                            CircularProgressIndicator(progress = { utilization }, modifier = Modifier.size(72.dp), strokeWidth = 7.dp, color = UaColors.Primary, trackColor = UaColors.LightGreen)
                            Text("${usage?.utilizationPct ?: 0}%", style = MaterialTheme.typography.labelLarge)
                        }
                        Column {
                            Text(
                                if (monthBudgetDollars != null) "$${formatMoney(spentDollars)} of $${formatMoney(monthBudgetDollars)} spent" else "Budget not loaded yet",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                usage?.note ?: "Connect Gemini in Phase 2 — usage and limits will render here.",
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text("View details →", style = MaterialTheme.typography.labelLarge, color = UaColors.PrimaryDeep, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                }
            }

            // ── Team status (honest: no teams yet) ─────────────────────────────
            UaSectionHeader("Team Status")
            Surface(color = UaColors.Surface, shape = MaterialTheme.shapes.large, border = androidx.compose.foundation.BorderStroke(1.dp, UaColors.Border)) {
                Row(Modifier.padding(Dimens.Lg), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Md)) {
                    Icon(Icons.Rounded.Groups, contentDescription = null, tint = UaColors.SecondaryText)
                    Column {
                        Text(state.live?.teams?.note ?: "No agent teams yet", style = MaterialTheme.typography.bodyMedium)
                        Text("Teams arrive with orchestration in Phase 3.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            // ── Weekly activity placeholder (track only, no fake bars) ─────────
            UaSectionHeader("This Week", actionText = "Usage", onAction = onOpenUsage)
            Surface(color = UaColors.Surface, shape = MaterialTheme.shapes.large, border = androidx.compose.foundation.BorderStroke(1.dp, UaColors.Border)) {
                Column(Modifier.padding(Dimens.Lg), verticalArrangement = Arrangement.spacedBy(Dimens.Sm)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(Dimens.Sm)) {
                        listOf("M", "T", "W", "T", "F", "S", "S").forEach { day ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                                Box(modifier = Modifier.fillMaxWidth().height(56.dp).background(UaColors.LightGreen, MaterialTheme.shapes.small))
                                Text(day, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 4.dp))
                            }
                        }
                    }
                    Text(if (state.live == null && state.loading) "Loading your activity…" else "No activity recorded yet — the chart fills in as you use agents.", style = MaterialTheme.typography.bodySmall)
                }
            }

            // ── Recent activity ────────────────────────────────────────────────
            UaSectionHeader("Recent Activity", actionText = "See all", onAction = onOpenTasks)
            val activity = state.live?.activity.orEmpty()
            if (activity.isEmpty()) {
                Surface(color = UaColors.Surface, shape = MaterialTheme.shapes.large, border = androidx.compose.foundation.BorderStroke(1.dp, UaColors.Border)) {
                    Text(
                        if (state.loading) "Loading…" else state.live?.agents?.note ?: "No recent activity to show yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(Dimens.Lg).fillMaxWidth(),
                    )
                }
            } else {
                activity.take(5).forEach { item ->
                    Surface(color = UaColors.Surface, shape = MaterialTheme.shapes.medium, border = androidx.compose.foundation.BorderStroke(1.dp, UaColors.Border)) {
                        Row(Modifier.padding(Dimens.Md), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Md)) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = UaColors.PrimaryDeep)
                            Column(Modifier.weight(1f)) {
                                Text(item.summary ?: item.action ?: "Activity", style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                                Text(item.createdAt ?: "", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }

            if (state.error != null && state.live == null) {
                UaFoundationTag("OFFLINE")
                Text(state.error ?: "", style = MaterialTheme.typography.bodySmall, color = UaColors.SecondaryText)
            } else if (state.isStaleCache) {
                UaFoundationTag("CACHED")
                Text("Showing cached data from your last session.", style = MaterialTheme.typography.bodySmall, color = UaColors.SecondaryText)
            }
        }
    }
}

private fun formatMoney(dollars: Double?): String = if (dollars == null) "0.00" else String.format("%.2f", dollars)
