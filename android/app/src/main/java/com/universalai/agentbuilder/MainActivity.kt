package com.universalai.agentbuilder

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.universalai.agentbuilder.ui.components.UaBottomBar
import com.universalai.agentbuilder.ui.navigation.BOTTOM_TABS
import com.universalai.agentbuilder.ui.navigation.UaNavHost
import com.universalai.agentbuilder.ui.theme.UniversalAITheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { UniversalAITheme { UniversalAiRoot() } }
    }
}

@Composable
private fun UniversalAiRoot() {
    val navController = rememberNavController()
    val backStackEntry = navController.currentBackStackEntryAsState().value
    val currentRoute = backStackEntry?.destination?.route
    val showBottomBar = BOTTOM_TABS.any { it.route == currentRoute }

    Scaffold(
        bottomBar = { if (showBottomBar) UaBottomBar(navController = navController, currentRoute = currentRoute) },
    ) { padding ->
        UaNavHost(navController = navController, modifier = Modifier.padding(padding))
    }
}
