package com.universalai.agentbuilder.ui.components

import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination
import com.universalai.agentbuilder.ui.navigation.BOTTOM_TABS
import com.universalai.agentbuilder.ui.theme.UaColors

/** Reference bottom navigation: Home · Agents · Teams · More. Single-top, state restored. */
@Composable
fun UaBottomBar(navController: NavController, currentRoute: String?, modifier: Modifier = Modifier) {
    NavigationBar(modifier = modifier, containerColor = UaColors.Surface, tonalElevation = 0.dp) {
        BOTTOM_TABS.forEach { tab ->
            val selected = currentRoute == tab.route
            NavigationBarItem(
                selected = selected,
                onClick = {
                    navController.navigate(tab.route) {
                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                },
                icon = { Icon(tab.icon, contentDescription = tab.label) },
                label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                colors = androidx.compose.material3.NavigationBarItemDefaults.colors(
                    selectedIconColor = UaColors.Surface,
                    selectedTextColor = UaColors.PrimaryDeep,
                    unselectedIconColor = UaColors.SecondaryText,
                    unselectedTextColor = UaColors.SecondaryText,
                    indicatorColor = UaColors.Primary,
                ),
            )
        }
    }
}
