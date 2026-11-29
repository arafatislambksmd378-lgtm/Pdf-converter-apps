package com.universalai.agentbuilder.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AltRoute
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.universalai.agentbuilder.ui.components.UaFoundationTag
import com.universalai.agentbuilder.ui.components.UaPrimaryButton
import com.universalai.agentbuilder.ui.components.UaSectionHeader
import com.universalai.agentbuilder.ui.components.UaTopAppBar
import com.universalai.agentbuilder.ui.theme.Dimens
import com.universalai.agentbuilder.ui.theme.UaColors
import androidx.compose.ui.unit.dp

/** Workflow Builder — node-based builder foundation; engine lands in Phase 4. */
@Composable
fun WorkflowBuilderScreen(
    onBack: () -> Unit,
    onRun: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        topBar = { UaTopAppBar(title = "Workflow Builder", onBack = onBack, action = { UaFoundationTag("PHASE 4") }) },
        containerColor = UaColors.Background,
        bottomBar = {
            Surface(color = UaColors.Surface, shadowElevation = 8.dp) {
                Column(Modifier.padding(Dimens.Lg)) {
                    UaPrimaryButton(text = "Run workflow", onClick = onRun, modifier = Modifier.fillMaxWidth(), trailingIcon = Icons.Rounded.PlayArrow)
                }
            }
        },
        modifier = modifier,
    ) { padding ->
        Column(modifier = Modifier.padding(padding).padding(horizontal = Dimens.ScreenH, vertical = Dimens.ScreenV), verticalArrangement = Arrangement.spacedBy(Dimens.Md)) {
            UaSectionHeader("Nodes")
            listOf("Trigger · Manual", "Agent step · Research Analyst", "Approval gate · Level 2", "Output · Save to memory").forEach {
                Surface(color = UaColors.Surface, shape = MaterialTheme.shapes.medium, border = androidx.compose.foundation.BorderStroke(1.dp, UaColors.Border)) {
                    Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(Dimens.Md).fillMaxWidth())
                }
            }
            Text(
                "Graph editing, validation and execution arrive with the durable workflow engine (D1 + Workers + Cron) in Phase 4. Connections drawn here are illustrative scaffolding, not a saved workflow.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

/** Workflow Execution — run timeline foundation. */
@Composable
fun WorkflowExecutionScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FoundationScreen(
        title = "Workflow Run",
        icon = Icons.Rounded.AltRoute,
        headline = "Execution timeline",
        body = "Bounded, resumable runs with checkpoints, retries, exponential backoff and cancellation are delivered by the Phase-4 execution engine. No run exists in Phase 1 — nothing is simulated.",
        onBack = onBack,
        extra = {
            UaSectionHeader("Run states")
            listOf("queued → running → completed", "failed · retry capped, then dead-lettered", "cancelled · checkpoints allow safe resume", "approval_required · Level-3 actions always pause").forEach {
                Surface(color = UaColors.Surface, shape = MaterialTheme.shapes.medium, border = androidx.compose.foundation.BorderStroke(1.dp, UaColors.Border)) {
                    Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(Dimens.Md).fillMaxWidth())
                }
            }
        },
    )
}
