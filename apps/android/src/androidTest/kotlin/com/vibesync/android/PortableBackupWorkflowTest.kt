package com.vibesync.android

import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.vibesync.shared.backup.BackupArchiveException
import com.vibesync.shared.backup.BackupRestoreMode
import com.vibesync.shared.backup.ColorNoteImporter
import com.vibesync.shared.backup.DeviceLocalStoragePolicy
import com.vibesync.shared.backup.LocalImportSourceFile
import com.vibesync.shared.backup.OfflineNoteExporter
import com.vibesync.shared.backup.ScheduledBackupFrequency
import com.vibesync.shared.backup.ScheduledLocalBackup
import com.vibesync.shared.backup.VibeSyncBackupArchive
import com.vibesync.shared.data.AndroidEncryptedDatabase
import com.vibesync.shared.data.ChecklistItem
import com.vibesync.shared.data.LocalReminder
import com.vibesync.shared.data.NoteType
import com.vibesync.shared.data.NotesRepository
import com.vibesync.shared.data.ReminderType
import com.vibesync.shared.data.SqlValue
import com.vibesync.shared.security.AndroidVaultManager
import com.vibesync.android.navigation.LocalOnlyCreateDocument
import com.vibesync.android.navigation.LocalOnlyOpenDocument
import com.vibesync.android.navigation.LocalOnlyOpenDocumentTree
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

