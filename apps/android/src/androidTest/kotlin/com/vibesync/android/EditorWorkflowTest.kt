package com.vibesync.android

import android.content.Context
import android.content.ClipData
import android.content.ClipboardManager

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInputSelection

import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.compose.ui.unit.Density
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.text.TextRange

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
import com.vibesync.shared.data.NotesSchema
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
            assertTagExists("editor-title")
            assertTagExists("editor-body")
            composeRule.onNodeWithTag("editor-top-bar").assertExists()
            composeRule.onNodeWithTag("editor-color-swatch").assertExists()
            composeRule.onNodeWithTag("editor-status-row").assertExists()
            composeRule.onNodeWithTag("editor-bottom-actions").assertExists()
            composeRule.onNodeWithTag("editor-overflow").performClick()
            composeRule.onNodeWithText("Hide ruled lines").assertExists()
            composeRule.onNodeWithText("Find in note").performClick()
            assertTagExists("editor-find-bar")

            val originalBody = note.body
            composeRule.onNodeWithTag("editor-body").performTextInput(" updated")
            composeRule.waitUntil(10_000) {
                repository.getNote(note.id)?.body?.contains("updated") == true
            }
            composeRule.onNodeWithTag("editor-undo").performClick()
            composeRule.waitUntil(10_000) {
                repository.getNote(note.id)?.body == originalBody
            }
            composeRule.onNodeWithTag("editor-redo").performClick()
            composeRule.waitUntil(10_000) {
                repository.getNote(note.id)?.body?.contains("updated") == true
            }

            composeRule.onNodeWithTag("editor-color-swatch").performClick()
            composeRule.onNodeWithTag("editor-color-blue").performClick()
            composeRule.waitUntil(10_000) { repository.getNote(note.id)?.colorId == "blue" }

            composeRule.onNodeWithTag("editor-overflow").performClick()
            composeRule.onNodeWithText("Preview").performClick()
            composeRule.onNodeWithText("https://vibesyncro.com/help", substring = true).fetchSemanticsNode()

            composeRule.onNodeWithTag("editor-save").performClick()
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithTag("feed-app-title").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("open-navigation-drawer").performClick()
            composeRule.onNodeWithTag("drawer-destination-settings").performClick()
            VibeTheme.entries.forEach { theme ->
                composeRule.runOnIdle { selectedTheme.value = theme }
                composeRule.waitForIdle()
                composeRule.onNodeWithTag("settings-theme-selector").assertExists()
                composeRule.onNodeWithText(ThemeCatalog.tokensFor(theme).displayName).assertExists()
            }
        } finally {
            leaveEditorAndWait()
            database.close()
            context.deleteDatabase(databaseName)
        }
    }


    @Test
    fun titleAndBodyKeepLongPressSelectionClipboardAndFormattingWithRuledLines() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "editor-selection-${UUID.randomUUID()}.db"
        val database = AndroidEncryptedDatabase.open(context, databaseName)
        val repository = NotesRepository(database) { System.currentTimeMillis() }
        val bodyText = listOf(
            "Tinos selection starts here with a wrapped paragraph.",
            "Kannada text remains selectable: ಕನ್ನಡ ಭಾಷೆಯ ಪಠ್ಯ.",
            "https://example.com/" + List(12) { "wrapped-path-segment-$it" }.joinToString("/")
        ).joinToString("\n")
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        try {
            val note = repository.createNote(
                type = NoteType.TEXT,
                title = "Editor title selection",
                body = bodyText,
                colorId = "yellow"
            )
            composeRule.setContent {
                VibeSyncNavigationShell(
                    repository = repository,
                    initialRoute = "vibesync://notes/${note.id}",
                    selectedTheme = VibeTheme.PRIVACY_CLARITY,
                    onThemeSelected = {},
                    selectedLanguage = LanguageCatalog.DEFAULT_LANGUAGE_TAG,
                    onLanguageSelected = {},
                    noteTextSizeSp = 28f
                )
            }
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithTag("editor-title").fetchSemanticsNodes().isNotEmpty() &&
                    composeRule.onAllNodesWithTag("editor-body").fetchSemanticsNodes().isNotEmpty()
            }
            val titleNode = composeRule.onNodeWithTag("editor-title")
            titleNode.performTouchInput { longClick() }
            composeRule.waitForIdle()
            val titleSelection = titleNode.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange]
            assertTrue("Long-pressing the title must create a text selection.", titleSelection.start < titleSelection.end)

            val bodyNode = composeRule.onNodeWithTag("editor-body")
            bodyNode.performTouchInput { longClick(Offset(26f, 18f)) }
            composeRule.waitForIdle()
            val longPressSelection = bodyNode.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange]
            assertTrue("Long-pressing body text must select text above the ruled-line decoration.", longPressSelection.start < longPressSelection.end)

            bodyNode.performTextInputSelection(TextRange(0, 5))
            bodyNode.performSemanticsAction(SemanticsActions.CopyText) { copy -> copy() }
            assertEquals("Tinos", clipboard.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString())

            clipboard.setPrimaryClip(ClipData.newPlainText("VibeSync selection test", "PASTED"))
            bodyNode.performTextInputSelection(TextRange(0, 5))
            bodyNode.performSemanticsAction(SemanticsActions.PasteText) { paste -> paste() }
            composeRule.waitUntil(10_000) {
                repository.getNote(note.id)?.body?.startsWith("PASTED") == true
            }
            val updatedBody = repository.getNote(note.id)?.body.orEmpty()
            bodyNode.performTextInputSelection(TextRange(0, updatedBody.length))
            val selectAllRange = bodyNode.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange]
            assertEquals(updatedBody.length, selectAllRange.end - selectAllRange.start)

            composeRule.onNodeWithTag("editor-content-size-28sp").assertExists()
            composeRule.onNodeWithTag("editor-ruled-lines").assertExists()
            val textBounds = bodyNode.fetchSemanticsNode().boundsInRoot
            val ruledBounds = composeRule.onNodeWithTag("editor-ruled-lines").fetchSemanticsNode().boundsInRoot
            assertEquals(textBounds.left, ruledBounds.left, 0.5f)
            assertEquals(textBounds.top, ruledBounds.top, 0.5f)
            assertEquals(textBounds.width, ruledBounds.width, 0.5f)
            assertEquals(textBounds.height, ruledBounds.height, 0.5f)

            composeRule.onNodeWithTag("editor-overflow").performClick()
            listOf("Bold", "Italic", "Underline", "Highlight", "Bulleted line", "Find in note")
                .forEach { composeRule.onNodeWithText(it).assertExists() }
            composeRule.onNodeWithTag("editor-undo").assertExists()
            composeRule.onNodeWithTag("editor-redo").assertExists()
        } finally {
            leaveEditorAndWait()
            database.close()
            context.deleteDatabase(databaseName)
        }
    }

    @Test
    fun checklistItemLongPressKeepsSelectionAndClipboardActionsAvailable() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "checklist-selection-${UUID.randomUUID()}.db"
        val database = AndroidEncryptedDatabase.open(context, databaseName)
        val repository = NotesRepository(database) { System.currentTimeMillis() }
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        try {
            val note = repository.createNote(type = NoteType.CHECKLIST, title = "Checklist selection")
            repository.upsertChecklistItem(
                ChecklistItem(
                    id = "selectable-item-${note.id}",
                    noteId = note.id,
                    content = "Buy milk and tea",
                    isChecked = false,
                    sortOrder = 0L,
                    updatedAt = note.createdAt
                )
            )
            composeRule.setContent {
                VibeSyncNavigationShell(
                    repository = repository,
                    initialRoute = "vibesync://notes/${note.id}",
                    selectedTheme = VibeTheme.PRIVACY_CLARITY,
                    onThemeSelected = {},
                    selectedLanguage = LanguageCatalog.DEFAULT_LANGUAGE_TAG,
                    onLanguageSelected = {},
                    noteTextSizeSp = 28f
                )
            }
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithTag("checklist-item-0").fetchSemanticsNodes().isNotEmpty()
            }
            val itemNode = composeRule.onNodeWithTag("checklist-item-0")
            itemNode.performTouchInput { longClick(Offset(32f, 16f)) }
            composeRule.waitForIdle()
            val longPressSelection = itemNode.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange]
            assertTrue("Long-pressing a checklist text field must select text.", longPressSelection.start < longPressSelection.end)

            itemNode.performTextInputSelection(TextRange(0, 3))
            itemNode.performSemanticsAction(SemanticsActions.CopyText) { copy -> copy() }
            assertEquals("Buy", clipboard.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString())
        } finally {
            leaveEditorAndWait()
            database.close()
            context.deleteDatabase(databaseName)
        }
    }

    @Test
    fun ruledLinesFollowWrappedIndicPastedTextAndFontScaleChanges() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "ruled-lines-${UUID.randomUUID()}.db"
        val database = AndroidEncryptedDatabase.open(context, databaseName)
        val repository = NotesRepository(database) { System.currentTimeMillis() }
        val longUrl = "https://example.com/" +
            List(18) { index -> "wrapped-section-$index-with-a-long-path-segment" }.joinToString("/")
        val initialBody = listOf(
            "First pasted line",
            "Second line with a longer sentence to verify wrapping against the actual text layout.",
            longUrl,
            "ಕನ್ನಡ ಭಾಷೆಯ ಸಾಲುಗಳು ಮತ್ತು ಅಕ್ಷರಗಳ ಎತ್ತರವನ್ನು ಪರೀಕ್ಷಿಸಿ.",
            "Last initial line"
        ).joinToString("\n")
        val fontScale = mutableStateOf(1f)
        try {
            val note = repository.createNote(
                type = NoteType.TEXT,
                title = "Ruled line geometry",
                body = initialBody,
                colorId = "yellow"
            )
            composeRule.setContent {
                val baseDensity = LocalDensity.current
                CompositionLocalProvider(
                    LocalDensity provides Density(baseDensity.density, fontScale.value)
                ) {
                    VibeSyncNavigationShell(
                        repository = repository,
                        initialRoute = "vibesync://notes/${note.id}",
                        selectedTheme = VibeTheme.PRIVACY_CLARITY,
                        onThemeSelected = {},
                        selectedLanguage = LanguageCatalog.DEFAULT_LANGUAGE_TAG,
                        onLanguageSelected = {}
                    )
                }
            }

            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithTag("editor-body").fetchSemanticsNodes().isNotEmpty() &&
                    composeRule.onAllNodesWithTag("editor-ruled-lines").fetchSemanticsNodes().isNotEmpty()
            }

            fun assertRuledCanvasMatchesTextField() {
                val bodyBounds = composeRule.onNodeWithTag("editor-body").fetchSemanticsNode().boundsInRoot
                val ruledBounds = composeRule.onNodeWithTag("editor-ruled-lines").fetchSemanticsNode().boundsInRoot
                assertEquals("Ruled lines must share the text field's horizontal origin.", bodyBounds.left, ruledBounds.left, 0.5f)
                assertEquals("Ruled lines must share the text field's vertical origin.", bodyBounds.top, ruledBounds.top, 0.5f)
                assertEquals("Ruled lines must span exactly the text field width.", bodyBounds.width, ruledBounds.width, 0.5f)
                assertEquals("Ruled lines must share the text field's scrollable content height.", bodyBounds.height, ruledBounds.height, 0.5f)
            }

            assertRuledCanvasMatchesTextField()
            composeRule.onNodeWithTag("editor-body").performTextInput(
                "\nPasted paragraph one with several words.\nPasted paragraph two includes Kannada: ಕನ್ನಡ ಪಠ್ಯ.\n" +
                    "https://example.org/" + List(14) { "additional-wrapped-part-$it" }.joinToString("/")
            )
            composeRule.waitUntil(10_000) {
                repository.getNote(note.id)?.body?.contains("Pasted paragraph two") == true
            }
            composeRule.waitForIdle()
            assertRuledCanvasMatchesTextField()

            composeRule.onNodeWithTag("editor-color-swatch").performClick()
            composeRule.onNodeWithTag("editor-color-blue").performClick()
            composeRule.waitUntil(10_000) { repository.getNote(note.id)?.colorId == "blue" }
            composeRule.waitForIdle()
            assertRuledCanvasMatchesTextField()

            composeRule.onNodeWithTag("editor-ruled-scroll").performTouchInput { swipeUp() }
            composeRule.waitForIdle()
            assertRuledCanvasMatchesTextField()

            composeRule.runOnIdle { fontScale.value = 1.35f }
            composeRule.waitForIdle()
            assertRuledCanvasMatchesTextField()
        } finally {
            leaveEditorAndWait()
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
                composeRule.onAllNodesWithTag("checklist-new-item").fetchSemanticsNodes().isNotEmpty()
            }
            assertTagExists("checklist-new-item")
            composeRule.onNodeWithTag("checklist-new-item").performTextInput("Milk")
            composeRule.onNodeWithTag("checklist-new-item").performImeAction()
            composeRule.waitUntil(10_000) {
                repository.listChecklistItems(note.id).any { it.content == "Milk" }
            }
            assertTagExists("checklist-item-0")
            assertTagExists("checklist-new-item")
            composeRule.onNodeWithTag("checklist-new-item").performTextInput("Tea")
            composeRule.onNodeWithTag("checklist-new-item").performImeAction()
            composeRule.waitUntil(10_000) {
                repository.listChecklistItems(note.id).any { it.content == "Tea" }
            }
            assertTagExists("checklist-new-item")

            composeRule.onNodeWithTag("editor-overflow").performClick()
            composeRule.onNodeWithText("Preview").performClick()
            composeRule.onNodeWithText("Milk").performClick()
            composeRule.waitUntil(10_000) {
                repository.listChecklistItems(note.id).firstOrNull { it.content == "Milk" }?.isChecked == true
            }
            composeRule.onNodeWithText("Tea").performClick()
            composeRule.waitUntil(10_000) {
                repository.getNote(note.id)?.isComplete == true
            }

            composeRule.onNodeWithTag("editor-overflow").performClick()
            composeRule.onNodeWithText("Edit").performClick()
            composeRule.onNodeWithTag("editor-overflow").performClick()
            composeRule.onNodeWithTag("checklist-uncheck-all").performClick()
            composeRule.waitUntil(10_000) {
                repository.getNote(note.id)?.isComplete == false &&
                    repository.listChecklistItems(note.id).all { !it.isChecked }
            }
        } finally {
            leaveEditorAndWait()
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
            composeRule.onNodeWithTag("feed-create-fab").performClick()
            composeRule.onNodeWithTag("create-text-note").performClick()
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithTag("editor-title").fetchSemanticsNodes().isNotEmpty()
            }
            assertTagExists("editor-title")
            composeRule.onNodeWithTag("editor-save").performClick()
            composeRule.onNodeWithTag("feed-create-fab").performClick()
            composeRule.onNodeWithTag("create-checklist-note").performClick()
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithTag("checklist-items").fetchSemanticsNodes().isNotEmpty()
            }
            assertTagExists("checklist-items")
        } finally {
            leaveEditorAndWait()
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
        composeRule.onNodeWithTag(tag).fetchSemanticsNode()
    }

    private fun assertTextExists(text: String) {
        composeRule.onNodeWithText(text).fetchSemanticsNode()
    }

    @Test
    fun encryptedSchemaV1ToV4AndV2ToV4MigrationsPreserveExistingNote() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "editor-schema-migration-${UUID.randomUUID()}.db"
        val database = AndroidEncryptedDatabase.open(context, databaseName)
        val repository = NotesRepository(database) { System.currentTimeMillis() }
        try {
            val original = repository.createNote(
                type = NoteType.TEXT,
                title = "Migration keeps title",
                body = "Migration keeps encrypted body"
            )

            // Simulate a stored v1 shape with the v2 completion and v3 formatting
            // columns absent. Run the production additive migration through v4 on SQLCipher.
            database.execute("ALTER TABLE notes DROP COLUMN body_format")
            database.execute("ALTER TABLE notes DROP COLUMN is_complete")
            database.execute("PRAGMA user_version = 1")
            NotesSchema.migrate(database)

            var columns = database.query("PRAGMA table_info(notes)").map { it.text("name") }
            assertTrue("is_complete" in columns)
            assertTrue("body_format" in columns)
            assertEquals(4L, database.query("PRAGMA user_version").single().long("user_version"))
            var migrated = repository.getNote(original.id)
            assertEquals("Migration keeps title", migrated?.title)
            assertEquals("Migration keeps encrypted body", migrated?.body)
            assertFalse(migrated?.isComplete ?: true)
            assertEquals("", migrated?.bodyFormat)

            // Independently exercise the v2 -> v3 -> v4 transitions.
            database.execute("ALTER TABLE notes DROP COLUMN body_format")
            database.execute("PRAGMA user_version = 2")
            NotesSchema.migrate(database)
            columns = database.query("PRAGMA table_info(notes)").map { it.text("name") }
            assertTrue("body_format" in columns)
            assertEquals(4L, database.query("PRAGMA user_version").single().long("user_version"))
            migrated = repository.getNote(original.id)
            assertEquals("Migration keeps title", migrated?.title)
            assertEquals("Migration keeps encrypted body", migrated?.body)
            assertEquals("", migrated?.bodyFormat)
        } finally {
            database.close()
            context.deleteDatabase(databaseName)
        }
    }

    private fun leaveEditorAndWait() {
        runCatching {
            composeRule.onNodeWithTag("editor-save").performClick()
            composeRule.waitForIdle()
        }
    }

}
