package com.vibesync.shared.backup

import com.vibesync.shared.data.Note
import com.vibesync.shared.data.NoteStatus
import com.vibesync.shared.data.NoteType
import com.vibesync.shared.data.ReminderType
import com.vibesync.shared.data.SqlDatabase
import com.vibesync.shared.data.SqlValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

data class LocalImportSourceFile(
    val name: String,
    val content: ByteArray,
    val lastModified: Long
)

data class ImportedNote(
    val note: Note,
    val checklistItems: List<ImportedChecklistItem> = emptyList(),
    val reminder: ImportedReminder? = null,
    val tagNames: List<String> = emptyList()
)

data class ImportedChecklistItem(
    val id: String,
    val content: String,
    val isChecked: Boolean,
    val sortOrder: Long,
    val updatedAt: Long
)

data class ImportedReminder(
    val id: String,
    val triggerAt: Long,
    val rrule: String?
)

data class ColorNoteImportPreview(
    val sourceName: String,
    val notes: List<ImportedNote>,
    val skippedRecords: Int,
    val warnings: List<String>
) {
    val checklistCount: Int get() = notes.sumOf { it.checklistItems.size }
    val reminderCount: Int get() = notes.count { it.reminder != null }
}

class ColorNoteImportException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Android-only, offline parser for ColorNote's documented local export family.
 *
 * Recognized proprietary backup variants are deliberately limited to the known legacy
 * AES-CBC layouts described in ANDROID-BACKUPS.md. Those legacy files have no MAC, so a
 * successful decrypt is accepted only after strict JSON-record and required-field checks.
 * This importer does not claim compatibility with every ColorNote release or encrypted
 * note body; encrypted per-note entries are skipped and included in the preview warnings.
 */
object ColorNoteImporter {
    private const val FIXED_SALT = "ColorNote Fixed Salt"
    private val colorMap = mapOf(
        1 to "red", 2 to "orange", 3 to "yellow", 4 to "green",
        5 to "blue", 6 to "purple", 7 to "gray", 8 to "gray", 9 to "yellow"
    )

    fun parse(
        fileName: String,
        bytes: ByteArray,
        lastModified: Long = System.currentTimeMillis(),
        backupPassword: CharArray? = null
    ): ColorNoteImportPreview {
        val extension = fileName.substringAfterLast('.', "").lowercase()
        try {
            if (bytes.isEmpty()) throw ColorNoteImportException("The selected import file is empty.")
            val records: List<JSONObject> = when (extension) {
                "backup", "doc" -> {
                    val password = backupPassword
                        ?: throw ColorNoteImportException("A ColorNote master password is required for this encrypted backup.")
                    decryptColorNoteBackup(bytes, password)
                }
                "json" -> parseJsonRecords(decodeUtf8(bytes))
                "md", "markdown" -> return plainDocument(fileName, decodeUtf8(bytes), lastModified, markdown = true)
                "txt" -> {
                    val text = decodeUtf8(bytes)
                    if (text.trimStart().startsWith("{") || text.trimStart().startsWith("[")) {
                        parseJsonRecords(text)
                    } else {
                        return plainDocument(fileName, text, lastModified, markdown = false)
                    }
                }
                else -> throw ColorNoteImportException(
                    "Unsupported file type .$extension. Choose a ColorNote .backup/.doc/.json/.txt file or Markdown/plain-text file."
                )
            }
            return colorNoteRecords(fileName, records, lastModified)
        } finally {
            backupPassword?.fill('\u0000')
        }
    }

    /** Aggregates a user-selected SAF folder. Unsupported files and malformed entries are counted, not imported. */
    fun parseFolder(
        sourceName: String,
        files: List<LocalImportSourceFile>,
        ignoredFiles: Int = 0
    ): ColorNoteImportPreview {
        val imported = mutableListOf<ImportedNote>()
        val warnings = mutableListOf<String>()
        var skipped = ignoredFiles
        files.forEach { file ->
            try {
                val preview = parse(file.name, file.content, file.lastModified)
                imported += preview.notes
                skipped += preview.skippedRecords
                warnings += preview.warnings
            } catch (failure: Exception) {
                skipped++
                warnings += "${file.name} was skipped: ${failure.message ?: "unsupported or damaged file"}"
            } finally {
                file.content.fill(0)
            }
        }
        return ColorNoteImportPreview(sourceName, imported, skipped, warnings.distinct())
    }

