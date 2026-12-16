package com.vibesync.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import net.zetetic.database.sqlcipher.SQLiteDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class SqlCipherFts5SmokeTest {
    @Test
    fun encryptedDatabaseSupportsFts5() {
        System.loadLibrary("sqlcipher")

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseFile = File(context.cacheDir, "vibesync-sqlcipher-smoke.db")
        databaseFile.delete()

        val key = "VibeSync-Step1-Smoke-Key".encodeToByteArray()
        val database = SQLiteDatabase.openOrCreateDatabase(
            databaseFile,
            key,
            null,
            null,
            null
        )

        try {
            database.execSQL(
                "CREATE VIRTUAL TABLE notes_fts USING fts5(title, body)"
            )
            database.execSQL(
                "INSERT INTO notes_fts(title, body) VALUES (?, ?)",
                arrayOf("VibeSync", "private local notes")
            )

            database.rawQuery(
                "SELECT COUNT(*) FROM notes_fts WHERE notes_fts MATCH ?",
                arrayOf("private")
            ).use { cursor ->
                assertTrue("FTS5 query should return a row", cursor.moveToFirst())
                assertEquals(1, cursor.getInt(0))
            }

            database.rawQuery("PRAGMA cipher_version", null).use { cursor ->
                assertTrue("SQLCipher version should be available", cursor.moveToFirst())
                assertFalse(cursor.getString(0).isNullOrBlank())
            }

            database.close()
            val header = databaseFile.inputStream().use { input ->
                ByteArray(15).also { input.read(it) }
            }
            assertFalse(
                "Encrypted database must not have the plaintext SQLite header",
                header.contentEquals("SQLite format 3".encodeToByteArray())
            )
        } finally {
            if (database.isOpen) database.close()
            databaseFile.delete()
        }
    }
}
