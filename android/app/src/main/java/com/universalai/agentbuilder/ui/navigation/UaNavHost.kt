package com.universalai.agentbuilder.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import com.universalai.agentbuilder.ui.screens.ActivityMonitorScreen
import com.universalai.agentbuilder.ui.screens.AgentChatScreen
import com.universalai.agentbuilder.ui.screens.AgentConfigurationScreen
import com.universalai.agentbuilder.ui.screens.AgentDiscoveryScreen
import com.universalai.agentbuilder.ui.screens.ApprovalCenterScreen
import com.universalai.agentbuilder.ui.screens.CodeWorkspaceScreen
import com.universalai.agentbuilder.ui.screens.CollaborativeChatScreen
import com.universalai.agentbuilder.ui.screens.CollaborativeStudioScreen
import com.universalai.agentbuilder.ui.screens.CreateAgentScreen
import com.universalai.agentbuilder.ui.screens.HomeDashboardScreen
import com.universalai.agentbuilder.ui.screens.KnowledgeBaseScreen
import com.universalai.agentbuilder.ui.screens.MemoryManagementScreen
import com.universalai.agentbuilder.ui.screens.MoreHubScreen
import com.universalai.agentbuilder.ui.screens.NotificationsScreen
import com.universalai.agentbuilder.ui.screens.ProfileSettingsScreen
import com.universalai.agentbuilder.ui.screens.TaskManagerScreen
import com.universalai.agentbuilder.ui.screens.TeamsScreen
import com.universalai.agentbuilder.ui.screens.TeamWorkspaceScreen
import com.universalai.agentbuilder.ui.screens.ToolsIntegrationsScreen
import com.universalai.agentbuilder.ui.screens.UsageAnalyticsScreen
import com.universalai.agentbuilder.ui.screens.WorkflowBuilderScreen
import com.universalai.agentbuilder.ui.screens.WorkflowExecutionScreen

@Composable
fun UaNavHost(navController: NavHostController, modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize()) {
        NavHost(navController = navController, startDestination = Routes.HOME) {
            // Bottom tabs
            composable(Routes.HOME) { HomeDashboardScreen(onOpenNotifications = { navController.navigate(Routes.NOTIFICATIONS) }, onSearchAgents = { navController.navigate(Routes.AGENTS) }, onOpenUsage = { navController.navigate(Routes.USAGE) }, onOpenTasks = { navController.navigate(Routes.TASKS) }) }
            composable(Routes.AGENTS) { AgentDiscoveryScreen(onCreateAgent = { navController.navigate(Routes.AGENT_CREATE) }, onOpenAgent = { navController.navigate(Routes.AGENT_CHAT) }, onConfigureAgent = { navController.navigate(Routes.AGENT_CONFIG) }) }
            composable(Routes.TEAMS) { TeamsScreen(onOpenTeam = { navController.navigate(Routes.TEAM_WORKSPACE) }) }
            composable(Routes.MORE) { MoreHubScreen(onNavigate = { route -> navController.navigate(route) }) }

            // Agents
            composable(Routes.AGENT_CREATE) { CreateAgentScreen(onBack = { navController.popBackStack() }, onCreated = { navController.navigate(Routes.AGENT_CONFIG) }) }
            composable(Routes.AGENT_CONFIG) { AgentConfigurationScreen(onBack = { navController.popBackStack() }) }
            composable(Routes.AGENT_CHAT) { AgentChatScreen(onBack = { navController.popBackStack() }) }

            // Teams & collaboration
            composable(Routes.TEAM_WORKSPACE) { TeamWorkspaceScreen(onBack = { navController.popBackStack() }, onOpenChat = { navController.navigate(Routes.COLLAB_CHAT) }, onOpenStudio = { navController.navigate(Routes.STUDIO) }) }
            composable(Routes.COLLAB_CHAT) { CollaborativeChatScreen(onBack = { navController.popBackStack() }) }
            composable(Routes.STUDIO) { CollaborativeStudioScreen(onBack = { navController.popBackStack() }) }

            // Workflows
            composable(Routes.WORKFLOW_BUILDER) { WorkflowBuilderScreen(onBack = { navController.popBackStack() }, onRun = { navController.navigate(Routes.WORKFLOW_EXECUTION) }) }
            composable(Routes.WORKFLOW_EXECUTION) { WorkflowExecutionScreen(onBack = { navController.popBackStack() }) }

            // Memory & knowledge
            composable(Routes.MEMORY) { MemoryManagementScreen(onBack = { navController.popBackStack() }) }
            composable(Routes.KNOWLEDGE) { KnowledgeBaseScreen(onBack = { navController.popBackStack() }) }

            // Tools, code, tasks
            composable(Routes.TOOLS) { ToolsIntegrationsScreen(onBack = { navController.popBackStack() }) }
            composable(Routes.CODE_WORKSPACE) { CodeWorkspaceScreen(onBack = { navController.popBackStack() }) }
            composable(Routes.TASKS) { TaskManagerScreen(onBack = { navController.popBackStack() }, onOpenApprovals = { navController.navigate(Routes.APPROVALS) }) }
            composable(Routes.APPROVALS) { ApprovalCenterScreen(onBack = { navController.popBackStack() }) }
            composable(Routes.ACTIVITY) { ActivityMonitorScreen(onBack = { navController.popBackStack() }) }
            composable(Routes.USAGE) { UsageAnalyticsScreen(onBack = { navController.popBackStack() }) }
            composable(Routes.NOTIFICATIONS) { NotificationsScreen(onBack = { navController.popBackStack() }) }
            composable(Routes.PROFILE) { ProfileSettingsScreen(onBack = { navController.popBackStack() }) }
        }
    }
}