    /** Used for .md/.txt SAF folder entries; timestamps come from DocumentFile.lastModified(). */
    fun parsePlainDocument(
        fileName: String,
        content: String,
        lastModified: Long
    ): ColorNoteImportPreview = plainDocument(
        fileName, content, lastModified,
        markdown = fileName.substringAfterLast('.', "").equals("md", ignoreCase = true)
    )

    /** Commits the complete preview atomically into the existing SQLCipher database. */
    fun commit(database: SqlDatabase, preview: ColorNoteImportPreview): Int {
        require(preview.notes.isNotEmpty()) { "No supported notes were found in this import." }
        database.transaction {
            preview.notes.forEach { imported ->
                val note = imported.note
                database.execute(
                    """
                    INSERT INTO notes(
                        id, type, title, body_cipher, color_id, is_pinned, is_locked, is_complete,
                        body_format, status, created_at, updated_at, deleted_at
                    ) VALUES (?, ?, ?, ?, ?, 0, 0, ?, ?, ?, ?, ?, NULL)
                    """.trimIndent(),
                    listOf(
                        SqlValue.Text(note.id),
                        SqlValue.Text(note.type.name),
                        SqlValue.Text(note.title),
                        SqlValue.Bytes(note.body.encodeToByteArray()),
                        SqlValue.Text(note.colorId),
                        SqlValue.Number(if (note.isComplete) 1L else 0L),
                        SqlValue.Text(note.bodyFormat),
                        SqlValue.Text(note.status.name),
                        SqlValue.Number(note.createdAt),
                        SqlValue.Number(note.updatedAt)
                    )
                )

                imported.checklistItems.forEach { item ->
                    database.execute(
                        """
                        INSERT INTO checklist_items(id, note_id, content, is_checked, sort_order, updated_at)
                        VALUES (?, ?, ?, ?, ?, ?)
                        """.trimIndent(),
                        listOf(
                            SqlValue.Text(item.id), SqlValue.Text(note.id), SqlValue.Text(item.content),
                            SqlValue.Number(if (item.isChecked) 1L else 0L),
                            SqlValue.Number(item.sortOrder), SqlValue.Number(item.updatedAt)
                        )
                    )
                }

                imported.tagNames.distinctBy { it.lowercase() }.forEach { name ->
                    val tagId = UUID.randomUUID().toString()
                    database.execute(
                        "INSERT OR IGNORE INTO tags(tag_id, name) VALUES (?, ?)",
                        listOf(SqlValue.Text(tagId), SqlValue.Text(name))
                    )
                    val actualTagId = database.query(
                        "SELECT tag_id FROM tags WHERE name = ? COLLATE NOCASE",
                        listOf(SqlValue.Text(name))
                    ).firstOrNull()?.text("tag_id") ?: error("Unable to create imported tag.")
                    database.execute(
                        "INSERT OR IGNORE INTO note_tags(note_id, tag_id) VALUES (?, ?)",
                        listOf(SqlValue.Text(note.id), SqlValue.Text(actualTagId))
                    )
                }

                imported.reminder?.let { reminder ->
                    database.execute(
                        """
                        INSERT INTO reminders(id, note_id, trigger_at, reminder_type, rrule, is_active)
                        VALUES (?, ?, ?, ?, ?, 1)
                        """.trimIndent(),
                        listOf(
                            SqlValue.Text(reminder.id),
                            SqlValue.Text(note.id),
                            SqlValue.Number(reminder.triggerAt),
                            SqlValue.Text(ReminderType.ALARM.name),
                            reminder.rrule?.let(SqlValue::Text) ?: SqlValue.Null
                        )
                    )
                }

                database.execute("DELETE FROM notes_fts WHERE note_id = ?", listOf(SqlValue.Text(note.id)))
                database.execute(
                    """
                    INSERT INTO notes_fts(note_id, title, body, checklist_text)
                    SELECT n.id, n.title, CAST(n.body_cipher AS TEXT),
                        COALESCE((
                            SELECT group_concat(ci.content, ' ')
                            FROM checklist_items ci WHERE ci.note_id = n.id
                        ), '')
                    FROM notes n WHERE n.id = ?
                    """.trimIndent(),
                    listOf(SqlValue.Text(note.id))
                )
            }
        }
        return preview.notes.size
    }

