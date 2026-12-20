package com.vibesync.shared.backup

import com.vibesync.android.navigation.currentAndroidUiText

import android.util.Base64
import com.vibesync.shared.data.SqlDatabase
import com.vibesync.shared.data.SqlValue
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.SecureRandom
import java.util.Arrays
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

enum class BackupRestoreMode { MERGE, REPLACE }

data class BackupArchiveCounts(
    val notes: Int,
    val checklistItems: Int,
    val tags: Int,
    val reminders: Int,
    val revisions: Int
)

data class BackupRestoreResult(
    val importedNotes: Int,
    val skippedNoteConflicts: Int,
    val checklistItems: Int,
    val tags: Int,
    val reminders: Int,
    val revisions: Int,
    val restoredLockedNotesAsUnlocked: Int
)

class BackupArchiveException(message: String, cause: Throwable? = null) : Exception(message, cause)

class DecodedBackup internal constructor(
    internal val payload: JSONObject,
    val counts: BackupArchiveCounts,
    val lockedNoteCount: Int,
    val createdAt: Long
)

/**
 * Portable VibeSync archive v1.
 *
 * Header (43 bytes, all integer fields big-endian):
 *   8 bytes  ASCII "VIBESYNC"
 *   2 bytes  format version (1)
 *   1 byte   KDF identifier (1 = PBKDF2-HMAC-SHA256)
 *   4 bytes  PBKDF2 iteration count (600,000)
 *   16 bytes cryptographically-random salt
 *   12 bytes AES-GCM nonce
 *
 * The entire header is GCM additional authenticated data. The archive body is UTF-8
 * JSON encrypted with AES-256-GCM and a 128-bit authentication tag appended by JCA.
 * SQLCipher's note/revision content is copied through memory only; no plaintext backup
 * or temporary plaintext file is created. The backup password and derived key are erased
 * from mutable buffers after each operation and are never persisted.
 */
object VibeSyncBackupArchive {
    private val MAGIC = byteArrayOf(86, 73, 66, 69, 83, 89, 78, 67) // VIBESYNC
    private const val FORMAT_VERSION = 1
    private const val KDF_PBKDF2_SHA256 = 1
    const val PBKDF2_ITERATIONS = 600_000
    const val SALT_BYTES = 16
    const val NONCE_BYTES = 12
    const val TAG_BITS = 128
    const val HEADER_BYTES = 8 + 2 + 1 + 4 + SALT_BYTES + NONCE_BYTES
    private const val MIN_ITERATIONS = 200_000
    private const val MAX_ITERATIONS = 2_000_000
    private const val MAX_ARCHIVE_BYTES = 512 * 1024 * 1024
    private const val PAYLOAD_VERSION = 1
    private const val DATABASE_SCHEMA_VERSION = 4
    private val random = SecureRandom()

