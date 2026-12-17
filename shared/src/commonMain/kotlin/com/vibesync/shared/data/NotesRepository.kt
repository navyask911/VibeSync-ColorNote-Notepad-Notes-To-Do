package com.vibesync.shared.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlin.random.Random

enum class NoteType { TEXT, CHECKLIST }
enum class NoteStatus { ACTIVE, ARCHIVED, TRASH }
enum class ReminderType { ALARM, PIN }

data class Note(
    val id: String,
    val type: NoteType,
    val title: String,
    val body: String,
    val colorId: String,
    val isPinned: Boolean,
    val isLocked: Boolean,
    val status: NoteStatus,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
    val isComplete: Boolean = false,
    val bodyFormat: String = ""
)

data class ChecklistItem(
    val id: String,
    val noteId: String,
    val content: String,
    val isChecked: Boolean,
    val sortOrder: Long,
    val updatedAt: Long
)

data class LocalReminder(
    val id: String,
    val noteId: String,
    val triggerAt: Long,
    val reminderType: ReminderType,
    val rrule: String? = null,
    val isActive: Boolean = true
)

data class NoteTag(val tagId: String, val name: String)
data class LocalRevision(val revisionId: String, val noteId: String, val snapshot: ByteArray, val savedAt: Long)
data class SearchHit(val noteId: String, val snippet: String)

data class EditorSnapshot(
    val noteId: String,
    val type: NoteType,
    val title: String,
    val body: String,
    val colorId: String,
    val isPinned: Boolean,
    val isLocked: Boolean,
    val items: List<ChecklistItem> = emptyList(),
    val isComplete: Boolean = false,
    val bodyFormat: String = ""
)

/**
 * Local-only repository. FTS changes and the source rows are committed in the same
 * SQLCipher transaction. The FTS projection is readable only after the encrypted
 * database has been successfully unlocked.
 */