    private fun plainDocument(
        fileName: String,
        originalText: String,
        modifiedAt: Long,
        markdown: Boolean
    ): ColorNoteImportPreview {
        val text = originalText.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')
        val lines = text.lines()
        val headingIndex = if (markdown) lines.indexOfFirst { it.startsWith("# ") } else -1
        val titleLine = when {
            headingIndex >= 0 -> lines[headingIndex].removePrefix("# ").trim()
            lines.firstOrNull()?.startsWith("Title:", true) == true -> lines.first().substringAfter(':').trim()
            else -> ""
        }
        val title = titleLine.ifBlank { fileName.substringBeforeLast('.', fileName).ifBlank { "Imported note" } }
        val bodyLines = if (headingIndex >= 0) lines.filterIndexed { index, _ -> index != headingIndex }
            else if (lines.firstOrNull()?.startsWith("Title:", true) == true) lines.drop(1)
            else lines
        val body = bodyLines.joinToString("\n").trimEnd()
        val tasks = bodyLines.mapNotNull { line ->
            parseTaskLine(line, markdown)
        }
        val noteType = if (tasks.isNotEmpty()) NoteType.CHECKLIST else NoteType.TEXT
        val safeTimestamp = modifiedAt.takeIf { it > 0L } ?: System.currentTimeMillis()
        val note = Note(
            id = UUID.randomUUID().toString(),
            type = noteType,
            title = title,
            body = body,
            colorId = "yellow",
            isPinned = false,
            isLocked = false,
            status = NoteStatus.ACTIVE,
            createdAt = safeTimestamp,
            updatedAt = safeTimestamp,
            isComplete = tasks.isNotEmpty() && tasks.all { it.second }
        )
        val importedItems = tasks.mapIndexed { index, task ->
            ImportedChecklistItem(
                id = UUID.randomUUID().toString(),
                content = task.first,
                isChecked = task.second,
                sortOrder = index.toLong(),
                updatedAt = safeTimestamp
            )
        }
        return ColorNoteImportPreview(
            sourceName = fileName,
            notes = listOf(ImportedNote(note, importedItems)),
            skippedRecords = 0,
            warnings = listOf("The source file provider exposes last-modified time, not creation time; that timestamp was used for both note dates.")
        )
    }

