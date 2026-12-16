package com.vibesync.shared

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class Fts5SmokeTest {
    @Test
    fun bundledSqliteCreatesAndQueriesFts5Index() {
        val connection = BundledSQLiteDriver().open(":memory:")
        try {
            connection.prepare(
                "CREATE VIRTUAL TABLE notes_fts USING fts5(title, body)"
            ).use { statement ->
                statement.step()
            }

            connection.prepare(
                "INSERT INTO notes_fts(title, body) VALUES (?, ?)"
            ).use { statement ->
                statement.bindText(1, "VibeSync")
                statement.bindText(2, "private local notes")
                statement.step()
            }

            connection.prepare(
                "SELECT COUNT(*) FROM notes_fts WHERE notes_fts MATCH ?"
            ).use { statement ->
                statement.bindText(1, "private")
                assertTrue(statement.step())
                assertEquals(1L, statement.getLong(0))
            }
        } finally {
            connection.close()
        }
    }
}
