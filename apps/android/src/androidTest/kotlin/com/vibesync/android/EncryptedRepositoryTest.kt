package com.vibesync.android

import android.os.SystemClock
import android.util.Log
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
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.KeyStore

@RunWith(AndroidJUnit4::class)
class EncryptedRepositoryTest {
    @Test
    fun coldExistingDatabaseReopenAndFirstQueryUnder300Ms() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "step2-latency-${System.currentTimeMillis()}.db"
        val file = context.getDatabasePath(databaseName)
        file.delete()

        AndroidEncryptedDatabase.open(context, databaseName).close()
        // The inclusive interval covers Keystore access, SQLCipher open/keying,
        // cipher verification, foreign-key setup, migration, and the first repository query.
        val openAndQueryStartedAt = SystemClock.elapsedRealtimeNanos()
        val database = AndroidEncryptedDatabase.open(context, databaseName)
        try {
            // open() already verifies cipher_version; avoid adding a separate PRAGMA query
            // to the measured interval.
            val queryStartedAt = SystemClock.elapsedRealtimeNanos()
            NotesRepository(database) { System.currentTimeMillis() }.listNotes()
            val measuredAt = SystemClock.elapsedRealtimeNanos()
            val queryOnlyNs = measuredAt - queryStartedAt
            val openAndQueryNs = measuredAt - openAndQueryStartedAt
            println("ANDROID_COLD_BOOT_QUERY_ONLY_NS=$queryOnlyNs")
            println("ANDROID_COLD_BOOT_QUERY_ONLY_MS=${queryOnlyNs.toDouble() / 1_000_000.0}")
            println("ANDROID_COLD_BOOT_OPEN_AND_QUERY_NS=$openAndQueryNs")
            println("ANDROID_COLD_BOOT_OPEN_AND_QUERY_MS=${openAndQueryNs.toDouble() / 1_000_000.0}")
            Log.i("VibeSyncLatency", "ANDROID_COLD_BOOT_QUERY_ONLY_NS=$queryOnlyNs")
            Log.i("VibeSyncLatency", "ANDROID_COLD_BOOT_QUERY_ONLY_MS=${queryOnlyNs.toDouble() / 1_000_000.0}")
            Log.i("VibeSyncLatency", "ANDROID_COLD_BOOT_OPEN_AND_QUERY_NS=$openAndQueryNs")
            Log.i("VibeSyncLatency", "ANDROID_COLD_BOOT_OPEN_AND_QUERY_MS=${openAndQueryNs.toDouble() / 1_000_000.0}")
            assertTrue(
                "First repository query after SQLCipher open must stay below 300 ms; measured $queryOnlyNs ns",
                queryOnlyNs < 300_000_000L
            )
            assertTrue(
                "Cold SQLCipher database open/init + first query must stay below 300 ms; measured $openAndQueryNs ns",
                openAndQueryNs < 300_000_000L
            )
        } finally {
            database.close()
            file.delete()
            File(file.path + "-wal").delete()
            File(file.path + "-shm").delete()
        }
    }

    @Test
    fun persistentCrudFtsCascadeAndEncryptionAtRest() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "step2-repository-${System.currentTimeMillis()}.db"
        val file = context.getDatabasePath(databaseName)
        file.delete()

        var database = AndroidEncryptedDatabase.open(context, databaseName)
        val repository = NotesRepository(database) { System.currentTimeMillis() }
        try {
            assertTrue("SQLCipher cipher_version must be available", database.cipherVersion().isNotBlank())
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
        } finally {
            runCatching { database.close() }
            file.delete()
            File(file.path + "-wal").delete()
            File(file.path + "-shm").delete()
        }
    }

    @Test
    fun existingEncryptedDatabaseFailsClosedWhenWrappedKeyIsMissingOrMalformed() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "step2-fail-closed-${System.currentTimeMillis()}.db"
        val file = context.getDatabasePath(databaseName)
        file.delete()

        AndroidEncryptedDatabase.open(context, databaseName).close()
        val preferences = context.getSharedPreferences(
            "vibesync.protected.database.key",
            android.content.Context.MODE_PRIVATE
        )
        val originalWrappedKey = preferences.getString("wrapped_key", null)
            ?: error("Expected a wrapped database key after initial open")

        try {
            assertTrue(preferences.edit().remove("wrapped_key").commit())
            assertThrows(IllegalStateException::class.java) {
                AndroidEncryptedDatabase.open(context, databaseName).close()
            }
            assertTrue("Existing Android Keystore alias must not be replaced", KeyStore.getInstance("AndroidKeyStore").run {
                load(null)
                containsAlias("vibesync.database.wrap.v1")
            })
            assertFalse(
                "Fail-closed database must remain encrypted",
                file.readBytes().copyOfRange(0, 15).contentEquals("SQLite format 3".toByteArray())
            )

            assertTrue(preferences.edit().putString("wrapped_key", "AA==").commit())
            assertThrows(IllegalStateException::class.java) {
                AndroidEncryptedDatabase.open(context, databaseName).close()
            }
            assertFalse(
                "Malformed protected key must not trigger plaintext persistence",
                file.readBytes().copyOfRange(0, 15).contentEquals("SQLite format 3".toByteArray())
            )
        } finally {
            preferences.edit().putString("wrapped_key", originalWrappedKey).commit()
            file.delete()
            File(file.path + "-wal").delete()
            File(file.path + "-shm").delete()
        }
    }
}