@RunWith(AndroidJUnit4::class)
class PortableBackupWorkflowTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun encryptedArchiveRoundTripRestoresNotesChecklistsTagsRemindersAndRevisions() {
        val name = "backup-roundtrip-${UUID.randomUUID()}.db"
        val file = context.getDatabasePath(name)
        var database = AndroidEncryptedDatabase.open(context, name)
        val repository = NotesRepository(database) { 1_710_000_000_000L }
        try {
            val note = repository.createNote(
                type = NoteType.CHECKLIST,
                title = "Portable grocery list",
                body = "Encrypted archive body",
                colorId = "teal"
            )
            repository.updateNote(note.id) { it.copy(isLocked = true, isPinned = true) }
            repository.upsertChecklistItem(
                ChecklistItem("backup-task-1", note.id, "Apples", true, 0L, 1_710_000_000_001L)
            )
            repository.upsertChecklistItem(
                ChecklistItem("backup-task-2", note.id, "Tea", false, 1L, 1_710_000_000_002L)
            )
            val tag = repository.upsertTag("Shopping")
            repository.addTagToNote(note.id, tag.tagId)
            repository.upsertReminder(
                LocalReminder("backup-reminder", note.id, 1_720_000_000_000L, ReminderType.ALARM, "FREQ=WEEKLY", true)
            )
            repository.saveRevision(note.id, "older revision payload".encodeToByteArray())

            val archive = VibeSyncBackupArchive.create(database, "BackupPassphrase-42".toCharArray())
            assertTrue(archive.size > VibeSyncBackupArchive.HEADER_BYTES + 16)
            assertTrue(String(archive.copyOfRange(0, 8), Charsets.US_ASCII) == "VIBESYNC")
            assertFalse("Clear note text must not appear in the encrypted archive", String(archive, Charsets.ISO_8859_1).contains("Encrypted archive body"))

            // Simulate an explicit clear/replace operation before restore, without touching the database file.
            database.transaction {
                database.execute("DELETE FROM notes_fts")
                database.execute("DELETE FROM notes")
                database.execute("DELETE FROM tags")
            }
            val decoded = VibeSyncBackupArchive.decode(archive, "BackupPassphrase-42".toCharArray())
            val restored = VibeSyncBackupArchive.restore(database, decoded, BackupRestoreMode.REPLACE)
            assertEquals(1, restored.importedNotes)
            assertEquals(2, restored.checklistItems)
            assertEquals(1, restored.tags)
            assertEquals(1, restored.reminders)
            assertEquals(1, restored.revisions)
            assertEquals(1, restored.restoredLockedNotesAsUnlocked)

            val reopened = NotesRepository(database) { 1_730_000_000_000L }
            val saved = reopened.getNote(note.id)!!
            assertEquals("Portable grocery list", saved.title)
            assertEquals("Encrypted archive body", saved.body)
            assertEquals("teal", saved.colorId)
            assertTrue(saved.isPinned)
            assertFalse("A cross-device Vault key cannot be restored", saved.isLocked)
            assertEquals(listOf(true, false), reopened.listChecklistItems(note.id).map { it.isChecked })
            assertEquals("Shopping", reopened.listTags(note.id).single().name)
            assertEquals(1_720_000_000_000L, reopened.listReminders(note.id).single().triggerAt)
            assertEquals("older revision payload", reopened.listRevisions(note.id).single().snapshot.decodeToString())
            assertEquals(1, reopened.search("Apples").size)
            archive.fill(0)
        } finally {
            runCatching { database.close() }
            file.delete()
            File(file.path + "-wal").delete()
            File(file.path + "-shm").delete()
        }
    }

    @Test
    fun wrongPasswordCorruptTagAndTruncatedArchiveAreRejected() {
        val name = "backup-reject-${UUID.randomUUID()}.db"
        val file = context.getDatabasePath(name)
        val database = AndroidEncryptedDatabase.open(context, name)
        try {
            NotesRepository(database) { System.currentTimeMillis() }.createNote(title = "Do not lose me", body = "authenticated")
            val archive = VibeSyncBackupArchive.create(database, "Correct-Backup-Password".toCharArray())

            assertThrows(BackupArchiveException::class.java) {
                VibeSyncBackupArchive.decode(archive, "Incorrect-Backup-Password".toCharArray())
            }
            val modified = archive.copyOf().also { it[it.lastIndex] = (it.last().toInt() xor 1).toByte() }
            assertThrows(BackupArchiveException::class.java) {
                VibeSyncBackupArchive.decode(modified, "Correct-Backup-Password".toCharArray())
            }
            assertThrows(BackupArchiveException::class.java) {
                VibeSyncBackupArchive.decode(archive.copyOf(archive.size - 9), "Correct-Backup-Password".toCharArray())
            }
            archive.fill(0)
            modified.fill(0)
        } finally {
            database.close()
            file.delete()
            File(file.path + "-wal").delete()
            File(file.path + "-shm").delete()
        }
    }

    @Test
    fun mergeDoesNotOverwriteExistingNoteAndSkipsItsRelatedRows() {
        val name = "backup-merge-${UUID.randomUUID()}.db"
        val file = context.getDatabasePath(name)
        val database = AndroidEncryptedDatabase.open(context, name)
        val repository = NotesRepository(database) { System.currentTimeMillis() }
        try {
            val note = repository.createNote(title = "Original", body = "Before export")
            val sourceOnlyTag = repository.upsertTag("Source-only archive tag")
            repository.addTagToNote(note.id, sourceOnlyTag.tagId)
            val archive = VibeSyncBackupArchive.create(database, "Merge-Backup-Password".toCharArray())
            repository.updateNote(note.id) { it.copy(title = "Edited after export", body = "Keep this local edit") }
            // Simulate a local state where the duplicate note remains but its archived tag was removed.
            database.execute("DELETE FROM note_tags WHERE note_id = ?", listOf(com.vibesync.shared.data.SqlValue.Text(note.id)))
            database.execute("DELETE FROM tags WHERE tag_id = ?", listOf(com.vibesync.shared.data.SqlValue.Text(sourceOnlyTag.tagId)))
            val decoded = VibeSyncBackupArchive.decode(archive, "Merge-Backup-Password".toCharArray())
            val result = VibeSyncBackupArchive.restore(database, decoded, BackupRestoreMode.MERGE)
            assertEquals(0, result.importedNotes)
            assertEquals(0, result.tags)
            assertEquals(1, result.skippedNoteConflicts)
            assertEquals("Edited after export", repository.getNote(note.id)?.title)
            assertTrue(repository.listTags(note.id).isEmpty())
            assertTrue(database.query("SELECT tag_id FROM tags").isEmpty())
            archive.fill(0)
        } finally {
            database.close()
            file.delete()
            File(file.path + "-wal").delete()
            File(file.path + "-shm").delete()
        }
    }

    @Test
    fun replaceRestoreClearsStaleVaultAliasesWhenNoteIdsOverlap() {
        val name = "backup-vault-replace-\${UUID.randomUUID()}.db"
        val file = context.getDatabasePath(name)
        val database = AndroidEncryptedDatabase.open(context, name)
        val repository = NotesRepository(database) { System.currentTimeMillis() }
        val noteId = repository.createNote(title = "Vault note", body = "Protected before replace").id
        val vault = AndroidVaultManager(
            context,
            preferencesName = "vibesync.test.restore.\${UUID.randomUUID()}"
        )
        try {
            repository.updateNote(noteId) { it.copy(isLocked = true) }
            vault.ensureNoteKey(database, noteId)
            assertTrue(vault.verifyNoteKey(database, noteId))

            val archive = VibeSyncBackupArchive.create(database, "Replace-Vault-Key-Test".toCharArray())
            val decoded = VibeSyncBackupArchive.decode(archive, "Replace-Vault-Key-Test".toCharArray())
            val result = VibeSyncBackupArchive.restore(database, decoded, BackupRestoreMode.REPLACE)
            assertEquals(1, result.restoredLockedNotesAsUnlocked)
            assertFalse(vault.hasNoteKeyRow(database, noteId))

            // The DB row cascades away, but the old alias cannot be re-used for the restored ID.
            assertThrows(IllegalStateException::class.java) {
                vault.ensureNoteKey(database, noteId)
            }
            vault.clearAllNoteKeysForReplaceRestore()
            vault.ensureNoteKey(database, noteId)
            assertTrue(vault.verifyNoteKey(database, noteId))
            archive.fill(0)
        } finally {
            runCatching { vault.deleteNoteKey(database, noteId) }
            database.close()
            file.delete()
            File(file.path + "-wal").delete()
            File(file.path + "-shm").delete()
        }
    }

    @Test
    fun supportedColorNoteBackupAndDocFormatsPreserveChecklistStatesAndTimestamps() {
        val json = """{"type":16,"title":"ColorNote list","note":"[V] Milk\n[ ] Bread","created_date":1710000000000,"modified_date":1710000005000,"encrypted":0,"active_state":0,"color_index":1,"folder_id":0,"reminder_repeat":0}"""
        val formats = listOf(
            Triple("phone-old71.doc", 7, 1),
            Triple("phone-old72.doc", 7, 2),
            Triple("phone-old81.doc", 8, 1),
            Triple("phone-current91.backup", 9, 1)
        )
        formats.forEach { (name, major, minor) ->
            val archive = encryptColorNoteBackup(json, "ColorNote-Password", major, minor)
            val preview = ColorNoteImporter.parse(name, archive, 0L, "ColorNote-Password".toCharArray())
            assertEquals("$major.$minor", 1, preview.notes.size)
            assertEquals(NoteType.CHECKLIST, preview.notes.single().note.type)
            assertEquals(listOf(true, false), preview.notes.single().checklistItems.map { it.isChecked })
            assertEquals(1_710_000_000_000L, preview.notes.single().note.createdAt)
            assertEquals(1_710_000_005_000L, preview.notes.single().note.updatedAt)
            assertEquals("red", preview.notes.single().note.colorId)
            archive.fill(0)
        }

        val defaultPasswordArchive = encryptColorNoteBackup(json, "0000", 7, 1)
        val defaultPassword = ColorNoteImporter.parse(
            "default.doc", defaultPasswordArchive, 0L, CharArray(0)
        )
        assertEquals("ColorNote list", defaultPassword.notes.single().note.title)
        defaultPasswordArchive.fill(0)

        val wrongPasswordArchive = encryptColorNoteBackup(json, "ColorNote-Password", 9, 1)
        assertThrows(com.vibesync.shared.backup.ColorNoteImportException::class.java) {
            ColorNoteImporter.parse("wrong.backup", wrongPasswordArchive, 0L, "NotThePassword".toCharArray())
        }
        assertThrows(com.vibesync.shared.backup.ColorNoteImportException::class.java) {
            ColorNoteImporter.parse("truncated.backup", wrongPasswordArchive.copyOf(18), 0L, "ColorNote-Password".toCharArray())
        }
        wrongPasswordArchive.fill(0)
    }

    @Test
    fun jsonTxtAndMarkdownImportsAreParsedOffline() {
        val json = """[{"type":0,"title":"JSON title","note":"JSON body","created_date":1700000000000,"modified_date":1700000001000,"encrypted":0,"active_state":0,"space":0,"color_index":3,"folder_id":0,"reminder_date":1700001000000,"reminder_type":32,"reminder_repeat":16,"reminder_base":1700001000000}]"""
        val jsonPreview = ColorNoteImporter.parse("colornote.json", json.encodeToByteArray())
        val jsonTxtPreview = ColorNoteImporter.parse(
            "colornote-export.txt", (" [ \n " + json.drop(1) + " ").encodeToByteArray()
        )
        assertEquals("JSON title", jsonTxtPreview.notes.single().note.title)
        assertEquals("JSON title", jsonPreview.notes.single().note.title)
        assertEquals(1_700_000_000_000L, jsonPreview.notes.single().note.createdAt)
        assertTrue(jsonPreview.notes.single().reminder?.rrule?.startsWith("FREQ=DAILY") == true)

        val txt = ColorNoteImporter.parsePlainDocument("plain.txt", "[V] Bring charger\n[ ] Read roadmap", 1_700_000_123_000L)
        assertEquals("plain", txt.notes.single().note.title)
        assertEquals(NoteType.CHECKLIST, txt.notes.single().note.type)
        assertEquals(listOf(true, false), txt.notes.single().checklistItems.map { it.isChecked })
        assertEquals(1_700_000_123_000L, txt.notes.single().note.createdAt)

        val folder = ColorNoteImporter.parseFolder(
            "backup folder",
            listOf(
                LocalImportSourceFile("readme.md", "# Read me\n\nLocal import".encodeToByteArray(), 1_700_000_300_000L),
                LocalImportSourceFile("todos.txt", "[V] First\n[ ] Second".encodeToByteArray(), 1_700_000_400_000L)
            ),
            ignoredFiles = 1
        )
        assertEquals(2, folder.notes.size)
        assertEquals(1, folder.skippedRecords)
        assertEquals("Read me", folder.notes.first().note.title)
        assertEquals(listOf(true, false), folder.notes.last().checklistItems.map { it.isChecked })
        assertEquals(1_700_000_400_000L, folder.notes.last().note.createdAt)

        val markdown = ColorNoteImporter.parsePlainDocument(
            "tasks.md",
            "# Release tasks\n\n- [x] Compile Android\n- [ ] Test restore",
            1_700_000_456_000L
        )
        assertEquals(NoteType.CHECKLIST, markdown.notes.single().note.type)
        assertEquals("Release tasks", markdown.notes.single().note.title)
        assertEquals(listOf(true, false), markdown.notes.single().checklistItems.map { it.isChecked })
    }

    @Test
    fun txtMarkdownExportsAndPdfStructureAreValid() {
        val note = com.vibesync.shared.data.Note(
            id = "export-id", type = NoteType.CHECKLIST, title = "Launch checklist",
            body = "", colorId = "blue", isPinned = false, isLocked = false,
            status = com.vibesync.shared.data.NoteStatus.ACTIVE,
            createdAt = 1L, updatedAt = 2L
        )
        val items = listOf(
            ChecklistItem("a", note.id, "Build APK", true, 0L, 1L),
            ChecklistItem("b", note.id, "Verify restore", false, 1L, 2L)
        )
        val txt = OfflineNoteExporter.plainText(note, items)
        val md = OfflineNoteExporter.markdown(note, items)
        assertTrue(txt.contains("[x] Build APK"))
        assertTrue(txt.contains("[ ] Verify restore"))
        assertTrue(md.startsWith("# Launch checklist"))
        assertTrue(md.contains("- [x] Build APK"))
        assertTrue(md.contains("- [ ] Verify restore"))
        val pdf = OfflineNoteExporter.pdf(note, items)
        assertTrue(String(pdf.copyOfRange(0, 5), Charsets.US_ASCII).startsWith("%PDF-"))
        assertTrue(pdf.size > 100)
        val pdfFile = File(context.cacheDir, "backup-export-${UUID.randomUUID()}.pdf")
        try {
            pdfFile.writeBytes(pdf)
            ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
                PdfRenderer(descriptor).use { renderer ->
                    assertEquals(1, renderer.pageCount)
                    renderer.openPage(0).use { page ->
                        val bitmap = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
                        try {
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            assertTrue(bitmap.width > 0 && bitmap.height > 0)
                        } finally {
                            bitmap.recycle()
                        }
                    }
                }
            }
        } finally {
            pdfFile.delete()
            pdf.fill(0)
        }
    }

    @Test
    fun safPickerIntentsAndUrisAreRestrictedToDeviceLocalStorage() {
        val openIntent = LocalOnlyOpenDocument().createIntent(context, arrayOf("*/*"))
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, openIntent.action)
        assertTrue(openIntent.getBooleanExtra(Intent.EXTRA_LOCAL_ONLY, false))

        val createIntent = LocalOnlyCreateDocument("text/plain").createIntent(context, "note.txt")
        assertEquals(Intent.ACTION_CREATE_DOCUMENT, createIntent.action)
        assertTrue(createIntent.getBooleanExtra(Intent.EXTRA_LOCAL_ONLY, false))

        val treeIntent = LocalOnlyOpenDocumentTree().createIntent(context, null)
        assertEquals(Intent.ACTION_OPEN_DOCUMENT_TREE, treeIntent.action)
        assertTrue(treeIntent.getBooleanExtra(Intent.EXTRA_LOCAL_ONLY, false))

        DeviceLocalStoragePolicy.requireDeviceLocal(
            Uri.parse("content://com.android.externalstorage.documents/tree/primary%3ADocuments")
        )
        assertThrows(IllegalArgumentException::class.java) {
            DeviceLocalStoragePolicy.requireDeviceLocal(
                Uri.parse("content://com.google.android.apps.docs.storage/document/remote")
            )
        }
    }

    @Test
    fun freeTierCannotScheduleAutomatedLocalBackupsThroughRepositoryApi() {
        val destination = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3ADocuments")
        val failure = runCatching {
            ScheduledLocalBackup.schedule(context, destination, ScheduledBackupFrequency.DAILY, isPremium = false)
        }.exceptionOrNull()
        assertTrue(failure is IllegalArgumentException)
    }

    @Test
    fun workManagerScheduleUsesLocalStorageAndAdsBillingPermissionsAreScoped() {
        val destination = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3ADocuments")
        ScheduledLocalBackup.schedule(context, destination, ScheduledBackupFrequency.DAILY, isPremium = true)
        try {
            val infos = WorkManager.getInstance(context)
                .getWorkInfosForUniqueWork(ScheduledLocalBackup.UNIQUE_WORK_NAME)
                .get(10, TimeUnit.SECONDS)
            assertTrue(infos.any { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING })
            assertEquals(destination, ScheduledLocalBackup.destination(context))
            assertEquals(ScheduledBackupFrequency.DAILY, ScheduledLocalBackup.frequency(context))

            ScheduledLocalBackup.schedule(context, destination, ScheduledBackupFrequency.WEEKLY, isPremium = true)
            val weekly = WorkManager.getInstance(context)
                .getWorkInfosForUniqueWork(ScheduledLocalBackup.UNIQUE_WORK_NAME)
                .get(10, TimeUnit.SECONDS)
            assertTrue(weekly.any { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING })
            assertEquals(ScheduledBackupFrequency.WEEKLY, ScheduledLocalBackup.frequency(context))

            val packageInfo = context.packageManager.getPackageInfo(
                context.packageName, PackageManager.GET_PERMISSIONS
            )
            val permissions = packageInfo.requestedPermissions.orEmpty().toSet()
            assertTrue(permissions.contains("android.permission.INTERNET"))
            assertFalse(permissions.contains("android.permission.ACCESS_COARSE_LOCATION"))
            assertFalse(permissions.contains("android.permission.ACCESS_FINE_LOCATION"))
        } finally {
            ScheduledLocalBackup.cancel(context)
        }
    }

    private fun encryptColorNoteBackup(
        recordJson: String,
        password: String,
        major: Int,
        minor: Int
    ): ByteArray {
        val sections = ByteArrayOutputStream()
        fun writeInt(value: Int) {
            sections.write((value ushr 24) and 0xff)
            sections.write((value ushr 16) and 0xff)
            sections.write((value ushr 8) and 0xff)
            sections.write(value and 0xff)
        }
        fun writeSection(kind: Int, records: List<String>) {
            writeInt(kind)
            writeInt(records.size)
            records.forEach { record ->
                val encoded = record.toByteArray(Charsets.UTF_8)
                writeInt(encoded.size)
                sections.write(encoded)
                encoded.fill(0)
            }
        }

        // Account records must be skipped as opaque data by the importer.
        writeSection(1, listOf("""{"auth_token":"do-not-import-or-display"}"""))
        writeSection(2, listOf(recordJson))
        val uncompressed = sections.toByteArray()
        val plaintext = if (major == 9) deflateColorNote(uncompressed) else uncompressed

        val passwordChars = password.toCharArray()
        val passwordBytes = ByteArray(passwordChars.size) { (passwordChars[it].code and 0xff).toByte() }
        val salt = "ColorNote Fixed Salt".toByteArray(Charsets.US_ASCII)
        val hashInput = passwordBytes + salt
        val key = MessageDigest.getInstance("MD5").digest(hashInput)
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(key, "AES"),
            IvParameterSpec(ByteArray(16))
        )
        val encrypted = cipher.doFinal(plaintext)
        val header = java.nio.ByteBuffer.allocate(28)
            .order(java.nio.ByteOrder.BIG_ENDIAN)
            .put(byteArrayOf(0, 0x4e, 0, 0x4f, 0, 0x54, 0, 0x45))
            .putInt(major)
            .putInt(minor)
            .putLong(1_710_000_000_000L)
            .putInt(1)
            .array()
        try {
            return header + encrypted
        } finally {
            passwordChars.fill('\u0000')
            passwordBytes.fill(0)
            salt.fill(0)
            hashInput.fill(0)
            key.fill(0)
            encrypted.fill(0)
            plaintext.fill(0)
            if (uncompressed !== plaintext) uncompressed.fill(0)
            sections.reset()
        }
    }

    private fun deflateColorNote(input: ByteArray): ByteArray {
        val deflater = java.util.zip.Deflater(java.util.zip.Deflater.DEFAULT_COMPRESSION, false)
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        try {
            deflater.setInput(input)
            deflater.finish()
            while (!deflater.finished()) {
                val count = deflater.deflate(buffer)
                if (count <= 0) error("Unable to build the synthetic compressed ColorNote fixture.")
                output.write(buffer, 0, count)
            }
            return output.toByteArray()
        } finally {
            deflater.end()
            buffer.fill(0)
            output.reset()
        }
    }

}
