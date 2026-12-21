package com.vibesync.android

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import android.content.Context
import android.view.KeyEvent
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.assertTextEquals

import androidx.compose.ui.test.longClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.vibesync.android.navigation.NotesFeedContent
import com.vibesync.android.navigation.ReminderCalendarScreen
import com.vibesync.android.navigation.VibeSyncNavigationShell
import com.vibesync.shared.ApplyVibeSyncTheme
import com.vibesync.shared.LanguageCatalog
import com.vibesync.shared.VibeTheme
import com.vibesync.shared.data.AndroidEncryptedDatabase
import com.vibesync.shared.data.AndroidNotesContainer
import com.vibesync.shared.security.AndroidVaultManager
import com.vibesync.shared.data.ChecklistItem
import com.vibesync.shared.data.FeedQuery
import com.vibesync.shared.data.FeedViewMode
import com.vibesync.shared.data.LocalReminder
import com.vibesync.shared.data.NoteSortOrder
import com.vibesync.shared.data.NoteStatus
import com.vibesync.shared.data.NoteType
import com.vibesync.shared.data.NotesRepository
import com.vibesync.shared.data.ReminderType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val DAY_MS = 24L * 60L * 60L * 1000L

@RunWith(AndroidJUnit4::class)
class FeedWorkflowTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun assertTagDoesNotExist(tag: String) {
        assertTrue(
            "Expected no semantics node with tag '$tag'.",
            composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes().isEmpty()
        )
    }

    private fun assertTextDoesNotExist(text: String) {
        assertTrue(
            "Expected no semantics node with text '$text'.",
            composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty()
        )
    }

    @Test
    fun searchSnippetsColorTagAndCombinedFiltersUseExistingFtsIndex() {
        withRepository { repository, _ ->
            val work = repository.upsertTag("Work")
            val home = repository.upsertTag("Home")
            val first = repository.createNote(title = "Quarterly review", body = "cobalt roadmap and planning", colorId = "blue")
            val second = repository.createNote(title = "Garden review", body = "quarterly planting notes", colorId = "yellow")
            val third = repository.createNote(title = "Monthly cobalt", body = "finance planning", colorId = "blue")
            repository.addTagToNote(first.id, work.tagId)
            repository.addTagToNote(second.id, home.tagId)
            repository.addTagToNote(third.id, home.tagId)

            val hits = repository.listFeed(FeedQuery(searchText = "quarterly cobalt"))
            assertEquals(listOf(first.id), hits.all.map { it.note.id })
            assertTrue(hits.all.single().snippet.orEmpty().contains("<mark>"))
            assertEquals(2, repository.listFeed(FeedQuery(colorId = "blue")).all.size)
            assertEquals(2, repository.listFeed(FeedQuery(tagId = home.tagId)).all.size)
            assertEquals(9, repository.listColorCounts().size)
            assertEquals(2, repository.listColorCounts().first { it.colorId == "blue" }.count)
            assertEquals(2, repository.listTagCounts().first { it.tag.tagId == home.tagId }.count)

            val combined = repository.listFeed(
                FeedQuery(searchText = "quarterly cobalt", colorId = "blue", tagId = work.tagId)
            )
            assertEquals(listOf(first.id), combined.all.map { it.note.id })
            assertTrue(combined.all.single().snippet.orEmpty().contains("<mark>"))
            // The term occurs in the first note body and the third note title.
            assertEquals(2, repository.listFeed(FeedQuery(searchText = "cobalt")).all.size)
        }
    }

    @Test
    fun viewModesSortOrdersAndPinnedGroupingAreDeterministic() {
        withRepository { repository, clock ->
            val zulu = repository.createNote(title = "Zulu", colorId = "yellow")
            clock.value += 10
            val alpha = repository.createNote(title = "Alpha", colorId = "blue")
            clock.value += 10
            val middle = repository.createNote(title = "Middle", colorId = "red")
            repository.updateNote(middle.id) { it.copy(isPinned = true) }
            repository.updateNote(zulu.id) { it.copy(body = "Modified most recently") }
            repository.upsertReminder(LocalReminder("rem-alpha", alpha.id, 900L, ReminderType.PIN))
            repository.upsertReminder(LocalReminder("rem-zulu", zulu.id, 500L, ReminderType.PIN))

            val grouped = repository.listFeed(FeedQuery())
            assertEquals(listOf(middle.id), grouped.pinned.map { it.note.id })
            assertEquals(setOf(alpha.id, zulu.id), grouped.standard.map { it.note.id }.toSet())

            val alphabetical = repository.listFeed(FeedQuery(sortOrder = NoteSortOrder.ALPHABETICAL))
            assertEquals(listOf(middle.id, alpha.id, zulu.id), alphabetical.all.map { it.note.id })
            val byModified = repository.listFeed(FeedQuery(sortOrder = NoteSortOrder.MODIFIED_DATE))
            assertEquals(zulu.id, byModified.standard.first().note.id)
            val byCreated = repository.listFeed(FeedQuery(sortOrder = NoteSortOrder.CREATED_DATE))
            assertEquals(alpha.id, byCreated.standard.first().note.id)
            val byColor = repository.listFeed(FeedQuery(sortOrder = NoteSortOrder.COLOR))
            assertEquals("blue", byColor.standard.first().note.colorId)
            val byReminder = repository.listFeed(FeedQuery(sortOrder = NoteSortOrder.NEXT_REMINDER))
            assertEquals(zulu.id, byReminder.standard.first().note.id)

            assertEquals(FeedViewMode.DETAILED_LIST, FeedViewMode.COMPACT_LIST.next())
            assertEquals(FeedViewMode.STICKY_GRID, FeedViewMode.DETAILED_LIST.next())
            assertEquals(FeedViewMode.COMPACT_LIST, FeedViewMode.STICKY_GRID.next())
        }
    }

    @Test
    fun bulkColorPinArchiveTrashAndThirtyDayRetentionRestoreAndPurgeWork() {
        withRepository { repository, clock ->
            val first = repository.createNote(title = "Bulk first")
            val second = repository.createNote(title = "Bulk second")
            val third = repository.createNote(title = "Bulk third")

            assertEquals(2, repository.bulkSetColor(listOf(first.id, second.id), "purple"))
            assertEquals(2, repository.bulkPin(listOf(first.id, second.id)))
            assertEquals("purple", repository.getNote(first.id)?.colorId)
            assertTrue(repository.getNote(first.id)?.isPinned == true)

            assertEquals(1, repository.bulkArchive(listOf(first.id)))
            assertEquals(NoteStatus.ARCHIVED, repository.getNote(first.id)?.status)

            assertEquals(1, repository.bulkMoveToTrash(listOf(second.id)))
            val trashed = repository.getNote(second.id)
            assertEquals(NoteStatus.TRASH, trashed?.status)
            val deletedAt = trashed?.deletedAt ?: error("Trash timestamp was not persisted")
            assertEquals(30, repository.listFeed(FeedQuery(status = NoteStatus.TRASH)).all.single().trashDaysRemaining)

            clock.value = deletedAt + (29L * DAY_MS) + 1L
            assertEquals(1, repository.listFeed(FeedQuery(status = NoteStatus.TRASH)).all.single().trashDaysRemaining)
            assertEquals(0, repository.purgeExpiredTrash(deletedAt + (30L * DAY_MS) - 1L))

            repository.restoreFromTrash(second.id)
            assertEquals(NoteStatus.ACTIVE, repository.getNote(second.id)?.status)
            assertNull(repository.getNote(second.id)?.deletedAt)

            repository.bulkMoveToTrash(listOf(second.id, third.id))
            assertEquals(2, repository.emptyTrash())
            assertNull(repository.getNote(second.id))
            assertNull(repository.getNote(third.id))
            assertNotNull(repository.getNote(first.id))
            assertEquals(0, repository.purgeExpiredTrash())
        }
    }

    @Test
    fun checklistCompletionAndLockedNotePresentationStayMaskedAcrossViewsAndSearch() {
        withRepository { repository, _ ->
            var openedNote: String? = null
            val locked = repository.createNote(
                title = "Private title must not appear",
                body = "secretmasktoken confidential body",
                colorId = "teal"
            )
            repository.updateNote(locked.id) { it.copy(isLocked = true) }
            val visible = repository.createNote(title = "Visible search note", body = "needlehighlight appears in this snippet")
            val complete = repository.createNote(type = NoteType.CHECKLIST, title = "Completed checklist")
            repository.upsertChecklistItem(
                ChecklistItem("complete-item", complete.id, "Finished task", true, 0L, 1_000L)
            )
            repository.updateNote(complete.id) { it.copy(isComplete = true) }
            assertTrue(
                "Completed checklist state must be persisted into the feed query",
                repository.listFeed(FeedQuery()).all.single { it.note.id == complete.id }.note.isComplete
            )

            composeRule.setContent {
                ApplyVibeSyncTheme(VibeTheme.PRIVACY_CLARITY) {
                NotesFeedContent(
                    modifier = Modifier,
                    repository = repository,
                    status = NoteStatus.ACTIVE,
                    databaseLoading = false,
                    databaseFailed = false,
                    selectedLanguage = LanguageCatalog.DEFAULT_LANGUAGE_TAG,
                    onOpenNote = { openedNote = it }
                )
                }
            }

            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithTag("feed-note-" + locked.id).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("feed-note-" + locked.id).assertExists()
            composeRule.onNodeWithText("Locked Note").assertExists()
            assertTextDoesNotExist("Private title must not appear")
            assertTrue(
                "Locked note must not expose a preview in Compact List",
                composeRule.onAllNodesWithTag(
                    "feed-preview-" + locked.id,
                    useUnmergedTree = true
                ).fetchSemanticsNodes().isEmpty()
            )
            composeRule.onNodeWithTag("feed-title-strikethrough-" + complete.id, useUnmergedTree = true).assertExists()
            composeRule.onNodeWithTag("feed-progress-" + complete.id, useUnmergedTree = true).assertExists()
            composeRule.onNodeWithTag("feed-checklist-preview-" + complete.id + "-0", useUnmergedTree = true).fetchSemanticsNode()
            composeRule.onNodeWithText("Finished task").fetchSemanticsNode()
            composeRule.onNodeWithTag("feed-note-date-" + complete.id, useUnmergedTree = true).fetchSemanticsNode()

            // Search previews remain visible and highlighted in the default Detailed List.
            composeRule.onNodeWithTag("toggle-feed-search").performClick()
            composeRule.onNodeWithTag("feed-search").performTextInput("needlehighlight")
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithText("needlehighlight", substring = true).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("feed-preview-" + visible.id, useUnmergedTree = true).assertExists()
            composeRule.onNodeWithTag("feed-search").performTextClearance()

            composeRule.onNodeWithTag("view-color-options").performClick()
            composeRule.onNodeWithTag("feed-view-details").performClick()
            composeRule.onNodeWithTag("feed-title-" + locked.id, useUnmergedTree = true).assertExists()
            assertTextDoesNotExist("Private title must not appear")
            assertTrue(
                "Locked note must not expose a preview in Detailed List",
                composeRule.onAllNodesWithTag(
                    "feed-preview-" + locked.id,
                    useUnmergedTree = true
                ).fetchSemanticsNodes().isEmpty()
            )

            composeRule.onNodeWithTag("view-color-options").performClick()
            composeRule.onNodeWithTag("feed-view-grid").performClick()
            composeRule.onNodeWithTag("feed-sticky-grid").assertExists()
            composeRule.onNodeWithTag("feed-note-" + locked.id).assertExists()
            composeRule.onNodeWithText("Locked Note").assertExists()
            assertTrue(
                "Locked note must not expose a preview in Sticky Grid",
                composeRule.onAllNodesWithTag(
                    "feed-preview-" + locked.id,
                    useUnmergedTree = true
                ).fetchSemanticsNodes().isEmpty()
            )

            composeRule.onNodeWithTag("feed-search").performTextInput("secretmasktoken")
            composeRule.onNodeWithTag("feed-note-" + locked.id).assertExists()
            composeRule.onNodeWithText("Locked Note").assertExists()
            assertTrue(
                "Locked note must not expose a preview in search results",
                composeRule.onAllNodesWithTag(
                    "feed-preview-" + locked.id,
                    useUnmergedTree = true
                ).fetchSemanticsNodes().isEmpty()
            )
            assertTextDoesNotExist("Private title must not appear")
            composeRule.onNodeWithTag("feed-locked-shield-" + locked.id, useUnmergedTree = true).assertExists()
            composeRule.onNodeWithTag("feed-note-" + locked.id).performClick()
            composeRule.waitForIdle()
            assertEquals("Locked feed cards must route to the authentication gate", locked.id, openedNote)
        }
    }

    @Test
    fun lockedCalendarNotesMaskTitleAndChecklistItemsButStillOpenTheUnlockRoute() {
        withRepository { repository, _ ->
            var openedNote: String? = null
            val note = repository.createNoteAt(
                createdAt = System.currentTimeMillis(),
                type = NoteType.CHECKLIST,
                title = "Calendar private title",
                body = "Calendar private body"
            )
            repository.upsertChecklistItem(
                ChecklistItem("calendar-secret-item-" + note.id, note.id, "Calendar secret task", false, 0L, note.createdAt)
            )
            repository.updateNote(note.id) { it.copy(isLocked = true) }
            val dayKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(note.createdAt))

            composeRule.setContent {
                ReminderCalendarScreen(
                    modifier = Modifier,
                    repository = repository,
                    onOpenNote = { openedNote = it }
                )
            }
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithTag("calendar-day-" + dayKey).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("calendar-day-" + dayKey).performClick()
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithTag("calendar-note-" + note.id).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("Locked note · Tap to unlock").assertExists()
            assertTextDoesNotExist("Calendar private title")
            assertTextDoesNotExist("Calendar secret task")
            composeRule.onNodeWithTag("calendar-note-" + note.id).performClick()
            composeRule.waitForIdle()
            assertEquals("Calendar note tap must route through the guarded editor", note.id, openedNote)
        }
    }

    @Test
    fun appLevelLockHidesNavigationUntilMasterPinIsAccepted() {
        withRepository { repository, _ ->
            val manager = AndroidVaultManager(
                InstrumentationRegistry.getInstrumentation().targetContext,
                biometricAvailability = { false },
                preferencesName = "vibesync.vault.test.applock." + UUID.randomUUID()
            )
            manager.setMasterPin("6428")
            composeRule.setContent {
                val appLockState = androidx.compose.runtime.remember {
                    androidx.compose.runtime.mutableStateOf(true)
                }
                VibeSyncNavigationShell(
                    repository = repository,
                    selectedTheme = VibeTheme.PRIVACY_CLARITY,
                    onThemeSelected = {},
                    selectedLanguage = LanguageCatalog.DEFAULT_LANGUAGE_TAG,
                    onLanguageSelected = {},
                    vaultManager = manager,
                    appLocked = appLockState.value,
                    onAppUnlocked = { appLockState.value = false }
                )
            }
            composeRule.onNodeWithText("VibeSync Notes is locked").assertExists()
            assertTagDoesNotExist("navigation-shell")
            composeRule.onNodeWithTag("vault-master-pin").performTextInput("6428")
            composeRule.onNodeWithText("Unlock with PIN").performClick()
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithTag("navigation-shell").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("navigation-shell").assertExists()
        }
    }

    @Test
    fun lockedDeepLinkKeepsEditorHiddenUntilPinAndPerNoteKeyAreVerified() {
        val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "vault-guarded-editor-" + UUID.randomUUID() + ".db"
        val database = AndroidEncryptedDatabase.open(context, databaseName)
        val repository = NotesRepository(database) { System.currentTimeMillis() }
        val manager = AndroidVaultManager(
            context,
            biometricAvailability = { false },
            preferencesName = "vibesync.vault.test.ui." + UUID.randomUUID()
        )
        try {
            manager.setMasterPin("8642")
            val note = repository.createNote(
                title = "Guarded private title",
                body = "Sensitive unlocked content"
            )
            repository.updateNote(note.id) { it.copy(isLocked = true) }
            manager.ensureNoteKey(database, note.id)

            composeRule.setContent {
                VibeSyncNavigationShell(
                    repository = repository,
                    initialRoute = "vibesync://notes/" + note.id,
                    selectedTheme = VibeTheme.PRIVACY_CLARITY,
                    onThemeSelected = {},
                    selectedLanguage = LanguageCatalog.DEFAULT_LANGUAGE_TAG,
                    onLanguageSelected = {},
                    vaultDatabase = database,
                    vaultManager = manager
                )
            }
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithTag("vault-master-pin").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("Unlock locked note").assertExists()
            assertTagDoesNotExist("editor-body")
            composeRule.onNodeWithTag("vault-master-pin").performTextInput("1111")
            composeRule.onNodeWithText("Unlock with PIN").performClick()
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithText("PIN or note-key verification failed. Check the PIN and try again.")
                    .fetchSemanticsNodes().isNotEmpty()
            }
            assertTagDoesNotExist("editor-body")

            composeRule.onNodeWithTag("vault-master-pin").performTextInput("8642")
            composeRule.onNodeWithText("Unlock with PIN").performClick()
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithTag("editor-body").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("editor-body").assertExists()
        } finally {
            composeRule.runOnUiThread { composeRule.activity.setContent { } }
            composeRule.waitForIdle()
            database.close()
            context.deleteDatabase(databaseName)
        }
    }

    @Test
    fun longPressExposesEveryContextActionSelectAllCloseAndPinToggle() {
        withRepository { repository, _ ->
            val note = repository.createNote(title = "Select me")
            repository.createNote(title = "Also selectable")
            var openedNoteId: String? = null
            composeRule.setContent {
                ApplyVibeSyncTheme(VibeTheme.PRIVACY_CLARITY) {
                    NotesFeedContent(
                        modifier = Modifier,
                        repository = repository,
                        status = NoteStatus.ACTIVE,
                        databaseLoading = false,
                        databaseFailed = false,
                        selectedLanguage = LanguageCatalog.DEFAULT_LANGUAGE_TAG,
                        onOpenNote = { openedNoteId = it }
                    )
                }
            }
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithTag("feed-title-" + note.id, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            }

            // Long-pressing the card header, rather than only its empty padding, selects it.
            composeRule.onNodeWithTag("feed-title-" + note.id, useUnmergedTree = true).performTouchInput { longClick() }
            composeRule.onNodeWithTag("multiselect-count").assertExists()
            listOf(
                "multiselect-close", "multiselect-select-all",
                "bulk-archive", "bulk-trash", "bulk-color", "bulk-reminder", "bulk-more"
            ).forEach { composeRule.onNodeWithTag(it).assertExists() }
            assertTagDoesNotExist("feed-create-fab")
            assertTagDoesNotExist("feed-ad-compact-slot")

            composeRule.onNodeWithTag("multiselect-select-all").assertTextEquals("Select All")
            composeRule.onNodeWithTag("multiselect-select-all").performClick()
            composeRule.onNodeWithTag("multiselect-count").assertTextEquals("2/2")
            composeRule.onNodeWithTag("multiselect-close").performClick()
            assertTagDoesNotExist("multiselect-count")

            // A normal tap still opens a note after selection mode is closed.
            composeRule.onNodeWithTag("feed-note-" + note.id).performClick()
            assertEquals(note.id, openedNoteId)
            openedNoteId = null

            composeRule.onNodeWithTag("feed-title-" + note.id, useUnmergedTree = true).performTouchInput { longClick() }
            composeRule.onNodeWithTag("bulk-color").performClick()
            composeRule.onNodeWithTag("bulk-color-pink").performClick()
            composeRule.waitUntil(5_000) { repository.getNote(note.id)?.colorId == "pink" }

            composeRule.onNodeWithTag("feed-title-" + note.id, useUnmergedTree = true).performTouchInput { longClick() }
            composeRule.onNodeWithTag("bulk-more").performClick()
            listOf("bulk-pin", "bulk-check", "bulk-send", "bulk-duplicate", "bulk-lock")
                .forEach { composeRule.onNodeWithTag(it).assertExists() }
            composeRule.onNodeWithTag("bulk-pin").assertTextEquals("Pin")
            composeRule.onNodeWithTag("bulk-pin").performClick()
            composeRule.waitUntil(5_000) { repository.getNote(note.id)?.isPinned == true }
            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithTag("pinned-header").fetchSemanticsNodes().isNotEmpty()
            }

            composeRule.onNodeWithTag("feed-title-" + note.id, useUnmergedTree = true).performTouchInput { longClick() }
            composeRule.onNodeWithTag("bulk-more").performClick()
            composeRule.onNodeWithTag("bulk-pin").assertTextEquals("Unpin")
            composeRule.onNodeWithTag("bulk-pin").performClick()
            composeRule.waitUntil(5_000) { repository.getNote(note.id)?.isPinned == false }
        }
    }

    @Test
    fun feedChecklistCheckboxAndLongPressRemainIndependentAndUnlockUsesGuardedRoute() {
        withRepository { repository, _ ->
            val checklist = repository.createNote(type = NoteType.CHECKLIST, title = "Feed checklist")
            val item = ChecklistItem(
                id = "feed-check-${checklist.id}",
                noteId = checklist.id,
                content = "Buy milk",
                isChecked = false,
                sortOrder = 0L,
                updatedAt = checklist.createdAt
            )
            repository.upsertChecklistItem(item)
            val locked = repository.createNote(title = "Private note")
            repository.updateNote(locked.id) { it.copy(isLocked = true) }
            var openedNoteId: String? = null
            composeRule.setContent {
                ApplyVibeSyncTheme(VibeTheme.PRIVACY_CLARITY) {
                    NotesFeedContent(
                        modifier = Modifier,
                        repository = repository,
                        status = NoteStatus.ACTIVE,
                        databaseLoading = false,
                        databaseFailed = false,
                        selectedLanguage = LanguageCatalog.DEFAULT_LANGUAGE_TAG,
                        onOpenNote = { openedNoteId = it }
                    )
                }
            }
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithTag("feed-checklist-checkbox-${checklist.id}-0", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() &&
                    composeRule.onAllNodesWithTag("feed-title-" + locked.id, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            }

            composeRule.onNodeWithTag("feed-checklist-checkbox-${checklist.id}-0", useUnmergedTree = true).performClick()
            composeRule.waitUntil(5_000) {
                repository.listChecklistItems(checklist.id).single().isChecked &&
                    repository.getNote(checklist.id)?.isComplete == true
            }
            assertNull("Tapping a feed checklist checkbox must not open its card.", openedNoteId)

            composeRule.onNodeWithTag("feed-title-" + checklist.id, useUnmergedTree = true).performTouchInput { longClick() }
            composeRule.onNodeWithTag("multiselect-count").assertExists()
            composeRule.onNodeWithTag("bulk-more").performClick()
            composeRule.onNodeWithTag("bulk-lock").assertExists()
            // Send Back through the focused popup window so More closes without
            // invoking the Activity dispatcher and finishing the test Activity.
            InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithTag("bulk-lock").fetchSemanticsNodes().isEmpty()
            }
            composeRule.onNodeWithTag("multiselect-count").assertExists()
            composeRule.onNodeWithTag("multiselect-close").performClick()

            composeRule.onNodeWithTag("feed-title-" + locked.id, useUnmergedTree = true).performTouchInput { longClick() }
            composeRule.onNodeWithTag("bulk-more").performClick()
            composeRule.onNodeWithTag("bulk-unlock").assertExists()
            composeRule.onNodeWithTag("bulk-unlock").performClick()
            assertEquals("Unlock must route through the existing guarded editor flow.", locked.id, openedNoteId)
            assertTrue("The feed must not clear the Vault lock itself.", repository.getNote(locked.id)?.isLocked == true)
        }
    }

    @Test
    fun archiveAndTrashDestinationsAreRepositoryBackedAndRequireEmptyConfirmation() {
        withRepository { repository, _ ->
            val archived = repository.createNote(title = "Archived here")
            val restoreNote = repository.createNote(title = "Restore this")
            val permanentlyDelete = repository.createNote(title = "Delete this")
            repository.setStatus(archived.id, NoteStatus.ARCHIVED)
            repository.setStatus(restoreNote.id, NoteStatus.TRASH)
            repository.setStatus(permanentlyDelete.id, NoteStatus.TRASH)

            composeRule.setContent {
                VibeSyncNavigationShell(
                    repository = repository,
                    selectedTheme = VibeTheme.PRIVACY_CLARITY,
                    onThemeSelected = {},
                    selectedLanguage = LanguageCatalog.DEFAULT_LANGUAGE_TAG,
                    onLanguageSelected = {}
                )
            }

            openDrawerDestination("archive")
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithTag("unarchive-" + archived.id).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("Archived here").assertExists()
            composeRule.onNodeWithTag("unarchive-" + archived.id).performClick()
            composeRule.waitUntil(5_000) { repository.getNote(archived.id)?.status == NoteStatus.ACTIVE }
            assertEquals(NoteStatus.ACTIVE, repository.getNote(archived.id)?.status)

            composeRule.onNodeWithTag("secondary-screen-back").performClick()
            openDrawerDestination("trash")
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithTag("restore-" + restoreNote.id).fetchSemanticsNodes().isNotEmpty()
            }
            assertEquals(2, composeRule.onAllNodesWithText("30 days left").fetchSemanticsNodes().size)
            composeRule.onNodeWithTag("restore-" + restoreNote.id).performClick()
            composeRule.waitUntil(5_000) { repository.getNote(restoreNote.id)?.status == NoteStatus.ACTIVE }
            assertEquals(NoteStatus.ACTIVE, repository.getNote(restoreNote.id)?.status)

            composeRule.onNodeWithTag("empty-trash").performClick()
            composeRule.onNodeWithText("Empty Trash?").assertExists()
            assertNotNull(repository.getNote(permanentlyDelete.id))
            composeRule.onNodeWithText("Cancel").performClick()
            assertNotNull(repository.getNote(permanentlyDelete.id))

            composeRule.onNodeWithTag("empty-trash").performClick()
            composeRule.onNodeWithTag("confirm-empty-trash").performClick()
            composeRule.waitUntil(5_000) { repository.getNote(permanentlyDelete.id) == null }
            assertNull(repository.getNote(permanentlyDelete.id))
        }
    }


    @Test
    fun minimalistFeedHasToggleableSearchFourViewsSortAndFabPicker() {
        withRepository { repository, _ ->
            repository.createNote(title = "Design search marker", body = "local-first search")
            composeRule.setContent {
                ApplyVibeSyncTheme(VibeTheme.PRIVACY_CLARITY) {
                    NotesFeedContent(
                        modifier = Modifier,
                        repository = repository,
                        status = NoteStatus.ACTIVE,
                        databaseLoading = false,
                        databaseFailed = false,
                        selectedLanguage = LanguageCatalog.DEFAULT_LANGUAGE_TAG,
                        onOpenNote = {}
                    )
                }
            }
            composeRule.onNodeWithText("VibeSync Notes").assertExists()
            composeRule.onNodeWithTag("sort-menu").assertExists()
            assertTagDoesNotExist("feed-search")
            composeRule.onNodeWithTag("toggle-feed-search").performClick()
            composeRule.onNodeWithTag("feed-search").assertExists()
            composeRule.onNodeWithTag("feed-search").performTextInput("search marker")
            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithText("Design search marker", substring = true).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("dismiss-feed-search").performClick()
            assertTagDoesNotExist("feed-search")

            composeRule.onNodeWithTag("view-color-options").performClick()
            composeRule.onNodeWithTag("feed-view-list").performClick()
            composeRule.onNodeWithTag("notes-feed-list").assertExists()
            composeRule.onNodeWithTag("view-color-options").performClick()
            composeRule.onNodeWithTag("feed-view-details").performClick()
            composeRule.onNodeWithTag("feed-detailed-list").assertExists()
            composeRule.onNodeWithTag("view-color-options").performClick()
            composeRule.onNodeWithTag("feed-view-grid").performClick()
            composeRule.onNodeWithTag("feed-sticky-grid").assertExists()
            composeRule.onNodeWithTag("view-color-options").performClick()
            composeRule.onNodeWithTag("feed-view-large-grid").performClick()
            composeRule.onNodeWithTag("feed-large-grid").assertExists()

            composeRule.onNodeWithTag("sort-menu").performClick()
            listOf("color", "modified_date", "created_date", "alphabetical", "next_reminder").forEach { option ->
                composeRule.onNodeWithTag("sort-option-" + option).assertExists()
            }
            composeRule.onNodeWithTag("sort-option-next_reminder").performClick()
            composeRule.onNodeWithTag("sort-menu").assertExists()

            composeRule.onNodeWithTag("feed-create-fab").performClick()
            composeRule.onNodeWithTag("create-text-note").assertExists()
            composeRule.onNodeWithTag("create-checklist-note").assertExists()
            composeRule.onNodeWithTag("quick-voice-note").assertExists()
            composeRule.onNodeWithText("Cancel").performClick()
        }
    }



    @Test
    fun multiSelectMoreMenuDuplicatesChecksAndAllowsVaultLockWithoutPurchase() {
        val targetContext = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        // lockSelected provisions the per-note key in AndroidNotesContainer's database.
        // Use that same application-scoped repository here, just as the real feed does.
        val store = AndroidNotesContainer.get(targetContext.applicationContext)
        val repository = store.repository
        val vaultManager = AndroidVaultManager(targetContext)
        if (!vaultManager.hasMasterPin()) vaultManager.setMasterPin("6428")

        val checklistTitle = "Actions checklist " + UUID.randomUUID().toString().take(8)
        val checklist = repository.createNote(type = NoteType.CHECKLIST, title = checklistTitle)
        val checklistItemId = UUID.randomUUID().toString()
        var duplicateId: String? = null
        var openedNoteId: String? = null
        try {
            repository.upsertChecklistItem(
                ChecklistItem(checklistItemId, checklist.id, "Finish draft", false, 0L, 1_000L)
            )
            composeRule.setContent {
                ApplyVibeSyncTheme(VibeTheme.PRIVACY_CLARITY) {
                    NotesFeedContent(
                        modifier = Modifier,
                        repository = repository,
                        status = NoteStatus.ACTIVE,
                        databaseLoading = false,
                        databaseFailed = false,
                        selectedLanguage = LanguageCatalog.DEFAULT_LANGUAGE_TAG,
                        onOpenNote = { openedNoteId = it },
                        isPremium = false
                    )
                }
            }
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithTag("feed-note-" + checklist.id).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("feed-note-" + checklist.id).performTouchInput { longClick() }
            listOf(
                "bulk-archive-icon", "bulk-trash-icon", "bulk-color-icon",
                "bulk-reminder-icon", "bulk-more-icon"
            ).forEach { iconTag ->
                composeRule.onNodeWithTag(iconTag, useUnmergedTree = true).assertExists()
            }
            listOf("Archive", "Delete", "Color", "Reminder", "More options").forEach { label ->
                composeRule.onNodeWithText(label).assertExists()
            }
            listOf("bulk-archive", "bulk-trash", "bulk-color", "bulk-reminder", "bulk-more")
                .forEach { composeRule.onNodeWithTag(it).assertExists() }
            composeRule.onNodeWithTag("bulk-more").performClick()
            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithTag("bulk-check").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("bulk-duplicate").assertExists()
            composeRule.onNodeWithTag("bulk-send").assertExists()
            listOf("bulk-pin-icon", "bulk-check-icon", "bulk-duplicate-icon", "bulk-send-icon", "bulk-lock-icon")
                .forEach { iconTag ->
                    composeRule.onNodeWithTag(iconTag, useUnmergedTree = true).assertExists()
                }
            composeRule.onNodeWithTag("bulk-check").performClick()
            composeRule.waitUntil(5_000) {
                repository.getNote(checklist.id)?.isComplete == true
            }
            assertTrue(repository.listChecklistItems(checklist.id).all { it.isChecked })

            composeRule.onNodeWithTag("feed-note-" + checklist.id).performTouchInput { longClick() }
            composeRule.onNodeWithTag("bulk-more").performClick()
            composeRule.onNodeWithTag("bulk-duplicate").performClick()
            composeRule.waitUntil(5_000) {
                val copy = repository.listFeed(FeedQuery()).all
                    .firstOrNull { it.note.id != checklist.id && it.note.title == "Copy of $checklistTitle" }?.note
                if (copy != null) duplicateId = copy.id
                copy != null && repository.listChecklistItems(copy.id).size == 1
            }
            val duplicate = repository.getNote(checkNotNull(duplicateId)) ?: error("Duplicated checklist was not persisted.")
            val duplicatedItems = repository.listChecklistItems(duplicate.id)
            assertEquals(NoteType.CHECKLIST, duplicate.type)
            assertEquals("Copy of $checklistTitle", duplicate.title)
            assertEquals(listOf("Finish draft"), duplicatedItems.map { it.content })
            assertTrue("Duplicating a checklist must preserve the source's checked state.", duplicatedItems.single().isChecked)

            composeRule.onNodeWithTag("feed-note-" + checklist.id).performTouchInput { longClick() }
            composeRule.onNodeWithTag("bulk-more").performClick()
            composeRule.onNodeWithTag("bulk-lock").performClick()
            composeRule.waitUntil(5_000) {
                repository.getNote(checklist.id)?.isLocked == true &&
                    vaultManager.hasNoteKeyRow(store.database, checklist.id)
            }
            assertTrue("Vault lock creation is available without an in-app purchase.", repository.getNote(checklist.id)?.isLocked == true)
            assertTrue("Locking a note must persist its Keystore key binding in the same SQLCipher database.",
                vaultManager.hasNoteKeyRow(store.database, checklist.id))
            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithTag("feed-note-" + checklist.id).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("feed-note-" + checklist.id).performTouchInput { longClick() }
            composeRule.onNodeWithTag("bulk-more").performClick()
            composeRule.onNodeWithTag("bulk-unlock-icon", useUnmergedTree = true).assertExists()
            composeRule.onNodeWithTag("bulk-unlock").performClick()
            assertEquals("Unlock must hand the selected locked note to the guarded editor route.", checklist.id, openedNoteId)
        } finally {
            val generatedNotes = repository.listFeed(FeedQuery()).all
                .map { it.note }
                .filter { it.id == checklist.id || it.title == "Copy of $checklistTitle" }
            (generatedNotes.map { it.id } + listOf(checklist.id) + listOfNotNull(duplicateId))
                .distinct()
                .forEach { noteId ->
                    runCatching { vaultManager.deleteNoteKey(store.database, noteId) }
                    runCatching { repository.deleteNote(noteId) }
                }
        }
    }


    @Test
    fun homeFeedShowsExactlyOneBannerPlacementWhenAdsAreReady() {
        withRepository { repository, _ ->
            composeRule.setContent {
                ApplyVibeSyncTheme(VibeTheme.PRIVACY_CLARITY) {
                    NotesFeedContent(
                        modifier = Modifier,
                        repository = repository,
                        status = NoteStatus.ACTIVE,
                        databaseLoading = false,
                        databaseFailed = false,
                        selectedLanguage = LanguageCatalog.DEFAULT_LANGUAGE_TAG,
                        onOpenNote = {},
                        isPremium = false,
                        adsReady = true,
                        feedBannerContent = {
                            androidx.compose.foundation.layout.Box(Modifier.testTag("feed-ad-banner"))
                        }
                    )
                }
            }
            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithTag("feed-ad-banner").fetchSemanticsNodes().isNotEmpty()
            }
            assertEquals(
                "Only one Home Feed banner placement should be rendered.",
                1,
                composeRule.onAllNodesWithTag("feed-ad-banner").fetchSemanticsNodes().size
            )
        }
    }

    @Test
    fun notesFeedHeaderFilterStripAndDesignedEmptyStateKeepBothQuickCreateFlows() {
        withRepository { repository, _ ->
            var openedNoteId: String? = null
            composeRule.setContent {
                ApplyVibeSyncTheme(VibeTheme.PRIVACY_CLARITY) {
                    NotesFeedContent(
                        modifier = Modifier,
                        repository = repository,
                        status = NoteStatus.ACTIVE,
                        databaseLoading = false,
                        databaseFailed = false,
                        selectedLanguage = LanguageCatalog.DEFAULT_LANGUAGE_TAG,
                        onOpenNote = { openedNoteId = it }
                    )
                }
            }

            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithTag("feed-empty").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("feed-top-bar").assertExists()
            composeRule.onNodeWithTag("feed-top-divider").assertExists()
            composeRule.onNodeWithText("VibeSync Notes").assertExists()
            composeRule.onNodeWithTag("open-navigation-drawer").assertExists()
            composeRule.onNodeWithTag("toggle-feed-search").assertExists()
            composeRule.onNodeWithTag("view-color-options").assertExists()
            assertTrue(
                "The Main Feed must not expose its non-functional overflow action.",
                composeRule.onAllNodesWithTag("feed-overflow").fetchSemanticsNodes().isEmpty()
            )

            composeRule.onNodeWithTag("feed-filter-strip").assertExists()
            composeRule.onNodeWithTag("sort-menu").assertExists()
            composeRule.onNodeWithText("Sort by modified time").assertExists()
            composeRule.onNodeWithTag("feed-filter-separator").assertExists()
            composeRule.onNodeWithText("#tag").assertExists()
            composeRule.onNodeWithText("Details · 0").assertExists()

            composeRule.onNodeWithText("Your local notes will appear here.").assertExists()
            assertTextDoesNotExist("Create a text note or checklist, or import existing notes from Backup & Vault.")
            composeRule.onNodeWithText("New text note").assertExists()
            composeRule.onNodeWithText("New checklist").assertExists()
            composeRule.onNodeWithTag("empty-create-text-note").assertExists()
            composeRule.onNodeWithTag("empty-create-checklist").assertExists()

            val textButtonRight = composeRule.onNodeWithTag("empty-create-text-note")
                .fetchSemanticsNode().boundsInRoot.right
            val checklistButtonLeft = composeRule.onNodeWithTag("empty-create-checklist")
                .fetchSemanticsNode().boundsInRoot.left
            assertTrue("Empty-state create buttons must be side-by-side.", textButtonRight <= checklistButtonLeft)

            composeRule.onNodeWithTag("empty-create-text-note").performClick()
            composeRule.waitUntil(5_000) { openedNoteId != null }
            val textNoteId = openedNoteId!!
            assertEquals(NoteType.TEXT, repository.getNote(textNoteId)?.type)
            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithTag("feed-note-$textNoteId").fetchSemanticsNodes().isNotEmpty()
            }

            repository.setStatus(textNoteId, NoteStatus.TRASH)
            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithTag("feed-empty").fetchSemanticsNodes().isNotEmpty()
            }

            openedNoteId = null
            composeRule.onNodeWithTag("empty-create-checklist").performClick()
            composeRule.waitUntil(5_000) { openedNoteId != null }
            val checklistId = openedNoteId!!
            assertEquals(NoteType.CHECKLIST, repository.getNote(checklistId)?.type)
        }
    }

    private fun openDrawerDestination(route: String) {
        composeRule.onNodeWithTag("open-navigation-drawer").performClick()
        composeRule.onNodeWithTag("drawer-destination-" + route).performClick()
    }

    private data class MutableClock(var value: Long)

    private inline fun withRepository(block: (NotesRepository, MutableClock) -> Unit) {
        val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "feed-workflow-" + UUID.randomUUID() + ".db"
        val database = AndroidEncryptedDatabase.open(context, databaseName)
        val clock = MutableClock(1_000_000L)
        try {
            val repository = NotesRepository(database) { clock.value }
            block(repository, clock)
        } finally {
            var contentCleared = false
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                // ActivityScenario may already have destroyed the Activity after a
                // test failure or system navigation. Only clear a live, resumed host.
                val liveActivity = ActivityLifecycleMonitorRegistry.getInstance()
                    .getActivitiesInStage(Stage.RESUMED)
                    .filterIsInstance<ComponentActivity>()
                    .firstOrNull { !it.isFinishing && !it.isDestroyed }
                if (liveActivity != null) {
                    liveActivity.setContent { }
                    contentCleared = true
                }
            }
            if (contentCleared) composeRule.waitForIdle()
            database.close()
            context.deleteDatabase(databaseName)
        }
    }
}
