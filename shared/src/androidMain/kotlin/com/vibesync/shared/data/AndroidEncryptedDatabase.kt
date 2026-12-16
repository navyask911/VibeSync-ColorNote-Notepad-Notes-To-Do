package com.vibesync.shared.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import net.zetetic.database.sqlcipher.SQLiteConnection
import net.zetetic.database.sqlcipher.SQLiteDatabase
import net.zetetic.database.sqlcipher.SQLiteDatabaseHook
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec

/**
 * SQLCipher-only Android persistence. A random 256-bit database key is wrapped by an
 * Android Keystore AES/GCM key; only IV+ciphertext are stored in app-private preferences.
 */
object AndroidEncryptedDatabase {
    private const val KEY_ALIAS = "vibesync.database.wrap.v1"
    private const val PREFS = "vibesync.protected.database.key"
    private const val PREF_KEY = "wrapped_key"

    fun open(context: Context, databaseName: String = "vibesync.db"): SqlDatabase {
        require(databaseName.endsWith(".db")) { "Database name must use the .db suffix" }
        System.loadLibrary("sqlcipher")
        val appContext = context.applicationContext
        val file = appContext.getDatabasePath(databaseName)
        file.parentFile?.let { parent ->
            if (!parent.exists() && !parent.mkdirs()) error("Cannot create database directory")
        }
        val key = AndroidDatabaseKeyStore(appContext).loadOrCreate(databaseExists = file.exists())
        try {
            // The secret is a uniformly random 256-bit key, not a human passphrase.
            // Feed it as SQLCipher's raw-key BLOB via the pre-key hook to avoid PBKDF2
            // passphrase stretching on every open. The iOS adapter uses the same key form.
            val keyHex = key.joinToString(separator = "") {
                it.toUByte().toString(16).padStart(2, '0')
            }
            val keyHook = object : SQLiteDatabaseHook {
                override fun preKey(connection: SQLiteConnection) {
                    connection.executeForString("PRAGMA key = \"x'$keyHex'\"", null, null)
                }

                override fun postKey(connection: SQLiteConnection) = Unit
            }
            val database = SQLiteDatabase.openOrCreateDatabase(
                file,
                null as ByteArray?,
                null,
                null,
                keyHook
            )
            val connection = AndroidSqlDatabase(database)
            check(connection.cipherVersion().isNotBlank()) {
                "SQLCipher is not active; refusing database access"
            }
            connection.execute("PRAGMA foreign_keys = ON")
            NotesSchema.migrate(connection)
            return connection
        } finally {
            key.fill(0)
        }
    }

    private class AndroidDatabaseKeyStore(private val context: Context) {
        fun loadOrCreate(databaseExists: Boolean): ByteArray {
            val preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val wrapped = preferences.getString(PREF_KEY, null)
            val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            val aliasExists = store.containsAlias(KEY_ALIAS)

            if (wrapped != null) {
                check(aliasExists) { "Protected database key is missing from Android Keystore" }
                val payload = Base64.decode(wrapped, Base64.NO_WRAP)
                check(payload.size > 12 + 16) { "Protected database key payload is invalid" }
                val iv = payload.copyOfRange(0, 12)
                val ciphertext = payload.copyOfRange(12, payload.size)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(
                    Cipher.DECRYPT_MODE,
                    store.getKey(KEY_ALIAS, null),
                    GCMParameterSpec(128, iv)
                )
                return cipher.doFinal(ciphertext).also {
                    check(it.size == 32) { "Database key must be 256 bits" }
                }
            }

            // Never mint a replacement key for an existing encrypted database.
            check(!aliasExists) { "Wrapped database key is missing; refusing to replace it" }
            check(!databaseExists) { "Encrypted database exists but its protected key is missing; refusing key replacement" }
            val generator = KeyGenerator.getInstance("AES", "AndroidKeyStore")
            generator.init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setRandomizedEncryptionRequired(true)
                    .setKeySize(256)
                    .build()
            )
            val wrappingKey = generator.generateKey()
            val databaseKey = ByteArray(32).also { SecureRandom().nextBytes(it) }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, wrappingKey)
            val payload = cipher.iv + cipher.doFinal(databaseKey)
            val persisted = preferences.edit()
                .putString(PREF_KEY, Base64.encodeToString(payload, Base64.NO_WRAP))
                .commit()
            if (!persisted) {
                databaseKey.fill(0)
                error("Unable to persist wrapped database key")
            }
            return databaseKey
        }
    }

    private class AndroidSqlDatabase(private val database: SQLiteDatabase) : SqlDatabase {
        override fun execute(sql: String, arguments: List<SqlValue>) {
            database.execSQL(sql, arguments.map { it.toAndroidArgument() }.toTypedArray())
        }

        override fun query(sql: String, arguments: List<SqlValue>): List<SqlRow> {
            val cursor = database.rawQuery(sql, arguments.map { it.toQueryArgument() }.toTypedArray())
            return cursor.use { result ->
                buildList {
                    while (result.moveToNext()) {
                        val values = linkedMapOf<String, SqlValue>()
                        for (index in 0 until result.columnCount) {
                            val value = when (result.getType(index)) {
                                android.database.Cursor.FIELD_TYPE_INTEGER ->
                                    SqlValue.Number(result.getLong(index))
                                android.database.Cursor.FIELD_TYPE_FLOAT ->
                                    SqlValue.Decimal(result.getDouble(index))
                                android.database.Cursor.FIELD_TYPE_BLOB ->
                                    SqlValue.Bytes(result.getBlob(index))
                                android.database.Cursor.FIELD_TYPE_NULL -> SqlValue.Null
                                else -> SqlValue.Text(result.getString(index) ?: "")
                            }
                            values[result.getColumnName(index)] = value
                        }
                        add(SqlRow(values))
                    }
                }
            }
        }

        override fun <T> transaction(block: () -> T): T {
            database.beginTransaction()
            return try {
                val result = block()
                database.setTransactionSuccessful()
                result
            } finally {
                database.endTransaction()
            }
        }

        override fun cipherVersion(): String =
            query("PRAGMA cipher_version").firstOrNull()?.text("cipher_version").orEmpty()

        override fun close() = database.close()

        private fun SqlValue.toAndroidArgument(): Any? = when (this) {
            is SqlValue.Text -> value
            is SqlValue.Number -> value
            is SqlValue.Decimal -> value
            is SqlValue.Bytes -> value
            SqlValue.Null -> null
        }

        private fun SqlValue.toQueryArgument(): String = when (this) {
            is SqlValue.Text -> value
            is SqlValue.Number -> value.toString()
            is SqlValue.Decimal -> value.toString()
            is SqlValue.Bytes -> Base64.encodeToString(value, Base64.NO_WRAP)
            SqlValue.Null -> ""
        }
    }
}