class NotesRepository(
    private val database: SqlDatabase,
    private val now: () -> Long
) {
    private val invalidations = MutableStateFlow(0L)

    fun observeNotes(status: NoteStatus = NoteStatus.ACTIVE): Flow<List<Note>> =
        invalidations.map { listNotes(status) }

    fun listNotes(status: NoteStatus? = null): List<Note> {
        val sql = if (status == null) {
            "SELECT * FROM notes ORDER BY is_pinned DESC, updated_at DESC"
        } else {
            "SELECT * FROM notes WHERE status = ? ORDER BY is_pinned DESC, updated_at DESC"
        }
        val args = if (status == null) emptyList() else listOf(status.dbValue())
        return database.query(sql, args).map(::toNote)
    }

    fun getNote(noteId: String): Note? =
        database.query("SELECT * FROM notes WHERE id = ?", listOf(noteId.sql()))
            .firstOrNull()?.let(::toNote)

    fun createNote(
        type: NoteType = NoteType.TEXT,
        title: String = "",
        body: String = "",
        colorId: String = "yellow"
    ): Note {
        val timestamp = now()
        val note = Note(
            id = newUuid(),
            type = type,
            title = title,
            body = body,
            colorId = colorId,
            isPinned = false,
            isLocked = false,
            status = NoteStatus.ACTIVE,
            createdAt = timestamp,
            updatedAt = timestamp
        )
        saveNote(note)
        return note
    }

    fun saveNote(note: Note) {
        database.transaction {
            saveNoteInsideTransaction(note)
            refreshSearchProjection(note.id)
        }
        invalidate()
    }

    fun updateNote(noteId: String, transform: (Note) -> Note): Note {
        val current = getNote(noteId) ?: error("Note not found: $noteId")
        val updated = transform(current).copy(updatedAt = now())
        saveNote(updated)
        return updated
    }

    fun setStatus(noteId: String, status: NoteStatus) {
        val timestamp = now()
        database.transaction {
            database.execute(
                "UPDATE notes SET status = ?, deleted_at = ?, updated_at = ? WHERE id = ?",
                listOf(
                    status.name.sql(),
                    if (status == NoteStatus.TRASH) timestamp.number() else SqlValue.Null,
                    timestamp.number(),
                    noteId.sql()
                )
            )
        }
        invalidate()
    }

    /** Soft deletion is represented by status=TRASH. This method permanently deletes and cascades. */
    fun deleteNote(noteId: String) {
        database.transaction {
            database.execute("DELETE FROM notes_fts WHERE note_id = ?", listOf(noteId.sql()))
            database.execute("DELETE FROM notes WHERE id = ?", listOf(noteId.sql()))
        }
        invalidate()
    }

    /** Atomic editor snapshot write, including checklist replacement and FTS projection update. */
    fun saveEditorSnapshot(snapshot: EditorSnapshot) {
        val existing = getNote(snapshot.noteId)
        val timestamp = now()
        val note = Note(
            id = snapshot.noteId,
            type = snapshot.type,
            title = snapshot.title,
            body = snapshot.body,
            colorId = snapshot.colorId,
            isPinned = snapshot.isPinned,
            isLocked = snapshot.isLocked,
            status = existing?.status ?: NoteStatus.ACTIVE,
            createdAt = existing?.createdAt ?: timestamp,
            updatedAt = timestamp,
            deletedAt = existing?.deletedAt,
            isComplete = snapshot.isComplete,
            bodyFormat = snapshot.bodyFormat
        )
        database.transaction {
            saveNoteInsideTransaction(note)
            database.execute("DELETE FROM checklist_items WHERE note_id = ?", listOf(note.id.sql()))
            snapshot.items.forEach { item ->
                require(item.noteId == note.id) { "Checklist item belongs to a different note" }
                database.execute(
                    """
                    INSERT INTO checklist_items(id, note_id, content, is_checked, sort_order, updated_at)
                    VALUES (?, ?, ?, ?, ?, ?)
                    """.trimIndent(),
                    listOf(
                        item.id.sql(), note.id.sql(), item.content.sql(), item.isChecked.intValue(),
                        item.sortOrder.number(), timestamp.number()
                    )
                )
            }
            refreshSearchProjection(note.id)
        }
        invalidate()
    }

    fun listChecklistItems(noteId: String): List<ChecklistItem> =
        database.query(
            "SELECT * FROM checklist_items WHERE note_id = ? ORDER BY sort_order, updated_at",
            listOf(noteId.sql())
        ).map(::toChecklistItem)

    fun upsertChecklistItem(item: ChecklistItem) {
        database.transaction {
            database.execute(
                """
                INSERT INTO checklist_items(id, note_id, content, is_checked, sort_order, updated_at)
                VALUES (?, ?, ?, ?, ?, ?)
                ON CONFLICT(id) DO UPDATE SET
                    content=excluded.content, is_checked=excluded.is_checked,
                    sort_order=excluded.sort_order, updated_at=excluded.updated_at
                """.trimIndent(),
                listOf(
                    item.id.sql(), item.noteId.sql(), item.content.sql(), item.isChecked.intValue(),
                    item.sortOrder.number(), now().number()
                )
            )
            refreshSearchProjection(item.noteId)
        }
        invalidate()
    }

    fun deleteChecklistItem(itemId: String) {
        val parent = database.query(
            "SELECT note_id FROM checklist_items WHERE id = ?", listOf(itemId.sql())
        ).firstOrNull()?.text("note_id") ?: return
        database.transaction {
            database.execute("DELETE FROM checklist_items WHERE id = ?", listOf(itemId.sql()))
            refreshSearchProjection(parent)
        }
        invalidate()
    }

    // Reminder records are persistence-only in this step. No alarm or notification scheduler is created.
    fun upsertReminder(reminder: LocalReminder) {
        database.execute(
            """
            INSERT INTO reminders(id, note_id, trigger_at, reminder_type, rrule, is_active)
            VALUES (?, ?, ?, ?, ?, ?)
            ON CONFLICT(id) DO UPDATE SET
                note_id=excluded.note_id, trigger_at=excluded.trigger_at,
                reminder_type=excluded.reminder_type, rrule=excluded.rrule,
                is_active=excluded.is_active
            """.trimIndent(),
            listOf(
                reminder.id.sql(), reminder.noteId.sql(), reminder.triggerAt.number(),
                reminder.reminderType.name.sql(), reminder.rrule?.sql() ?: SqlValue.Null,
                reminder.isActive.intValue()
            )
        )
        invalidate()
    }

    fun listReminders(noteId: String): List<LocalReminder> =
        database.query("SELECT * FROM reminders WHERE note_id = ?", listOf(noteId.sql())).map {
            LocalReminder(
                id = it.text("id"),
                noteId = it.text("note_id"),
                triggerAt = it.long("trigger_at"),
                reminderType = ReminderType.valueOf(it.text("reminder_type")),
                rrule = if (it["rrule"] == SqlValue.Null) null else it.text("rrule"),
                isActive = it.bool("is_active")
            )
        }

    fun deleteReminder(reminderId: String) {
        database.execute("DELETE FROM reminders WHERE id = ?", listOf(reminderId.sql()))
        invalidate()
    }

    fun upsertTag(name: String): NoteTag {
        val normalized = name.trim()
        require(normalized.isNotEmpty()) { "Tag name cannot be empty" }
        database.execute(
            "INSERT INTO tags(tag_id, name) VALUES (?, ?) ON CONFLICT(name) DO NOTHING",
            listOf(newUuid().sql(), normalized.sql())
        )
        val row = database.query(
            "SELECT tag_id, name FROM tags WHERE name = ?",
            listOf(normalized.sql())
        ).firstOrNull() ?: error("Tag insert failed")
        invalidate()
        return NoteTag(row.text("tag_id"), row.text("name"))
    }

    fun listAllTags(): List<NoteTag> =
        database.query("SELECT tag_id, name FROM tags ORDER BY name COLLATE NOCASE")
            .map { NoteTag(it.text("tag_id"), it.text("name")) }

    fun addTagToNote(noteId: String, tagId: String) {
        database.execute(
            "INSERT OR IGNORE INTO note_tags(note_id, tag_id) VALUES (?, ?)",
            listOf(noteId.sql(), tagId.sql())
        )
        invalidate()
    }

    fun removeTagFromNote(noteId: String, tagId: String) {
        database.execute(
            "DELETE FROM note_tags WHERE note_id = ? AND tag_id = ?",
            listOf(noteId.sql(), tagId.sql())
        )
        invalidate()
    }

    fun listTags(noteId: String): List<NoteTag> =
        database.query(
            """
            SELECT t.tag_id, t.name
            FROM tags t INNER JOIN note_tags nt ON nt.tag_id = t.tag_id
            WHERE nt.note_id = ? ORDER BY t.name COLLATE NOCASE
            """.trimIndent(),
            listOf(noteId.sql())
        ).map { NoteTag(it.text("tag_id"), it.text("name")) }

    fun deleteTag(tagId: String) {
        database.execute("DELETE FROM tags WHERE tag_id = ?", listOf(tagId.sql()))
        invalidate()
    }

    fun saveRevision(noteId: String, snapshotCipher: ByteArray): LocalRevision {
        val revision = LocalRevision(newUuid(), noteId, snapshotCipher.copyOf(), now())
        database.execute(
            "INSERT INTO local_revisions(rev_id, note_id, snapshot_cipher, saved_at) VALUES (?, ?, ?, ?)",
            listOf(
                revision.revisionId.sql(), noteId.sql(), SqlValue.Bytes(revision.snapshot),
                revision.savedAt.number()
            )
        )
        invalidate()
        return revision
    }

    fun listRevisions(noteId: String): List<LocalRevision> =
        database.query(
            "SELECT * FROM local_revisions WHERE note_id = ? ORDER BY saved_at DESC",
            listOf(noteId.sql())
        ).map {
            LocalRevision(
                it.text("rev_id"), it.text("note_id"), it.bytes("snapshot_cipher"), it.long("saved_at")
            )
        }

    fun deleteRevision(revisionId: String) {
        database.execute("DELETE FROM local_revisions WHERE rev_id = ?", listOf(revisionId.sql()))
        invalidate()
    }

    /** FTS5 snippets are generated locally; angle-bracket highlight tags are presentation markers only. */
    fun search(query: String, limit: Int = 50): List<SearchHit> {
        require(limit in 1..500) { "Search result limit must be between 1 and 500" }
        if (query.isBlank()) return emptyList()
        val phrase = "\"" + query.trim().replace("\"", "\"\"") + "\""
        return database.query(
            """
            SELECT note_id,
                   snippet(notes_fts, 1, '<mark>', '</mark>', '…', 12) AS title_snippet,
                   snippet(notes_fts, 2, '<mark>', '</mark>', '…', 12) AS body_snippet,
                   snippet(notes_fts, 3, '<mark>', '</mark>', '…', 12) AS checklist_snippet
            FROM notes_fts
            WHERE notes_fts MATCH ?
            ORDER BY rank
            LIMIT ?
            """.trimIndent(),
            listOf(phrase.sql(), limit.toLong().number())
        ).map { row ->
            val candidates = listOf(
                row.text("title_snippet"),
                row.text("body_snippet"),
                row.text("checklist_snippet")
            )
            SearchHit(
                noteId = row.text("note_id"),
                snippet = candidates.firstOrNull { it.contains("<mark>") } ?: candidates.first()
            )
        }
    }

    private fun saveNoteInsideTransaction(note: Note) {
        database.execute(
            """
            INSERT INTO notes(
                id, type, title, body_cipher, color_id, is_pinned, is_locked, is_complete, body_format,
                status, created_at, updated_at, deleted_at
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT(id) DO UPDATE SET
                type=excluded.type, title=excluded.title, body_cipher=excluded.body_cipher,
                color_id=excluded.color_id, is_pinned=excluded.is_pinned,
                is_locked=excluded.is_locked, is_complete=excluded.is_complete,
                body_format=excluded.body_format, status=excluded.status,
                updated_at=excluded.updated_at, deleted_at=excluded.deleted_at
            """.trimIndent(),
            listOf(
                note.id.sql(), note.type.name.sql(), note.title.sql(),
                // SQLCipher encrypts every database page on disk; this BLOB is never stored in
                // an ordinary SQLite persistence file. FTS rows are inside the same cipher DB.
                SqlValue.Bytes(note.body.encodeToByteArray()), note.colorId.sql(),
                note.isPinned.intValue(), note.isLocked.intValue(), note.isComplete.intValue(),
                note.bodyFormat.sql(), note.status.name.sql(), note.createdAt.number(), note.updatedAt.number(),
                note.deletedAt?.number() ?: SqlValue.Null
            )
        )
    }

    private fun refreshSearchProjection(noteId: String) {
        val note = database.query(
            "SELECT title, body_cipher FROM notes WHERE id = ?", listOf(noteId.sql())
        ).firstOrNull() ?: return
        val checklistText = database.query(
            "SELECT content FROM checklist_items WHERE note_id = ? ORDER BY sort_order",
            listOf(noteId.sql())
        ).joinToString(" ") { it.text("content") }
        database.execute("DELETE FROM notes_fts WHERE note_id = ?", listOf(noteId.sql()))
        database.execute(
            "INSERT INTO notes_fts(note_id, title, body, checklist_text) VALUES (?, ?, ?, ?)",
            listOf(
                noteId.sql(), note.text("title").sql(),
                SqlValue.Text(note.bytes("body_cipher").decodeToString()), checklistText.sql()
            )
        )
    }

    private fun toNote(row: SqlRow): Note = Note(
        id = row.text("id"),
        type = NoteType.valueOf(row.text("type")),
        title = row.text("title"),
        body = row.bytes("body_cipher").decodeToString(),
        colorId = row.text("color_id"),
        isPinned = row.bool("is_pinned"),
        isLocked = row.bool("is_locked"),
        isComplete = row.bool("is_complete"),
        bodyFormat = row.text("body_format"),
        status = NoteStatus.valueOf(row.text("status")),
        createdAt = row.long("created_at"),
        updatedAt = row.long("updated_at"),
        deletedAt = row.nullableLong("deleted_at")
    )

    private fun toChecklistItem(row: SqlRow) = ChecklistItem(
        id = row.text("id"),
        noteId = row.text("note_id"),
        content = row.text("content"),
        isChecked = row.bool("is_checked"),
        sortOrder = row.long("sort_order"),
        updatedAt = row.long("updated_at")
    )

    private fun invalidate() { invalidations.value += 1L }
}

private fun newUuid(): String {
    val bytes = Random.Default.nextBytes(16)
    bytes[6] = ((bytes[6].toInt() and 0x0f) or 0x40).toByte()
    bytes[8] = ((bytes[8].toInt() and 0x3f) or 0x80).toByte()
    val hex = bytes.joinToString("") { byte ->
        (byte.toInt() and 0xff).toString(16).padStart(2, '0')
    }
    return "${hex.substring(0, 8)}-${hex.substring(8, 12)}-${hex.substring(12, 16)}-" +
        "${hex.substring(16, 20)}-${hex.substring(20, 32)}"
}

private fun String.sql() = SqlValue.Text(this)
private fun Long.number() = SqlValue.Number(this)
private fun Boolean.intValue() = SqlValue.Number(if (this) 1L else 0L)
private fun NoteStatus.dbValue() = SqlValue.Text(name)
