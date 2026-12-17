package com.vibesync.shared.data

import com.vibesync.shared.editor.NoteLinkTarget
import com.vibesync.shared.editor.ResolvedWikiLink
import com.vibesync.shared.editor.WikiLinkParser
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
    private var changeListener: () -> Unit = {}

    /** Android may connect this hook to OS-local widgets; common repository code stays platform-neutral. */
    fun setOnChangeListener(listener: () -> Unit) {
        changeListener = listener
    }

    /** Notify observers after an Android-only backup/import transaction performed on SqlDatabase. */
    fun notifyExternalDatabaseMutation() = invalidate()


    fun observeNotes(status: NoteStatus = NoteStatus.ACTIVE): Flow<List<Note>> =
        invalidations.map { listNotes(status) }

    fun observeFeed(query: FeedQuery): Flow<FeedSnapshot> =
        invalidations.map { listFeed(query) }

    fun observeColorCounts(status: NoteStatus = NoteStatus.ACTIVE): Flow<List<FeedColorCount>> =
        invalidations.map { listColorCounts(status) }

    fun observeTagCounts(status: NoteStatus = NoteStatus.ACTIVE): Flow<List<FeedTagCount>> =
        invalidations.map { listTagCounts(status) }

    /**
     * Lists one status partition, optionally intersected with the existing FTS5 MATCH
     * projection, color, and tag constraints. Pinned notes are always ordered first.
     */
    fun listFeed(query: FeedQuery): FeedSnapshot {
        val clauses = mutableListOf("n.status = ?")
        val arguments = mutableListOf<SqlValue>(query.status.name.sql())
        query.colorId?.let {
            clauses += "n.color_id = ?"
            arguments += it.lowercase().sql()
        }
        query.tagId?.let {
            clauses += "EXISTS (SELECT 1 FROM note_tags filter_nt WHERE filter_nt.note_id = n.id AND filter_nt.tag_id = ?)"
            arguments += it.sql()
        }
        val matchExpression = ftsMatchExpression(query.searchText)
        if (matchExpression != null) {
            clauses += "notes_fts MATCH ?"
            arguments += matchExpression.sql()
        }

        val searchJoin = if (matchExpression != null) {
            "JOIN notes_fts ON notes_fts.note_id = n.id"
        } else ""
        val snippetColumns = if (matchExpression != null) {
            """
            snippet(notes_fts, 1, '<mark>', '</mark>', '…', 12) AS title_snippet,
            snippet(notes_fts, 2, '<mark>', '</mark>', '…', 12) AS body_snippet,
            snippet(notes_fts, 3, '<mark>', '</mark>', '…', 12) AS checklist_snippet
            """.trimIndent()
        } else {
            "NULL AS title_snippet, NULL AS body_snippet, NULL AS checklist_snippet"
        }
        val orderBy = when (query.sortOrder) {
            NoteSortOrder.COLOR -> "n.color_id COLLATE NOCASE ASC, n.updated_at DESC"
            NoteSortOrder.MODIFIED_DATE -> "n.updated_at DESC"
            NoteSortOrder.CREATED_DATE -> "n.created_at DESC"
            NoteSortOrder.ALPHABETICAL -> "n.title COLLATE NOCASE ASC, n.updated_at DESC"
            NoteSortOrder.NEXT_REMINDER ->
                "(next_reminder_at IS NULL) ASC, next_reminder_at ASC, n.updated_at DESC"
        }

        val rows = database.query(
            """
            SELECT n.*,
                (SELECT COUNT(*) FROM checklist_items ci WHERE ci.note_id = n.id) AS checklist_total,
                (SELECT COALESCE(SUM(CASE WHEN ci.is_checked = 1 THEN 1 ELSE 0 END), 0)
                    FROM checklist_items ci WHERE ci.note_id = n.id) AS checklist_checked,
                (SELECT group_concat(t.name, '|') FROM tags t
                    INNER JOIN note_tags nt ON nt.tag_id = t.tag_id WHERE nt.note_id = n.id) AS tag_names,
                (SELECT MIN(rem.trigger_at) FROM reminders rem
                    WHERE rem.note_id = n.id AND rem.is_active = 1) AS next_reminder_at,
                $snippetColumns
            FROM notes n
            $searchJoin
            WHERE ${clauses.joinToString(" AND ")}
            ORDER BY n.is_pinned DESC, $orderBy
            """.trimIndent(),
            arguments
        )

        val nowMillis = now()
        val mapped = rows.map { row ->
            val note = toNote(row)
            val snippets = listOf(
                row.text("title_snippet"),
                row.text("body_snippet"),
                row.text("checklist_snippet")
            )
            val snippet = if (matchExpression == null || note.isLocked) null
                else snippets.firstOrNull { it.contains("<mark>") } ?: snippets.firstOrNull { it.isNotBlank() }
            val deletedAt = note.deletedAt
            val daysRemaining = if (note.status == NoteStatus.TRASH && deletedAt != null) {
                val remaining = (deletedAt + TRASH_RETENTION_MILLIS - nowMillis).coerceAtLeast(0L)
                ((remaining + MILLIS_PER_DAY - 1L) / MILLIS_PER_DAY).toInt().coerceIn(0, 30)
            } else null
            FeedNote(
                note = note,
                snippet = snippet,
                tagNames = row.text("tag_names").split('|').filter { it.isNotBlank() },
                checklistChecked = row.long("checklist_checked").toInt(),
                checklistTotal = row.long("checklist_total").toInt(),
                nextReminderAt = row.nullableLong("next_reminder_at"),
                trashDaysRemaining = daysRemaining
            )
        }
        return FeedSnapshot(
            pinned = mapped.filter { it.note.isPinned },
            standard = mapped.filterNot { it.note.isPinned }
        )
    }

    fun listColorCounts(status: NoteStatus = NoteStatus.ACTIVE): List<FeedColorCount> {
        val counts = database.query(
            "SELECT color_id, COUNT(*) AS item_count FROM notes WHERE status = ? GROUP BY color_id",
            listOf(status.name.sql())
        ).associate { it.text("color_id").lowercase() to it.long("item_count").toInt() }
        return NOTE_COLOR_IDS.map { FeedColorCount(it, counts[it] ?: 0) }
    }

    fun listTagCounts(status: NoteStatus = NoteStatus.ACTIVE): List<FeedTagCount> =
        database.query(
            """
            SELECT t.tag_id, t.name, COUNT(DISTINCT n.id) AS item_count
            FROM tags t
            INNER JOIN note_tags nt ON nt.tag_id = t.tag_id
            INNER JOIN notes n ON n.id = nt.note_id
            WHERE n.status = ?
            GROUP BY t.tag_id, t.name
            ORDER BY t.name COLLATE NOCASE
            """.trimIndent(),
            listOf(status.name.sql())
        ).map {
            FeedTagCount(NoteTag(it.text("tag_id"), it.text("name")), it.long("item_count").toInt())
        }

    fun bulkSetColor(noteIds: Collection<String>, colorId: String): Int {
        require(colorId.lowercase() in NOTE_COLOR_IDS) { "Unknown note color: $colorId" }
        return bulkUpdate(noteIds) { id ->
            database.execute(
                "UPDATE notes SET color_id = ?, updated_at = ? WHERE id = ?",
                listOf(colorId.lowercase().sql(), now().number(), id.sql())
            )
        }
    }

    fun bulkPin(noteIds: Collection<String>): Int =
        bulkUpdate(noteIds) { id ->
            database.execute(
                "UPDATE notes SET is_pinned = 1, updated_at = ? WHERE id = ?",
                listOf(now().number(), id.sql())
            )
        }

    fun bulkArchive(noteIds: Collection<String>): Int =
        bulkSetStatus(noteIds, NoteStatus.ARCHIVED)

    fun bulkMoveToTrash(noteIds: Collection<String>): Int =
        bulkSetStatus(noteIds, NoteStatus.TRASH)

    fun restoreFromTrash(noteId: String) = setStatus(noteId, NoteStatus.ACTIVE)

    fun purgeExpiredTrash(atMillis: Long = now()): Int {
        val cutoff = atMillis - TRASH_RETENTION_MILLIS
        val ids = database.query(
            "SELECT id FROM notes WHERE status = 'TRASH' AND deleted_at IS NOT NULL AND deleted_at <= ?",
            listOf(cutoff.number())
        ).map { it.text("id") }
        if (ids.isEmpty()) return 0
        database.transaction { ids.forEach(::deleteNoteInsideTransaction) }
        invalidate()
        return ids.size
    }

    fun emptyTrash(): Int {
        val ids = database.query("SELECT id FROM notes WHERE status = 'TRASH'").map { it.text("id") }
        if (ids.isEmpty()) return 0
        database.transaction { ids.forEach(::deleteNoteInsideTransaction) }
        invalidate()
        return ids.size
    }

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

    /**
     * Searches note titles using only the local notes table. Locked notes, Trash,
     * and the note currently being edited are intentionally excluded from suggestions.
     * Duplicate titles are omitted because title-only wiki syntax cannot identify them safely.
     */
    fun searchWikiLinkTargets(query: String, currentNoteId: String, limit: Int = 8): List<NoteLinkTarget> {
        if (limit <= 0) return emptyList()
        val term = query.trim()
        val eligible = listNotes().filter {
            it.id != currentNoteId && it.status != NoteStatus.TRASH && !it.isLocked &&
                it.title.isNotBlank() && "]]" !in it.title && '\n' !in it.title && '\r' !in it.title
        }
        val titleCounts = eligible.groupingBy { it.title.trim().lowercase() }.eachCount()
        return eligible.asSequence()
            .filter { titleCounts[it.title.trim().lowercase()] == 1 }
            .filter { term.isEmpty() || it.title.contains(term, ignoreCase = true) }
            .sortedWith(
                compareByDescending<Note> { term.isNotEmpty() && it.title.startsWith(term, ignoreCase = true) }
                    .thenBy { it.title.lowercase() }
                    .thenByDescending { it.updatedAt }
            )
            .take(limit)
            .map { NoteLinkTarget(it.id, it.title) }
            .toList()
    }

    /**
     * Resolves title-based references against the current local notes rows.
     * A missing, locked, trashed, or non-unique title is unresolved rather than guessed.
     */
    fun resolveWikiLinks(text: String): List<ResolvedWikiLink> {
        val targetsByTitle = listNotes()
            .filter { it.status != NoteStatus.TRASH && !it.isLocked && it.title.isNotBlank() }
            .groupBy { it.title.trim().lowercase() }
        return WikiLinkParser.parse(text).map { reference ->
            val candidates = targetsByTitle[reference.title.trim().lowercase()].orEmpty()
            ResolvedWikiLink(reference, candidates.singleOrNull()?.id)
        }
    }

    /** Finds incoming body references without creating a table, FTS projection, or other index. */
    fun listBacklinks(noteId: String): List<NoteLinkTarget> {
        val rows = listNotes().filter {
            it.status != NoteStatus.TRASH && !it.isLocked && it.title.isNotBlank()
        }
        val target = rows.singleOrNull { it.id == noteId } ?: return emptyList()
        val canonicalTitle = target.title.trim().lowercase()
        if (rows.count { it.title.trim().lowercase() == canonicalTitle } != 1) return emptyList()
        return rows.asSequence()
            .filter { it.id != target.id && it.type == NoteType.TEXT }
            .filter { source ->
                WikiLinkParser.parse(source.body).any {
                    it.title.trim().lowercase() == canonicalTitle
                }
            }
            .map { NoteLinkTarget(it.id, it.title) }
            .sortedWith(compareBy<NoteLinkTarget> { it.title.lowercase() }.thenBy { it.id })
            .toList()
    }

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

    /** Creates a local journal record whose creation date is the day selected in the calendar. */
    fun createNoteAt(
        createdAt: Long,
        type: NoteType = NoteType.TEXT,
        title: String = "",
        body: String = "",
        colorId: String = "yellow"
    ): Note {
        val note = Note(
            id = newUuid(),
            type = type,
            title = title,
            body = body,
            colorId = colorId,
            isPinned = false,
            isLocked = false,
            status = NoteStatus.ACTIVE,
            createdAt = createdAt,
            updatedAt = now()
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
                """
                UPDATE notes
                SET status = ?,
                    deleted_at = CASE
                        WHEN ? = 'TRASH' THEN COALESCE(deleted_at, ?)
                        ELSE NULL
                    END,
                    updated_at = ?
                WHERE id = ?
                """.trimIndent(),
                listOf(status.name.sql(), status.name.sql(), timestamp.number(), timestamp.number(), noteId.sql())
            )
        }
        invalidate()
    }

    /** Soft deletion is represented by status=TRASH. This method permanently deletes and cascades. */
    fun deleteNote(noteId: String) {
        database.transaction { deleteNoteInsideTransaction(noteId) }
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

    // Reminder records remain in the existing SQLCipher table; Android OS scheduling is owned by the platform adapter.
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

    /**
     * Enforces the local retention policy without leaving the SQLCipher database.
     * A maxCount of zero means no count limit; time-based retention still applies.
     */
    fun pruneRevisions(noteId: String, olderThanMillis: Long, maxCount: Int) {
        require(maxCount >= 0) { "Revision count limit cannot be negative" }
        database.transaction {
            database.execute(
                "DELETE FROM local_revisions WHERE note_id = ? AND saved_at < ?",
                listOf(noteId.sql(), olderThanMillis.number())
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
                    listOf(noteId.sql(), noteId.sql(), maxCount.toLong().number())
                )
            }
        }
        invalidate()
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

    private fun bulkSetStatus(noteIds: Collection<String>, status: NoteStatus): Int {
        val uniqueIds = noteIds.distinct().filter { it.isNotBlank() }
        if (uniqueIds.isEmpty()) return 0
        val timestamp = now()
        database.transaction {
            uniqueIds.forEach { id ->
                database.execute(
                    """
                    UPDATE notes
                    SET status = ?,
                        deleted_at = CASE
                            WHEN ? = 'TRASH' THEN COALESCE(deleted_at, ?)
                            ELSE NULL
                        END,
                        updated_at = ?
                    WHERE id = ?
                    """.trimIndent(),
                    listOf(
                        status.name.sql(), status.name.sql(), timestamp.number(),
                        timestamp.number(), id.sql()
                    )
                )
            }
        }
        invalidate()
        return uniqueIds.size
    }

    private fun bulkUpdate(noteIds: Collection<String>, update: (String) -> Unit): Int {
        val uniqueIds = noteIds.distinct().filter { it.isNotBlank() }
        if (uniqueIds.isEmpty()) return 0
        database.transaction { uniqueIds.forEach(update) }
        invalidate()
        return uniqueIds.size
    }

    private fun deleteNoteInsideTransaction(noteId: String) {
        database.execute("DELETE FROM notes_fts WHERE note_id = ?", listOf(noteId.sql()))
        database.execute("DELETE FROM notes WHERE id = ?", listOf(noteId.sql()))
    }

    private fun ftsMatchExpression(input: String): String? {
        val terms = input.trim().split(Regex("\\s+"))
            .filter { term -> term.any { it.isLetterOrDigit() } }
        if (terms.isEmpty()) return null
        return terms.joinToString(" AND ") { term ->
            "\"" + term.replace("\"", "\"\"") + "\""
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

    private fun invalidate() {
        invalidations.value += 1L
        // A widget refresh is a best-effort side effect; it must never undo a committed note write.
        runCatching { changeListener() }
    }
}

private const val MILLIS_PER_DAY = 24L * 60L * 60L * 1000L
private const val TRASH_RETENTION_MILLIS = 30L * MILLIS_PER_DAY
private val NOTE_COLOR_IDS = listOf(
    "yellow", "orange", "red", "pink", "purple", "blue", "teal", "green", "gray"
)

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
