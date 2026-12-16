package com.vibesync.shared.data

import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.get
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.cstr
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.set
import kotlinx.cinterop.value
import platform.CoreFoundation.CFDataCreate
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionarySetValue
import platform.CoreFoundation.CFMutableDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFStringCreateWithCString
import platform.CoreFoundation.CFDataGetBytePtr
import platform.CoreFoundation.CFDataGetLength
import platform.CoreFoundation.CFDataRef
import platform.CoreFoundation.kCFAllocatorDefault
import platform.CoreFoundation.CFDictionaryRef
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFStringEncodingUTF8
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSLibraryDirectory
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDomainMask
import platform.Security.SecItemAdd
import platform.Security.SecItemDelete
import platform.Security.SecItemCopyMatching
import platform.Security.SecRandomCopyBytes
import platform.Security.errSecDuplicateItem
import platform.Security.errSecItemNotFound
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecRandomDefault
import platform.Security.kSecReturnData
import platform.Security.kSecValueData
import com.vibesync.sqlcipher.SQLITE_BLOB
import com.vibesync.sqlcipher.SQLITE_DONE
import com.vibesync.sqlcipher.SQLITE_FLOAT
import com.vibesync.sqlcipher.SQLITE_INTEGER
import com.vibesync.sqlcipher.SQLITE_OK
import com.vibesync.sqlcipher.SQLITE_OPEN_CREATE
import com.vibesync.sqlcipher.SQLITE_OPEN_READWRITE
import com.vibesync.sqlcipher.SQLITE_ROW
import com.vibesync.sqlcipher.SQLITE_TEXT
import cnames.structs.sqlite3
import com.vibesync.sqlcipher.sqlite3_bind_blob
import com.vibesync.sqlcipher.sqlite3_bind_double
import com.vibesync.sqlcipher.sqlite3_bind_int64
import com.vibesync.sqlcipher.sqlite3_bind_null
import com.vibesync.sqlcipher.sqlite3_bind_text
import com.vibesync.sqlcipher.sqlite3_close
import com.vibesync.sqlcipher.sqlite3_column_blob
import com.vibesync.sqlcipher.sqlite3_column_bytes
import com.vibesync.sqlcipher.sqlite3_column_count
import com.vibesync.sqlcipher.sqlite3_column_double
import com.vibesync.sqlcipher.sqlite3_column_int64
import com.vibesync.sqlcipher.sqlite3_column_name
import com.vibesync.sqlcipher.sqlite3_column_text
import com.vibesync.sqlcipher.sqlite3_column_type
import com.vibesync.sqlcipher.sqlite3_errmsg
import com.vibesync.sqlcipher.sqlite3_finalize
import com.vibesync.sqlcipher.sqlite3_open_v2
import com.vibesync.sqlcipher.sqlite3_prepare_v2
import com.vibesync.sqlcipher.sqlite3_step
import cnames.structs.sqlite3_stmt

private const val KEYCHAIN_SERVICE = "com.vibesyncro.vibesync.database"
private const val KEYCHAIN_ACCOUNT = "sqlcipher-256-bit-key"

