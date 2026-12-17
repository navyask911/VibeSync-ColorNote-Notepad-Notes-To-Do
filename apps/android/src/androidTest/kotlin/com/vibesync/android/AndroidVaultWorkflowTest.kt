package com.vibesync.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.vibesync.shared.data.AndroidEncryptedDatabase
import com.vibesync.shared.data.FeedQuery
import com.vibesync.shared.data.NotesRepository
import com.vibesync.shared.data.NotesSchema
import com.vibesync.shared.data.SqlValue
import com.vibesync.shared.security.AndroidVaultManager
import com.vibesync.shared.security.VaultAutoLockTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class AndroidVaultWorkflowTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun masterPinSetupVerificationChangeAndWrongPinRejection() {
        val manager = manager("pin")
        assertFalse(manager.hasMasterPin())
        manager.setMasterPin("4826")
        assertTrue(manager.hasMasterPin())
        assertNotEquals("missing", manager.pinVerifierProtectionLevel())
        assertTrue(manager.verifyMasterPin("4826"))
        assertFalse(manager.verifyMasterPin("1111"))
        assertFalse(manager.verifyMasterPin("12345"))
        assertTrue(manager.changeMasterPin("4826", "735192"))
        assertFalse(manager.verifyMasterPin("4826"))
        assertTrue(manager.verifyMasterPin("735192"))
        assertThrows(IllegalArgumentException::class.java) { manager.setMasterPin("12345") }
    }

    @Test
    fun timeoutPolicySupportsImmediateOneFiveAndFifteenMinutes() {
        var now = 1_000_000L
        val manager = AndroidVaultManager(
            context,
            clockMillis = { now },
            monotonicClockMillis = { now },
            biometricAvailability = { false },
            preferencesName = testPreferences("timeout")
        )
        manager.setMasterPin("2468")
        manager.setAppLockEnabled(true)
        assertTrue(manager.shouldLockOnLaunch())

        val expected = listOf(
            VaultAutoLockTimeout.IMMEDIATELY,
            VaultAutoLockTimeout.ONE_MINUTE,
            VaultAutoLockTimeout.FIVE_MINUTES,
            VaultAutoLockTimeout.FIFTEEN_MINUTES
        )
        expected.forEach { timeout ->
            manager.setAutoLockTimeout(timeout)
            assertEquals(timeout, manager.autoLockTimeout())
            manager.recordBackground()
            if (timeout.durationMillis > 0L) {
                now += timeout.durationMillis - 1L
                assertFalse("Must not lock before " + timeout.label, manager.shouldLockAfterBackground())
                now += 1L
            }
            assertTrue("Must lock at " + timeout.label, manager.shouldLockAfterBackground())
            manager.clearBackgroundMarker()
        }
        manager.setAppLockEnabled(false)
        assertFalse(manager.shouldLockAfterBackground())
    }

    @Test
    fun noEnrolledBiometricUsesPinOnlyPath() {
        val manager = AndroidVaultManager(
            context,
            biometricAvailability = { false },
            preferencesName = testPreferences("pin-only")
        )
        manager.setMasterPin("1357")
        assertFalse(manager.canUseBiometric())
        assertFalse(manager.isBiometricEnabled())
        assertTrue(manager.verifyMasterPin("1357"))
    }

    @Test
    fun perNoteKeystoreKeyIsBoundToSqlCipherRowAndCorruptionFailsClosed() {
        val databaseName = "vault-workflow-" + UUID.randomUUID() + ".db"
        val file = context.getDatabasePath(databaseName)
        val database = AndroidEncryptedDatabase.open(context, databaseName)
        val repository = NotesRepository(database) { System.currentTimeMillis() }
        val manager = manager("note-key")
        try {
            assertTrue(database.cipherVersion().isNotBlank())
            val note = repository.createNote(title = "Vault key note", body = "Still SQLCipher protected")
            manager.ensureNoteKey(database, note.id)
            assertTrue(manager.hasNoteKeyRow(database, note.id))
            assertTrue(manager.verifyNoteKey(database, note.id))
            assertNotEquals("missing", manager.noteKeySecurityLevel(note.id))

            database.execute(
                "UPDATE note_vault_keys SET nonce = ? WHERE note_id = ?",
                listOf(SqlValue.Bytes(byteArrayOf(1, 2, 3)), SqlValue.Text(note.id))
            )
            assertFalse("Malformed IV must fail closed", manager.verifyNoteKey(database, note.id))
            assertThrows(IllegalStateException::class.java) {
                manager.ensureNoteKey(database, note.id)
            }

            database.execute(
                "DELETE FROM note_vault_keys WHERE note_id = ?",
                listOf(SqlValue.Text(note.id))
            )
            assertFalse("Missing binding row must fail closed", manager.verifyNoteKey(database, note.id))
            assertThrows(IllegalStateException::class.java) {
                manager.ensureNoteKey(database, note.id)
            }
        } finally {
            database.close()
            file.delete()
            File(file.path + "-wal").delete()
            File(file.path + "-shm").delete()
        }
    }

    @Test
    fun schemaV3DatabaseMigratesAdditivelyToVaultV4() {
        val databaseName = "vault-schema-migration-" + UUID.randomUUID() + ".db"
        val file = context.getDatabasePath(databaseName)
        val database = AndroidEncryptedDatabase.open(context, databaseName)
        val repository = NotesRepository(database) { System.currentTimeMillis() }
        try {
            val existing = repository.createNote(
                title = "Vault upgrade keeps existing note",
                body = "vaultmigrationtoken remains searchable after upgrade"
            )
            database.execute("DROP TABLE note_vault_keys")
            database.execute("PRAGMA user_version = 3")
            NotesSchema.migrate(database)
            assertEquals(4L, database.query("PRAGMA user_version").single().long("user_version"))
            val migrated = repository.getNote(existing.id)
            assertEquals("Vault upgrade keeps existing note", migrated?.title)
            assertEquals("vaultmigrationtoken remains searchable after upgrade", migrated?.body)
            assertEquals(
                listOf(existing.id),
                repository.listFeed(FeedQuery(searchText = "vaultmigrationtoken")).all.map { it.note.id }
            )
            assertEquals(
                1L,
                database.query(
                    "SELECT COUNT(*) AS row_count FROM sqlite_master WHERE type = 'table' AND name = 'note_vault_keys'"
                ).single().long("row_count")
            )
        } finally {
            database.close()
            file.delete()
            File(file.path + "-wal").delete()
            File(file.path + "-shm").delete()
        }
    }

    @Test
    fun oneTimeMigrationProvisionsExistingStepTwoLockedNotes() {
        val databaseName = "vault-migration-" + UUID.randomUUID() + ".db"
        val file = context.getDatabasePath(databaseName)
        val database = AndroidEncryptedDatabase.open(context, databaseName)
        val repository = NotesRepository(database) { System.currentTimeMillis() }
        val manager = manager("legacy")
        try {
            val legacy = repository.createNote(title = "Legacy locked", body = "Existing SQLCipher row")
            repository.updateNote(legacy.id) { it.copy(isLocked = true) }
            assertFalse(manager.hasNoteKeyRow(database, legacy.id))
            manager.migrateLegacyLockedNotes(database, repository)
            assertTrue(manager.hasNoteKeyRow(database, legacy.id))
            assertTrue(manager.verifyNoteKey(database, legacy.id))
            // Re-running the migration re-verifies the stable binding instead of replacing it.
            manager.migrateLegacyLockedNotes(database, repository)
            assertTrue(manager.verifyNoteKey(database, legacy.id))
        } finally {
            database.close()
            file.delete()
            File(file.path + "-wal").delete()
            File(file.path + "-shm").delete()
        }
    }

    private fun manager(label: String): AndroidVaultManager =
        AndroidVaultManager(
            context,
            biometricAvailability = { false },
            preferencesName = testPreferences(label)
        )

    private fun testPreferences(label: String): String =
        "vibesync.vault.instrumentation." + label + "." + UUID.randomUUID()
}
