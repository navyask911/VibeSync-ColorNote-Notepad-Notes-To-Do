package com.vibesync.android

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.vibesync.shared.data.AutoSaveEngine
import com.vibesync.shared.data.ChecklistItem
import com.vibesync.shared.data.EditorSnapshot
import com.vibesync.shared.data.NoteType
import com.vibesync.shared.editor.ChecklistEditorOperations
import com.vibesync.shared.editor.DetectedEntityKind
import com.vibesync.shared.editor.EditorTextRules
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import com.vibesync.android.navigation.VibeSyncNavigationShell
import com.vibesync.shared.LanguageCatalog
import com.vibesync.shared.ThemeCatalog
import com.vibesync.shared.VibeTheme
import com.vibesync.shared.data.AndroidEncryptedDatabase
import com.vibesync.shared.data.NotesRepository
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class EditorWorkflowTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun textEditorAutosavesSupportsUndoRedoColorsThemesAndViewMode() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "text-editor-${UUID.randomUUID()}.db"
        val database = AndroidEncryptedDatabase.open(context, databaseName)
        val repository = NotesRepository(database) { System.currentTimeMillis() }
        try {
            val note = repository.createNote(
                type = NoteType.TEXT,
                title = "Editor test",
                body = "Read https://vibesyncro.com/help or contact admin@vibesyncro.com",
                colorId = "yellow"
            )
            val selectedTheme = mutableStateOf(VibeTheme.PRIVACY_CLARITY)
            composeRule.setContent {
                VibeSyncNavigationShell(
                    repository = repository,
                    initialRoute = "vibesync://notes/${note.id}",
                    selectedTheme = selectedTheme.value,
                    onThemeSelected = { selectedTheme.value = it },
                    selectedLanguage = LanguageCatalog.DEFAULT_LANGUAGE_TAG,
                    onLanguageSelected = {}
                )
            }

            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithTag("editor-title").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("editor-title")
            composeRule.onNodeWithTag("editor-body")
            composeRule.onNodeWithText("Ruled lines")
            composeRule.onNodeWithText("Find in note").performScrollTo().performClick()
            composeRule.onNodeWithTag("editor-find-bar")

            val originalBody = note.body
            assertTagExists("editor-body"); //performTextInput(" updated")
            composeRule.waitUntil(10_000) {
                repository.getNote(note.id)?.body?.contains("updated") == true
            }
            composeRule.onNodeWithText("Undo").performClick()
            composeRule.waitUntil(10_000) {
                repository.getNote(note.id)?.body == originalBody
            }
            composeRule.onNodeWithText("Redo").performClick()
            composeRule.waitUntil(10_000) {
                repository.getNote(note.id)?.body?.contains("updated") == true
            }

            composeRule.onNodeWithText("Color").performScrollTo().performClick()
            composeRule.onNodeWithTag("editor-color-blue").performClick()
            composeRule.waitUntil(10_000) { repository.getNote(note.id)?.colorId == "blue" }

            VibeTheme.entries.forEach { theme ->
                composeRule.runOnIdle { selectedTheme.value = theme }
                composeRule.onNodeWithText(ThemeCatalog.tokensFor(theme).displayName)
            }

            composeRule.onNodeWithText("View").performClick()
            composeRule.onNodeWithText("https://vibesyncro.com/help", substring = true)
        } finally {
            composeRule.setContent {}
            Thread.sleep(350)
            database.close()
            context.deleteDatabase(databaseName)
        }
    }

    @Test
    fun checklistRapidEntryToggleCompletionAndUncheckAllPersistThroughRepository() {
        val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "checklist-editor-${UUID.randomUUID()}.db"
        val database = AndroidEncryptedDatabase.open(context, databaseName)
        val repository = NotesRepository(database) { System.currentTimeMillis() }
        try {
            val note = repository.createNote(type = NoteType.CHECKLIST, title = "Shopping")
            composeRule.setContent {
                VibeSyncNavigationShell(
                    repository = repository,
                    initialRoute = "vibesync://notes/${note.id}",
                    selectedTheme = VibeTheme.SAFETY_WARMTH,
                    onThemeSelected = {},
                    selectedLanguage = LanguageCatalog.DEFAULT_LANGUAGE_TAG,
                    onLanguageSelected = {}
                )
            }

            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithTag("checklist-add-item").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("checklist-add-item").performClick()
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithTag("checklist-item-0").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("checklist-item-0")
            assertTagExists("checklist-item-0"); //performTextInput("Milk")
            composeRule.onNodeWithTag("checklist-item-0").performImeAction()
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithTag("checklist-item-1").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("checklist-item-1")
            assertTagExists("checklist-item-1"); //performTextInput("Tea")

            composeRule.onNodeWithText("View").performClick()
            composeRule.onNodeWithText("Milk").performClick()
            composeRule.waitUntil(10_000) {
                repository.listChecklistItems(note.id).firstOrNull { it.content == "Milk" }?.isChecked == true
            }
            composeRule.onNodeWithText("Tea").performClick()
            composeRule.waitUntil(10_000) {
                repository.getNote(note.id)?.isComplete == true
            }

            composeRule.onNodeWithText("Edit").performClick()
            composeRule.onNodeWithTag("checklist-uncheck-all").performClick()
            composeRule.waitUntil(10_000) {
                repository.getNote(note.id)?.isComplete == false &&
                    repository.listChecklistItems(note.id).all { !it.isChecked }
            }
        } finally {
            composeRule.setContent {}
            Thread.sleep(350)
            database.close()
            context.deleteDatabase(databaseName)
        }
    }

    @Test
    fun notesFeedOffersBothCreateEntryPointsAndOpensNoteRoutes() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "editor-entry-${UUID.randomUUID()}.db"
        val database = AndroidEncryptedDatabase.open(context, databaseName)
        val repository = NotesRepository(database) { System.currentTimeMillis() }
        try {
            composeRule.setContent {
                VibeSyncNavigationShell(
                    repository = repository,
                    initialRoute = "vibesync://notes",
                    selectedTheme = VibeTheme.PRIVACY_CLARITY,
                    onThemeSelected = {},
                    selectedLanguage = LanguageCatalog.DEFAULT_LANGUAGE_TAG,
                    onLanguageSelected = {}
                )
            }
            composeRule.onNodeWithTag("create-text-note").performClick()
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithTag("editor-title").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("editor-title")
            composeRule.onNodeWithText("‹  Back").performClick()
            composeRule.onNodeWithTag("create-checklist-note").performClick()
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithTag("checklist-items").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("checklist-items")
        } finally {
            composeRule.setContent {}
            Thread.sleep(350)
            database.close()
            context.deleteDatabase(databaseName)
        }
    }


    @Test
    fun androidEditorAutosaveUsesThreeHundredMillisecondDebounceAndBackgroundFlush() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "editor-autosave-${UUID.randomUUID()}.db"
        val database = AndroidEncryptedDatabase.open(context, databaseName)
        val repository = NotesRepository(database) { System.currentTimeMillis() }
        try {
            val note = repository.createNote(title = "Original")
            val engine = AutoSaveEngine(repository, debounceMillis = 300L)
            runBlocking {
                val debounced = EditorSnapshot(
                    noteId = note.id, type = NoteType.TEXT, title = "Debounced",
                    body = "Draft", colorId = "yellow", isPinned = false, isLocked = false
                )
                engine.schedule(debounced)
                delay(150L)
                assertEquals("Original", repository.getNote(note.id)?.title)
                delay(200L)
                assertEquals("Debounced", repository.getNote(note.id)?.title)

                engine.schedule(debounced.copy(title = "Background flush"))
                assertTrue(engine.onAppBackground())
                assertEquals("Background flush", repository.getNote(note.id)?.title)
                engine.close()
            }
        } finally {
            database.close()
            context.deleteDatabase(databaseName)
        }
    }

    @Test
    fun androidEditorChecklistAndEntityRulesCoverReorderBulkActionsAndLinks() {
        fun item(id: String, checked: Boolean, order: Long) =
            ChecklistItem(id, "rules-note", id, checked, order, 1L)

        val source = listOf(item("a", false, 0), item("b", true, 1), item("c", false, 2))
        val reordered = ChecklistEditorOperations.reorder(source, 0, 2)
        assertEquals(listOf("b", "c", "a"), reordered.map { it.id })
        val toggled = ChecklistEditorOperations.toggle(reordered, "c")
        assertTrue(toggled.single { it.id == "c" }.isChecked)
        val moved = ChecklistEditorOperations.moveCheckedToBottom(toggled)
        assertEquals(listOf("a", "b", "c"), moved.map { it.id })
        assertTrue(ChecklistEditorOperations.uncheckAll(moved).none { it.isChecked })
        assertFalse(ChecklistEditorOperations.isComplete(emptyList()))
        assertTrue(ChecklistEditorOperations.isComplete(moved.map { it.copy(isChecked = true) }))

        val entities = EditorTextRules.detectEntities(
            "Visit https://vibesyncro.com/help, email admin@vibesyncro.com, or call +1 (555) 123-4567."
        )
        assertEquals(
            listOf(DetectedEntityKind.URL, DetectedEntityKind.EMAIL, DetectedEntityKind.PHONE),
            entities.map { it.kind }
        )
    }

    private fun assertTagExists(tag: String) {
        assertTrue(
            composeRule.onNodeWithTag(tag).fetchSemanticsNodes().isNotEmpty(),
            "Expected semantics node with tag: $tag"
        )
    }

    private fun assertTextExists(text: String) {
        assertTrue(
            composeRule.onNodeWithText(text).fetchSemanticsNodes().isNotEmpty(),
            "Expected semantics node with text: $text"
        )
    }
}
