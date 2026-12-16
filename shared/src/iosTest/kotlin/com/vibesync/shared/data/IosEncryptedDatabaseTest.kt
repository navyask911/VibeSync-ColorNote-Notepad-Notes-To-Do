package com.vibesync.shared.data

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSProcessInfo
import platform.Foundation.NSMutableDictionary
import platform.CoreFoundation.CFDataCreate
import platform.CoreFoundation.kCFAllocatorDefault
import platform.CoreFoundation.CFDictionaryRef
import platform.Security.SecItemAdd
import platform.Security.SecItemDelete
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecValueData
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
        // Exercise both a missing item and malformed key bytes against the same database.
        val keyQuery = NSMutableDictionary().apply {
            setObject("com.vibesyncro.vibesync.database", forKey = kSecAttrService)
            setObject("sqlcipher-256-bit-key", forKey = kSecAttrAccount)
            setObject(kSecClassGenericPassword, forKey = kSecClass)
        }
        assertEquals(0, SecItemDelete(keyQuery as CFDictionaryRef))
        assertFailsWith<IllegalStateException> { IosEncryptedDatabase.open(databaseName) }

        val malformedKey = ByteArray(16) { 0x5a }
        val malformedData = malformedKey.usePinned { pinned ->
            CFDataCreate(kCFAllocatorDefault, pinned.addressOf(0).reinterpret<UByteVar>(), malformedKey.size.toLong()) ?: error("Unable to create malformed Keychain data")
        }
        val invalidKeyQuery = NSMutableDictionary().apply {
            setObject("com.vibesyncro.vibesync.database", forKey = kSecAttrService)
            setObject("sqlcipher-256-bit-key", forKey = kSecAttrAccount)
            setObject(kSecClassGenericPassword, forKey = kSecClass)
            setObject(malformedData, forKey = kSecValueData)
        }
        assertEquals(0, SecItemAdd(invalidKeyQuery as CFDictionaryRef, null))
        assertFailsWith<IllegalStateException> { IosEncryptedDatabase.open(databaseName) }
    }
}
