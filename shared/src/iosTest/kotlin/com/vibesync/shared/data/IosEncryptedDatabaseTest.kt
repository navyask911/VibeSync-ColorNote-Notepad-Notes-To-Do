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
    fun keychainBackedSqlcipherDatabasePersistsAndSearchesEncryptedData() {
        val databaseName = "vibesync-ios-step2-${Random.Default.nextLong()}.db"
        // Create/migrate once, then measure opening an existing encrypted database.
        IosEncryptedDatabase.open(databaseName).close()
        val startedAt = NSProcessInfo.processInfo.systemUptime
        val database = IosEncryptedDatabase.open(databaseName)
        val repository = NotesRepository(database) { (NSProcessInfo.processInfo.systemUptime * 1000.0).toLong() }
        var noteId = ""
        try {
            assertTrue(database.cipherVersion().isNotBlank())
            repository.listNotes()
            val coldBootMs = ((NSProcessInfo.processInfo.systemUptime - startedAt) * 1000.0).toLong()
            println("IOS_COLD_BOOT_QUERY_MS=$coldBootMs")
            assertTrue("iOS SQLCipher open and first repository query must be below 300 ms", coldBootMs < 300L)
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
            assertFalse("SQLCipher file must not have the plaintext SQLite header", reopened.hasPlaintextSqliteHeader())
            val reopenedRepository = NotesRepository(reopened) {
                (NSProcessInfo.processInfo.systemUptime * 1000.0).toLong()
            }
            assertEquals("iOS private list", reopenedRepository.getNote(noteId)?.title)
            assertEquals(1, reopenedRepository.search("Matcha").size)
            reopenedRepository.deleteNote(noteId)
        } finally {
            reopened.close()
        }

        // Existing encrypted files must not cause a replacement Keychain key to be minted.
        // Exercise both missing and malformed protected material, then restore the original
        // Keychain item so repeated simulator runs remain deterministic.
        val originalKey = IosDatabaseKeyStore.readKeyForTest()
        try {
            IosDatabaseKeyStore.deleteKeyForTest()
            assertFailsWith<IllegalStateException> { IosEncryptedDatabase.open(databaseName) }

            IosDatabaseKeyStore.addKeyForTest(ByteArray(16) { 0x5a })
            assertFailsWith<IllegalStateException> { IosEncryptedDatabase.open(databaseName) }
        } finally {
            runCatching { IosDatabaseKeyStore.deleteKeyForTest() }
            IosDatabaseKeyStore.addKeyForTest(originalKey)
            originalKey.fill(0)
        }
    }
}
