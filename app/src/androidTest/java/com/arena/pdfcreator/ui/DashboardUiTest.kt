package com.arena.pdfcreator.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arena.pdfcreator.datastore.AppTheme
import com.arena.pdfcreator.ui.home.DashboardScreen
import com.arena.pdfcreator.ui.i18n.En
import com.arena.pdfcreator.ui.i18n.LocalStrings
import com.arena.pdfcreator.ui.i18n.stringsFor
import com.arena.pdfcreator.ui.navigation.Tool
import com.arena.pdfcreator.ui.shell.BottomBar
import com.arena.pdfcreator.ui.theme.PdfCreatorTheme
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DashboardUiTest {

    @get:Rule
    val rule = createComposeRule()

    private fun setDashboard(
        onOpenTool: (Tool) -> Unit = {},
        onToggleFavorite: (String) -> Unit = {},
        onSettings: () -> Unit = {},
        onAllTools: () -> Unit = {}
    ) {
        rule.setContent {
            PdfCreatorTheme(theme = AppTheme.LIGHT) {
                CompositionLocalProvider(LocalStrings provides En) {
                    DashboardScreen(
                        strings = En,
                        favoriteToolIds = setOf("merge"),
                        onOpenTool = onOpenTool,
                        onToggleFavorite = onToggleFavorite,
                        onOpenSettings = onSettings,
                        onOpenAllTools = onAllTools,
                        bottomBar = { BottomBar(currentRoute = "dashboard", strings = En, onNavigate = {}) }
                    )
                }
            }
        }
    }

    @Test
    fun dashboardShowsHeaderTaglineAndPrimaryTools() {
        setDashboard()
        rule.onNodeWithText("PDF Creator").assertIsDisplayed()
        rule.onNodeWithText("All PDF Tools in One App").assertIsDisplayed()
        rule.onNodeWithText("Images to PDF").assertIsDisplayed()
        rule.onNodeWithText("Merge PDF").assertIsDisplayed()
        rule.onNodeWithText("Split PDF").assertIsDisplayed()
        rule.onNodeWithText("Compress PDF").assertIsDisplayed()
    }

    @Test
    fun tappingAToolInvokesNavigation() {
        var opened: Tool? = null
        setDashboard(onOpenTool = { opened = it })
        rule.onNodeWithTag("tool_merge").performClick()
        assertThat(opened?.id).isEqualTo("merge")
    }

    @Test
    fun favoriteStarTogglesTheTool() {
        var toggled: String? = null
        setDashboard(onToggleFavorite = { toggled = it })
        // Five different cards have an Add favorite button. Check the actual
        // tool id, not just that a callback happened somewhere on the screen.
        rule.onNode(
            hasContentDescription("Add favorite") and hasAnyAncestor(hasTestTag("tool_images_to_pdf"))
        ).performClick()
        assertThat(toggled).isEqualTo("images_to_pdf")
        rule.onNode(
            hasContentDescription("Remove favorite") and hasAnyAncestor(hasTestTag("tool_merge"))
        ).performClick()
        assertThat(toggled).isEqualTo("merge")
    }

    @Test
    fun searchFiltersTheToolGrid() {
        setDashboard()
        rule.onNodeWithTag("search_field").performTextInput("split")
        rule.onNodeWithText("Split PDF").assertIsDisplayed()
        rule.onNodeWithText("Images to PDF").assertDoesNotExistCompat()
    }

    @Test
    fun settingsButtonNavigates() {
        var settingsOpened = false
        setDashboard(onSettings = { settingsOpened = true })
        rule.onNodeWithTag("settings").performClick()
        assertThat(settingsOpened).isTrue()
    }

    @Test
    fun allToolsShortcutNavigates() {
        var opened = false
        setDashboard(onAllTools = { opened = true })
        rule.onNodeWithText("All Tools").performClick()
        assertThat(opened).isTrue()
    }

    @Test
    fun languageSwitchingProvidesTranslatedStrings() {
        val bengali = stringsFor("bn")
        assertThat(bengali.appName).isEqualTo("পিডিএফ ক্রিয়েটর")
        rule.setContent {
            PdfCreatorTheme(theme = AppTheme.DARK) {
                CompositionLocalProvider(LocalStrings provides bengali) {
                    DashboardScreen(
                        strings = bengali,
                        favoriteToolIds = emptySet(),
                        onOpenTool = {},
                        onToggleFavorite = {},
                        onOpenSettings = {},
                        onOpenAllTools = {},
                        bottomBar = {}
                    )
                }
            }
        }
        rule.onNodeWithText("পিডিএফ ক্রিয়েটর").assertIsDisplayed()
    }
}

private fun androidx.compose.ui.test.SemanticsNodeInteraction.assertDoesNotExistCompat() =
    assertDoesNotExist()
