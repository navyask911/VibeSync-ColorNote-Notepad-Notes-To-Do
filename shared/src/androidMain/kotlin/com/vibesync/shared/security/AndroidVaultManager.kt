package com.vibesync.shared.security

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.biometric.BiometricManager
import com.vibesync.shared.LanguageCatalog
import com.vibesync.shared.StringCatalog
import com.vibesync.shared.data.NotesRepository
import com.vibesync.shared.data.SqlDatabase
import com.vibesync.shared.data.SqlValue
import java.nio.ByteBuffer
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec

enum class VaultAutoLockTimeout(val label: String, val durationMillis: Long) {
    IMMEDIATELY(StringCatalog.text("vault.timeout.immediately", LanguageCatalog.DEFAULT_LANGUAGE_TAG), 0L),
    ONE_MINUTE(StringCatalog.text("vault.timeout.one_minute", LanguageCatalog.DEFAULT_LANGUAGE_TAG), 60_000L),
    FIVE_MINUTES(StringCatalog.text("vault.timeout.five_minutes", LanguageCatalog.DEFAULT_LANGUAGE_TAG), 300_000L),
    FIFTEEN_MINUTES(StringCatalog.text("vault.timeout.fifteen_minutes", LanguageCatalog.DEFAULT_LANGUAGE_TAG), 900_000L)
}

/**
 * PIN verifier storage uses PBKDF2-HMAC-SHA256 with a random salt. Android Keystore
 * cannot import arbitrary verifier bytes as a non-exportable secret, so the verifier
 * envelope is AES-GCM wrapped by a non-exportable Keystore key and only wrapped bytes
 * are stored in app-private preferences.
 *
 * Per-note Keystore AES-GCM keys authenticate a note-ID-bound binding row in SQLCipher.
 * Note bodies are intentionally not encrypted a second time: SQLCipher encrypts every
 * database page, including body_cipher and the searchable FTS5 projection. This layer
 * adds a per-note key binding and requires authentication before the editor opens content.
 */