@OptIn(ExperimentalForeignApi::class)
internal object IosDatabaseKeyStore {
    fun loadOrCreate(databaseExists: Boolean): ByteArray {
        val query = keychainQuery(includeReturnData = true)
        try {
            memScoped {
                val result = alloc<CFTypeRefVar>()
                val status = SecItemCopyMatching(query as CFDictionaryRef, result.ptr)
                if (status == errSecSuccess) {
                    val data = result.value as? CFDataRef ?: error("Keychain returned invalid key data")
                    try {
                        check(CFDataGetLength(data).toInt() == 32) { "Stored database key is not 256 bits" }
                        return CFDataGetBytePtr(data)!!.reinterpret<ByteVar>().readBytes(32)
                    } finally {
                        CFRelease(data)
                    }
                }
                check(status == errSecItemNotFound) { "Keychain read failed with status $status" }
                check(!databaseExists) {
                    "Encrypted database exists but its Keychain key is missing; refusing key replacement"
                }
            }
        } finally {
            CFRelease(query)
        }

        val key = ByteArray(32)
        val randomStatus = key.usePinned { pinned ->
            SecRandomCopyBytes(kSecRandomDefault, key.size.toULong(), pinned.addressOf(0))
        }
        check(randomStatus == errSecSuccess) { "Secure random key generation failed" }

        val keyData = key.usePinned { pinned ->
            CFDataCreate(
                kCFAllocatorDefault,
                pinned.addressOf(0).reinterpret<UByteVar>(),
                key.size.toLong()
            ) ?: error("Unable to create Keychain key data")
        }
        val add = keychainQuery(includeReturnData = false, keyData = keyData, includeAccessibility = true)
        CFRelease(keyData)
        val addStatus = try {
            SecItemAdd(add as CFDictionaryRef, null)
        } finally {
            CFRelease(add)
        }
        if (addStatus == errSecDuplicateItem) {
            key.fill(0)
            return loadOrCreate(databaseExists)
        }
        if (addStatus != errSecSuccess) {
            key.fill(0)
            error("Keychain write failed with status $addStatus")
        }
        return key
    }

    internal fun readKeyForTest(): ByteArray {
        val query = keychainQuery(includeReturnData = true)
        try {
            memScoped {
                val result = alloc<CFTypeRefVar>()
                check(SecItemCopyMatching(query as CFDictionaryRef, result.ptr) == errSecSuccess) {
                    "Unable to read test Keychain key"
                }
                val data = result.value as? CFDataRef ?: error("Keychain returned invalid test key data")
                try {
                    val length = CFDataGetLength(data).toInt()
                    return CFDataGetBytePtr(data)!!.reinterpret<ByteVar>().readBytes(length)
                } finally {
                    CFRelease(data)
                }
            }
        } finally {
            CFRelease(query)
        }
    }

    internal fun deleteKeyForTest() {
        val query = keychainQuery(includeReturnData = false)
        try {
            check(SecItemDelete(query as CFDictionaryRef) == errSecSuccess) {
                "Unable to delete test Keychain key"
            }
        } finally {
            CFRelease(query)
        }
    }

    internal fun addKeyForTest(bytes: ByteArray) {
        val data = bytes.usePinned { pinned ->
            CFDataCreate(
                kCFAllocatorDefault,
                pinned.addressOf(0).reinterpret<UByteVar>(),
                bytes.size.toLong()
            ) ?: error("Unable to create test Keychain data")
        }
        val query = keychainQuery(
            includeReturnData = false,
            keyData = data,
            includeAccessibility = true
        )
        CFRelease(data)
        try {
            check(SecItemAdd(query as CFDictionaryRef, null) == errSecSuccess) {
                "Unable to add test Keychain key"
            }
        } finally {
            CFRelease(query)
        }
    }

    /**
     * Build the actual CFDictionaryRef expected by Security.framework. Do not use
     * NSDictionary casts here: Kotlin/Native bridges NSDictionary through a map proxy,
     * which is not a Core Foundation C pointer.
     */
    private fun keychainQuery(
        includeReturnData: Boolean,
        keyData: CFDataRef? = null,
        includeAccessibility: Boolean = false
    ): CFMutableDictionaryRef = memScoped {
        val query = CFDictionaryCreateMutable(
            kCFAllocatorDefault,
            0,
            kCFTypeDictionaryKeyCallBacks.ptr,
            kCFTypeDictionaryValueCallBacks.ptr
        ) ?: error("Unable to allocate Keychain query dictionary")

        val service = CFStringCreateWithCString(
            kCFAllocatorDefault,
            KEYCHAIN_SERVICE.cstr.ptr,
            kCFStringEncodingUTF8
        ) ?: error("Unable to create Keychain service string")
        val account = CFStringCreateWithCString(
            kCFAllocatorDefault,
            KEYCHAIN_ACCOUNT.cstr.ptr,
            kCFStringEncodingUTF8
        ) ?: error("Unable to create Keychain account string")

        CFDictionarySetValue(query, kSecClass, kSecClassGenericPassword)
        CFDictionarySetValue(query, kSecAttrService, service)
        CFDictionarySetValue(query, kSecAttrAccount, account)
        if (includeReturnData) {
            CFDictionarySetValue(query, kSecReturnData, kCFBooleanTrue)
            CFDictionarySetValue(query, kSecMatchLimit, kSecMatchLimitOne)
        }
        if (includeAccessibility) {
            CFDictionarySetValue(query, kSecAttrAccessible, kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly)
        }
        if (keyData != null) {
            CFDictionarySetValue(query, kSecValueData, keyData)
        }

        // CFDictionary retains keys and values through the supplied type callbacks.
        CFRelease(service)
        CFRelease(account)
        query
    }
}

