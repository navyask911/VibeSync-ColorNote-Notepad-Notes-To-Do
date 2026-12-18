package com.vibesync.android

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import android.content.Context
import androidx.compose.runtime.SideEffect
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
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.vibesync.android.navigation.VibeSyncNavigationShell
import com.vibesync.android.navigation.FirstLaunchWelcomeScreen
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
    fun firstLaunchWelcomeOffersOneTapLocalColorNoteImport() {
        var importTapped = false
        var continueTapped = false
        composeRule.setContent {
            FirstLaunchWelcomeScreen(
                onContinue = { continueTapped = true },
                onImportFromColorNote = { importTapped = true }
            )
        }

        composeRule.onNodeWithTag("welcome-privacy-tagline").fetchSemanticsNode()
        composeRule.onNodeWithText("100% On-Device · Zero Cloud · Your Notes Stay Yours").fetchSemanticsNode()
        composeRule.onNodeWithTag("welcome-import-colornote").performClick()
        assertTrue("Welcome import action must invoke the importer hand-off.", importTapped)
        assertTrue("Importing from welcome also completes the one-time welcome.", !continueTapped)
    }

    @Test
    fun rtlLayoutDirectionIsAppliedForRtlLocalesAcrossAllThemesAndLtrRestores() {
        val theme = mutableStateOf(VibeTheme.PRIVACY_CLARITY)
        val language = mutableStateOf("ur")
        var observedLayoutDirection = LayoutDirection.Ltr
        composeRule.setContent {
            VibeSyncNavigationShell(
                repository = null,
                selectedTheme = theme.value,
                onThemeSelected = { theme.value = it },
                selectedLanguage = language.value,
                onLanguageSelected = { language.value = it },
                adsReady = true,
                feedBannerContent = {
                    val currentDirection = LocalLayoutDirection.current
                    SideEffect {
                        observedLayoutDirection = currentDirection
                    }
                }
            )
        }

        listOf("ur", "ar", "fa", "he").forEach { tag ->
            composeRule.runOnIdle { language.value = tag }
            VibeTheme.entries.forEach { selected ->
                composeRule.runOnIdle { theme.value = selected }
                composeRule.waitForIdle()
                assertEquals(LayoutDirection.Rtl, observedLayoutDirection)
                composeRule.onNodeWithText(ThemeCatalog.tokensFor(selected).displayName).fetchSemanticsNode()
            }
        }
        composeRule.runOnIdle { language.value = "en" }
        composeRule.waitForIdle()
        assertEquals(LayoutDirection.Ltr, observedLayoutDirection)

        assertEquals(52, LanguageCatalog.supported.size)
        LanguageCatalog.supported.forEach { locale ->
            assertEquals("Title", StringCatalog.text("editor.title", locale.tag))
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
                Layout(
                    content = {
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
                ) { measurables, _ ->
                    val width = 320.dp.roundToPx()
                    val height = 640.dp.roundToPx()
                    val fixed = Constraints.fixed(width, height)
                    val placeables = measurables.map { it.measure(fixed) }
                    layout(width, height) {
                        placeables.forEach { it.place(0, 0) }
                    }
                }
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
            val navigationBounds = composeRule.onNodeWithTag("navigation-bar")
                .fetchSemanticsNode().boundsInRoot
            assertTrue("The anchored banner must be laid out below the Home Feed content.", bannerBounds.top >= feedBounds.bottom)
            assertTrue("The banner must remain above the bottom navigation in a compact CI viewport.", bannerBounds.bottom <= navigationBounds.top)

            composeRule.onNodeWithText("Monetization route note").performClick()
            composeRule.waitUntil(timeoutMillis = 10_000) {
                composeRule.onAllNodesWithTag("test-free-home-feed-banner")
                    .fetchSemanticsNodes().isEmpty()
            }
            // The editor opens with edit mode enabled. Typing requests the soft IME;
            // the ad row must remain absent while editor controls/keyboard are active.
            composeRule.onNodeWithTag("editor-body").performClick()
            composeRule.onNodeWithTag("editor-body").performTextInput(" keyboard-toolbar QA")
            assertTrue(
                "No Home Feed banner may be present while the editor IME is active.",
                composeRule.onAllNodesWithTag("test-free-home-feed-banner").fetchSemanticsNodes().isEmpty()
            )
            composeRule.onNodeWithText("‹  Back").performClick()
            composeRule.waitUntil(timeoutMillis = 10_000) {
                composeRule.onAllNodesWithTag("test-free-home-feed-banner")
                    .fetchSemanticsNodes().size == 1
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