class AndroidVaultManager(
    context: Context,
    private val clockMillis: () -> Long = { System.currentTimeMillis() },
    private val monotonicClockMillis: () -> Long = { SystemClock.elapsedRealtime() },
    private val biometricAvailability: (() -> Boolean)? = null,
    private val preferencesName: String = "vibesync.android.vault"
) {
    private val appContext = context.applicationContext
    private val preferences = appContext.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)
    private val aliasNamespace = sha256(preferencesName.encodeToByteArray()).take(8).joinToString("") {
        (it.toInt() and 0xff).toString(16).padStart(2, '0')
    }

    fun hasMasterPin(): Boolean = preferences.getString(PIN_BLOB, null) != null

    fun setMasterPin(pin: String) {
        requireValidPin(pin)
        check(!hasMasterPin()) { "A master PIN is already configured; use changeMasterPin" }
        check(!keyStore().containsAlias(pinWrapAlias())) {
            "PIN protection key exists without its verifier; refusing to replace it"
        }
        val salt = ByteArray(PIN_SALT_BYTES).also(SecureRandom()::nextBytes)
        val hash = derivePin(pin, salt)
        val envelope = ByteBuffer.allocate(PIN_SALT_BYTES + hash.size).put(salt).put(hash).array()
        val encrypted = encryptWithKeystore(pinWrapAlias(), envelope)
        val saved = preferences.edit()
            .putString(PIN_BLOB, Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .putInt(PIN_FAILURES, 0)
            .putLong(PIN_LOCKED_UNTIL, 0L)
            .commit()
        salt.fill(0); hash.fill(0); envelope.fill(0); encrypted.fill(0)
        check(saved) { "Unable to persist protected master PIN verifier" }
    }

    fun verifyMasterPin(pin: String): Boolean {
        if (!hasMasterPin() || !pin.matches(Regex("[0-9]{4}|[0-9]{6}"))) return false
        val now = clockMillis()
        if (preferences.getLong(PIN_LOCKED_UNTIL, 0L) > now) return false
        val encoded = preferences.getString(PIN_BLOB, null) ?: return false
        val valid = runCatching {
            val wrapped = Base64.decode(encoded, Base64.NO_WRAP)
            val envelope = decryptWithKeystore(pinWrapAlias(), wrapped)
            if (envelope.size != PIN_SALT_BYTES + PIN_HASH_BYTES) return@runCatching false
            val salt = envelope.copyOfRange(0, PIN_SALT_BYTES)
            val expected = envelope.copyOfRange(PIN_SALT_BYTES, envelope.size)
            val actual = derivePin(pin, salt)
            val matches = MessageDigest.isEqual(expected, actual)
            salt.fill(0); expected.fill(0); actual.fill(0); envelope.fill(0); wrapped.fill(0)
            matches
        }.getOrDefault(false)

        if (valid) {
            preferences.edit().putInt(PIN_FAILURES, 0).putLong(PIN_LOCKED_UNTIL, 0L).apply()
            return true
        }
        val failures = preferences.getInt(PIN_FAILURES, 0) + 1
        val exponent = (failures - PIN_FAILURE_THRESHOLD).coerceAtLeast(0).coerceAtMost(5)
        val lockoutMillis = if (failures < PIN_FAILURE_THRESHOLD) 0L
            else (30_000L * (1L shl exponent)).coerceAtMost(MAX_PIN_LOCKOUT_MILLIS)
        preferences.edit().putInt(PIN_FAILURES, failures)
            .putLong(PIN_LOCKED_UNTIL, now + lockoutMillis).apply()
        return false
    }

    fun changeMasterPin(currentPin: String, newPin: String): Boolean {
        requireValidPin(newPin)
        if (!verifyMasterPin(currentPin)) return false
        val salt = ByteArray(PIN_SALT_BYTES).also(SecureRandom()::nextBytes)
        val hash = derivePin(newPin, salt)
        val envelope = ByteBuffer.allocate(PIN_SALT_BYTES + hash.size).put(salt).put(hash).array()
        val encrypted = encryptWithKeystore(pinWrapAlias(), envelope)
        val saved = preferences.edit()
            .putString(PIN_BLOB, Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .putInt(PIN_FAILURES, 0).putLong(PIN_LOCKED_UNTIL, 0L).commit()
        salt.fill(0); hash.fill(0); envelope.fill(0); encrypted.fill(0)
        return saved
    }

    fun isAppLockEnabled(): Boolean = preferences.getBoolean(APP_LOCK_ENABLED, false)
    fun setAppLockEnabled(enabled: Boolean) {
        require(!enabled || hasMasterPin()) { "Set a master PIN before enabling app lock" }
        preferences.edit().putBoolean(APP_LOCK_ENABLED, enabled).apply()
    }
    fun autoLockTimeout(): VaultAutoLockTimeout = runCatching {
        VaultAutoLockTimeout.valueOf(
            preferences.getString(AUTO_LOCK_TIMEOUT, VaultAutoLockTimeout.IMMEDIATELY.name)!!
        )
    }.getOrDefault(VaultAutoLockTimeout.IMMEDIATELY)
    fun setAutoLockTimeout(timeout: VaultAutoLockTimeout) {
        preferences.edit().putString(AUTO_LOCK_TIMEOUT, timeout.name).apply()
    }
    fun shouldLockOnLaunch(): Boolean = isAppLockEnabled()
    fun recordBackground() {
        preferences.edit().putLong(BACKGROUND_AT, monotonicClockMillis()).commit()
    }
    fun shouldLockAfterBackground(): Boolean {
        if (!isAppLockEnabled()) return false
        val backgroundAt = preferences.getLong(BACKGROUND_AT, -1L)
        if (backgroundAt < 0L) return false
        val timeout = autoLockTimeout().durationMillis
        return timeout == 0L || monotonicClockMillis() - backgroundAt >= timeout
    }
    fun clearBackgroundMarker() {
        preferences.edit().remove(BACKGROUND_AT).commit()
    }

    fun canUseBiometric(): Boolean = biometricAvailability?.invoke() ?: runCatching {
        BiometricManager.from(appContext).canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG
        ) == BiometricManager.BIOMETRIC_SUCCESS
    }.getOrDefault(false)

    fun isBiometricEnabled(): Boolean =
        preferences.getString(BIOMETRIC_BLOB, null) != null &&
            runCatching { keyStore().containsAlias(biometricAlias()) }.getOrDefault(false)

    fun prepareBiometricEnrollmentCipher(): Cipher {
        check(hasMasterPin()) { "Set a master PIN before enabling biometric unlock" }
        check(canUseBiometric()) { "No enrolled strong biometric is available; use the master PIN" }
        val store = keyStore()
        if (store.containsAlias(biometricAlias())) store.deleteEntry(biometricAlias())
        val generator = KeyGenerator.getInstance("AES", "AndroidKeyStore")
        val builder = KeyGenParameterSpec.Builder(
            biometricAlias(), KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).setRandomizedEncryptionRequired(true)
            .setUserAuthenticationRequired(true).setInvalidatedByBiometricEnrollment(true)
        if (Build.VERSION.SDK_INT >= 30) {
            builder.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
        } else {
            @Suppress("DEPRECATION")
            builder.setUserAuthenticationValidityDurationSeconds(-1)
        }
        generator.init(builder.build())
        val key = generator.generateKey()
        return Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key) }
    }

    fun completeBiometricEnrollment(authenticatedCipher: Cipher): Boolean = runCatching {
        val ciphertext = authenticatedCipher.doFinal(BIOMETRIC_CHALLENGE)
        val envelope = authenticatedCipher.iv + ciphertext
        val saved = preferences.edit()
            .putString(BIOMETRIC_BLOB, Base64.encodeToString(envelope, Base64.NO_WRAP)).commit()
        envelope.fill(0); ciphertext.fill(0)
        saved
    }.getOrDefault(false)

    fun prepareBiometricUnlockCipher(): Cipher {
        check(isBiometricEnabled()) { "Biometric authentication is not enrolled" }
        val envelope = Base64.decode(
            preferences.getString(BIOMETRIC_BLOB, null) ?: error("Biometric challenge is missing"),
            Base64.NO_WRAP
        )
        check(envelope.size > GCM_IV_BYTES + GCM_TAG_BYTES) { "Biometric challenge is malformed" }
        val iv = envelope.copyOfRange(0, GCM_IV_BYTES)
        val key = keyStore().getKey(biometricAlias(), null) as? SecretKey
            ?: error("Biometric Keystore key is missing")
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        envelope.fill(0); iv.fill(0)
        return cipher
    }

    fun completeBiometricUnlock(authenticatedCipher: Cipher): Boolean = runCatching {
        val encoded = preferences.getString(BIOMETRIC_BLOB, null) ?: return@runCatching false
        val envelope = Base64.decode(encoded, Base64.NO_WRAP)
        if (envelope.size <= GCM_IV_BYTES + GCM_TAG_BYTES) return@runCatching false
        val ciphertext = envelope.copyOfRange(GCM_IV_BYTES, envelope.size)
        val result = authenticatedCipher.doFinal(ciphertext)
        val accepted = MessageDigest.isEqual(result, BIOMETRIC_CHALLENGE)
        envelope.fill(0); ciphertext.fill(0); result.fill(0)
        accepted
    }.getOrDefault(false)

    fun disableBiometrics() {
        preferences.edit().remove(BIOMETRIC_BLOB).commit()
        runCatching { keyStore().deleteEntry(biometricAlias()) }
    }

    fun ensureNoteKey(database: SqlDatabase, noteId: String) {
        require(noteId.isNotBlank())
        val existing = database.query(
            "SELECT key_alias, nonce, challenge_ciphertext FROM note_vault_keys WHERE note_id = ?",
            listOf(SqlValue.Text(noteId))
        ).firstOrNull()
        if (existing != null) {
            check(verifyNoteKey(database, noteId)) {
                "Existing per-note Keystore material is missing or malformed; refusing regeneration"
            }
            return
        }
        val alias = noteAlias(noteId)
        val store = keyStore()
        check(!store.containsAlias(alias)) {
            "Orphaned per-note Keystore key exists without its SQLCipher binding; refusing replacement"
        }
        val generator = KeyGenerator.getInstance("AES", "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).setRandomizedEncryptionRequired(true).build()
        )
        val key = generator.generateKey()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        cipher.updateAAD(noteId.encodeToByteArray())
        val ciphertext = cipher.doFinal(NOTE_KEY_CHALLENGE)
        val nonce = cipher.iv.copyOf()
        database.transaction {
            database.execute(
                """
                INSERT INTO note_vault_keys(note_id, key_alias, nonce, challenge_ciphertext, created_at)
                VALUES (?, ?, ?, ?, ?)
                """.trimIndent(),
                listOf(
                    SqlValue.Text(noteId), SqlValue.Text(alias), SqlValue.Bytes(nonce),
                    SqlValue.Bytes(ciphertext), SqlValue.Number(clockMillis())
                )
            )
        }
        nonce.fill(0); ciphertext.fill(0)
    }

    fun verifyNoteKey(database: SqlDatabase, noteId: String): Boolean = runCatching {
        val row = database.query(
            "SELECT key_alias, nonce, challenge_ciphertext FROM note_vault_keys WHERE note_id = ?",
            listOf(SqlValue.Text(noteId))
        ).firstOrNull() ?: return@runCatching false
        val alias = row.text("key_alias")
        if (alias != noteAlias(noteId)) return@runCatching false
        val nonce = row.bytes("nonce")
        val ciphertext = row.bytes("challenge_ciphertext")
        if (nonce.size != GCM_IV_BYTES || ciphertext.size != NOTE_KEY_CHALLENGE.size + GCM_TAG_BYTES) {
            nonce.fill(0); ciphertext.fill(0)
            return@runCatching false
        }
        val key = keyStore().getKey(alias, null) as? SecretKey ?: return@runCatching false
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, nonce))
        cipher.updateAAD(noteId.encodeToByteArray())
        val plaintext = cipher.doFinal(ciphertext)
        val accepted = MessageDigest.isEqual(plaintext, NOTE_KEY_CHALLENGE)
        nonce.fill(0); ciphertext.fill(0); plaintext.fill(0)
        accepted
    }.getOrDefault(false)

    fun noteKeySecurityLevel(noteId: String): String = keystoreSecurityLevel(noteAlias(noteId))

    fun pinVerifierProtectionLevel(): String = keystoreSecurityLevel(pinWrapAlias())

    fun hasNoteKeyRow(database: SqlDatabase, noteId: String): Boolean =
        database.query("SELECT note_id FROM note_vault_keys WHERE note_id = ?", listOf(SqlValue.Text(noteId))).isNotEmpty()

    fun deleteNoteKey(database: SqlDatabase, noteId: String) {
        database.transaction {
            database.execute("DELETE FROM note_vault_keys WHERE note_id = ?", listOf(SqlValue.Text(noteId)))
        }
        runCatching { keyStore().deleteEntry(noteAlias(noteId)) }
    }

    /** One-time migration of the earlier display-only lock flags; missing later bindings fail closed. */
    fun migrateLegacyLockedNotes(database: SqlDatabase, repository: NotesRepository) {
        if (preferences.getBoolean(LEGACY_KEYS_MIGRATED, false)) return
        repository.listNotes().filter { it.isLocked }.forEach { note -> ensureNoteKey(database, note.id) }
        check(preferences.edit().putBoolean(LEGACY_KEYS_MIGRATED, true).commit()) {
            "Unable to persist Vault key-migration marker"
        }
    }

    /**
     * Called only after a successful full-library Replace restore. SQLCipher cascades the
     * old note_vault_keys rows, but an Android Keystore alias is external to that transaction.
     * Clear every alias in this manager's namespace, including aliases whose note IDs happen
     * to exist again in the restored archive. Restored notes are deliberately unlocked.
     */
    fun clearAllNoteKeysForReplaceRestore() {
        val prefix = NOTE_KEY_ALIAS + "." + aliasNamespace + "."
        val store = keyStore()
        val aliases = store.aliases()
        while (aliases.hasMoreElements()) {
            val alias = aliases.nextElement()
            if (alias.startsWith(prefix)) runCatching { store.deleteEntry(alias) }
        }
    }

    fun cleanupDeletedNoteKeys(repository: NotesRepository) {
        val existingIds = repository.listNotes().mapTo(mutableSetOf()) { it.id }
        val prefix = NOTE_KEY_ALIAS + "." + aliasNamespace + "."
        val store = keyStore()
        val aliases = store.aliases()
        while (aliases.hasMoreElements()) {
            val alias = aliases.nextElement()
            if (!alias.startsWith(prefix)) continue
            if (existingIds.none { noteAlias(it) == alias }) runCatching { store.deleteEntry(alias) }
        }
    }

    fun keystoreSecurityLevel(alias: String): String = runCatching {
        val key = keyStore().getKey(alias, null) as? SecretKey ?: return@runCatching "missing"
        val info = SecretKeyFactory.getInstance(key.algorithm, "AndroidKeyStore")
            .getKeySpec(key, KeyInfo::class.java) as KeyInfo
        if (Build.VERSION.SDK_INT >= 31) {
            when (info.securityLevel) {
                KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT -> "trusted-environment"
                KeyProperties.SECURITY_LEVEL_STRONGBOX -> "strongbox"
                KeyProperties.SECURITY_LEVEL_SOFTWARE -> "software"
                else -> "unknown"
            }
        } else if (info.isInsideSecureHardware) "hardware-backed" else "software"
    }.getOrDefault("unknown")

    private fun encryptWithKeystore(alias: String, plaintext: ByteArray): ByteArray {
        val store = keyStore()
        val exists = store.containsAlias(alias)
        check(exists || preferences.getString(PIN_BLOB, null) == null) {
            "PIN wrapping key is unavailable; refusing key replacement"
        }
        val key = if (exists) {
            store.getKey(alias, null) as? SecretKey ?: error("PIN wrapping key is unavailable")
        } else {
            val generator = KeyGenerator.getInstance("AES", "AndroidKeyStore")
            generator.init(
                KeyGenParameterSpec.Builder(
                    alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256).setRandomizedEncryptionRequired(true).build()
            )
            generator.generateKey()
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        return cipher.iv + cipher.doFinal(plaintext)
    }

    private fun decryptWithKeystore(alias: String, envelope: ByteArray): ByteArray {
        check(envelope.size > GCM_IV_BYTES + GCM_TAG_BYTES) { "Protected PIN verifier is malformed" }
        val key = keyStore().getKey(alias, null) as? SecretKey
            ?: error("Protected PIN Keystore key is missing")
        val iv = envelope.copyOfRange(0, GCM_IV_BYTES)
        val ciphertext = envelope.copyOfRange(GCM_IV_BYTES, envelope.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        return cipher.doFinal(ciphertext).also { iv.fill(0); ciphertext.fill(0) }
    }

    private fun derivePin(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, PIN_ITERATIONS, PIN_HASH_BYTES * 8)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally { spec.clearPassword() }
    }

    private fun requireValidPin(pin: String) {
        require(pin.matches(Regex("[0-9]{4}|[0-9]{6}"))) { "Master PIN must contain exactly 4 or 6 digits" }
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    private fun pinWrapAlias() = PIN_WRAP_ALIAS + "." + aliasNamespace
    private fun biometricAlias() = BIOMETRIC_ALIAS + "." + aliasNamespace
    private fun noteAlias(noteId: String): String =
        NOTE_KEY_ALIAS + "." + aliasNamespace + "." + sha256(noteId.encodeToByteArray()).take(16).joinToString("") {
            (it.toInt() and 0xff).toString(16).padStart(2, '0')
        }
    private fun sha256(value: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(value)

    companion object {
        private const val PIN_WRAP_ALIAS = "vibesync.vault.pin.wrap.v1"
        private const val BIOMETRIC_ALIAS = "vibesync.vault.biometric.v1"
        private const val NOTE_KEY_ALIAS = "vibesync.vault.note.v1"
        private const val PIN_BLOB = "master_pin_verifier"
        private const val PIN_FAILURES = "master_pin_failures"
        private const val PIN_LOCKED_UNTIL = "master_pin_locked_until"
        private const val APP_LOCK_ENABLED = "app_lock_enabled"
        private const val AUTO_LOCK_TIMEOUT = "auto_lock_timeout"
        private const val BACKGROUND_AT = "app_background_at"
        private const val BIOMETRIC_BLOB = "biometric_challenge"
        private const val LEGACY_KEYS_MIGRATED = "legacy_locked_note_keys_migrated"
        private const val PIN_ITERATIONS = 600_000
        private const val PIN_SALT_BYTES = 16
        private const val PIN_HASH_BYTES = 32
        private const val PIN_FAILURE_THRESHOLD = 5
        private const val MAX_PIN_LOCKOUT_MILLIS = 15 * 60_000L
        private const val GCM_IV_BYTES = 12
        private const val GCM_TAG_BYTES = 16
        private val BIOMETRIC_CHALLENGE = "vibesync.biometric.challenge.v1".encodeToByteArray()
        private val NOTE_KEY_CHALLENGE = "vibesync.note.key.binding.v1".encodeToByteArray()
    }
}
