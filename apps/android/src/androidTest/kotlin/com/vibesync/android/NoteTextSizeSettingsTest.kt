package com.vibesync.android
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.vibesync.android.navigation.AndroidNoteTextSizePreferences
import com.vibesync.android.navigation.VibeSyncNavigationShell
import com.vibesync.shared.LanguageCatalog
import com.vibesync.shared.TinosFontFamily
import com.vibesync.shared.VibeSyncTypography
import com.vibesync.shared.VibeTheme
import com.vibesync.shared.data.AndroidEncryptedDatabase
import com.vibesync.shared.data.NoteType
import com.vibesync.shared.data.NotesRepository
import com.vibesync.shared.resolveVibeSyncAndroidFontFamily
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class NoteTextSizeSettingsTest {
    @get:Rule val composeRule = createAndroidComposeRule<ComponentActivity>()
    @Test
    fun noteTextSizeDefaultsTo14SpAdjustsLiveAndPersistsWithSerifTypography() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("vibesync.appearance", android.content.Context.MODE_PRIVATE)
        val hadValue = prefs.contains(AndroidNoteTextSizePreferences.KEY)
        val oldValue = prefs.getFloat(AndroidNoteTextSizePreferences.KEY, AndroidNoteTextSizePreferences.DEFAULT_SP)
        val dbName = "note-size-${UUID.randomUUID()}.db"
        val db = AndroidEncryptedDatabase.open(context, dbName)
        val repo = NotesRepository(db) { System.currentTimeMillis() }
        try {
            val note = repo.createNote(type=NoteType.TEXT,title="Text size test",
                body="First line.\nA wrapped line.\nಕನ್ನಡ ಪಠ್ಯ.\nhttps://example.com/" +
                    List(12) { "wrapped-segment-$it" }.joinToString("/"),colorId="yellow")
            prefs.edit().remove(AndroidNoteTextSizePreferences.KEY).commit()
            assertEquals(14f,AndroidNoteTextSizePreferences.read(prefs),0.001f)
            val size=mutableStateOf(AndroidNoteTextSizePreferences.read(prefs))
            val route=mutableStateOf<String?>("vibesync://notes/${note.id}")
            composeRule.setContent {
                VibeSyncNavigationShell(repository=repo,initialRoute=route.value,selectedTheme=VibeTheme.PRIVACY_CLARITY,
                    onThemeSelected={},selectedLanguage=LanguageCatalog.DEFAULT_LANGUAGE_TAG,onLanguageSelected={},
                    noteTextSizeSp=size.value,onNoteTextSizeSpChange={size.value=AndroidNoteTextSizePreferences.write(prefs,it)})
            }
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithTag("editor-body").fetchSemanticsNodes().isNotEmpty() &&
                    composeRule.onAllNodesWithTag("editor-content-size-14sp").fetchSemanticsNodes().isNotEmpty()
            }
            val body14=composeRule.onNodeWithTag("editor-body").fetchSemanticsNode().boundsInRoot
            val rules14=composeRule.onNodeWithTag("editor-ruled-lines").fetchSemanticsNode().boundsInRoot
            assertEquals(body14.left,rules14.left,0.5f); assertEquals(body14.top,rules14.top,0.5f)
            assertEquals(body14.width,rules14.width,0.5f); assertEquals(body14.height,rules14.height,0.5f)
            composeRule.onNodeWithTag("editor-title-size-14sp").assertExists()

            composeRule.onNodeWithTag("editor-overflow").performClick()
            composeRule.onNodeWithTag("editor-text-size-current").assertTextEquals("Note text: 14 sp")
            composeRule.onNodeWithTag("editor-text-size-increase").performClick()
            composeRule.waitUntil(5_000) {
                AndroidNoteTextSizePreferences.read(prefs) == 15f &&
                    composeRule.onAllNodesWithTag("editor-content-size-15sp").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("editor-title-size-15sp").assertExists()
            composeRule.onNodeWithTag("editor-overflow").performClick()
            composeRule.onNodeWithTag("editor-text-size-current").assertTextEquals("Note text: 15 sp")
            val body15=composeRule.onNodeWithTag("editor-body").fetchSemanticsNode().boundsInRoot
            val rules15=composeRule.onNodeWithTag("editor-ruled-lines").fetchSemanticsNode().boundsInRoot
            assertEquals(body15.left,rules15.left,0.5f); assertEquals(body15.top,rules15.top,0.5f)
            assertEquals(body15.width,rules15.width,0.5f); assertEquals(body15.height,rules15.height,0.5f)

            repeat(3) { index ->
                composeRule.onNodeWithTag("editor-text-size-decrease").performClick()
                if (index < 2) composeRule.onNodeWithTag("editor-overflow").performClick()
            }
            composeRule.waitUntil(5_000) {
                AndroidNoteTextSizePreferences.read(prefs) == 12f &&
                    composeRule.onAllNodesWithTag("editor-content-size-12sp").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("editor-overflow").performClick()
            composeRule.onNodeWithTag("editor-text-size-decrease").assertIsNotEnabled()
            composeRule.onNodeWithTag("editor-overflow").performClick()
            repeat(16) {
                composeRule.onNodeWithTag("editor-overflow").performClick()
                composeRule.onNodeWithTag("editor-text-size-increase").performClick()
            }
            composeRule.waitUntil(5_000) {
                AndroidNoteTextSizePreferences.read(prefs) == 28f &&
                    composeRule.onAllNodesWithTag("editor-content-size-28sp").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("editor-title-size-28sp").assertExists()
            composeRule.onNodeWithTag("editor-overflow").performClick()
            composeRule.onNodeWithTag("editor-text-size-increase").assertIsNotEnabled()
            composeRule.onNodeWithTag("editor-overflow").performClick()
            val initialBody28=composeRule.onNodeWithTag("editor-body").fetchSemanticsNode().boundsInRoot
            val initialRules28=composeRule.onNodeWithTag("editor-ruled-lines").fetchSemanticsNode().boundsInRoot
            assertEquals(initialBody28.left,initialRules28.left,0.5f); assertEquals(initialBody28.top,initialRules28.top,0.5f)
            assertEquals(initialBody28.width,initialRules28.width,0.5f); assertEquals(initialBody28.height,initialRules28.height,0.5f)

            composeRule.onNodeWithTag("editor-save").performClick()
            composeRule.waitUntil(10_000) { composeRule.onAllNodesWithTag("open-navigation-drawer").fetchSemanticsNodes().isNotEmpty() }
            composeRule.onNodeWithTag("open-navigation-drawer").performClick()
            composeRule.onNodeWithTag("drawer-destination-settings").performClick()
            composeRule.onNodeWithTag("settings-note-text-size").performScrollTo()
            composeRule.onNodeWithTag("settings-note-text-size-value").assertTextEquals("Note text: 28 sp")
            composeRule.onNodeWithTag("settings-note-text-size").performSemanticsAction(SemanticsActions.SetProgress) { assertTrue(it(12f)) }
            composeRule.waitUntil(5_000) { AndroidNoteTextSizePreferences.read(prefs)==12f }
            composeRule.onNodeWithTag("settings-note-text-size").performSemanticsAction(SemanticsActions.SetProgress) { assertTrue(it(28f)) }
            composeRule.waitUntil(5_000) { AndroidNoteTextSizePreferences.read(prefs)==28f }
            composeRule.onNodeWithTag("settings-note-text-size-value").assertTextEquals("Note text: 28 sp")
            composeRule.runOnIdle { route.value=null }; composeRule.waitForIdle()
            composeRule.runOnIdle { route.value="vibesync://notes/${note.id}" }
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithTag("editor-body").fetchSemanticsNodes().isNotEmpty() &&
                    composeRule.onAllNodesWithTag("editor-content-size-28sp").fetchSemanticsNodes().isNotEmpty()
            }
            val body28=composeRule.onNodeWithTag("editor-body").fetchSemanticsNode().boundsInRoot
            val rules28=composeRule.onNodeWithTag("editor-ruled-lines").fetchSemanticsNode().boundsInRoot
            assertEquals(body28.left,rules28.left,0.5f); assertEquals(body28.top,rules28.top,0.5f)
            assertEquals(body28.width,rules28.width,0.5f); assertEquals(body28.height,rules28.height,0.5f)
            assertEquals(FontFamily.Serif,VibeSyncTypography.bodyLarge.fontFamily)
            assertEquals(TinosFontFamily,resolveVibeSyncAndroidFontFamily("serif"))
            assertNotEquals(FontFamily.SansSerif,TinosFontFamily)
            composeRule.activityRule.scenario.recreate()
            composeRule.waitForIdle()
            assertEquals(28f,AndroidNoteTextSizePreferences.read(prefs),0.001f)
        } finally {
            if(hadValue) prefs.edit().putFloat(AndroidNoteTextSizePreferences.KEY,oldValue).commit()
            else prefs.edit().remove(AndroidNoteTextSizePreferences.KEY).commit()
            db.close()
            context.deleteDatabase(dbName)
        }
    }
    @Test
    fun checklistRowsResizeWithTheEditorStepperAndWrapIndicTextAndUrls() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("vibesync.appearance", android.content.Context.MODE_PRIVATE)
        val hadValue = prefs.contains(AndroidNoteTextSizePreferences.KEY)
        val oldValue = prefs.getFloat(AndroidNoteTextSizePreferences.KEY, AndroidNoteTextSizePreferences.DEFAULT_SP)
        val databaseName = "checklist-note-size-${UUID.randomUUID()}.db"
        val database = AndroidEncryptedDatabase.open(context, databaseName)
        val repository = NotesRepository(database) { System.currentTimeMillis() }
        try {
            val note = repository.createNote(type = NoteType.CHECKLIST, title = "Checklist text size")
            prefs.edit().putFloat(AndroidNoteTextSizePreferences.KEY, 14f).commit()
            val size = mutableStateOf(AndroidNoteTextSizePreferences.read(prefs))
            composeRule.setContent {
                VibeSyncNavigationShell(
                    repository = repository,
                    initialRoute = "vibesync://notes/${note.id}",
                    selectedTheme = VibeTheme.PRIVACY_CLARITY,
                    onThemeSelected = {},
                    selectedLanguage = LanguageCatalog.DEFAULT_LANGUAGE_TAG,
                    onLanguageSelected = {},
                    noteTextSizeSp = size.value,
                    onNoteTextSizeSpChange = { size.value = AndroidNoteTextSizePreferences.write(prefs, it) }
                )
            }
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithTag("checklist-new-item").fetchSemanticsNodes().isNotEmpty()
            }
            val checklistText = "ಕನ್ನಡ checklist row\nWrapped URL https://example.com/" +
                List(12) { "wrapped-part-$it" }.joinToString("/")
            composeRule.onNodeWithTag("checklist-new-item").performTextInput(checklistText)
            composeRule.onNodeWithTag("checklist-new-item").performImeAction()
            composeRule.waitUntil(10_000) {
                repository.listChecklistItems(note.id).any { it.content == checklistText }
            }
            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithTag("checklist-item-row-size-14sp").fetchSemanticsNodes().isNotEmpty()
            }
            val row14Height = composeRule.onNodeWithTag("checklist-item-row-size-14sp")
                .fetchSemanticsNode().boundsInRoot.height

            composeRule.onNodeWithTag("editor-overflow").performClick()
            composeRule.onNodeWithTag("editor-text-size-current").assertTextEquals("Note text: 14 sp")
            composeRule.onNodeWithTag("editor-text-size-increase").performClick()
            composeRule.waitUntil(5_000) {
                AndroidNoteTextSizePreferences.read(prefs) == 15f &&
                    composeRule.onAllNodesWithTag("checklist-item-row-size-15sp").fetchSemanticsNodes().isNotEmpty()
            }
            val row15Height = composeRule.onNodeWithTag("checklist-item-row-size-15sp")
                .fetchSemanticsNode().boundsInRoot.height
            assertTrue("Checklist row height must respond to the larger note text size.", row15Height > row14Height)
            composeRule.onNodeWithTag("editor-overflow").performClick()
            composeRule.onNodeWithTag("editor-text-size-current").assertTextEquals("Note text: 15 sp")
            composeRule.onNodeWithTag("editor-overflow").performClick()
            composeRule.onNodeWithTag("editor-save").performClick()
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithTag("feed-app-title").fetchSemanticsNodes().isNotEmpty()
            }
        } finally {
            if (hadValue) prefs.edit().putFloat(AndroidNoteTextSizePreferences.KEY, oldValue).commit()
            else prefs.edit().remove(AndroidNoteTextSizePreferences.KEY).commit()
            database.close()
            context.deleteDatabase(databaseName)
        }
    }

}
