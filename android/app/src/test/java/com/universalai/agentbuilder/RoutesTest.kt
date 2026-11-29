package com.universalai.agentbuilder

import com.universalai.agentbuilder.ui.navigation.BOTTOM_TABS
import com.universalai.agentbuilder.ui.navigation.Routes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Stable bottom-nav contract: Home · Agents · Teams · More, in this order. */
class RoutesTest {
    @Test
    fun bottomTabsMatchReferenceOrder() {
        assertEquals(listOf("home", "agents", "teams", "more"), BOTTOM_TABS.map { it.route })
        assertEquals(listOf("Home", "Agents", "Teams", "More"), BOTTOM_TABS.map { it.label })
    }

    @Test
    fun routesAreUniqueAndStable() {
        val all = listOf(
            Routes.HOME, Routes.AGENTS, Routes.TEAMS, Routes.MORE,
            Routes.AGENT_CREATE, Routes.AGENT_CONFIG, Routes.AGENT_CHAT,
            Routes.TEAM_WORKSPACE, Routes.COLLAB_CHAT,
            Routes.WORKFLOW_BUILDER, Routes.WORKFLOW_EXECUTION,
            Routes.MEMORY, Routes.KNOWLEDGE, Routes.TOOLS, Routes.STUDIO, Routes.CODE_WORKSPACE,
            Routes.TASKS, Routes.APPROVALS, Routes.ACTIVITY, Routes.USAGE,
            Routes.NOTIFICATIONS, Routes.PROFILE,
        )
        assertEquals(all.size, all.toSet().size)
        // 21 registered screens + More hub = 22 destinations; bottom tabs cover 4 of them.
        assertTrue(all.size == 22)
    }
}
