package com.vibesync.android.navigation

import com.vibesync.shared.data.NotesRepository
import com.vibesync.shared.data.SqlDatabase
import com.vibesync.shared.data.SqlValue

/**
 * Android-only local revision retention. The SQL operations run directly against the
 * app's SQLCipher-backed database and do not add a shared/iOS repository API.
 */
internal object AndroidRevisionRetention {
    private const val NINETY_DAYS_MILLIS = 90L * 24L * 60L * 60L * 1000L

    fun pruneNote(
        database: SqlDatabase,
        noteId: String,
        olderThanMillis: Long,
        maxCount: Int
    ) {
        require(noteId.isNotBlank())
        require(maxCount >= 0)
        database.transaction {
            pruneInsideTransaction(database, noteId, olderThanMillis, maxCount)
        }
    }

    fun pruneAll(database: SqlDatabase, isPremium: Boolean, nowMillis: Long) {
        val olderThan = if (isPremium) nowMillis - NINETY_DAYS_MILLIS else Long.MIN_VALUE
        val maxCount = if (isPremium) 0 else 1
        database.transaction {
            val noteIds = database.query(
                "SELECT DISTINCT note_id FROM local_revisions"
            ).map { it.text("note_id") }
            noteIds.forEach { noteId ->
                pruneInsideTransaction(database, noteId, olderThan, maxCount)
            }
        }
    }

    private fun pruneInsideTransaction(
        database: SqlDatabase,
        noteId: String,
        olderThanMillis: Long,
        maxCount: Int
    ) {
        database.execute(
            "DELETE FROM local_revisions WHERE note_id = ? AND saved_at < ?",
            listOf(SqlValue.Text(noteId), SqlValue.Number(olderThanMillis))
        )
        if (maxCount > 0) {
            database.execute(
                """
                DELETE FROM local_revisions
                WHERE note_id = ?
                  AND rev_id NOT IN (
                    SELECT rev_id FROM local_revisions
                    WHERE note_id = ?
                    ORDER BY saved_at DESC
                    LIMIT ?
                  )
                """.trimIndent(),
                listOf(
                    SqlValue.Text(noteId),
                    SqlValue.Text(noteId),
                    SqlValue.Number(maxCount.toLong())
                )
            )
        }
    }
}

internal fun NotesRepository.pruneAndroidRevisions(
    database: SqlDatabase?,
    noteId: String,
    olderThanMillis: Long,
    maxCount: Int
) {
    if (database == null) return
    AndroidRevisionRetention.pruneNote(database, noteId, olderThanMillis, maxCount)
    notifyExternalDatabaseMutation()
}
