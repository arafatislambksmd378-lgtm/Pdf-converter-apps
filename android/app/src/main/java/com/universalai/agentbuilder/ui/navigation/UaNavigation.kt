package com.universalai.agentbuilder.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.ui.graphics.vector.ImageVector

/** Stable route keys for the whole app. Phase 1 registers every foundation screen here. */
object Routes {
    const val HOME = "home"
    const val AGENTS = "agents"
    const val TEAMS = "teams"
    const val MORE = "more"

    const val AGENT_CREATE = "agent/create"
    const val AGENT_CONFIG = "agent/config"
    const val AGENT_CHAT = "agent/chat"
    const val TEAM_WORKSPACE = "team/workspace"
    const val COLLAB_CHAT = "collab/chat"
    const val WORKFLOW_BUILDER = "workflow/builder"
    const val WORKFLOW_EXECUTION = "workflow/execution"
    const val MEMORY = "memory"
    const val KNOWLEDGE = "knowledge"
    const val TOOLS = "tools"
    const val STUDIO = "studio"
    const val CODE_WORKSPACE = "code"
    const val TASKS = "tasks"
    const val APPROVALS = "approvals"
    const val ACTIVITY = "activity"
    const val USAGE = "usage"
    const val NOTIFICATIONS = "notifications"
    const val PROFILE = "profile"
}

enum class BottomTab(val route: String, val label: String, val icon: ImageVector) {
    HOME(Routes.HOME, "Home", Icons.Rounded.Home),
    AGENTS(Routes.AGENTS, "Agents", Icons.Rounded.SmartToy),
    TEAMS(Routes.TEAMS, "Teams", Icons.Rounded.Groups),
    MORE(Routes.MORE, "More", Icons.Rounded.Widgets),
}

val BOTTOM_TABS = BottomTab.entries.toList()
