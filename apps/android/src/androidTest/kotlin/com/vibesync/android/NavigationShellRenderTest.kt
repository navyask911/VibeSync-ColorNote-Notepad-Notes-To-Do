package com.vibesync.android

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import android.content.Context
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.vibesync.android.navigation.VibeSyncNavigationShell
import com.vibesync.shared.LanguageCatalog
import com.vibesync.shared.StringCatalog
import com.vibesync.shared.ThemeCatalog
import com.vibesync.shared.VibeTheme
import com.vibesync.shared.data.AndroidEncryptedDatabase
import com.vibesync.shared.data.NotesRepository
import com.vibesync.shared.navigation.ShellDestination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class NavigationShellRenderTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun shellRendersEveryDestinationUnderAllThreeThemes() {
        val theme = mutableStateOf(VibeTheme.PRIVACY_CLARITY)
        val language = mutableStateOf(LanguageCatalog.DEFAULT_LANGUAGE_TAG)

        composeRule.setContent {
            VibeSyncNavigationShell(
                repository = null,
                selectedTheme = theme.value,
                onThemeSelected = { theme.value = it },
                selectedLanguage = language.value,
                onLanguageSelected = { language.value = it }
            )
        }

        VibeTheme.entries.forEach { selected ->
            composeRule.runOnIdle { theme.value = selected }
            composeRule.onNodeWithText(ThemeCatalog.tokensFor(selected).displayName).fetchSemanticsNode()
        }

        ShellDestination.entries.forEach { destination ->
            composeRule.onNodeWithTag("nav-tab-${destination.routeSegment}").performClick()
            composeRule.onNodeWithTag("shell-screen-${destination.routeSegment}").fetchSemanticsNode()
        }
    }


    @Test
    fun freeBannerIsSingleAndOnlyOnHomeFeedNotSearchEditorOrCalendar() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "monetization-shell-" + UUID.randomUUID() + ".db"
        val database = AndroidEncryptedDatabase.open(context, databaseName)
        val repository = NotesRepository(database) { System.currentTimeMillis() }
        val premiumState = mutableStateOf(false)
        try {
            repository.createNote(title = "Monetization route note", body = "Local content only")
            composeRule.setContent {
                VibeSyncNavigationShell(
                    repository = repository,
                    selectedTheme = VibeTheme.PRIVACY_CLARITY,
                    onThemeSelected = {},
                    selectedLanguage = LanguageCatalog.DEFAULT_LANGUAGE_TAG,
                    onLanguageSelected = {},
                    isPremium = premiumState.value,
                    adsReady = true,
                    feedBannerContent = {
                        Layout(
                            content = {},
                            modifier = Modifier.testTag("test-free-home-feed-banner")
                        ) { _, _ ->
                            layout(1, 1) {}
                        }
                    }
                )
            }
            composeRule.waitUntil(timeoutMillis = 10_000) {
                composeRule.onAllNodesWithTag("test-free-home-feed-banner")
                    .fetchSemanticsNodes().size == 1
            }
            assertEquals(
                1,
                composeRule.onAllNodesWithTag("test-free-home-feed-banner").fetchSemanticsNodes().size
            )
            val feedBounds = composeRule.onNodeWithTag("notes-feed-list")
                .fetchSemanticsNode().boundsInRoot
            val bannerBounds = composeRule.onNodeWithTag("test-free-home-feed-banner")
                .fetchSemanticsNode().boundsInRoot
            assertTrue("The anchored banner must be laid out below the Home Feed content.", bannerBounds.top >= feedBounds.bottom)

            composeRule.onNodeWithText("Monetization route note").performClick()
            composeRule.waitUntil(timeoutMillis = 10_000) {
                composeRule.onAllNodesWithTag("test-free-home-feed-banner")
                    .fetchSemanticsNodes().isEmpty()
            }
            composeRule.onNodeWithTag("nav-tab-calendar").performClick()
            assertEquals(
                0,
                composeRule.onAllNodesWithTag("test-free-home-feed-banner").fetchSemanticsNodes().size
            )
            composeRule.onNodeWithTag("nav-tab-notes").performClick()
            composeRule.waitUntil(timeoutMillis = 10_000) {
                composeRule.onAllNodesWithTag("test-free-home-feed-banner")
                    .fetchSemanticsNodes().size == 1
            }

            composeRule.onNodeWithTag("feed-search").performTextInput("local-only-search")
            assertEquals(
                0,
                composeRule.onAllNodesWithTag("test-free-home-feed-banner").fetchSemanticsNodes().size
            )
            composeRule.onNodeWithTag("feed-search").performTextClearance()
            composeRule.waitUntil(timeoutMillis = 10_000) {
                composeRule.onAllNodesWithTag("test-free-home-feed-banner")
                    .fetchSemanticsNodes().size == 1
            }
            composeRule.onNodeWithTag("nav-tab-archive").performClick()
            assertEquals(
                0,
                composeRule.onAllNodesWithTag("test-free-home-feed-banner").fetchSemanticsNodes().size
            )
            composeRule.onNodeWithTag("nav-tab-notes").performClick()
            composeRule.waitUntil(timeoutMillis = 10_000) {
                composeRule.onAllNodesWithTag("test-free-home-feed-banner")
                    .fetchSemanticsNodes().size == 1
            }
            composeRule.onNodeWithTag("nav-tab-trash").performClick()
            assertEquals(
                0,
                composeRule.onAllNodesWithTag("test-free-home-feed-banner").fetchSemanticsNodes().size
            )
            composeRule.onNodeWithTag("nav-tab-notes").performClick()
            composeRule.waitUntil(timeoutMillis = 10_000) {
                composeRule.onAllNodesWithTag("test-free-home-feed-banner")
                    .fetchSemanticsNodes().size == 1
            }
            premiumState.value = true
            composeRule.waitUntil(timeoutMillis = 10_000) {
                composeRule.onAllNodesWithTag("test-free-home-feed-banner")
                    .fetchSemanticsNodes().isEmpty()
            }
        } finally {
            composeRule.runOnUiThread { composeRule.activity.setContent { } }
            composeRule.waitForIdle()
            database.close()
            context.deleteDatabase(databaseName)
        }
    }

    @Test
    fun notesFeedScrollPositionIsPreservedWhenSwitchingTabs() {
        val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "navigation-shell-${UUID.randomUUID()}.db"
        val database = AndroidEncryptedDatabase.open(context, databaseName)
        var tick = 10_000L
        val repository = NotesRepository(database) { tick++ }
        try {
            repeat(70) { index ->
                repository.createNote(title = "Saved row ${index.toString().padStart(2, '0')}")
            }

            composeRule.setContent {
                VibeSyncNavigationShell(
                    repository = repository,
                    selectedTheme = VibeTheme.PRIVACY_CLARITY,
                    onThemeSelected = {},
                    selectedLanguage = LanguageCatalog.DEFAULT_LANGUAGE_TAG,
                    onLanguageSelected = {}
                )
            }
            composeRule.waitUntil(timeoutMillis = 15_000) {
                composeRule.onAllNodesWithTag("notes-feed-list").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("notes-feed-list").performScrollToNode(hasText("Saved row 00"))
            composeRule.onNodeWithText("Saved row 00").fetchSemanticsNode()

            composeRule.onNodeWithTag("nav-tab-calendar").performClick()
            composeRule.onNodeWithTag("nav-tab-notes").performClick()
            composeRule.onNodeWithText("Saved row 00").fetchSemanticsNode()
        } finally {
            composeRule.runOnUiThread { composeRule.activity.setContent { } }
            composeRule.waitForIdle()
            database.close()
            context.deleteDatabase(databaseName)
        }
    }
}
