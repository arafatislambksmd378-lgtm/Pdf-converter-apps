package com.arena.pdfcreator.ui.navigation

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.arena.pdfcreator.ui.AppViewModel
import com.arena.pdfcreator.ui.filemanager.FileManagerScreen
import com.arena.pdfcreator.ui.home.DashboardScreen
import com.arena.pdfcreator.ui.home.MoreScreen
import com.arena.pdfcreator.ui.home.ToolDirectoryScreen
import com.arena.pdfcreator.ui.i18n.LocalStrings
import com.arena.pdfcreator.ui.i18n.strings
import com.arena.pdfcreator.ui.settings.AboutScreen
import com.arena.pdfcreator.ui.settings.AppearanceScreen
import com.arena.pdfcreator.ui.settings.LanguageScreen
import com.arena.pdfcreator.ui.settings.PrivacyScreen
import com.arena.pdfcreator.ui.settings.SettingsScreen
import com.arena.pdfcreator.ui.shell.BottomBar
import com.arena.pdfcreator.ui.tools.ToolRoute

@Composable
fun AppNavHost(
    appViewModel: AppViewModel,
    navController: NavHostController = rememberNavController()
) {
    val state = appViewModel.state.collectAsStateSafe()
    val strings = strings()
    val bottomBar: @Composable () -> Unit = {
        BottomBar(
            currentRoute = navController.currentBackStackEntry?.destination?.route,
            strings = strings,
            onNavigate = { route ->
                navController.navigate(route) {
                    popUpTo(Routes.DASHBOARD) { inclusive = false }
                    launchSingleTop = true
                }
            }
        )
    }

    NavHost(navController = navController, startDestination = Routes.DASHBOARD, modifier = Modifier.fillMaxSize()) {
        composable(Routes.DASHBOARD) {
            DashboardScreen(
                strings = strings,
                favoriteToolIds = state.favorites.toSet(),
                onOpenTool = { tool -> navController.navigate(tool.route) },
                onToggleFavorite = appViewModel::toggleToolFavorite,
                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                onOpenAllTools = { navController.navigate(Routes.TOOL_DIRECTORY) },
                bottomBar = bottomBar
            )
        }
        composable(Routes.RECENT) {
            FileManagerScreen(
                title = strings.recentFiles,
                documents = state.recentDocuments,
                strings = strings,
                onBack = { navController.popBackStack() },
                onHome = { navController.navigate(Routes.DASHBOARD) { popUpTo(Routes.DASHBOARD) { inclusive = true } } },
                onOpenDocument = { doc -> navController.navigate(Routes.preview(doc.id)) },
                onDelete = appViewModel::deleteDocuments,
                onRename = appViewModel::renameDocument,
                onToggleFavorite = appViewModel::toggleDocumentFavorite,
                bottomBar = bottomBar,
                showTabs = false
            )
        }
        composable(Routes.FAVORITES) {
            FileManagerScreen(
                title = strings.favorites,
                documents = state.favoriteDocuments,
                strings = strings,
                onBack = { navController.popBackStack() },
                onHome = { navController.navigate(Routes.DASHBOARD) { popUpTo(Routes.DASHBOARD) { inclusive = true } } },
                onOpenDocument = { doc -> navController.navigate(Routes.preview(doc.id)) },
                onDelete = appViewModel::deleteDocuments,
                onRename = appViewModel::renameDocument,
                onToggleFavorite = appViewModel::toggleDocumentFavorite,
                bottomBar = bottomBar,
                showTabs = false,
                emptyTitle = strings.emptyFavorites,
                emptyMessage = strings.emptyFavoritesMessage
            )
        }
        composable(Routes.MORE) {
            MoreScreen(
                strings = strings,
                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                onOpenFiles = { navController.navigate(Routes.FILE_MANAGER) },
                onOpenTools = { navController.navigate(Routes.TOOL_DIRECTORY) },
                onOpenAbout = { navController.navigate(Routes.ABOUT) },
                onOpenPrivacy = { navController.navigate(Routes.PRIVACY) },
                bottomBar = bottomBar
            )
        }
        composable(Routes.FILE_MANAGER) {
            FileManagerScreen(
                title = strings.allFiles,
                documents = state.allDocuments,
                strings = strings,
                onBack = { navController.popBackStack() },
                onHome = { navController.navigate(Routes.DASHBOARD) },
                onOpenDocument = { doc -> navController.navigate(Routes.preview(doc.id)) },
                onDelete = appViewModel::deleteDocuments,
                onRename = appViewModel::renameDocument,
                onToggleFavorite = appViewModel::toggleDocumentFavorite,
                bottomBar = bottomBar,
                showTabs = true
            )
        }
        composable(Routes.TOOL_DIRECTORY) {
            ToolDirectoryScreen(
                strings = strings,
                favoriteToolIds = state.favorites.toSet(),
                onOpenTool = { tool -> navController.navigate(tool.route) },
                onToggleFavorite = appViewModel::toggleToolFavorite,
                onBack = { navController.popBackStack() },
                onHome = { navController.navigate(Routes.DASHBOARD) }
            )
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(
                appViewModel = appViewModel,
                strings = strings,
                onBack = { navController.popBackStack() },
                onHome = { navController.navigate(Routes.DASHBOARD) },
                onOpenLanguage = { navController.navigate(Routes.LANGUAGE) },
                onOpenAppearance = { navController.navigate(Routes.APPEARANCE) },
                onOpenAbout = { navController.navigate(Routes.ABOUT) },
                onOpenPrivacy = { navController.navigate(Routes.PRIVACY) }
            )
        }
        composable(Routes.LANGUAGE) {
            LanguageScreen(appViewModel, strings, onBack = { navController.popBackStack() })
        }
        composable(Routes.APPEARANCE) {
            AppearanceScreen(appViewModel, strings, onBack = { navController.popBackStack() })
        }
        composable(Routes.ABOUT) {
            AboutScreen(strings, onBack = { navController.popBackStack() })
        }
        composable(Routes.PRIVACY) {
            PrivacyScreen(strings, onBack = { navController.popBackStack() })
        }
        composable(
            Routes.PREVIEW_ROUTE,
            arguments = listOf(navArgument("docId") { type = NavType.LongType })
        ) { entry ->
            val id = entry.arguments?.getLong("docId") ?: 0L
            com.arena.pdfcreator.ui.preview.PdfPreviewScreen(
                documentId = id,
                strings = strings,
                onBack = { navController.popBackStack() },
                onHome = { navController.navigate(Routes.DASHBOARD) }
            )
        }

        // All tool destinations are registered by the tool graph module.
        toolGraph(navController, appViewModel, strings, bottomBar)
    }
}

@Composable
private fun <T> kotlinx.coroutines.flow.StateFlow<T>.collectAsStateSafe(): T =
    androidx.compose.runtime.collectAsState(this, this.value).value

private val androidx.lifecycle.LifecycleOwner.composeState: Unit get() = Unit
