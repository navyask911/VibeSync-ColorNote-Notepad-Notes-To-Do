package com.vibesync.android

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
            val archive = VibeSyncBackupArchive.create(database, "Merge-Backup-Password".toCharArray())
            repository.updateNote(note.id) { it.copy(title = "Edited after export", body = "Keep this local edit") }
            val decoded = VibeSyncBackupArchive.decode(archive, "Merge-Backup-Password".toCharArray())
            val result = VibeSyncBackupArchive.restore(database, decoded, BackupRestoreMode.MERGE)
            assertEquals(0, result.importedNotes)
            assertEquals(1, result.skippedNoteConflicts)
            assertEquals("Edited after export", repository.getNote(note.id)?.title)
            archive.fill(0)
        } finally {
            database.close()
            file.delete()
            File(file.path + "-wal").delete()
            File(file.path + "-shm").delete()
        }
    }

    @Test
    fun currentColorNoteBackupAndLegacyDocVariantsPreserveChecklistStatesAndTimestamps() {
        val json = """[{"type":16,"title":"ColorNote list","note":"[V] Milk\n[ ] Bread","created_date":1710000000000,"modified_date":1710000005000,"encrypted":0,"active_state":0,"space":0,"color_index":1,"folder_id":0,"reminder_repeat":0}]"""
        val current = encryptColorNote(json, "ColorNote-Password", offset = 28, iterations = 1)
        val newBackup = ColorNoteImporter.parse("phone.backup", current, 0L, "ColorNote-Password".toCharArray())
        assertEquals(1, newBackup.notes.size)
        assertEquals(NoteType.CHECKLIST, newBackup.notes.single().note.type)
        assertEquals(listOf(true, false), newBackup.notes.single().checklistItems.map { it.isChecked })
        assertEquals(1_710_000_000_000L, newBackup.notes.single().note.createdAt)
        assertEquals(1_710_000_005_000L, newBackup.notes.single().note.updatedAt)
        assertEquals("red", newBackup.notes.single().note.colorId)

        val legacy = encryptColorNote(json, "ColorNote-Password", offset = 0, iterations = 20)
        val oldDoc = ColorNoteImporter.parse("phone.doc", legacy, 0L, "ColorNote-Password".toCharArray())
        assertEquals(1, oldDoc.notes.size)
        assertEquals(listOf(true, false), oldDoc.notes.single().checklistItems.map { it.isChecked })
        current.fill(0)
        legacy.fill(0)
    }

    @Test
    fun jsonTxtAndMarkdownImportsAreParsedOffline() {
        val json = """[{"type":0,"title":"JSON title","note":"JSON body","created_date":1700000000000,"modified_date":1700000001000,"encrypted":0,"active_state":0,"space":0,"color_index":3,"folder_id":0,"reminder_repeat":16,"reminder_base":1700001000000}]"""
        val jsonPreview = ColorNoteImporter.parse("colornote.json", json.encodeToByteArray())
        assertEquals("JSON title", jsonPreview.notes.single().note.title)
        assertEquals(1_700_000_000_000L, jsonPreview.notes.single().note.createdAt)
        assertEquals("FREQ=DAILY", jsonPreview.notes.single().reminder?.rrule)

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
    fun workManagerScheduleIsQueuedAndManifestDoesNotRequestInternet() {
        val destination = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3ADocuments")
        ScheduledLocalBackup.schedule(context, destination, ScheduledBackupFrequency.DAILY)
        try {
            val infos = WorkManager.getInstance(context)
                .getWorkInfosForUniqueWork(ScheduledLocalBackup.UNIQUE_WORK_NAME)
                .get(10, TimeUnit.SECONDS)
            assertTrue(infos.any { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING })
            assertEquals(destination, ScheduledLocalBackup.destination(context))
            assertEquals(ScheduledBackupFrequency.DAILY, ScheduledLocalBackup.frequency(context))

            ScheduledLocalBackup.schedule(context, destination, ScheduledBackupFrequency.WEEKLY)
            val weekly = WorkManager.getInstance(context)
                .getWorkInfosForUniqueWork(ScheduledLocalBackup.UNIQUE_WORK_NAME)
                .get(10, TimeUnit.SECONDS)
            assertTrue(weekly.any { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING })
            assertEquals(ScheduledBackupFrequency.WEEKLY, ScheduledLocalBackup.frequency(context))

            val packageInfo = context.packageManager.getPackageInfo(
                context.packageName, PackageManager.GET_PERMISSIONS
            )
            assertFalse(packageInfo.requestedPermissions.orEmpty().contains("android.permission.INTERNET"))
        } finally {
            ScheduledLocalBackup.cancel(context)
        }
    }

    private fun encryptColorNote(text: String, password: String, offset: Int, iterations: Int): ByteArray {
        val pass = password.toByteArray(Charsets.UTF_8)
        val salt = "ColorNote Fixed Salt".toByteArray(Charsets.UTF_8)
        val material = deriveOpenSslKeyIv(pass, salt, iterations)
        try {
            val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
            cipher.init(
                Cipher.ENCRYPT_MODE,
                SecretKeySpec(material.copyOfRange(0, 16), "AES"),
                IvParameterSpec(material.copyOfRange(16, 32))
            )
            return ByteArray(offset) + cipher.doFinal(text.toByteArray(Charsets.UTF_8))
        } finally {
            pass.fill(0)
            material.fill(0)
        }
    }

    private fun deriveOpenSslKeyIv(password: ByteArray, salt: ByteArray, iterations: Int): ByteArray {
        val md5 = MessageDigest.getInstance("MD5")
        val output = ByteArrayOutputStream()
        var previous = byteArrayOf()
        while (output.size() < 32) {
            md5.update(previous)
            md5.update(password)
            md5.update(salt)
            var block = md5.digest()
            repeat(iterations - 1) { block = md5.digest(block) }
            output.write(block)
            previous.fill(0)
            previous = block
        }
        return output.toByteArray().copyOf(32).also { previous.fill(0) }
    }
}