/**
 * SQLCipher.swift's public C module is imported into this Apple KMP source set through
 * the Kotlin/Native SQLCipher cinterop definition. No system sqlite3 library or unencrypted persistence driver is used.
 */
@OptIn(ExperimentalForeignApi::class)
class IosEncryptedDatabase private constructor(
    private val handle: CPointer<sqlite3>,
    val databasePath: String
) : SqlDatabase {
    override fun execute(sql: String, arguments: List<SqlValue>) {
        withStatement(sql, arguments) { statement ->
            var code = sqlite3_step(statement)
            while (code == SQLITE_ROW) code = sqlite3_step(statement)
            check(code == SQLITE_DONE) { databaseError() }
        }
    }

    override fun query(sql: String, arguments: List<SqlValue>): List<SqlRow> =
        withStatement(sql, arguments) { statement ->
            buildList {
                while (true) {
                    when (sqlite3_step(statement)) {
                        SQLITE_ROW -> {
                            val values = linkedMapOf<String, SqlValue>()
                            for (index in 0 until sqlite3_column_count(statement)) {
                                val name = sqlite3_column_name(statement, index)?.toKString().orEmpty()
                                val value = when (sqlite3_column_type(statement, index)) {
                                    SQLITE_INTEGER -> SqlValue.Number(sqlite3_column_int64(statement, index))
                                    SQLITE_FLOAT -> SqlValue.Decimal(sqlite3_column_double(statement, index))
                                    SQLITE_TEXT -> SqlValue.Text(
                                        sqlite3_column_text(statement, index)
                                            ?.reinterpret<ByteVar>()?.toKString().orEmpty()
                                    )
                                    SQLITE_BLOB -> {
                                        val count = sqlite3_column_bytes(statement, index)
                                        val pointer = sqlite3_column_blob(statement, index)?.reinterpret<ByteVar>()
                                        SqlValue.Bytes(
                                            if (pointer == null || count <= 0) byteArrayOf() else pointer.readBytes(count)
                                        )
                                    }
                                    else -> SqlValue.Null
                                }
                                values[name] = value
                            }
                            add(SqlRow(values))
                        }
                        SQLITE_DONE -> break
                        else -> error(databaseError())
                    }
                }
            }
        }

    override fun <T> transaction(block: () -> T): T {
        execute("BEGIN IMMEDIATE")
        return try {
            val result = block()
            execute("COMMIT")
            result
        } catch (failure: Throwable) {
            runCatching { execute("ROLLBACK") }
            throw failure
        }
    }

    override fun cipherVersion(): String =
        query("PRAGMA cipher_version").firstOrNull()?.text("cipher_version").orEmpty()

    override fun close() {
        check(sqlite3_close(handle) == SQLITE_OK) { databaseError() }
    }

    fun hasPlaintextSqliteHeader(): Boolean {
        val contents = NSFileManager.defaultManager.contentsAtPath(databasePath) ?: return true
        val data = contents as CFDataRef
        if (CFDataGetLength(data).toInt() < 15) return true
        val bytes = CFDataGetBytePtr(data) ?: return true
        return bytes.reinterpret<ByteVar>().readBytes(15).decodeToString() == "SQLite format 3"
    }

    fun containsPlaintext(value: String): Boolean {
        val contents = NSFileManager.defaultManager.contentsAtPath(databasePath) ?: return true
        val data = contents as CFDataRef
        val length = CFDataGetLength(data).toInt()
        val bytes = CFDataGetBytePtr(data) ?: return true
        return bytes.reinterpret<ByteVar>().readBytes(length)
            .decodeToString(throwOnInvalidSequence = false)
            .contains(value)
    }

    private fun databaseError(): String =
        sqlite3_errmsg(handle)?.toKString() ?: "SQLCipher operation failed"

    private inline fun <T> withStatement(
        sql: String,
        arguments: List<SqlValue>,
        block: (CPointer<sqlite3_stmt>) -> T
    ): T = memScoped {
        val statementRef = alloc<CPointerVar<sqlite3_stmt>>()
        val prepareCode = sqlite3_prepare_v2(handle, sql.cstr.ptr, -1, statementRef.ptr, null)
        check(prepareCode == SQLITE_OK && statementRef.value != null) { databaseError() }
        val statement = statementRef.value!!
        try {
            for ((offset, value) in arguments.withIndex()) {
                val index = offset + 1
                when (value) {
                    is SqlValue.Text -> {
                        val text = value.value.cstr
                        check(sqlite3_bind_text(statement, index, text.ptr, -1, null) == SQLITE_OK) {
                            databaseError()
                        }
                    }
                    is SqlValue.Number -> check(
                        sqlite3_bind_int64(statement, index, value.value) == SQLITE_OK
                    ) { databaseError() }
                    is SqlValue.Decimal -> check(
                        sqlite3_bind_double(statement, index, value.value) == SQLITE_OK
                    ) { databaseError() }
                    is SqlValue.Bytes -> {
                        val buffer = allocArray<ByteVar>(maxOf(1, value.value.size))
                        value.value.forEachIndexed { byteIndex, byte -> buffer[byteIndex] = byte }
                        check(
                            sqlite3_bind_blob(statement, index, buffer, value.value.size, null) == SQLITE_OK
                        ) { databaseError() }
                    }
                    SqlValue.Null -> check(sqlite3_bind_null(statement, index) == SQLITE_OK) {
                        databaseError()
                    }
                }
            }
            block(statement)
        } finally {
            sqlite3_finalize(statement)
        }
    }

    companion object {
        fun open(databaseName: String = "vibesync.db"): IosEncryptedDatabase {
            require(databaseName.endsWith(".db"))
            val directory = NSSearchPathForDirectoriesInDomains(
                NSLibraryDirectory, NSUserDomainMask, true
            ).firstOrNull() as? String ?: error("Application Library directory unavailable")
            val path = "$directory/$databaseName"
            val databaseExists = NSFileManager.defaultManager.fileExistsAtPath(path)
            val key = IosDatabaseKeyStore.loadOrCreate(databaseExists)
            val database = memScoped {
                val output = alloc<CPointerVar<sqlite3>>()
                val openCode = sqlite3_open_v2(
                    path.cstr.ptr,
                    output.ptr,
                    SQLITE_OPEN_READWRITE or SQLITE_OPEN_CREATE,
                    null
                )
                check(openCode == SQLITE_OK && output.value != null) {
                    "Unable to open SQLCipher database (code $openCode)"
                }
                val handle = output.value!!
                val keyHex = key.joinToString(separator = "") { it.toUByte().toString(16).padStart(2, '0') }
                key.fill(0)
                val keyStatement = alloc<CPointerVar<sqlite3_stmt>>()
                val keySql = "PRAGMA key = \"x'$keyHex'\""
                val prepareKeyCode = sqlite3_prepare_v2(handle, keySql.cstr.ptr, -1, keyStatement.ptr, null)
                if (prepareKeyCode != SQLITE_OK || keyStatement.value == null) {
                    sqlite3_close(handle)
                    error("Unable to prepare SQLCipher key")
                }
                val keyCode = sqlite3_step(keyStatement.value!!)
                sqlite3_finalize(keyStatement.value!!)
                if (keyCode != SQLITE_DONE) {
                    sqlite3_close(handle)
                    error("Unable to apply SQLCipher key (code $keyCode)")
                }
                IosEncryptedDatabase(handle, path)
            }
            if (database.cipherVersion().isBlank()) {
                database.close()
                error("SQLCipher is not active; refusing database access")
            }
            database.execute("PRAGMA foreign_keys = ON")
            NotesSchema.migrate(database)
            return database
        }
    }
}
