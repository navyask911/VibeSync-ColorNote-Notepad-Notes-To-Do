package com.vibesync.shared.editor

import com.vibesync.shared.data.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class EditorPersistenceTest {
    @Test
    fun schemaV1MigratesCompletionFlagWithoutPlaintextDatabaseFallback() {
        val database = TestSqlDatabase()
        try {
            database.execute("CREATE TABLE notes(id TEXT PRIMARY KEY NOT NULL)")
            database.execute("PRAGMA user_version = 1")
            NotesSchema.migrate(database)
            val columns = database.query("PRAGMA table_info(notes)").map { it.text("name") }
            assertTrue("is_complete" in columns)
            assertTrue("body_format" in columns)
            assertEquals(3L, database.query("PRAGMA user_version").single().long("user_version"))
        } finally {
            database.close()
        }
    }

    @Test
    fun checklistCompletionIsPersistedWithTheEditorSnapshot() {
        val database = TestSqlDatabase()
        try {
            NotesSchema.migrate(database)
            val repository = NotesRepository(database) { 10L }
            val snapshot = EditorSnapshot(
                noteId = "complete-note",
                type = NoteType.CHECKLIST,
                title = "Shopping",
                body = "",
                colorId = "blue",
                isPinned = false,
                isLocked = false,
                items = listOf(
                    ChecklistItem("one", "complete-note", "Milk", true, 0, 10),
                    ChecklistItem("two", "complete-note", "Tea", true, 1, 10)
                ),
                isComplete = true,
                bodyFormat = "bihu"
            )
            repository.saveEditorSnapshot(snapshot)
            val persisted = repository.getNote("complete-note")
            assertNotNull(persisted)
            assertTrue(persisted.isComplete)
            assertEquals("bihu", persisted.bodyFormat)
        } finally {
            database.close()
        }
    }
}
