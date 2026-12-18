package com.vibesync.android

import android.content.Context
import android.content.pm.PackageManager
import android.speech.SpeechRecognizer
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.vibesync.android.navigation.OfflineSpeechController
import com.vibesync.android.navigation.OfflineSpeechState
import com.vibesync.android.navigation.OnDeviceSpeechEngine
import com.vibesync.android.navigation.VibeSyncNavigationShell
import com.vibesync.shared.LanguageCatalog
import com.vibesync.shared.VibeTheme
import com.vibesync.shared.data.AndroidEncryptedDatabase
import com.vibesync.shared.data.NoteType
import com.vibesync.shared.data.NotesRepository
import com.vibesync.shared.editor.NoteLinkTarget
import com.vibesync.shared.editor.WikiLinkParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class Step3WorkflowTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun sharedWikiParserRecognizesCompleteLinksAndCaretQueries() {
        val source = "See [[Project Atlas]] and [[Meeting Notes]]."
        val parsed = WikiLinkParser.parse(source)
        assertEquals(listOf("Project Atlas", "Meeting Notes"), parsed.map { it.title })
        val query = WikiLinkParser.activeQuery("See [[Pro", 9)
        assertEquals("Pro", query?.query)
        val inserted = WikiLinkParser.insert("See [[Pro]] later", WikiLinkParser.activeQuery("See [[Pro]] later", 9)!!, "Project Atlas")
        assertEquals("See [[Project Atlas]] later", inserted.text)
    }

    @Test
    fun wikiAutocompleteFiltersInsertsExactTitleAndNavigatesToTheTargetNote() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "step3-wiki-ui-${UUID.randomUUID()}.db"
        val database = AndroidEncryptedDatabase.open(context, databaseName)
        val repository = NotesRepository(database) { System.currentTimeMillis() }
        try {
            val alpha = repository.createNote(title = "Alpha Target")
            val beta = repository.createNote(title = "Beta Target")
            val source = repository.createNote(title = "Source")
            composeRule.setContent {
                VibeSyncNavigationShell(
                    repository = repository,
                    initialRoute = "vibesync://notes/${source.id}",
                    selectedTheme = VibeTheme.PRIVACY_CLARITY,
                    onThemeSelected = {},
                    selectedLanguage = LanguageCatalog.DEFAULT_LANGUAGE_TAG,
                    onLanguageSelected = {}
                )
            }
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithTag("editor-body").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("editor-body").performTextInput("[[Al")
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithTag("wiki-suggestion-${alpha.id}").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("wiki-suggestion-${alpha.id}").fetchSemanticsNode()
            assertTrue(
                "Autocomplete must filter titles locally",
                composeRule.onAllNodesWithTag("wiki-suggestion-${beta.id}").fetchSemanticsNodes().isEmpty()
            )
            composeRule.onNodeWithTag("wiki-suggestion-${alpha.id}").performClick()
            composeRule.waitUntil(10_000) {
                repository.getNote(source.id)?.body == "[[Alpha Target]]"
            }
            assertEquals("[[Alpha Target]]", repository.getNote(source.id)?.body)

            composeRule.onNodeWithTag("editor-overflow").performClick()
            composeRule.onNodeWithText("Preview").performClick()
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithTag("wiki-body").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("wiki-body").performClick()
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithText("Alpha Target", substring = false).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("Alpha Target", substring = false).fetchSemanticsNode()
        } finally {
            composeRule.runOnUiThread { composeRule.activity.finish() }
            composeRule.waitForIdle()
            database.close()
            context.deleteDatabase(databaseName)
        }
    }

    @Test
    fun feedQuickVoiceEntryCreatesLocalTextNoteAndShowsEditorMicrophoneAction() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "step3-quick-voice-${UUID.randomUUID()}.db"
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
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithTag("quick-voice-note").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("quick-voice-note").performClick()
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithTag("editor-overflow").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("editor-overflow").performClick()
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithTag("editor-voice-input").fetchSemanticsNodes().isNotEmpty()
            }
            assertTrue(
                repository.listNotes().any { it.title == "Voice note" && it.type == NoteType.TEXT }
            )
            composeRule.onNodeWithTag("editor-voice-input").fetchSemanticsNode()
        } finally {
            composeRule.runOnUiThread { composeRule.activity.finish() }
            composeRule.waitForIdle()
            database.close()
            context.deleteDatabase(databaseName)
        }
    }

    @Test
    fun backlinksResolveIncomingLinksAndRenamedOrDeletedTargetsBecomeUnresolved() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "step3-wiki-repo-${UUID.randomUUID()}.db"
        val database = AndroidEncryptedDatabase.open(context, databaseName)
        val repository = NotesRepository(database) { System.currentTimeMillis() }
        try {
            val target = repository.createNote(title = "Project Atlas")
            val source = repository.createNote(
                type = NoteType.TEXT,
                title = "Planning",
                body = "Reference [[Project Atlas]] before launch."
            )
            val checklist = repository.createNote(
                type = NoteType.CHECKLIST,
                title = "Checklist",
                body = "Checklist body [[Project Atlas]]"
            )
            val backlinks = repository.listBacklinks(target.id)
            assertEquals(listOf(NoteLinkTarget(source.id, "Planning")), backlinks)

            val resolved = repository.resolveWikiLinks(source.body).single()
            assertEquals(target.id, resolved.targetId)
            assertEquals("Project Atlas", resolved.reference.title)

            repository.updateNote(target.id) { it.copy(title = "Renamed Atlas") }
            assertEquals(null, repository.resolveWikiLinks(source.body).single().targetId)
            assertTrue(repository.listBacklinks(target.id).isEmpty())

            repository.deleteNote(target.id)
            assertEquals(null, repository.resolveWikiLinks(source.body).single().targetId)
            assertTrue(repository.listBacklinks(target.id).isEmpty())
            assertNotNull(repository.getNote(source.id))
            assertNotNull(repository.getNote(checklist.id))
        } finally {
            database.close()
            context.deleteDatabase(databaseName)
        }
    }

    @Test
    fun voiceControllerCoversPermissionOfflinePackErrorsAndFakeRecognizerHappyPath() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val fake = FakeOnDeviceSpeechEngine()
        val controller = OfflineSpeechController(fake)
        val states = mutableListOf<OfflineSpeechState>()

        controller.start(context, recordAudioPermissionGranted = false, onState = states::add)
        assertEquals(OfflineSpeechState.PermissionRequired, states.last())
        assertEquals(0, fake.startCalls)

        controller.permissionDenied(states::add)
        assertEquals(OfflineSpeechState.PermissionDenied, states.last())

        fake.available = false
        controller.start(context, recordAudioPermissionGranted = true, onState = states::add)
        assertEquals(OfflineSpeechState.OfflineLanguagePackMissing, states.last())
        assertEquals(0, fake.startCalls)

        fake.available = true
        controller.start(context, recordAudioPermissionGranted = true, onState = states::add)
        assertEquals(OfflineSpeechState.Listening, states.last())
        fake.emitError(SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE)
        assertEquals(OfflineSpeechState.OfflineLanguagePackMissing, states.last())

        controller.start(context, recordAudioPermissionGranted = true, onState = states::add)
        fake.emitError(SpeechRecognizer.ERROR_NO_MATCH)
        assertEquals(OfflineSpeechState.Failed(SpeechRecognizer.ERROR_NO_MATCH), states.last())

        controller.start(context, recordAudioPermissionGranted = true, onState = states::add)
        fake.emitTranscript("Captured offline text")
        assertEquals(OfflineSpeechState.Transcript("Captured offline text"), states.last())
        assertEquals(3, fake.startCalls)
        controller.destroy()
        assertEquals(1, fake.destroyCalls)
    }

    @Test
    fun appRequestsMicrophonePermissionWhileWikiLinksAndVoiceRemainLocal() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val info = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS
        )
        val permissions = info.requestedPermissions?.toSet().orEmpty()
        assertTrue("Voice capture must request RECORD_AUDIO", "android.permission.RECORD_AUDIO" in permissions)
        assertTrue(
            "INTERNET is reserved for Free-tier advertising and Play Billing",
            "android.permission.INTERNET" in permissions
        )
        assertFalse("Voice and wiki links do not need location access",
            "android.permission.ACCESS_FINE_LOCATION" in permissions ||
                "android.permission.ACCESS_COARSE_LOCATION" in permissions)
    }

    private class FakeOnDeviceSpeechEngine : OnDeviceSpeechEngine {
        var available = true
        var startCalls = 0
        var destroyCalls = 0
        private var transcript: ((String) -> Unit)? = null
        private var error: ((Int) -> Unit)? = null

        override fun isAvailable(context: Context): Boolean = available

        override fun start(
            context: Context,
            onTranscript: (String) -> Unit,
            errorCallback: (Int) -> Unit
        ): Boolean {
            startCalls += 1
            transcript = onTranscript
            error = errorCallback
            return true
        }

        fun emitTranscript(value: String) {
            transcript?.invoke(value)
        }

        fun emitError(code: Int) {
            error?.invoke(code)
        }

        override fun destroy() {
            destroyCalls += 1
        }
    }
}