    private fun colorNoteRecords(
        fileName: String,
        records: List<JSONObject>,
        fallbackTimestamp: Long
    ): ColorNoteImportPreview {
        val folders = mutableMapOf<Long, String>()
        records.filter { it.optInt("type", -1) == 128 }.forEach { row ->
            runCatching {
                val folderPayload = JSONObject(row.optString("note", "{}"))
                val folderId = folderPayload.optLong("folder_id", 0L)
                val name = row.optString("title", "").trim()
                if (folderId > 0L && name.isNotBlank()) folders[folderId] = name
            }
        }

        val imported = mutableListOf<ImportedNote>()
        var skipped = 0
        val warnings = mutableListOf<String>()
        records.forEach { row ->
            val type = row.optInt("type", 0)
            if (type == 128 || type == 256) {
                skipped++
                return@forEach
            }
            if (row.optInt("encrypted", 0) != 0) {
                skipped++
                warnings += "One or more individually encrypted ColorNote entries were skipped; their content is not exposed by the export."
                return@forEach
            }
            if (row.optInt("active_state", 0) == 16 || row.optInt("active_state", 0) == 32) {
                skipped++
                return@forEach
            }
            if (!row.has("title") || !row.has("note")) {
                skipped++
                warnings += "A malformed ColorNote record without title/note fields was skipped."
                return@forEach
            }

            val safeFallback = fallbackTimestamp.takeIf { it > 0L } ?: System.currentTimeMillis()
            val createdAt = normalizeEpoch(row.optLong("created_date", safeFallback)).takeIf { it > 0L } ?: safeFallback
            val updatedAt = normalizeEpoch(row.optLong("modified_date", createdAt)).takeIf { it > 0L } ?: createdAt
            val noteText = row.optString("note", "")
            val checklist = type == 16
            val taskRows = if (checklist) noteText.lines().mapNotNull { parseTaskLine(it, false, colornote = true) } else emptyList()
            val note = Note(
                id = UUID.randomUUID().toString(),
                type = if (checklist) NoteType.CHECKLIST else NoteType.TEXT,
                title = row.optString("title", "").ifBlank { "Untitled note" },
                body = noteText,
                colorId = colorMap[row.optInt("color_index", 3)] ?: "yellow",
                isPinned = false,
                isLocked = false,
                status = if (row.optInt("space", 0) == 16) NoteStatus.ARCHIVED else NoteStatus.ACTIVE,
                createdAt = createdAt,
                updatedAt = updatedAt,
                isComplete = taskRows.isNotEmpty() && taskRows.all { it.second },
                bodyFormat = ""
            )
            val items = taskRows.mapIndexed { index, task ->
                ImportedChecklistItem(
                    UUID.randomUUID().toString(), task.first, task.second, index.toLong(), updatedAt
                )
            }
            val reminderBase = row.optLong("reminder_base", 0L).takeIf { it > 0L }
                ?: row.optLong("reminder_date", 0L).takeIf { it > 0L }
            val reminder = reminderBase?.let {
                ImportedReminder(
                    id = UUID.randomUUID().toString(),
                    triggerAt = normalizeEpoch(it),
                    rrule = recurrenceRule(row.optInt("reminder_repeat", 0))
                )
            }
            val folderName = folders[row.optLong("folder_id", 0L)]
            imported += ImportedNote(note, items, reminder, listOfNotNull(folderName))
            if (row.optString("note_ext").isNotBlank()) {
                warnings += "Rich-text formatting metadata is not mapped; the original note text is preserved as plain text."
            }
        }

        if (imported.isEmpty()) {
            throw ColorNoteImportException(
                "No supported notes were found. The file may be a newer/unknown ColorNote version, a Word document, or contain only encrypted/deleted/settings entries."
            )
        }
        return ColorNoteImportPreview(fileName, imported, skipped, warnings.distinct())
    }

    private fun parseTaskLine(
        raw: String,
        markdown: Boolean,
        colornote: Boolean = false
    ): Pair<String, Boolean>? {
        val line = raw.trim()
        val patterns = if (colornote) {
            listOf(Regex("^\\[([Vv ])]\\s*(.*)$"))
        } else {
            listOf(
                Regex("^\\[([VvXx ])]\\s*(.*)$"),
                Regex("^[-*+]\\s+\\[([xX ])]\\s*(.*)$").takeIf { markdown } ?: Regex("(?!)")
            )
        }
        for (pattern in patterns) {
            val match = pattern.matchEntire(line) ?: continue
            val marker = match.groupValues[1]
            return match.groupValues[2].trim() to (marker.lowercase() in setOf("v", "x"))
        }
        return null
    }

    private fun recurrenceRule(value: Int): String? = when (value) {
        0 -> null
        16 -> "FREQ=DAILY"
        32 -> "FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR"
        48 -> "FREQ=WEEKLY"
        80, 96 -> "FREQ=MONTHLY"
        112 -> "FREQ=YEARLY"
        else -> null
    }

    private fun normalizeEpoch(value: Long): Long =
        if (value in 1..99_999_999_999L) value * 1000L else value

    private fun parseJsonRecords(text: String): List<JSONObject> {
        val trimmed = text.trim().removePrefix("\uFEFF")
        if (trimmed.isEmpty()) throw ColorNoteImportException("The JSON export is empty.")
        runCatching {
            val root = JSONObject(trimmed)
            val list = root.optJSONArray("notes")
            if (list != null) return (0 until list.length()).map { list.getJSONObject(it) }
            if (root.has("title") && root.has("note")) return listOf(root)
            if (root.has("items") && root.optJSONArray("items") != null) {
                val items = root.getJSONArray("items")
                return (0 until items.length()).map { items.getJSONObject(it) }
            }
        }
        runCatching {
            val array = JSONArray(trimmed)
            return (0 until array.length()).map { array.getJSONObject(it) }
        }
        val extracted = extractJsonObjects(trimmed)
        if (extracted.isNotEmpty()) return extracted
        throw ColorNoteImportException("The JSON file does not contain recognized ColorNote note records.")
    }

