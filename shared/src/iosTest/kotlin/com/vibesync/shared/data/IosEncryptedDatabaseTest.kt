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

        val openAndQueryStartedAt = uptimeNanos()
        val database = IosEncryptedDatabase.open(databaseName)
        try {
            assertTrue(database.cipherVersion().isNotBlank())
            val queryStartedAt = uptimeNanos()
            NotesRepository(database) { uptimeNanos() / 1_000_000L }.listNotes()
            val coldBootQueryNs = uptimeNanos() - queryStartedAt
            val coldBootOpenAndQueryNs = uptimeNanos() - openAndQueryStartedAt
            println("IOS_COLD_BOOT_QUERY_NS=$coldBootQueryNs")
            println("IOS_COLD_BOOT_OPEN_AND_QUERY_NS=$coldBootOpenAndQueryNs")
            assertTrue(
                coldBootOpenAndQueryNs < 300_000_000L,
                "iOS SQLCipher database open/init + first query must be below 300 ms; measured $coldBootOpenAndQueryNs ns"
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
