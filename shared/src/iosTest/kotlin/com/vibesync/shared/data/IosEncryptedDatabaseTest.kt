package com.vibesync.shared.data

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSProcessInfo
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith

@OptIn(ExperimentalForeignApi::class)
class IosEncryptedDatabaseTest {
    @Test
    fun coldExistingDatabaseReopenAndFirstQueryUnder300Ms() {
        val databaseName = "vibesync-ios-latency-${Random.Default.nextLong()}.db"
        IosEncryptedDatabase.open(databaseName).close()

        // The inclusive interval covers Keychain retrieval, SQLCipher open/keying,
        // cipher verification, foreign-key setup, migration, and the first repository query.
        val openAndQueryStartedAt = uptimeNanos()
        val database = IosEncryptedDatabase.open(databaseName)
        try {
            // open() already verifies cipher_version; avoid adding a separate PRAGMA query
            // to the measured interval.
            val queryStartedAt = uptimeNanos()
            NotesRepository(database) { uptimeNanos() / 1_000_000L }.listNotes()
            val measuredAt = uptimeNanos()
            val queryOnlyNs = measuredAt - queryStartedAt
            val openAndQueryNs = measuredAt - openAndQueryStartedAt
            println("IOS_COLD_BOOT_QUERY_ONLY_NS=$queryOnlyNs")
            println("IOS_COLD_BOOT_QUERY_ONLY_MS=${queryOnlyNs.toDouble() / 1_000_000.0}")
            println("IOS_COLD_BOOT_OPEN_AND_QUERY_NS=$openAndQueryNs")
            println("IOS_COLD_BOOT_OPEN_AND_QUERY_MS=${openAndQueryNs.toDouble() / 1_000_000.0}")
            assertTrue(
                queryOnlyNs < 300_000_000L,
                "iOS first repository query after SQLCipher open must be below 300 ms; measured $queryOnlyNs ns"
            )
            assertTrue(
                openAndQueryNs < 300_000_000L,
                "iOS SQLCipher open/init + first query must be below 300 ms; measured $openAndQueryNs ns"
            )
        } finally {
            database.close()
        }
    }

    private fun uptimeNanos(): Long =
        (NSProcessInfo.processInfo.systemUptime * 1_000_000_000.0).toLong()

    @Test
    fun keychainBackedSqlcipherDatabasePersistsAndSearchesEncryptedData() {
        val databaseName = "vibesync-ios-step2-${Random.Default.nextLong()}.db"
        val database = IosEncryptedDatabase.open(databaseName)
        val repository = NotesRepository(database) {
            (NSProcessInfo.processInfo.systemUptime * 1000.0).toLong()
        }
        var noteId = ""
        try {
            assertTrue(database.cipherVersion().isNotBlank())
            val note = repository.createNote(
                type = NoteType.CHECKLIST,
                title = "iOS private list",
                body = "Confidential content"
            )
            noteId = note.id
            repository.upsertChecklistItem(
                ChecklistItem("ios-item", note.id, "Matcha", false, 0, 1)
            )
            assertEquals(1, repository.search("Matcha").size)
            assertTrue(repository.search("Matcha").single().snippet.contains("<mark>Matcha</mark>"))
        } finally {
            database.close()
        }

        val reopened = IosEncryptedDatabase.open(databaseName)
        try {
            assertFalse(
                reopened.hasPlaintextSqliteHeader(),
                "SQLCipher file must not have the plaintext SQLite header"
            )
            assertFalse(
                reopened.containsPlaintext("Confidential content"),
                "Note body must not appear in the on-disk SQLCipher file"
            )
            val reopenedRepository = NotesRepository(reopened) {
                (NSProcessInfo.processInfo.systemUptime * 1000.0).toLong()
            }
            assertEquals("iOS private list", reopenedRepository.getNote(noteId)?.title)
            assertEquals(1, reopenedRepository.search("Matcha").size)
            reopenedRepository.deleteNote(noteId)
        } finally {
            reopened.close()
        }
    }

    @Test
    fun existingEncryptedDatabaseFailsClosedWhenKeychainKeyIsMissingOrMalformed() {
        val databaseName = "vibesync-ios-fail-closed-${Random.Default.nextLong()}.db"
        IosEncryptedDatabase.open(databaseName).close()
        val originalKey = IosDatabaseKeyStore.readKeyForTest()
        try {
            IosDatabaseKeyStore.deleteKeyForTest()
            assertFailsWith<IllegalStateException> {
                IosEncryptedDatabase.open(databaseName).close()
            }

            IosDatabaseKeyStore.addKeyForTest(ByteArray(16) { 0x5a })
            assertFailsWith<IllegalStateException> {
                IosEncryptedDatabase.open(databaseName).close()
            }
        } finally {
            runCatching { IosDatabaseKeyStore.deleteKeyForTest() }
            IosDatabaseKeyStore.addKeyForTest(originalKey)
            originalKey.fill(0)
        }
    }
}
