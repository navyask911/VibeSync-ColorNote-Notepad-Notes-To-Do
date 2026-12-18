package com.vibesync.android

import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.vibesync.android.navigation.AboutScreen
import com.vibesync.android.navigation.VibeSyncNavigationShell
import com.vibesync.shared.ApplyVibeSyncTheme
import com.vibesync.shared.LanguageCatalog
import com.vibesync.shared.VibeTheme
import com.vibesync.shared.navigation.ShellDestination
import com.vibesync.shared.navigation.ShellRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AboutUsWorkflowTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun settingsAboutEntryNavigatesToAboutAndBackReturnsToSettings() {
        composeRule.setContent {
            VibeSyncNavigationShell(
                repository = null,
                initialRoute = ShellRoute(ShellDestination.SETTINGS).deepLink,
                selectedTheme = VibeTheme.PRIVACY_CLARITY,
                onThemeSelected = {},
                selectedLanguage = LanguageCatalog.DEFAULT_LANGUAGE_TAG,
                onLanguageSelected = {}
            )
        }

        composeRule.onNodeWithTag("settings-about-us").performScrollTo().performClick()
        composeRule.onNodeWithTag("shell-screen-about").assertExists()
        composeRule.onNodeWithText("About Us").assertExists()
        composeRule.onNodeWithTag("secondary-screen-back").performClick()
        composeRule.onNodeWithTag("settings-theme-selector").assertExists()
    }

    @Test
    fun aboutScreenShowsMissionAppsAndLaunchesEveryLinkAsActionView() {
        val launchedIntents = mutableListOf<Intent>()
        composeRule.setContent {
            ApplyVibeSyncTheme(VibeTheme.PRIVACY_CLARITY) {
                AboutScreen(onLaunchIntent = { launchedIntents += it })
            }
        }

        composeRule.onNodeWithText("Mission").assertExists()
        composeRule.onNodeWithTag("about-app-name").assertExists()
        composeRule.onNodeWithTag("about-mission-copy").assertExists()
        composeRule.onNodeWithText(
            "Building Products & Connecting People with Privacy & Security. We build thoughtful Android applications and explore next-generation ideas in artificial intelligence, privacy, and security — creating technology that puts people first."
        ).assertExists()
        composeRule.onNodeWithText("Our Mobile Apps Ecosystem").assertExists()

        val expectedLinks = listOf(
            "about-app-pdf" to "https://play.google.com/store/apps/details?id=com.vibesync.toolkit.pdf",
            "about-app-kids" to "https://play.google.com/store/apps/details?id=com.navya.kids_drawing_studio",
            "about-app-dev" to "https://play.google.com/store/apps/details?id=com.utility.devoptions",
            "about-app-av" to "https://play.google.com/store/apps/details?id=com.vibesync.antivirus",
            "about-more-apps" to "https://play.google.com/store/apps/dev?id=5527226793772508078&hl=en",
            "about-website" to "https://vibesyncro.com/"
        )
        expectedLinks.forEach { (tag, _) ->
            composeRule.onNodeWithTag(tag).performScrollTo().assertExists()
        }
        expectedLinks.take(4).forEach { (tag, _) ->
            composeRule.onNodeWithTag(tag).performScrollTo().performClick()
        }
        listOf("about-more-apps", "about-website").forEach { tag ->
            composeRule.onNodeWithTag("about-screen")
                .performScrollToNode(hasTestTag(tag))
            composeRule.onNodeWithTag(tag)
                .performTouchInput { click() }
        }
        composeRule.waitForIdle()

        assertEquals(expectedLinks.map { it.second }, launchedIntents.map { it.dataString })
        assertTrue(launchedIntents.all { it.action == Intent.ACTION_VIEW })
    }

    @Test
    fun aboutScreenCardsStayInsideACompact320DpViewport() {
        composeRule.setContent {
            ApplyVibeSyncTheme(VibeTheme.PRIVACY_CLARITY) {
                Box(Modifier.width(320.dp).height(700.dp)) {
                    AboutScreen(modifier = Modifier.fillMaxSize())
                }
            }
        }

        val viewport = composeRule.onNodeWithTag("about-screen").fetchSemanticsNode().boundsInRoot
        val viewportWidthPx = 320f * composeRule.activity.resources.displayMetrics.density
        assertTrue(viewport.width <= viewportWidthPx + 1f)

        listOf("about-app-pdf", "about-app-kids", "about-app-dev", "about-app-av").forEach { tag ->
            val card = composeRule.onNodeWithTag(tag).performScrollTo().fetchSemanticsNode().boundsInRoot
            assertTrue("$tag clips beyond the 320dp viewport", card.left >= viewport.left)
            assertTrue("$tag clips beyond the 320dp viewport", card.right <= viewport.right + 1f)
        }
    }
}
