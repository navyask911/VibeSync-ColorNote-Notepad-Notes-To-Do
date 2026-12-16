package com.vibesync.shared.data

import platform.Foundation.NSProcessInfo

/**
 * Narrow bridge used only by the hosted XCTest target. XCTest runs inside the signed
 * VibeSync app process, so these calls exercise the real Keychain and SQLCipher adapters.
 * This is test support, not an application feature or alternate persistence path.
 */
class IosSqlCipherHostedTestHarness {
    @Throws(Exception::class)
    fun runDatabaseRoundTripAndMeasure(databaseName: String): IosSqlCipherHostedTestResult {
        require(databaseName.endsWith(".db"))
        val bodyText = "HostedConfidentialBodyToken"
        val checklistText = "HostedMatchaToken"
        val created = IosEncryptedDatabase.open(databaseName)
        val noteId: String
        try {
            check(created.cipherVersion().isNotBlank()) { "SQLCipher is not active" }
            val repository = NotesRepository(created) { uptimeNanos() / 1_000_000L }
            val note = repository.createNote(
                type = NoteType.CHECKLIST,
                title = "Hosted SQLCipher private note",
                body = bodyText
            )
            noteId = note.id
            repository.upsertChecklistItem(
                ChecklistItem(
                    id = "hosted-item-$noteId",
                    noteId = noteId,
                    content = checklistText,
                    isChecked = false,
                    sortOrder = 0,
                    updatedAt = uptimeNanos() / 1_000_000L
                )
            )
            val initialHits = repository.search(checklistText)
            check(initialHits.size == 1) { "FTS5 did not find the hosted checklist item" }
            check(initialHits.single().snippet.contains("<mark>$checklistText</mark>")) {
                "FTS5 did not return the expected highlighted checklist snippet"
            }
        } finally {
            created.close()
        }

        // This interval includes Keychain retrieval, SQLCipher open/keying and verification,
        // connection setup, migrations, and the first repository query after a closed DB.
        val openAndQueryStartedAt = uptimeNanos()
        val reopened = IosEncryptedDatabase.open(databaseName)
        try {
            val repository = NotesRepository(reopened) { uptimeNanos() / 1_000_000L }
            // Query-only starts after open()/initialization have completed.
            val queryStartedAt = uptimeNanos()
            val notes = repository.listNotes()
            val measuredAt = uptimeNanos()
            val queryOnlyNanos = measuredAt - queryStartedAt
            val openAndQueryNanos = measuredAt - openAndQueryStartedAt

            check(queryOnlyNanos >= 0L) { "Invalid iOS query-only timing" }
            check(openAndQueryNanos >= queryOnlyNanos) { "Invalid iOS inclusive timing" }
            check(queryOnlyNanos < 300_000_000L) {
                "iOS first repository query must be below 300 ms; measured $queryOnlyNanos ns"
            }
            check(openAndQueryNanos < 300_000_000L) {
                "iOS SQLCipher open/init + first query must be below 300 ms; measured $openAndQueryNanos ns"
            }

            val note = notes.singleOrNull { it.id == noteId }
                ?: error("Persisted iOS note was not found after Keychain-backed reopen")
            check(note.body == bodyText) { "Persisted iOS note body did not round-trip" }
            check(repository.listChecklistItems(noteId).single().content == checklistText) {
                "Persisted iOS checklist item did not round-trip"
            }
            val hits = repository.search(checklistText)
            check(hits.size == 1 && hits.single().snippet.contains("<mark>$checklistText</mark>")) {
                "FTS5 search/highlight did not survive the encrypted database reopen"
            }
            check(!reopened.hasPlaintextSqliteHeader()) {
                "SQLCipher database must not have the plaintext SQLite header"
            }
            check(!reopened.containsPlaintext(bodyText)) {
                "Confidential note body must not appear in the on-disk SQLCipher file"
            }

            println("IOS_COLD_BOOT_QUERY_ONLY_NS=$queryOnlyNanos")
            println("IOS_COLD_BOOT_QUERY_ONLY_MS=${queryOnlyNanos.toDouble() / 1_000_000.0}")
            println("IOS_COLD_BOOT_OPEN_AND_QUERY_NS=$openAndQueryNanos")
            println("IOS_COLD_BOOT_OPEN_AND_QUERY_MS=${openAndQueryNanos.toDouble() / 1_000_000.0}")
            return IosSqlCipherHostedTestResult(queryOnlyNanos, openAndQueryNanos)
        } finally {
            reopened.close()
        }
    }

    @Throws(Exception::class)
    fun verifyMissingAndMalformedKeyFailClosed(databaseName: String) {
        require(databaseName.endsWith(".db"))
        IosEncryptedDatabase.open(databaseName).close()
        val originalKey = IosDatabaseKeyStore.readKeyForTest()
        try {
            IosDatabaseKeyStore.deleteKeyForTest()

            val missingKeyFailure = runCatching {
                IosEncryptedDatabase.open(databaseName).close()
            }.exceptionOrNull()
            check(
                missingKeyFailure is IllegalStateException &&
                    missingKeyFailure.message.orEmpty().contains("refusing key replacement")
            ) {
                "An existing encrypted database with a missing Keychain key must fail closed; got: ${missingKeyFailure?.message}"
            }
            check(runCatching { IosDatabaseKeyStore.readKeyForTest() }.isFailure) {
                "A missing Keychain key must not be silently replaced"
            }

            IosDatabaseKeyStore.addKeyForTest(ByteArray(16) { 0x5a.toByte() })
            val malformedKeyFailure = runCatching {
                IosEncryptedDatabase.open(databaseName).close()
            }.exceptionOrNull()
            check(
                malformedKeyFailure is IllegalStateException &&
                    malformedKeyFailure.message.orEmpty().contains("not 256 bits")
            ) {
                "A malformed Keychain key must fail closed; got: ${malformedKeyFailure?.message}"
            }
        } finally {
            runCatching { IosDatabaseKeyStore.deleteKeyForTest() }
            IosDatabaseKeyStore.addKeyForTest(originalKey)
            originalKey.fill(0)
        }
    }

    private fun uptimeNanos(): Long =
        (NSProcessInfo.processInfo.systemUptime * 1_000_000_000.0).toLong()
}

class IosSqlCipherHostedTestResult(
    val queryOnlyNanos: Long,
    val openAndQueryNanos: Long
) {
    val queryOnlyMilliseconds: Double
        get() = queryOnlyNanos.toDouble() / 1_000_000.0

    val openAndQueryMilliseconds: Double
        get() = openAndQueryNanos.toDouble() / 1_000_000.0
}
