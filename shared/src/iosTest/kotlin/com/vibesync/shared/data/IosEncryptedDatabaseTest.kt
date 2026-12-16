package com.vibesync.shared.data

import platform.Foundation.NSFileManager
import platform.Foundation.NSLibraryDirectory
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDomainMask
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * These tests deliberately run in the bare Kotlin/Native simulator test process.
 * That process has no installed-app Keychain entitlement context, so errSecNotAvailable
 * (-25291) is a valid refusal case. Keychain round-trip coverage runs in the hosted
 * XCTest bundle where the signed VibeSync app supplies the real entitlement context.
 */
class IosEncryptedDatabaseTest {
    @Test
    fun keychainUnavailableRefusesOpenWithoutCreatingDatabaseOrReplacementKey() {
        val databaseName = "vibesync-ios-unavailable-${Random.Default.nextLong()}.db"
        val libraryDirectory = NSSearchPathForDirectoriesInDomains(
            NSLibraryDirectory, NSUserDomainMask, true
        ).firstOrNull() as? String ?: error("Application Library directory unavailable")
        val databasePath = "$libraryDirectory/$databaseName"

        assertFalse(
            NSFileManager.defaultManager.fileExistsAtPath(databasePath),
            "The refusal test must start without an existing database"
        )

        val firstFailure = assertFailsWith<IllegalStateException> {
            IosEncryptedDatabase.open(databaseName).close()
        }
        assertTrue(
            firstFailure.message.orEmpty().contains("Keychain read failed with status -25291"),
            "Keychain unavailability must be surfaced as a fail-closed refusal; got: ${firstFailure.message}"
        )
        assertFalse(
            NSFileManager.defaultManager.fileExistsAtPath(databasePath),
            "A failed Keychain read must not create a plaintext or encrypted database"
        )

        // A second open must hit the same Keychain-unavailable refusal. If the first
        // attempt had generated/replaced a key, this exact refusal path would change.
        val secondFailure = assertFailsWith<IllegalStateException> {
            IosEncryptedDatabase.open(databaseName).close()
        }
        assertTrue(
            secondFailure.message.orEmpty().contains("Keychain read failed with status -25291"),
            "The failed attempt must not have installed a replacement key"
        )
        assertFalse(
            NSFileManager.defaultManager.fileExistsAtPath(databasePath),
            "No database file may be created while Keychain access is unavailable"
        )
    }
}
