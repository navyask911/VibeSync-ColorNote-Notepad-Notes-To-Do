package com.vibesync.shared.data

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NotesRepositoryTest {
    @Test
    fun notesChecklistRemindersTagsRelationsRevisionsAndFtsHaveCrudCoverage() = runTest {
        val database = TestSqlDatabase()
        try {
            NotesSchema.migrate(database)
            var clock = 100L
            val repository = NotesRepository(database) { clock++ }

            val observed = async(start = CoroutineStart.UNDISPATCHED) {
                repository.observeNotes().take(2).toList()
            }

            val note = repository.createNote(
                type = NoteType.CHECKLIST,
                title = "Café planning",
                body = "Discuss the itinerary"
            )
            assertEquals(note.id, repository.getNote(note.id)?.id)
            val updated = repository.updateNote(note.id) {
                it.copy(title = "Café planning updated", body = "Discuss a revised itinerary")
            }
            assertEquals("Café planning updated", updated.title)
            assertEquals(1, repository.listNotes(NoteStatus.ACTIVE).size)
            assertEquals(2, observed.await().size)

            val item = ChecklistItem(
                id = "item-1", noteId = note.id, content = "Buy green tea",
                isChecked = false, sortOrder = 0, updatedAt = clock
            )
            repository.upsertChecklistItem(item)
            assertEquals("Buy green tea", repository.listChecklistItems(note.id).single().content)
            repository.upsertChecklistItem(item.copy(content = "Buy green tea and basil", isChecked = true))
            assertEquals("Buy green tea and basil", repository.listChecklistItems(note.id).single().content)
            assertTrue(repository.search("basil").single().snippet.contains("<mark>basil</mark>"))

            // Diacritic-insensitive title indexing and Unicode/punctuation body search.
            assertTrue(repository.search("cafe").isNotEmpty())
            assertTrue(repository.search("revised itinerary").isNotEmpty())

            val reminder = LocalReminder(
                id = "reminder-1", noteId = note.id, triggerAt = 500L,
                reminderType = ReminderType.ALARM, rrule = "FREQ=DAILY", isActive = true
            )
            repository.upsertReminder(reminder)
            assertEquals(reminder, repository.listReminders(note.id).single())
            val updatedReminder = reminder.copy(triggerAt = 700L, reminderType = ReminderType.PIN, isActive = false)
            repository.upsertReminder(updatedReminder)
            assertEquals(updatedReminder, repository.listReminders(note.id).single())
            repository.deleteReminder(reminder.id)
            assertTrue(repository.listReminders(note.id).isEmpty())

            val tag = repository.upsertTag("Personal")
            repository.addTagToNote(note.id, tag.tagId)
            assertEquals(tag, repository.listTags(note.id).single())
            assertTrue(repository.listAllTags().contains(tag))
            repository.removeTagFromNote(note.id, tag.tagId)
            assertTrue(repository.listTags(note.id).isEmpty())

            repository.addTagToNote(note.id, tag.tagId)
            repository.deleteTag(tag.tagId)
            assertTrue(repository.listAllTags().none { it.tagId == tag.tagId })
            assertTrue(repository.listTags(note.id).isEmpty())

            val retainedTag = repository.upsertTag("Retained")
            repository.addTagToNote(note.id, retainedTag.tagId)

            val revision = repository.saveRevision(note.id, "snapshot-v1".encodeToByteArray())
            assertEquals("snapshot-v1", repository.listRevisions(note.id).single().snapshot.decodeToString())
            repository.deleteRevision(revision.revisionId)
            assertTrue(repository.listRevisions(note.id).isEmpty())

            repository.deleteChecklistItem(item.id)
            assertTrue(repository.listChecklistItems(note.id).isEmpty())
            assertTrue(repository.search("basil").isEmpty())

            // Restore child rows and verify permanent parent deletion cascades all declared FKs.
            repository.upsertChecklistItem(item)
            repository.upsertReminder(reminder)
            repository.addTagToNote(note.id, retainedTag.tagId)
            repository.saveRevision(note.id, "snapshot-v2".encodeToByteArray())
            repository.deleteNote(note.id)
            assertNull(repository.getNote(note.id))
            assertEquals(0L, count(database, "checklist_items", "note_id", note.id))
            assertEquals(0L, count(database, "reminders", "note_id", note.id))
            assertEquals(0L, count(database, "note_tags", "note_id", note.id))
            assertEquals(0L, count(database, "local_revisions", "note_id", note.id))
            assertTrue(repository.search("Café").isEmpty())
            assertTrue(repository.listAllTags().any { it.tagId == retainedTag.tagId })
        } finally {
            database.close()
        }
    }

    @Test
    fun autosaveSnapshotWritesNoteChecklistAndFtsAsOneUnit() {
        val database = TestSqlDatabase()
        try {
            NotesSchema.migrate(database)
            val repository = NotesRepository(database) { 1_000L }
            val snapshot = EditorSnapshot(
                noteId = "editor-note",
                type = NoteType.CHECKLIST,
                title = "Editor",
                body = "Local draft",
                colorId = "blue",
                isPinned = false,
                isLocked = false,
                items = listOf(
                    ChecklistItem("a", "editor-note", "First task", false, 0, 1),
                    ChecklistItem("b", "editor-note", "Second task", true, 1, 1)
                )
            )
            repository.saveEditorSnapshot(snapshot)
            assertEquals(2, repository.listChecklistItems("editor-note").size)
            assertTrue(repository.search("Second").single().snippet.contains("<mark>Second</mark>"))
            assertEquals("Local draft", repository.getNote("editor-note")?.body)
        } finally {
            database.close()
        }
    }

    @Test
    fun trashStateIsSoftDeleteAndCanBeRestored() {
        val database = TestSqlDatabase()
        try {
            NotesSchema.migrate(database)
            val repository = NotesRepository(database) { 42L }
            val note = repository.createNote()
            repository.setStatus(note.id, NoteStatus.TRASH)
            assertEquals(NoteStatus.TRASH, repository.getNote(note.id)?.status)
            assertNotNull(repository.getNote(note.id)?.deletedAt)
            repository.setStatus(note.id, NoteStatus.ACTIVE)
            assertNull(repository.getNote(note.id)?.deletedAt)
            assertTrue(repository.listNotes(NoteStatus.ACTIVE).isNotEmpty())
        } finally {
            database.close()
        }
    }

    private fun count(database: SqlDatabase, table: String, column: String, value: String): Long =
        database.query(
            "SELECT COUNT(*) AS count FROM $table WHERE $column = ?",
            listOf(SqlValue.Text(value))
        ).single().long("count")
}