    private fun extractJsonObjects(text: String): List<JSONObject> {
        val found = mutableListOf<JSONObject>()
        var cursor = 0
        while (cursor < text.length) {
            val start = text.indexOf('{', cursor)
            if (start < 0) break
            var depth = 0
            var quoted = false
            var escaped = false
            var end = -1
            for (index in start until text.length) {
                val char = text[index]
                if (escaped) {
                    escaped = false
                    continue
                }
                if (char == '\\') {
                    escaped = true
                    continue
                }
                if (char == '"') {
                    quoted = !quoted
                    continue
                }
                if (!quoted) {
                    if (char == '{') depth++
                    if (char == '}') {
                        depth--
                        if (depth == 0) {
                            end = index
                            break
                        }
                    }
                }
            }
            if (end < 0) {
                cursor = start + 1
                continue
            }
            val candidate = runCatching { JSONObject(text.substring(start, end + 1)) }.getOrNull()
            if (candidate != null && candidate.has("title") && candidate.has("note")) found += candidate
            cursor = end + 1
        }
        return found
    }

    private fun decryptColorNoteBackup(bytes: ByteArray, password: CharArray): List<JSONObject> {
        val candidates = listOf(
            28 to 1, 0 to 20, 16 to 20, 28 to 20
        )
        val passBytes = String(password).toByteArray(Charsets.UTF_8)
        val salt = FIXED_SALT.toByteArray(Charsets.UTF_8)
        try {
            for ((offset, iterations) in candidates) {
                if (bytes.size <= offset + 16) continue
                val material = deriveOpenSslKeyIv(passBytes, salt, iterations)
                try {
                    val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
                    cipher.init(
                        Cipher.DECRYPT_MODE,
                        SecretKeySpec(material.copyOfRange(0, 16), "AES"),
                        IvParameterSpec(material.copyOfRange(16, 32))
                    )
                    val clear = runCatching { cipher.doFinal(bytes, offset, bytes.size - offset) }.getOrNull()
                        ?: continue
                    try {
                        val text = clear.toString(Charsets.UTF_8)
                        val records = parseDecryptedRecords(text)
                        if (records.isNotEmpty()) return records
                    } finally {
                        clear.fill(0)
                    }
                } catch (_: Exception) {
                    // Try the next known legacy header/KDF variant; do not log file bytes or password.
                } finally {
                    material.fill(0)
                }
            }
        } finally {
            passBytes.fill(0)
            password.fill('\u0000')
        }
        throw ColorNoteImportException(
            "Unable to read this .backup/.doc file. Check the ColorNote master password; unsupported or damaged legacy variants are rejected."
        )
    }

    private fun deriveOpenSslKeyIv(password: ByteArray, salt: ByteArray, iterations: Int): ByteArray {
        val digest = MessageDigest.getInstance("MD5")
        val output = ByteArrayOutputStream()
        var previous = byteArrayOf()
        while (output.size() < 32) {
            digest.update(previous)
            digest.update(password)
            digest.update(salt)
            var block = digest.digest()
            repeat(iterations - 1) { block = digest.digest(block) }
            output.write(block)
            previous = block
        }
        return output.toByteArray().copyOf(32).also { previous.fill(0) }
    }

    private fun parseDecryptedRecords(text: String): List<JSONObject> {
        val parsed = parseJsonRecordsOrEmpty(text.trimStart('\u0000', '\u0001', '\u0002', '\u0003'))
        return parsed.filter { it.has("title") && it.has("note") }
    }

    private fun parseJsonRecordsOrEmpty(text: String): List<JSONObject> =
        runCatching { parseJsonRecords(text) }.getOrDefault(emptyList())

    private fun decodeUtf8(bytes: ByteArray): String = try {
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
            .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
            .decode(java.nio.ByteBuffer.wrap(bytes)).toString()
    } catch (failure: Exception) {
        throw ColorNoteImportException("The selected text/JSON file is not valid UTF-8.", failure)
    }
}
