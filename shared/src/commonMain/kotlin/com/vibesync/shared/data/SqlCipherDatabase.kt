package com.vibesync.shared.data

/** Database values are intentionally small and portable across the Android and Apple SQLCipher adapters. */
sealed interface SqlValue {
    data class Text(val value: String) : SqlValue
    data class Number(val value: Long) : SqlValue
    data class Decimal(val value: Double) : SqlValue
    data class Bytes(val value: ByteArray) : SqlValue
    data object Null : SqlValue
}

data class SqlRow(private val values: Map<String, SqlValue>) {
    operator fun get(column: String): SqlValue =
        values[column] ?: error("Missing database column: $column")

    fun text(column: String): String = when (val value = get(column)) {
        is SqlValue.Text -> value.value
        is SqlValue.Number -> value.value.toString()
        is SqlValue.Decimal -> value.value.toString()
        SqlValue.Null -> ""
        is SqlValue.Bytes -> value.value.decodeToString()
    }

    fun long(column: String): Long = when (val value = get(column)) {
        is SqlValue.Number -> value.value
        is SqlValue.Text -> value.value.toLong()
        is SqlValue.Decimal -> value.value.toLong()
        else -> 0L
    }

    fun bool(column: String): Boolean = long(column) != 0L

    fun bytes(column: String): ByteArray = when (val value = get(column)) {
        is SqlValue.Bytes -> value.value
        is SqlValue.Text -> value.value.encodeToByteArray()
        else -> byteArrayOf()
    }

    fun nullableLong(column: String): Long? =
        if (get(column) == SqlValue.Null) null else long(column)
}

/**
 * A deliberately narrow SQL surface. Implementations must be backed by SQLCipher for
 * application persistence; the JVM implementation is blocked until ADR 0002 is approved.
 */
interface SqlDatabase : AutoCloseable {
    fun execute(sql: String, arguments: List<SqlValue> = emptyList())
    fun query(sql: String, arguments: List<SqlValue> = emptyList()): List<SqlRow>
    fun <T> transaction(block: () -> T): T
    fun cipherVersion(): String
    override fun close()
}

object NotesSchema {
    const val VERSION = 4

