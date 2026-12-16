package com.vibesync.android

import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.vibesync.shared.data.AndroidEncryptedDatabase
import com.vibesync.shared.data.ChecklistItem
import com.vibesync.shared.data.LocalReminder
import com.vibesync.shared.data.NoteType
import com.vibesync.shared.data.NotesRepository
import com.vibesync.shared.data.ReminderType
import com.vibesync.shared.data.SqlValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.KeyStore
import org.junit.Assert.assertThrows

@RunWith(AndroidJUnit4::class)
class EncryptedRepositoryTest {
    @Test
    fun persistentCrudFtsCascadeAndEncryptionAtRest() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "step2-repository-${System.currentTimeMillis()}.db"
        val file = context.getDatabasePath(databaseName)
        file.delete()

        // Create the schema once, then measure a cold reopen of an existing encrypted store.
        AndroidEncryptedDatabase.open(context, databaseName).close()
        val startedAt = SystemClock.elapsedRealtime()
        var database = AndroidEncryptedDatabase.open(context, databaseName)
        val repository = NotesRepository(database) { System.currentTimeMillis() }
        try {
            assertTrue("SQLCipher cipher_version must be available", database.cipherVersion().isNotBlank())
            repository.listNotes()
            val coldBootQueryMs = SystemClock.elapsedRealtime() - startedAt
            println("ANDROID_COLD_BOOT_QUERY_MS=$coldBootQueryMs")
            assertTrue("Cold SQLCipher open + first query must stay below 300 ms", coldBootQueryMs < 300L)

            val note = repository.createNote(NoteType.CHECKLIST, "Private grocery", "Sensitive note phrase")
            repository.upsertChecklistItem(
                ChecklistItem("item-test", note.id, "Fresh basil", false, 0, System.currentTimeMillis())
            )
            repository.upsertReminder(
                LocalReminder("reminder-test", note.id, 9_999L, ReminderType.PIN)
            )
            val tag = repository.upsertTag("Shopping")
            repository.addTagToNote(note.id, tag.tagId)
            repository.saveRevision(note.id, "private revision".toByteArray())

            assertEquals(1, repository.search("basil").size)
            assertTrue(repository.search("basil").single().snippet.contains("<mark>basil</mark>"))
            assertEquals("Fresh basil", repository.listChecklistItems(note.id).single().content)
            assertEquals(1, repository.listReminders(note.id).size)
            assertEquals(1, repository.listTags(note.id).size)
            assertEquals(1, repository.listRevisions(note.id).size)

            database.close()
            val encryptedFiles = listOf(
                file,
                File(file.path + "-wal"),
                File(file.path + "-shm")
            ).filter { it.exists() }.flatMap { it.readBytes().asList() }.toByteArray()
            assertFalse(
                "Encrypted database must not have the plaintext SQLite header",
                file.readBytes().copyOfRange(0, 15).contentEquals("SQLite format 3".toByteArray())
            )
            val onDiskText = encryptedFiles.toString(Charsets.ISO_8859_1)
            assertFalse("Note body must not appear in database or WAL bytes", onDiskText.contains("Sensitive note phrase"))
            assertFalse("Checklist text must not appear in database or WAL bytes", onDiskText.contains("Fresh basil"))

            database = AndroidEncryptedDatabase.open(context, databaseName)
            val reopenedRepository = NotesRepository(database) { System.currentTimeMillis() }
            assertEquals("Private grocery", reopenedRepository.getNote(note.id)?.title)
            assertEquals(1, reopenedRepository.search("basil").size)
            reopenedRepository.deleteNote(note.id)
            assertTrue(reopenedRepository.listChecklistItems(note.id).isEmpty())
            assertTrue(reopenedRepository.listReminders(note.id).isEmpty())
            assertEquals(0L, database.query(
                "SELECT COUNT(*) AS count FROM local_revisions WHERE note_id = ?",
                listOf(SqlValue.Text(note.id))
            ).single().long("count"))
            assertEquals(0L, database.query(
                "SELECT COUNT(*) AS count FROM note_tags WHERE note_id = ?",
                listOf(SqlValue.Text(note.id))
            ).single().long("count"))

            // Existing encrypted files must fail closed if the wrapped key record is missing
            // or inconsistent. Restore the original preference after each negative check.
            database.close()
            val preferences = context.getSharedPreferences(
                "vibesync.protected.database.key",
                android.content.Context.MODE_PRIVATE
            )
            val originalWrappedKey = preferences.getString("wrapped_key", null)
                ?: error("Expected a wrapped database key after initial open")
            assertThrows(IllegalStateException::class.java) {
                preferences.edit().remove("wrapped_key").commit()
                AndroidEncryptedDatabase.open(context, databaseName)
            }
            assertTrue("Existing Android Keystore alias must not be replaced", KeyStore.getInstance("AndroidKeyStore").run {
                load(null)
                containsAlias("vibesync.database.wrap.v1")
            })
            assertFalse(
                "Fail-closed database must remain encrypted",
                file.readBytes().copyOfRange(0, 15).contentEquals("SQLite format 3".toByteArray())
            )
            preferences.edit().putString("wrapped_key", originalWrappedKey).commit()
            assertThrows(IllegalStateException::class.java) {
                preferences.edit().putString("wrapped_key", "invalid-wrapped-key").commit()
                AndroidEncryptedDatabase.open(context, databaseName)
            }
            preferences.edit().putString("wrapped_key", originalWrappedKey).commit()
        } finally {
            runCatching { database.close() }
            file.delete()
            File(file.path + "-wal").delete()
            File(file.path + "-shm").delete()
        }
    }
}
