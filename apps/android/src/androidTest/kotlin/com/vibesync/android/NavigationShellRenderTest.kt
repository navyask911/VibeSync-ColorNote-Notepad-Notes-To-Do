package com.vibesync.android

import androidx.activity.ComponentActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.activity.compose.setContent
import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import org.xmlpull.v1.XmlPullParser
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import com.vibesync.shared.VibeSyncTypography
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
import com.vibesync.shared.data.NoteStatus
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

        composeRule.onNodeWithTag("feed-app-title").fetchSemanticsNode()
        composeRule.onNodeWithTag("open-navigation-drawer").performClick()
        listOf("Notes Feed", "Calendar View", "Archive", "Trash Bin", "Backup & Vault", "Settings")
            .forEach { composeRule.onNodeWithText(it).fetchSemanticsNode() }
        val drawerOrder = listOf("notes", "calendar", "archive", "trash", "backup-vault", "settings")
            .map { composeRule.onNodeWithTag("drawer-destination-$it").fetchSemanticsNode().boundsInRoot.top }
        assertTrue("Drawer destinations must follow the requested visual order.", drawerOrder.zipWithNext().all { it.first < it.second })
        composeRule.onNodeWithTag("drawer-close").performClick()
        composeRule.onNodeWithTag("open-navigation-drawer").performClick()
        composeRule.onNodeWithTag("drawer-destination-settings").performClick()
        VibeTheme.entries.forEach { selected ->
            composeRule.runOnIdle { theme.value = selected }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("settings-theme-selector").assertExists()
            composeRule.onNodeWithText(ThemeCatalog.tokensFor(selected).displayName).assertExists()
        }
        composeRule.onNodeWithTag("secondary-screen-back").performClick()

        ShellDestination.entries.filter { it != ShellDestination.ABOUT_US }.forEach { destination ->
            composeRule.onNodeWithTag("open-navigation-drawer").performClick()
            composeRule.onNodeWithTag("drawer-destination-" + destination.routeSegment).performClick()
            composeRule.onNodeWithTag("shell-screen-" + destination.routeSegment).fetchSemanticsNode()
            if (destination != ShellDestination.NOTES_FEED) composeRule.onNodeWithTag("secondary-screen-back").performClick()
        }
    }


    @Test
    fun firstLaunchPrioritizesCreatingANoteAndKeepsOtherAppImportSecondary() {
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
        val createNoteTop = composeRule.onNodeWithTag("welcome-continue").fetchSemanticsNode().boundsInRoot.top
        val importTop = composeRule.onNodeWithTag("welcome-import-notes").fetchSemanticsNode().boundsInRoot.top
        assertTrue("Creating the first note must appear before the secondary import action.", createNoteTop < importTop)
        composeRule.onNodeWithText("Create your first note").fetchSemanticsNode()
        composeRule.onNodeWithText("Import from another app").fetchSemanticsNode()
        composeRule.onNodeWithText("Import supported ColorNote backup files (.backup/.doc), ColorNote JSON exports, or Markdown/TXT files from your device.").fetchSemanticsNode()
        assertTrue(
            "A VibeSync archive restore action must not be shown during first launch.",
            composeRule.onAllNodesWithText("Restore VibeSync backup (.vibesync)…").fetchSemanticsNodes().isEmpty()
        )

        composeRule.onNodeWithTag("welcome-import-notes").performClick()
        assertTrue("Secondary import action must invoke the ColorNote/file importer hand-off.", importTapped)
        assertTrue("Using the import action must not invoke the primary create-note action.", !continueTapped)
    }

    @Test
    fun backupVaultClearlySeparatesVibeSyncRestoreFromOtherAppImport() {
        composeRule.setContent {
            VibeSyncNavigationShell(
                repository = null,
                selectedTheme = VibeTheme.PRIVACY_CLARITY,
                onThemeSelected = {},
                selectedLanguage = "en-US",
                onLanguageSelected = {}
            )
        }
        composeRule.onNodeWithTag("feed-app-title").fetchSemanticsNode()
        composeRule.onNodeWithTag("open-navigation-drawer").performClick()
        composeRule.onNodeWithTag("drawer-destination-backup-vault").performClick()
        composeRule.onNodeWithTag("shell-screen-backup-vault").fetchSemanticsNode()

        composeRule.onNodeWithTag("backup-tools-screen-title").fetchSemanticsNode()
        val restoreHeading = composeRule.onNodeWithTag("backup-vibesync-section-title").fetchSemanticsNode()
        val restoreButton = composeRule.onNodeWithText("Restore VibeSync backup (.vibesync)…").fetchSemanticsNode()
        val restoreHelper = composeRule.onNodeWithTag("backup-vibesync-restore-helper", useUnmergedTree = true).fetchSemanticsNode()
        val importHeading = composeRule.onNodeWithTag("backup-import-from-another-app-title", useUnmergedTree = true).fetchSemanticsNode()
        val importDescription = composeRule.onNodeWithTag("backup-import-from-another-app-description").fetchSemanticsNode()

        assertTrue("VibeSync archive section must be clearly named.", restoreHeading.boundsInRoot.top > 0f)
        assertTrue("The VibeSync-only helper must appear below its restore action.", restoreHelper.boundsInRoot.top >= restoreButton.boundsInRoot.bottom)
        assertTrue("The import explanation must appear under the separate import heading.", importDescription.boundsInRoot.top > importHeading.boundsInRoot.top)
        val semanticsTreeRoot = composeRule.onRoot(useUnmergedTree = true).fetchSemanticsNode()
        val semanticsNodeIdsInTreeOrder = mutableListOf<Int>()
        fun collectSemanticsNodeIds(node: SemanticsNode) {
            semanticsNodeIdsInTreeOrder += node.id
            val children: List<SemanticsNode> = node.children
            children.forEach { child -> collectSemanticsNodeIds(child) }
        }
        collectSemanticsNodeIds(semanticsTreeRoot)
        val restoreHelperTreeIndex = semanticsNodeIdsInTreeOrder.indexOf(restoreHelper.id)
        val importHeadingTreeIndex = semanticsNodeIdsInTreeOrder.indexOf(importHeading.id)
        assertTrue(
            "Both restore and other-app import markers must be present in the semantics tree.",
            restoreHelperTreeIndex >= 0 && importHeadingTreeIndex >= 0
        )
        assertTrue(
            "The other-app import section must follow the VibeSync restore section in semantics tree order.",
            importHeadingTreeIndex > restoreHelperTreeIndex
        )
        composeRule.onNodeWithText("Only restores backups previously created in VibeSync Notes. Does not import from other note apps.").fetchSemanticsNode()
        composeRule.onNodeWithText("Import from another app").fetchSemanticsNode()
    }

    @Test
    fun emptyFeedFocusesOnCreatingNotesWithoutPromotingBackupRestore() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "empty-feed-focus-" + UUID.randomUUID() + ".db"
        val database = AndroidEncryptedDatabase.open(context, databaseName)
        val repository = NotesRepository(database) { System.currentTimeMillis() }
        try {
            composeRule.setContent {
                VibeSyncNavigationShell(
                    repository = repository,
                    selectedTheme = VibeTheme.PRIVACY_CLARITY,
                    onThemeSelected = {},
                    selectedLanguage = "en-US",
                    onLanguageSelected = {}
                )
            }
            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithTag("feed-empty").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("feed-empty").fetchSemanticsNode()
            composeRule.onNodeWithText("Your local notes will appear here.").fetchSemanticsNode()
            composeRule.onNodeWithTag("empty-create-text-note").fetchSemanticsNode()
            composeRule.onNodeWithTag("empty-create-checklist").fetchSemanticsNode()
            assertTrue(
                "The empty state must not promote Backup & Vault before the user has notes.",
                composeRule.onAllNodesWithText("Create a text note or checklist, or import existing notes from Backup & Vault.").fetchSemanticsNodes().isEmpty()
            )
            assertTrue(
                "A VibeSync archive restore action must not be shown in the new-user empty feed.",
                composeRule.onAllNodesWithText("Restore VibeSync backup (.vibesync)…").fetchSemanticsNodes().isEmpty()
            )
        } finally {
            composeRule.runOnUiThread { composeRule.activity.setContent { } }
            composeRule.waitForIdle()
            database.close()
            context.deleteDatabase(databaseName)
        }
    }

    @Test
    fun rtlLayoutDirectionIsAppliedForRtlLocalesAcrossAllThemesAndLtrRestores() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "rtl-localization-" + UUID.randomUUID() + ".db"
        val database = AndroidEncryptedDatabase.open(context, databaseName)
        val repository = NotesRepository(database) { System.currentTimeMillis() }
        try {
            val note = repository.createNote(title = "")
            val theme = mutableStateOf(VibeTheme.PRIVACY_CLARITY)
            val language = mutableStateOf("en-US")
            var observedLayoutDirection = LayoutDirection.Ltr
            composeRule.setContent {
                VibeSyncNavigationShell(
                    repository = repository,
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
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithTag("feed-note-${note.id}").fetchSemanticsNodes().isNotEmpty()
            }

            assertEquals(22, LanguageCatalog.supported.size)
            assertEquals(listOf("ar"), LanguageCatalog.supported.filter { it.tag == "ar" }.map { it.tag })
            LanguageCatalog.supported.forEach { locale ->
                composeRule.runOnIdle { language.value = locale.tag }
                VibeTheme.entries.forEach { selected ->
                    composeRule.runOnIdle { theme.value = selected }
                    composeRule.waitForIdle()
                    val expectedDirection = if (locale.tag == "ar") LayoutDirection.Rtl else LayoutDirection.Ltr
                    assertEquals(
                        "Unexpected layout direction for ${locale.tag} under $selected.",
                        expectedDirection,
                        observedLayoutDirection
                    )
                }
            }

            composeRule.runOnIdle { language.value = "en-US" }
            composeRule.waitForIdle()
            assertEquals(LayoutDirection.Ltr, observedLayoutDirection)

            composeRule.onNodeWithTag("feed-note-${note.id}").performClick()
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithTag("editor-title").fetchSemanticsNodes().isNotEmpty()
            }
            LanguageCatalog.supported.forEach { locale ->
                composeRule.runOnIdle { language.value = locale.tag }
                composeRule.waitForIdle()
                val expectedEditorTitle = StringCatalog.text("editor.title", language.value)
                composeRule.onNodeWithText(expectedEditorTitle).assertExists()
            }
        } finally {
            composeRule.runOnUiThread { composeRule.activity.setContent { } }
            composeRule.waitForIdle()
            database.close()
            context.deleteDatabase(databaseName)
        }
    }

    @Test
    fun languageSwitcherRemainsAvailableInSettingsAndListsAllRequestedLocales() {
        val originalLocales = AppCompatDelegate.getApplicationLocales()
        val language = mutableStateOf("en-US")
        try {
            composeRule.setContent {
                VibeSyncNavigationShell(
                    repository = null,
                    selectedTheme = VibeTheme.PRIVACY_CLARITY,
                    onThemeSelected = {},
                    selectedLanguage = language.value,
                    onLanguageSelected = { language.value = it }
                )
            }
            val expectedAndroidTags = listOf(
                "en-US", "es-ES", "pt-BR", "hi-IN", "ar", "de-DE", "fr-FR", "ja-JP",
                "ko-KR", "it-IT", "id", "ru-RU", "tr-TR", "vi", "th", "zh-CN",
                "nl-NL", "bn-BD", "te-IN", "ta-IN", "ml-IN", "kn-IN"
            )
            assertEquals(22, LanguageCatalog.androidApplicationLocales.size)
            assertEquals(expectedAndroidTags, LanguageCatalog.androidApplicationLocales.map { it.tag })

            // Keep Android 13+ system per-app language settings aligned with the in-app picker.
            val localeConfigParser = composeRule.activity.resources.getXml(com.vibesync.android.R.xml.locales_config)
            val configuredTags = try {
                buildList {
                    var event = localeConfigParser.eventType
                    while (event != XmlPullParser.END_DOCUMENT) {
                        if (event == XmlPullParser.START_TAG && localeConfigParser.name == "locale") {
                            localeConfigParser.getAttributeValue(
                                "http://schemas.android.com/apk/res/android",
                                "name"
                            )?.let(::add)
                        }
                        event = localeConfigParser.next()
                    }
                }
            } finally {
                localeConfigParser.close()
            }
            assertEquals("The system locale config must expose the same 22 picker locales.", expectedAndroidTags, configuredTags)

            composeRule.onNodeWithTag("open-navigation-drawer").performClick()
            composeRule.onNodeWithTag("drawer-destination-settings").performClick()
            composeRule.onNodeWithTag("settings-language-current").fetchSemanticsNode()
            composeRule.onNodeWithTag("open-language-picker-secondary").fetchSemanticsNode()

            val density = composeRule.activity.resources.displayMetrics.density
            val settingsLanguageBounds = composeRule.onNodeWithTag("settings-language-selector")
                .fetchSemanticsNode().boundsInRoot
            assertTrue("The Settings language control must be at least 48dp wide.", settingsLanguageBounds.width / density >= 48f)
            assertTrue("The Settings language control must be at least 48dp high.", settingsLanguageBounds.height / density >= 48f)
            composeRule.onNodeWithTag("settings-language-selector").performClick()
            listOf("language-option-en_us", "language-option-es_es", "language-option-pt_br", "language-option-ar")
                .forEach { composeRule.onNodeWithTag(it).fetchSemanticsNode() }

            // Selecting a picker row must update both the UI state and Android's per-app locale.
            composeRule.onNodeWithTag("language-option-ar").performClick()
            composeRule.waitForIdle()
            assertEquals("ar", language.value)
            assertEquals("ar", AppCompatDelegate.getApplicationLocales().toLanguageTags())

            composeRule.onNodeWithTag("settings-language-selector").performClick()
            composeRule.onNodeWithTag("language-option-fr_fr").performClick()
            composeRule.waitForIdle()
            assertEquals("fr-FR", language.value)
            assertEquals("fr-FR", AppCompatDelegate.getApplicationLocales().toLanguageTags())
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                AppCompatDelegate.setApplicationLocales(originalLocales)
            }
        }
    }

    @Test
    fun appCompatRetainedBatchOneLocalesAndEnglishFallbackAreAvailable() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val original = AppCompatDelegate.getApplicationLocales()
        try {
            listOf("ar", "bn-BD").forEach { tag ->
                instrumentation.runOnMainSync {
                    AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag))
                }
                assertTrue(
                    "The requested per-app locale must be retained: $tag",
                    AppCompatDelegate.getApplicationLocales().toLanguageTags().equals(tag, ignoreCase = true)
                )
                assertTrue(
                    "The retained locale catalog should be complete: $tag",
                    StringCatalog.hasCompleteTranslation(tag)
                )
                val expectedCancel = StringCatalog.text("editor.cancel", tag)
                val activeLanguageTag = AppCompatDelegate.getApplicationLocales().toLanguageTags()
                assertTrue("The translated Cancel label should not be blank: $tag", expectedCancel.isNotBlank())
                assertEquals(expectedCancel, StringCatalog.text("editor.cancel", activeLanguageTag))
                assertTrue(StringCatalog.text("editor.title", tag).isNotBlank())
                assertTrue(
                    "The Batch 1 language label should be translated: $tag",
                    StringCatalog.text("settings.language", tag) != "Language"
                )
            }
            assertEquals("en-US", LanguageCatalog.findAndroidApplicationLocale("xx-XX").tag)
            assertEquals("Cancel", StringCatalog.text("editor.cancel", "xx-XX"))
        } finally {
            instrumentation.runOnMainSync {
                AppCompatDelegate.setApplicationLocales(original)
            }
        }
    }

    @Test
    fun batchOneAndroidResourceFoldersTranslateAboutTitleAndKeepTheAppName() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val batchOne = listOf(
            "ar" to "من نحن",
            "bn-BD" to "আমাদের সম্পর্কে"
        )
        batchOne.forEach { (tag, expectedTitle) ->
            val configuration = Configuration(context.resources.configuration).apply {
                setLocales(LocaleList.forLanguageTags(tag))
            }
            val localizedContext = context.createConfigurationContext(configuration)
            assertEquals(expectedTitle, localizedContext.getString(R.string.about_us_title))
            assertEquals("VibeSync Notes", localizedContext.getString(R.string.app_name))
        }
    }

    @Test
    fun freeBannerIsSingleAndOnlyOnHomeFeedNotSearchEditorOrCalendar() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "monetization-shell-" + UUID.randomUUID() + ".db"
        val database = AndroidEncryptedDatabase.open(context, databaseName)
        val repository = NotesRepository(database) { System.currentTimeMillis() }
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
            val feedBounds = composeRule.onNodeWithTag("feed-detailed-list")
                .fetchSemanticsNode().boundsInRoot
            val bannerBounds = composeRule.onNodeWithTag("test-free-home-feed-banner")
                .fetchSemanticsNode().boundsInRoot
            val slotBounds = composeRule.onNodeWithTag("feed-ad-compact-slot").fetchSemanticsNode().boundsInRoot
            val shellBounds = composeRule.onNodeWithTag("navigation-shell").fetchSemanticsNode().boundsInRoot
            val density = context.resources.displayMetrics.density
            assertTrue("The anchored banner must be laid out below the Home Feed content.", slotBounds.top >= feedBounds.bottom)
            assertTrue("The compact banner slot must be exactly 50dp high.", kotlin.math.abs(slotBounds.height / density - 50f) < 1f)
            assertTrue("The compact banner must be anchored at the bottom edge of the shell.", slotBounds.bottom >= shellBounds.bottom - density * 2f)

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
            composeRule.onNodeWithTag("editor-save").performClick()
            composeRule.waitUntil(timeoutMillis = 10_000) {
                composeRule.onAllNodesWithTag("test-free-home-feed-banner")
                    .fetchSemanticsNodes().size == 1
            }
            composeRule.onNodeWithTag("open-navigation-drawer").performClick()
            composeRule.onNodeWithTag("drawer-destination-calendar").performClick()
            assertEquals(
                0,
                composeRule.onAllNodesWithTag("test-free-home-feed-banner").fetchSemanticsNodes().size
            )
            composeRule.onNodeWithTag("secondary-screen-back").performClick()
            composeRule.waitUntil(timeoutMillis = 10_000) {
                composeRule.onAllNodesWithTag("test-free-home-feed-banner")
                    .fetchSemanticsNodes().size == 1
            }

            composeRule.onNodeWithTag("toggle-feed-search").performClick()
            composeRule.onNodeWithTag("feed-search").performTextInput("local-only-search")
            assertEquals(
                0,
                composeRule.onAllNodesWithTag("test-free-home-feed-banner").fetchSemanticsNodes().size
            )
            composeRule.onNodeWithTag("dismiss-feed-search").performClick()
            composeRule.waitUntil(timeoutMillis = 10_000) {
                composeRule.onAllNodesWithTag("test-free-home-feed-banner")
                    .fetchSemanticsNodes().size == 1
            }
            composeRule.onNodeWithTag("open-navigation-drawer").performClick()
            composeRule.onNodeWithTag("drawer-destination-archive").performClick()
            assertEquals(
                0,
                composeRule.onAllNodesWithTag("test-free-home-feed-banner").fetchSemanticsNodes().size
            )
            composeRule.onNodeWithTag("secondary-screen-back").performClick()
            composeRule.waitUntil(timeoutMillis = 10_000) {
                composeRule.onAllNodesWithTag("test-free-home-feed-banner")
                    .fetchSemanticsNodes().size == 1
            }
            composeRule.onNodeWithTag("open-navigation-drawer").performClick()
            composeRule.onNodeWithTag("drawer-destination-trash").performClick()
            assertEquals(
                0,
                composeRule.onAllNodesWithTag("test-free-home-feed-banner").fetchSemanticsNodes().size
            )
            composeRule.onNodeWithTag("secondary-screen-back").performClick()
            composeRule.waitUntil(timeoutMillis = 10_000) {
                composeRule.onAllNodesWithTag("test-free-home-feed-banner")
                    .fetchSemanticsNodes().size == 1
            }
        } finally {
            composeRule.runOnUiThread { composeRule.activity.setContent { } }
            composeRule.waitForIdle()
            database.close()
            context.deleteDatabase(databaseName)
        }
    }


    private fun shellBoundsDensityHint(widthDp: Int, rule: androidx.compose.ui.test.junit4.AndroidComposeTestRule<*, *>): String {
        val bounds = rule.onNodeWithTag("navigation-shell").fetchSemanticsNode().boundsInRoot
        return (bounds.width / widthDp).toString()
    }

    @Test
    fun compactAndNormalPhoneWidthsKeepFullFeedTitleAlignedFiltersAndEditorControlsInsideViewport() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "ui-width-" + UUID.randomUUID() + ".db"
        val database = AndroidEncryptedDatabase.open(context, databaseName)
        val repository = NotesRepository(database) { System.currentTimeMillis() }
        val note = repository.createNote(title = "Width verification", body = "Compact and normal phone QA")
        try {
            assertEquals(20.sp, VibeSyncTypography.titleLarge.fontSize)
            assertEquals(26.sp, VibeSyncTypography.titleLarge.lineHeight)
            assertEquals(FontWeight.Medium, VibeSyncTypography.titleLarge.fontWeight)
            assertEquals(16.sp, VibeSyncTypography.titleMedium.fontSize)
            assertEquals(FontWeight.SemiBold, VibeSyncTypography.titleMedium.fontWeight)
            assertEquals(15.sp, VibeSyncTypography.bodyLarge.fontSize)
            assertEquals(22.sp, VibeSyncTypography.bodyLarge.lineHeight)
            assertEquals(12.sp, VibeSyncTypography.bodySmall.fontSize)
            assertEquals(14.sp, VibeSyncTypography.labelLarge.fontSize)
            assertEquals(FontWeight.Medium, VibeSyncTypography.labelLarge.fontWeight)
            val widthDpState = mutableIntStateOf(320)
            composeRule.setContent {
                androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
                    // CI runs on a 320px AVD. Keep the real window inside that viewport,
                    // and scale Compose density so this same window represents 320dp or 400dp.
                    val baseDensity = androidx.compose.ui.platform.LocalDensity.current
                    val targetWidthDp = widthDpState.intValue.dp
                    val simulatedDensity = androidx.compose.ui.unit.Density(
                        density = baseDensity.density * (maxWidth / targetWidthDp),
                        fontScale = baseDensity.fontScale
                    )
                    // Simulate Android's window-width configuration as well as its logical density.
                    val simulatedConfiguration = Configuration(
                        androidx.compose.ui.platform.LocalConfiguration.current
                    ).apply {
                        screenWidthDp = widthDpState.intValue
                    }
                    androidx.compose.runtime.CompositionLocalProvider(
                        androidx.compose.ui.platform.LocalDensity provides simulatedDensity,
                        androidx.compose.ui.platform.LocalConfiguration provides simulatedConfiguration
                    ) {
                        VibeSyncNavigationShell(
                            repository = repository,
                            selectedTheme = VibeTheme.PRIVACY_CLARITY,
                            onThemeSelected = {},
                            selectedLanguage = LanguageCatalog.DEFAULT_LANGUAGE_TAG,
                            onLanguageSelected = {},
                            adsReady = true,
                            feedBannerContent = {
                                androidx.compose.foundation.layout.Box(Modifier.testTag("width-test-banner")) {}
                            }
                        )
                    }
                }
            }
            listOf(320, 400).forEach { widthDp ->
                composeRule.runOnIdle { widthDpState.intValue = widthDp }
                composeRule.waitForIdle()
                val noteRendered = runCatching {
                    composeRule.waitUntil(10_000) {
                        composeRule.onAllNodesWithTag("feed-note-" + note.id).fetchSemanticsNodes().isNotEmpty()
                    }
                }.isSuccess
                if (!noteRendered) {
                    val shellCount = composeRule.onAllNodesWithTag("navigation-shell").fetchSemanticsNodes().size
                    val feedCount = composeRule.onAllNodesWithTag("feed-scaffold").fetchSemanticsNodes().size
                    val emptyCount = composeRule.onAllNodesWithTag("feed-empty").fetchSemanticsNodes().size
                    val bannerCount = composeRule.onAllNodesWithTag("feed-ad-compact-slot").fetchSemanticsNodes().size
                    val persistedNote = repository.getNote(note.id)
                    val clearColorFilterCount = composeRule.onAllNodesWithTag("clear-color-filter").fetchSemanticsNodes().size
                    val activeNoteCount = repository.listNotes(NoteStatus.ACTIVE).count { it.id == note.id }
                    throw AssertionError(
                        "Feed note did not render at ${widthDp}dp. " +
                            "navigationShell=${shellCount}, feedScaffold=${feedCount}, " +
                            "emptyState=${emptyCount}, bannerSlot=${bannerCount}, " +
                            "repositoryNote=${persistedNote?.status}/${persistedNote?.colorId}, " +
                            "activeNoteCount=${activeNoteCount}, clearColorFilter=${clearColorFilterCount}, " +
                            "logicalDensity=${shellBoundsDensityHint(widthDp, composeRule)}"
                    )
                }
                val shellBounds = composeRule.onNodeWithTag("navigation-shell").fetchSemanticsNode().boundsInRoot
                val bannerSlot = composeRule.onNodeWithTag("feed-ad-compact-slot").fetchSemanticsNode().boundsInRoot
                // Bounds are in pixels; divide by the simulated logical density for dp assertions.
                val density = shellBounds.width / widthDp
                val feedTopBarBounds = composeRule.onNodeWithTag("feed-top-bar").fetchSemanticsNode().boundsInRoot
                assertTrue(
                    "The Main Feed top bar must remain inside the ${widthDp}dp viewport.",
                    feedTopBarBounds.left >= shellBounds.left && feedTopBarBounds.right <= shellBounds.right
                )
                val titleNode = composeRule.onNodeWithTag("feed-app-title").fetchSemanticsNode()
                val titleText = titleNode.config[SemanticsProperties.Text].joinToString("") { it.text }
                assertEquals("VibeSync Notes", titleText)
                assertTrue(
                    "The full Main Feed title must remain inside the top bar at ${widthDp}dp.",
                    titleNode.boundsInRoot.left >= feedTopBarBounds.left &&
                        titleNode.boundsInRoot.right <= feedTopBarBounds.right
                )
                val titleLayoutResults = mutableListOf<TextLayoutResult>()
                composeRule.onNodeWithTag("feed-app-title").performSemanticsAction(SemanticsActions.GetTextLayoutResult) {
                    it(titleLayoutResults)
                }
                assertEquals("A single title layout result is expected.", 1, titleLayoutResults.size)
                assertTrue(
                    "VibeSync Notes must not overflow or truncate at ${widthDp}dp.",
                    !titleLayoutResults.single().didOverflowWidth
                )
                assertTrue(
                    "The dead Main Feed overflow button must be absent at ${widthDp}dp.",
                    composeRule.onAllNodesWithTag("feed-overflow").fetchSemanticsNodes().isEmpty()
                )
                val languageActionCount = composeRule.onAllNodesWithTag("open-language-picker").fetchSemanticsNodes().size
                if (widthDp < 360) {
                    assertEquals("The Language globe moves out of the compact top bar.", 0, languageActionCount)
                } else {
                    assertEquals("The Language globe remains in the standard-width top bar.", 1, languageActionCount)
                }

                val filterRowBounds = composeRule.onNodeWithTag("feed-filter-strip").fetchSemanticsNode().boundsInRoot
                val sortBounds = composeRule.onNodeWithTag("sort-menu").fetchSemanticsNode().boundsInRoot
                val tagBounds = composeRule.onNodeWithTag("tag-filter").fetchSemanticsNode().boundsInRoot
                val tagPillBounds = composeRule.onNodeWithTag("tag-filter-pill", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
                val countBounds = composeRule.onNodeWithTag("feed-count-details").fetchSemanticsNode().boundsInRoot
                assertTrue(
                    "The filter strip must remain inside the ${widthDp}dp viewport.",
                    filterRowBounds.left >= shellBounds.left && filterRowBounds.right <= shellBounds.right
                )
                listOf("sort-menu" to sortBounds, "tag-filter" to tagBounds, "feed-count-details" to countBounds)
                    .forEach { (tag, bounds) ->
                        assertTrue("$tag must retain a 48dp filter-row target at ${widthDp}dp.", bounds.height + 0.5f >= 48f * density)
                        assertTrue("$tag must remain within the filter strip.", bounds.left >= filterRowBounds.left && bounds.right <= filterRowBounds.right)
                    }
                val verticalCenters = listOf(sortBounds, tagBounds, countBounds).map { (it.top + it.bottom) / 2f }
                assertTrue(
                    "Sort, tag, and count controls must share a common vertical center at ${widthDp}dp.",
                    verticalCenters.maxOrNull()!! - verticalCenters.minOrNull()!! <= density
                )
                assertTrue(
                    "The visible tag pill should use the compact 32dp height.",
                    kotlin.math.abs(tagPillBounds.height / density - 32f) < 1f
                )
                fun assertTouchTarget(tag: String, widthRequired: Boolean = false) {
                    val bounds = composeRule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
                    // Semantics bounds are integer physical pixels while Compose min sizes are dp.
                    // Allow only nearest-pixel rounding (at most half a pixel), not a smaller dp target.
                    val requiredPixels = 48f * density
                    assertTrue(
                        "$tag must be at least 48dp high at ${widthDp}dp; " +
                            "measured=${bounds.height}px, required=${requiredPixels}px.",
                        bounds.height + 0.5f >= requiredPixels
                    )
                    if (widthRequired) assertTrue(
                        "$tag must be at least 48dp wide at ${widthDp}dp; " +
                            "measured=${bounds.width}px, required=${requiredPixels}px.",
                        bounds.width + 0.5f >= requiredPixels
                    )
                }
                assertTouchTarget("sort-menu")
                assertTouchTarget("toggle-feed-search", widthRequired = true)
                assertTouchTarget("open-navigation-drawer", widthRequired = true)
                assertTouchTarget("view-color-options", widthRequired = true)
                assertTrue("Home banner slot must stay 50dp high at ${widthDp}dp.", kotlin.math.abs(bannerSlot.height / density - 50f) < 1f)
                assertTrue("Home banner must be anchored to the bottom at ${widthDp}dp.", bannerSlot.bottom >= shellBounds.bottom - density * 2f)
                val fabBounds = composeRule.onNodeWithTag("feed-create-fab").fetchSemanticsNode().boundsInRoot
                assertTrue("The Home FAB must sit above, not overlap, the ad slot at ${widthDp}dp.", fabBounds.bottom <= bannerSlot.top)
                composeRule.onNodeWithTag("toggle-feed-search").performClick()
                composeRule.onNodeWithTag("feed-search").fetchSemanticsNode()
                composeRule.onNodeWithTag("dismiss-feed-search").performClick()
                composeRule.onNodeWithTag("open-navigation-drawer").performClick()
                composeRule.onNodeWithText("Notes & To-Do").fetchSemanticsNode()
                composeRule.onNodeWithTag("drawer-backup-divider").fetchSemanticsNode()
                val drawerItem = composeRule.onNodeWithTag("drawer-destination-backup-vault").fetchSemanticsNode().boundsInRoot
                assertTrue("Drawer item must fit within ${widthDp}dp viewport.", drawerItem.left >= shellBounds.left && drawerItem.right <= shellBounds.right)
                assertTrue("Drawer item must meet the 48dp target.", drawerItem.height / density >= 48f)
                composeRule.onNodeWithTag("drawer-destination-notes").performClick()

                composeRule.onNodeWithTag("view-color-options").performClick()
                val colorOption = composeRule.onNodeWithTag("color-filter-yellow").fetchSemanticsNode().boundsInRoot
                assertTrue("Color filter option must fit within ${widthDp}dp viewport.", colorOption.left >= shellBounds.left && colorOption.right <= shellBounds.right)
                composeRule.onNodeWithTag("color-filter-yellow").performClick()
                composeRule.onNodeWithTag("view-color-options").performClick()
                composeRule.onNodeWithTag("clear-color-filter").performClick()
                assertTrue(
                    "Clear color filter must remove the active filter at ${widthDp}dp.",
                    composeRule.onAllNodesWithTag("clear-color-filter").fetchSemanticsNodes().isEmpty()
                )
                composeRule.onNodeWithTag("view-color-options").performClick()
                composeRule.onNodeWithTag("feed-view-large-grid").performClick()

                composeRule.onNodeWithTag("feed-note-" + note.id).performClick()
                composeRule.waitUntil(10_000) {
                    composeRule.onAllNodesWithTag("editor-top-bar").fetchSemanticsNodes().isNotEmpty()
                }
                val editorBounds = composeRule.onNodeWithTag("editor-top-bar").fetchSemanticsNode().boundsInRoot
                val swatchBounds = composeRule.onNodeWithTag("editor-color-swatch").fetchSemanticsNode().boundsInRoot
                val undoBounds = composeRule.onNodeWithTag("editor-bottom-actions").fetchSemanticsNode().boundsInRoot
                assertTrue("Editor top bar must fit within ${widthDp}dp.", editorBounds.left >= shellBounds.left && editorBounds.right <= shellBounds.right)
                assertTrue("Color swatch must remain reachable within ${widthDp}dp.", swatchBounds.left >= shellBounds.left && swatchBounds.right <= shellBounds.right)
                assertTrue("Undo and Redo controls must remain inside ${widthDp}dp.", undoBounds.left >= shellBounds.left && undoBounds.right <= shellBounds.right)
                assertTouchTarget("editor-save", widthRequired = true)
                assertTouchTarget("editor-overflow", widthRequired = true)
                assertTouchTarget("editor-color-swatch", widthRequired = true)
                assertTouchTarget("editor-undo")
                assertTouchTarget("editor-redo")
                if (widthDp == 320) {
                    composeRule.onNodeWithTag("editor-overflow").performClick()
                    composeRule.onNodeWithTag("editor-menu-pin").fetchSemanticsNode()
                    composeRule.onNodeWithTag("editor-menu-reminder").fetchSemanticsNode()
                    composeRule.onNodeWithTag("editor-menu-export").fetchSemanticsNode()
                    composeRule.onNodeWithTag("editor-menu-pin").performClick()
                    composeRule.waitUntil(5_000) { repository.getNote(note.id)?.isPinned == true }
                }
                composeRule.onNodeWithTag("editor-save").performClick()

                composeRule.onNodeWithTag("feed-note-" + note.id).performTouchInput { longClick() }
                listOf(
                    "bulk-archive-icon", "bulk-trash-icon", "bulk-color-icon",
                    "bulk-reminder-icon", "bulk-more-icon"
                ).forEach { iconTag ->
                    composeRule.onNodeWithTag(iconTag, useUnmergedTree = true).assertExists()
                }
                val archiveDescription = composeRule.onNodeWithTag("bulk-archive")
                    .fetchSemanticsNode().config[SemanticsProperties.ContentDescription]
                val moreDescription = composeRule.onNodeWithTag("bulk-more")
                    .fetchSemanticsNode().config[SemanticsProperties.ContentDescription]
                assertEquals(listOf("Archive"), archiveDescription)
                assertEquals(listOf("More actions"), moreDescription)
                val actionBounds = composeRule.onNodeWithTag("multiselect-bottom-actions").fetchSemanticsNode().boundsInRoot
                assertTrue("Multi-select actions must stay within ${widthDp}dp.", actionBounds.left >= shellBounds.left && actionBounds.right <= shellBounds.right)
                listOf("bulk-archive", "bulk-trash", "bulk-color", "bulk-reminder", "bulk-more")
                    .forEach { tag ->
                        assertTouchTarget(tag, widthRequired = true)
                        val targetBounds = composeRule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
                        assertTrue(
                            "$tag must remain fully inside the ${widthDp}dp viewport.",
                            targetBounds.left >= shellBounds.left && targetBounds.right <= shellBounds.right
                        )
                    }
                composeRule.onNodeWithTag("bulk-color").performClick()
                val colorPickerBounds = composeRule.onNodeWithTag("bulk-color-pink").fetchSemanticsNode().boundsInRoot
                assertTrue("Bulk color picker option must fit within ${widthDp}dp.", colorPickerBounds.left >= shellBounds.left && colorPickerBounds.right <= shellBounds.right)
                composeRule.onNodeWithTag("bulk-color-pink").performClick()
                composeRule.waitUntil(5_000) { repository.getNote(note.id)?.colorId == "pink" }
                // runBulk clears selection after its database write finishes. Wait for the
                // contextual bar to leave before the next width verifies the normal top bar.
                composeRule.waitUntil(5_000) {
                    composeRule.onAllNodesWithTag("multiselect-bottom-actions")
                        .fetchSemanticsNodes().isEmpty()
                }
                composeRule.waitUntil(5_000) {
                    composeRule.onAllNodesWithTag("feed-note-" + note.id).fetchSemanticsNodes().isNotEmpty()
                }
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
                composeRule.onAllNodesWithTag("feed-detailed-list").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("feed-detailed-list").performScrollToNode(hasText("Saved row 00"))
            composeRule.onNodeWithText("Saved row 00").fetchSemanticsNode()

            composeRule.onNodeWithTag("open-navigation-drawer").performClick()
            composeRule.onNodeWithTag("drawer-destination-calendar").performClick()
            composeRule.onNodeWithTag("secondary-screen-back").performClick()
            composeRule.onNodeWithText("Saved row 00").fetchSemanticsNode()
        } finally {
            composeRule.runOnUiThread { composeRule.activity.setContent { } }
            composeRule.waitForIdle()
            database.close()
            context.deleteDatabase(databaseName)
        }
    }
}