    fun migrate(database: SqlDatabase) {
        database.execute("PRAGMA foreign_keys = ON")
        var currentVersion = database.query("PRAGMA user_version")
            .firstOrNull()?.long("user_version") ?: 0L
        check(currentVersion <= VERSION.toLong()) {
            "Database schema version $currentVersion is newer than supported version $VERSION"
        }
        // Apply additive migrations sequentially to preserve all existing encrypted records.
        if (currentVersion == 1L) {
            database.transaction {
                database.execute("ALTER TABLE notes ADD COLUMN is_complete INTEGER NOT NULL DEFAULT 0 CHECK(is_complete IN (0, 1))")
                database.execute("PRAGMA user_version = 2")
            }
            currentVersion = 2L
        }
        if (currentVersion == 2L) {
            database.transaction {
                database.execute("ALTER TABLE notes ADD COLUMN body_format TEXT NOT NULL DEFAULT ''")
                database.execute("PRAGMA user_version = 3")
            }
            currentVersion = 3L
        }
        if (currentVersion == 3L) {
            database.transaction {
                database.execute(
                    """
                    CREATE TABLE IF NOT EXISTS note_vault_keys (
                        note_id TEXT PRIMARY KEY NOT NULL REFERENCES notes(id) ON DELETE CASCADE,
                        key_alias TEXT NOT NULL,
                        nonce BLOB NOT NULL,
                        challenge_ciphertext BLOB NOT NULL,
                        created_at INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                database.execute("PRAGMA user_version = $VERSION")
            }
            currentVersion = VERSION.toLong()
        }
        // A current encrypted database needs no DDL on every open.
        if (currentVersion == VERSION.toLong()) return

        database.transaction {
            database.execute(
                """
                CREATE TABLE IF NOT EXISTS notes (
                    id TEXT PRIMARY KEY NOT NULL,
                    type TEXT NOT NULL CHECK(type IN ('TEXT', 'CHECKLIST')),
                    title TEXT NOT NULL DEFAULT '',
                    body_cipher BLOB NOT NULL,
                    color_id TEXT NOT NULL,
                    is_pinned INTEGER NOT NULL DEFAULT 0 CHECK(is_pinned IN (0, 1)),
                    is_locked INTEGER NOT NULL DEFAULT 0 CHECK(is_locked IN (0, 1)),
                    is_complete INTEGER NOT NULL DEFAULT 0 CHECK(is_complete IN (0, 1)),
                    body_format TEXT NOT NULL DEFAULT '',
                    status TEXT NOT NULL DEFAULT 'ACTIVE'
                        CHECK(status IN ('ACTIVE', 'ARCHIVED', 'TRASH')),
                    created_at INTEGER NOT NULL,
                    updated_at INTEGER NOT NULL,
                    deleted_at INTEGER NULL
                )
                """.trimIndent()
            )
            database.execute(
                "CREATE INDEX IF NOT EXISTS idx_notes_status_pinned_updated " +
                    "ON notes(status, is_pinned, updated_at)"
            )
            database.execute(
                """
                CREATE TABLE IF NOT EXISTS checklist_items (
                    id TEXT PRIMARY KEY NOT NULL,
                    note_id TEXT NOT NULL REFERENCES notes(id) ON DELETE CASCADE,
                    content TEXT NOT NULL,
                    is_checked INTEGER NOT NULL DEFAULT 0 CHECK(is_checked IN (0, 1)),
                    sort_order INTEGER NOT NULL,
                    updated_at INTEGER NOT NULL
                )
                """.trimIndent()
            )
            database.execute(
                "CREATE INDEX IF NOT EXISTS idx_checklist_note_order " +
                    "ON checklist_items(note_id, sort_order)"
            )
            database.execute(
                """
                CREATE TABLE IF NOT EXISTS reminders (
                    id TEXT PRIMARY KEY NOT NULL,
                    note_id TEXT NOT NULL REFERENCES notes(id) ON DELETE CASCADE,
                    trigger_at INTEGER NOT NULL,
                    reminder_type TEXT NOT NULL CHECK(reminder_type IN ('ALARM', 'PIN')),
                    rrule TEXT NULL,
                    is_active INTEGER NOT NULL DEFAULT 1 CHECK(is_active IN (0, 1))
                )
                """.trimIndent()
            )
            database.execute(
                "CREATE INDEX IF NOT EXISTS idx_reminders_note ON reminders(note_id)"
            )
            database.execute(
                """
                CREATE TABLE IF NOT EXISTS tags (
                    tag_id TEXT PRIMARY KEY NOT NULL,
                    name TEXT NOT NULL UNIQUE COLLATE NOCASE
                )
                """.trimIndent()
            )
            database.execute(
                """
                CREATE TABLE IF NOT EXISTS note_tags (
                    note_id TEXT NOT NULL REFERENCES notes(id) ON DELETE CASCADE,
                    tag_id TEXT NOT NULL REFERENCES tags(tag_id) ON DELETE CASCADE,
                    PRIMARY KEY(note_id, tag_id)
                )
                """.trimIndent()
            )
            database.execute(
                """
                CREATE TABLE IF NOT EXISTS local_revisions (
                    rev_id TEXT PRIMARY KEY NOT NULL,
                    note_id TEXT NOT NULL REFERENCES notes(id) ON DELETE CASCADE,
                    snapshot_cipher BLOB NOT NULL,
                    saved_at INTEGER NOT NULL
                )
                """.trimIndent()
            )
            database.execute(
                """
                CREATE TABLE IF NOT EXISTS note_vault_keys (
                    note_id TEXT PRIMARY KEY NOT NULL REFERENCES notes(id) ON DELETE CASCADE,
                    key_alias TEXT NOT NULL,
                    nonce BLOB NOT NULL,
                    challenge_ciphertext BLOB NOT NULL,
                    created_at INTEGER NOT NULL
                )
                """.trimIndent()
            )
            database.execute(
                """
                CREATE VIRTUAL TABLE IF NOT EXISTS notes_fts USING fts5(
                    note_id UNINDEXED,
                    title,
                    body,
                    checklist_text,
                    tokenize = 'unicode61 remove_diacritics 2'
                )
                """.trimIndent()
            )
            database.execute("PRAGMA user_version = $VERSION")
        }
    }
}