    fun create(database: SqlDatabase, password: CharArray): ByteArray {
        var plaintext = byteArrayOf()
        var key = byteArrayOf()
        try {
            require(password.size >= 8) { currentAndroidUiText("backup.passwordMinLength") }
            val payload = database.transaction { createPayload(database) }
            plaintext = payload.toString().toByteArray(Charsets.UTF_8)
            require(plaintext.size <= MAX_ARCHIVE_BYTES - HEADER_BYTES - 16) {
                "Backup is too large for this device to package safely."
            }
            val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
            val nonce = ByteArray(NONCE_BYTES).also(random::nextBytes)
            val header = ByteBuffer.allocate(HEADER_BYTES).order(ByteOrder.BIG_ENDIAN)
                .put(MAGIC)
                .putShort(FORMAT_VERSION.toShort())
                .put(KDF_PBKDF2_SHA256.toByte())
                .putInt(PBKDF2_ITERATIONS)
                .put(salt)
                .put(nonce)
                .array()
            key = deriveKey(password, salt, PBKDF2_ITERATIONS)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce))
            cipher.updateAAD(header)
            val ciphertextAndTag = cipher.doFinal(plaintext)
            return header + ciphertextAndTag
        } finally {
            Arrays.fill(password, '\u0000')
            Arrays.fill(plaintext, 0)
            Arrays.fill(key, 0)
        }
    }

    @Throws(BackupArchiveException::class)
    fun decode(bytes: ByteArray, password: CharArray): DecodedBackup {
        var key = byteArrayOf()
        var plaintext = byteArrayOf()
        try {
            if (bytes.size < HEADER_BYTES + 16 || bytes.size > MAX_ARCHIVE_BYTES) {
                throw BackupArchiveException(currentAndroidUiText("backup.archiveTruncated"))
            }
            val header = bytes.copyOfRange(0, HEADER_BYTES)
            val buffer = ByteBuffer.wrap(header).order(ByteOrder.BIG_ENDIAN)
            val magic = ByteArray(MAGIC.size).also { buffer.get(it) }
            if (!magic.contentEquals(MAGIC)) throw BackupArchiveException(currentAndroidUiText("backup.archiveNotVibeSync"))
            val version = buffer.short.toInt() and 0xffff
            if (version != FORMAT_VERSION) {
                throw BackupArchiveException(currentAndroidUiText("backup.unsupportedVersion", version))
            }
            val kdf = buffer.get().toInt() and 0xff
            if (kdf != KDF_PBKDF2_SHA256) throw BackupArchiveException(currentAndroidUiText("backup.unsupportedKdf"))
            val iterations = buffer.int
            if (iterations !in MIN_ITERATIONS..MAX_ITERATIONS) {
                throw BackupArchiveException(currentAndroidUiText("backup.unsafeWorkFactor"))
            }
            val salt = ByteArray(SALT_BYTES).also { buffer.get(it) }
            val nonce = ByteArray(NONCE_BYTES).also { buffer.get(it) }
            key = deriveKey(password, salt, iterations)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce))
            cipher.updateAAD(header)
            plaintext = try {
                cipher.doFinal(bytes, HEADER_BYTES, bytes.size - HEADER_BYTES)
            } catch (failure: AEADBadTagException) {
                throw BackupArchiveException(currentAndroidUiText("backup.passwordIncorrectAltered"), failure)
            } catch (failure: javax.crypto.BadPaddingException) {
                throw BackupArchiveException(currentAndroidUiText("backup.passwordIncorrectDamaged"), failure)
            }
            val payload = try {
                JSONObject(plaintext.toString(Charsets.UTF_8))
            } catch (failure: Exception) {
                throw BackupArchiveException(currentAndroidUiText("backup.invalidJsonPayload"), failure)
            }
            validatePayload(payload)
            val counts = BackupArchiveCounts(
                notes = payload.getJSONArray("notes").length(),
                checklistItems = payload.getJSONArray("checklistItems").length(),
                tags = payload.getJSONArray("tags").length(),
                reminders = payload.getJSONArray("reminders").length(),
                revisions = payload.getJSONArray("revisions").length()
            )
            val locked = (0 until payload.getJSONArray("notes").length()).count {
                payload.getJSONArray("notes").getJSONObject(it).optInt("isLocked", 0) != 0
            }
            return DecodedBackup(payload, counts, locked, payload.optLong("createdAt", 0L))
        } catch (failure: BackupArchiveException) {
            throw failure
        } catch (failure: Exception) {
            throw BackupArchiveException(currentAndroidUiText("backup.malformedOrUndecryptable"), failure)
        } finally {
            Arrays.fill(password, '\u0000')
            Arrays.fill(key, 0)
            Arrays.fill(plaintext, 0)
        }
    }

    /**
     * MERGE preserves every existing note and skips duplicate note IDs as whole records.
     * REPLACE is destructive only when explicitly selected by the caller after confirmation.
     * Device-bound Android Keystore note keys are never exported. Restored locked notes are
     * therefore made unlocked and this count must be shown to the user before applying restore.
     */
    fun restore(
        database: SqlDatabase,
        backup: DecodedBackup,
        mode: BackupRestoreMode
    ): BackupRestoreResult {
        val payload = backup.payload
        var importedNotes = 0
        var skippedConflicts = 0
        var importedItems = 0
        var importedTags = 0
        var importedReminders = 0
        var importedRevisions = 0
        val unlockedLockedNotes = mutableSetOf<String>()
        database.transaction {
            if (mode == BackupRestoreMode.REPLACE) {
                database.execute("DELETE FROM notes_fts")
                database.execute("DELETE FROM notes")
                database.execute("DELETE FROM tags")
            }

            val existingIds = if (mode == BackupRestoreMode.MERGE) {
                database.query("SELECT id FROM notes").mapTo(mutableSetOf()) { it.text("id") }
            } else mutableSetOf()

            val acceptedNoteIds = mutableSetOf<String>()
            val notes = payload.getJSONArray("notes")
            for (index in 0 until notes.length()) {
                val row = notes.getJSONObject(index)
                val id = row.getString("id")
                if (id in existingIds) {
                    skippedConflicts++
                    continue
                }
                val locked = row.optInt("isLocked", 0) != 0
                if (locked) unlockedLockedNotes += id
                database.execute(
                    """
                    INSERT INTO notes(
                        id, type, title, body_cipher, color_id, is_pinned, is_locked, is_complete,
                        body_format, status, created_at, updated_at, deleted_at
                    ) VALUES (?, ?, ?, ?, ?, ?, 0, ?, ?, ?, ?, ?, ?)
                    """.trimIndent(),
                    listOf(
                        SqlValue.Text(id),
                        SqlValue.Text(row.getString("type")),
                        SqlValue.Text(row.getString("title")),
                        SqlValue.Bytes(Base64.decode(row.getString("bodyCipher"), Base64.NO_WRAP)),
                        SqlValue.Text(row.getString("colorId")),
                        SqlValue.Number(row.optInt("isPinned", 0).toLong()),
                        SqlValue.Number(row.optInt("isComplete", 0).toLong()),
                        SqlValue.Text(row.optString("bodyFormat", "")),
                        SqlValue.Text(row.getString("status")),
                        SqlValue.Number(row.getLong("createdAt")),
                        SqlValue.Number(row.getLong("updatedAt")),
                        if (row.isNull("deletedAt")) SqlValue.Null else SqlValue.Number(row.getLong("deletedAt"))
                    )
                )
                acceptedNoteIds += id
                importedNotes++
            }

            val tagIdMap = mutableMapOf<String, String>()
            val noteTags = payload.getJSONArray("noteTags")
            val neededTagIds = buildSet {
                for (index in 0 until noteTags.length()) {
                    val relation = noteTags.getJSONObject(index)
                    if (relation.getString("noteId") in acceptedNoteIds) {
                        add(relation.getString("tagId"))
                    }
                }
            }
            val tags = payload.getJSONArray("tags")
            for (index in 0 until tags.length()) {
                val tag = tags.getJSONObject(index)
                val oldId = tag.getString("tagId")
                if (oldId !in neededTagIds) continue
                val name = tag.getString("name")
                val existing = database.query(
                    "SELECT tag_id FROM tags WHERE name = ? COLLATE NOCASE",
                    listOf(SqlValue.Text(name))
                ).firstOrNull()?.text("tag_id")
                val targetId = existing ?: run {
                    val idInUse = database.query(
                        "SELECT tag_id FROM tags WHERE tag_id = ?",
                        listOf(SqlValue.Text(oldId))
                    ).isNotEmpty()
                    val newId = if (idInUse) java.util.UUID.randomUUID().toString() else oldId
                    database.execute(
                        "INSERT INTO tags(tag_id, name) VALUES (?, ?)",
                        listOf(SqlValue.Text(newId), SqlValue.Text(name))
                    )
                    importedTags++
                    newId
                }
                tagIdMap[oldId] = targetId
            }

            for (index in 0 until noteTags.length()) {
                val relation = noteTags.getJSONObject(index)
                val noteId = relation.getString("noteId")
                val targetTag = tagIdMap[relation.getString("tagId")] ?: continue
                if (noteId in acceptedNoteIds) {
                    database.execute(
                        "INSERT OR IGNORE INTO note_tags(note_id, tag_id) VALUES (?, ?)",
                        listOf(SqlValue.Text(noteId), SqlValue.Text(targetTag))
                    )
                }
            }

            val checklist = payload.getJSONArray("checklistItems")
            for (index in 0 until checklist.length()) {
                val row = checklist.getJSONObject(index)
                val noteId = row.getString("noteId")
                if (noteId !in acceptedNoteIds) continue
                database.execute(
                    """
                    INSERT INTO checklist_items(id, note_id, content, is_checked, sort_order, updated_at)
                    VALUES (?, ?, ?, ?, ?, ?)
                    """.trimIndent(),
                    listOf(
                        SqlValue.Text(row.getString("id")),
                        SqlValue.Text(noteId),
                        SqlValue.Text(row.getString("content")),
                        SqlValue.Number(row.optInt("isChecked", 0).toLong()),
                        SqlValue.Number(row.getLong("sortOrder")),
                        SqlValue.Number(row.getLong("updatedAt"))
                    )
                )
                importedItems++
            }

            val reminders = payload.getJSONArray("reminders")
            for (index in 0 until reminders.length()) {
                val row = reminders.getJSONObject(index)
                val noteId = row.getString("noteId")
                if (noteId !in acceptedNoteIds) continue
                database.execute(
                    """
                    INSERT INTO reminders(id, note_id, trigger_at, reminder_type, rrule, is_active)
                    VALUES (?, ?, ?, ?, ?, ?)
                    """.trimIndent(),
                    listOf(
                        SqlValue.Text(row.getString("id")),
                        SqlValue.Text(noteId),
                        SqlValue.Number(row.getLong("triggerAt")),
                        SqlValue.Text(row.getString("reminderType")),
                        if (row.isNull("rrule")) SqlValue.Null else SqlValue.Text(row.getString("rrule")),
                        SqlValue.Number(row.optInt("isActive", 1).toLong())
                    )
                )
                importedReminders++
            }

            val revisions = payload.getJSONArray("revisions")
            for (index in 0 until revisions.length()) {
                val row = revisions.getJSONObject(index)
                val noteId = row.getString("noteId")
                if (noteId !in acceptedNoteIds) continue
                database.execute(
                    """
                    INSERT INTO local_revisions(rev_id, note_id, snapshot_cipher, saved_at)
                    VALUES (?, ?, ?, ?)
                    """.trimIndent(),
                    listOf(
                        SqlValue.Text(row.getString("revisionId")),
                        SqlValue.Text(noteId),
                        SqlValue.Bytes(Base64.decode(row.getString("snapshotCipher"), Base64.NO_WRAP)),
                        SqlValue.Number(row.getLong("savedAt"))
                    )
                )
                importedRevisions++
            }

            // Rebuild FTS from the restored rows inside the same SQLCipher transaction.
            database.execute("DELETE FROM notes_fts")
            database.execute(
                """
                INSERT INTO notes_fts(note_id, title, body, checklist_text)
                SELECT n.id, n.title, CAST(n.body_cipher AS TEXT),
                    COALESCE((
                        SELECT group_concat(ci.content, ' ')
                        FROM checklist_items ci WHERE ci.note_id = n.id
                    ), '')
                FROM notes n
                """.trimIndent()
            )
        }
        return BackupRestoreResult(
            importedNotes = importedNotes,
            skippedNoteConflicts = skippedConflicts,
            checklistItems = importedItems,
            tags = importedTags,
            reminders = importedReminders,
            revisions = importedRevisions,
            restoredLockedNotesAsUnlocked = unlockedLockedNotes.size
        )
    }

    private fun createPayload(database: SqlDatabase): JSONObject {
        val notes = JSONArray()
        database.query("SELECT * FROM notes ORDER BY created_at, id").forEach { row ->
            notes.put(
                JSONObject()
                    .put("id", row.text("id"))
                    .put("type", row.text("type"))
                    .put("title", row.text("title"))
                    .put("bodyCipher", Base64.encodeToString(row.bytes("body_cipher"), Base64.NO_WRAP))
                    .put("colorId", row.text("color_id"))
                    .put("isPinned", row.long("is_pinned").toInt())
                    .put("isLocked", row.long("is_locked").toInt())
                    .put("isComplete", row.long("is_complete").toInt())
                    .put("bodyFormat", row.text("body_format"))
                    .put("status", row.text("status"))
                    .put("createdAt", row.long("created_at"))
                    .put("updatedAt", row.long("updated_at"))
                    .put("deletedAt", if (row["deleted_at"] == SqlValue.Null) JSONObject.NULL else row.long("deleted_at"))
            )
        }

        val checklist = JSONArray()
        database.query("SELECT * FROM checklist_items ORDER BY note_id, sort_order, id").forEach { row ->
            checklist.put(
                JSONObject()
                    .put("id", row.text("id"))
                    .put("noteId", row.text("note_id"))
                    .put("content", row.text("content"))
                    .put("isChecked", row.long("is_checked").toInt())
                    .put("sortOrder", row.long("sort_order"))
                    .put("updatedAt", row.long("updated_at"))
            )
        }

        val reminders = JSONArray()
        database.query("SELECT * FROM reminders ORDER BY note_id, trigger_at, id").forEach { row ->
            reminders.put(
                JSONObject()
                    .put("id", row.text("id"))
                    .put("noteId", row.text("note_id"))
                    .put("triggerAt", row.long("trigger_at"))
                    .put("reminderType", row.text("reminder_type"))
                    .put("rrule", if (row["rrule"] == SqlValue.Null) JSONObject.NULL else row.text("rrule"))
                    .put("isActive", row.long("is_active").toInt())
            )
        }

        val tags = JSONArray()
        database.query("SELECT tag_id, name FROM tags ORDER BY name COLLATE NOCASE").forEach { row ->
            tags.put(JSONObject().put("tagId", row.text("tag_id")).put("name", row.text("name")))
        }

        val noteTags = JSONArray()
        database.query("SELECT note_id, tag_id FROM note_tags ORDER BY note_id, tag_id").forEach { row ->
            noteTags.put(JSONObject().put("noteId", row.text("note_id")).put("tagId", row.text("tag_id")))
        }

        val revisions = JSONArray()
        database.query("SELECT * FROM local_revisions ORDER BY note_id, saved_at, rev_id").forEach { row ->
            revisions.put(
                JSONObject()
                    .put("revisionId", row.text("rev_id"))
                    .put("noteId", row.text("note_id"))
                    .put("snapshotCipher", Base64.encodeToString(row.bytes("snapshot_cipher"), Base64.NO_WRAP))
                    .put("savedAt", row.long("saved_at"))
            )
        }

        return JSONObject()
            .put("payloadVersion", PAYLOAD_VERSION)
            .put("databaseSchema", DATABASE_SCHEMA_VERSION)
            .put("createdAt", System.currentTimeMillis())
            .put("notes", notes)
            .put("checklistItems", checklist)
            .put("reminders", reminders)
            .put("tags", tags)
            .put("noteTags", noteTags)
            .put("revisions", revisions)
    }

    private fun validatePayload(payload: JSONObject) {
        if (payload.optInt("payloadVersion", -1) != PAYLOAD_VERSION) {
            throw BackupArchiveException(currentAndroidUiText("backup.unsupportedPayloadVersion"))
        }
        if (payload.optInt("databaseSchema", -1) != DATABASE_SCHEMA_VERSION) {
            throw BackupArchiveException(currentAndroidUiText("backup.incompatibleDbSchema"))
        }
        val names = listOf("notes", "checklistItems", "reminders", "tags", "noteTags", "revisions")
        names.forEach { if (payload.opt(it) !is JSONArray) throw BackupArchiveException(currentAndroidUiText("backup.missingSection", it)) }

        val noteIds = mutableSetOf<String>()
        val notes = payload.getJSONArray("notes")
        for (index in 0 until notes.length()) {
            val row = notes.getJSONObject(index)
            val id = row.optString("id")
            if (id.isBlank() || !noteIds.add(id)) throw BackupArchiveException(currentAndroidUiText("backup.missingDuplicateNoteId"))
            if (row.optString("type") !in setOf("TEXT", "CHECKLIST")) throw BackupArchiveException(currentAndroidUiText("backup.unsupportedNoteType"))
            if (row.optString("status") !in setOf("ACTIVE", "ARCHIVED", "TRASH")) throw BackupArchiveException(currentAndroidUiText("backup.invalidNoteStatus"))
            if (row.optString("colorId") !in setOf("yellow", "orange", "red", "pink", "purple", "blue", "teal", "green", "gray")) {
                throw BackupArchiveException(currentAndroidUiText("backup.unsupportedNoteColor"))
            }
            try {
                Base64.decode(row.getString("bodyCipher"), Base64.NO_WRAP)
                row.getLong("createdAt")
                row.getLong("updatedAt")
            } catch (failure: Exception) {
                throw BackupArchiveException(currentAndroidUiText("backup.invalidNoteRecord"), failure)
            }
        }

        val itemIds = mutableSetOf<String>()
        val checklist = payload.getJSONArray("checklistItems")
        for (index in 0 until checklist.length()) {
            val row = checklist.getJSONObject(index)
            if (row.optString("id").isBlank() || !itemIds.add(row.optString("id")) ||
                row.optString("noteId") !in noteIds) {
                throw BackupArchiveException(currentAndroidUiText("backup.orphanedChecklistItem"))
            }
        }
        val tagIds = mutableSetOf<String>()
        val tags = payload.getJSONArray("tags")
        for (index in 0 until tags.length()) {
            val row = tags.getJSONObject(index)
            if (row.optString("tagId").isBlank() || !tagIds.add(row.optString("tagId")) ||
                row.optString("name").isBlank()) {
                throw BackupArchiveException(currentAndroidUiText("backup.invalidTagRecord"))
            }
        }
        val noteTags = payload.getJSONArray("noteTags")
        for (index in 0 until noteTags.length()) {
            val row = noteTags.getJSONObject(index)
            if (row.optString("noteId") !in noteIds || row.optString("tagId") !in tagIds) {
                throw BackupArchiveException(currentAndroidUiText("backup.orphanedNoteTagRelation"))
            }
        }
        val reminders = payload.getJSONArray("reminders")
        for (index in 0 until reminders.length()) {
            val row = reminders.getJSONObject(index)
            if (row.optString("id").isBlank() || row.optString("noteId") !in noteIds ||
                row.optString("reminderType") !in setOf("ALARM", "PIN")) {
                throw BackupArchiveException(currentAndroidUiText("backup.invalidReminderRecord"))
            }
        }
        val revisions = payload.getJSONArray("revisions")
        for (index in 0 until revisions.length()) {
            val row = revisions.getJSONObject(index)
            if (row.optString("revisionId").isBlank() || row.optString("noteId") !in noteIds) {
                throw BackupArchiveException(currentAndroidUiText("backup.orphanedRevisionRecord"))
            }
            try {
                Base64.decode(row.getString("snapshotCipher"), Base64.NO_WRAP)
                row.getLong("savedAt")
            } catch (failure: Exception) {
                throw BackupArchiveException(currentAndroidUiText("backup.invalidRevisionRecord"), failure)
            }
        }
    }

    private fun deriveKey(password: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(password, salt, iterations, 256)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}
