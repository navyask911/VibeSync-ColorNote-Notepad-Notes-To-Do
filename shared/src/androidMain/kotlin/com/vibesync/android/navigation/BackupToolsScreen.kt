package com.vibesync.android.navigation

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import com.vibesync.shared.LanguageCatalog
import com.vibesync.shared.StringCatalog
import com.vibesync.shared.backup.BackupRestoreMode
import com.vibesync.shared.backup.ColorNoteImportPreview
import com.vibesync.shared.backup.ColorNoteImporter
import com.vibesync.shared.backup.DeviceLocalStoragePolicy
import com.vibesync.shared.backup.DecodedBackup
import com.vibesync.shared.backup.OfflineNoteExporter
import com.vibesync.shared.backup.LocalImportSourceFile
import com.vibesync.shared.backup.VibeSyncBackupArchive
import com.vibesync.shared.backup.ScheduledBackupFrequency
import com.vibesync.shared.backup.ScheduledLocalBackup
import com.vibesync.shared.data.Note
import com.vibesync.shared.data.NoteType
import com.vibesync.shared.data.NotesRepository
import com.vibesync.shared.data.SqlDatabase
import com.vibesync.shared.security.AndroidVaultManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class LocalOnlyOpenDocument : ActivityResultContract<Array<String>, Uri?>() {
    private val delegate = ActivityResultContracts.OpenDocument()

    override fun createIntent(context: android.content.Context, input: Array<String>): Intent =
        delegate.createIntent(context, input).putExtra(Intent.EXTRA_LOCAL_ONLY, true)

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? =
        delegate.parseResult(resultCode, intent)
}

class LocalOnlyCreateDocument(mimeType: String) : ActivityResultContract<String, Uri?>() {
    private val delegate = ActivityResultContracts.CreateDocument(mimeType)

    override fun createIntent(context: android.content.Context, input: String): Intent =
        delegate.createIntent(context, input).putExtra(Intent.EXTRA_LOCAL_ONLY, true)

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? =
        delegate.parseResult(resultCode, intent)
}

class LocalOnlyOpenDocumentTree : ActivityResultContract<Uri?, Uri?>() {
    private val delegate = ActivityResultContracts.OpenDocumentTree()

    override fun createIntent(context: android.content.Context, input: Uri?): Intent =
        delegate.createIntent(context, input).putExtra(Intent.EXTRA_LOCAL_ONLY, true)

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? =
        delegate.parseResult(resultCode, intent)
}

private enum class BackupPasswordAction { EXPORT_FILE, EXPORT_SCHEDULED, RESTORE_ARCHIVE, IMPORT_COLORNOTE }
private data class PendingNoteExport(val bytes: ByteArray, val fileName: String)

@Composable
fun BackupToolsScreen(
    repository: NotesRepository?,
    database: SqlDatabase?,
    vaultManager: AndroidVaultManager,
    startColorNoteImport: Boolean = false,
    onWelcomeImportStarted: () -> Unit = {},
    modifier: Modifier = Modifier,
    selectedLanguage: String = LanguageCatalog.DEFAULT_LANGUAGE_TAG
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var notes by remember { mutableStateOf<List<Note>>(emptyList()) }
    var noteFilter by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var passwordAction by remember { mutableStateOf<BackupPasswordAction?>(null) }
    var passwordValue by remember { mutableStateOf("") }
    var pendingArchiveBytes by remember { mutableStateOf<ByteArray?>(null) }
    var pendingArchiveName by remember { mutableStateOf("VibeSync-Backup.vibesync") }
    var selectedArchiveBytes by remember { mutableStateOf<ByteArray?>(null) }
    var decodedBackup by remember { mutableStateOf<DecodedBackup?>(null) }
    var restoreMode by remember { mutableStateOf(BackupRestoreMode.MERGE) }
    var confirmReplace by remember { mutableStateOf(false) }
    var importSourceName by remember { mutableStateOf("") }
    var importBytes by remember { mutableStateOf<ByteArray?>(null) }
    var importPreview by remember { mutableStateOf<ColorNoteImportPreview?>(null) }
    var pendingExport by remember { mutableStateOf<PendingNoteExport?>(null) }
    var selectedTreeUri by remember { mutableStateOf(ScheduledLocalBackup.destination(context)) }
    var frequency by remember { mutableStateOf(ScheduledLocalBackup.frequency(context) ?: ScheduledBackupFrequency.DAILY) }
    var backupDueAt by remember { mutableStateOf(ScheduledLocalBackup.backupDueAt(context)) }

    suspend fun reloadNotes() {
        notes = withContext(Dispatchers.IO) { repository?.listNotes().orEmpty() }
    }

    LaunchedEffect(repository) { reloadNotes() }
    fun fileName(uri: Uri): String {
        val cursor = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        return cursor?.use { if (it.moveToFirst()) it.getString(0) else null }
            ?: uri.lastPathSegment?.substringAfterLast('/') ?: "import"
    }

    fun readUri(uri: Uri, maxBytes: Long = 512L * 1024L * 1024L): ByteArray {
        DeviceLocalStoragePolicy.requireDeviceLocal(uri)
        val input = context.contentResolver.openInputStream(uri) ?: error("Android could not open the selected file.")
        return input.use { stream -> readBounded(stream, maxBytes) }
    }

    fun saveAndShare(uri: Uri?, mime: String) {
        val export = pendingExport ?: return
        if (uri == null) {
            export.bytes.fill(0)
            pendingExport = null
            return
        }
        scope.launch {
            try {
                DeviceLocalStoragePolicy.requireDeviceLocal(uri)
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(export.bytes) }
                        ?: error("Android could not write the selected destination.")
                }
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = mime
                    putExtra(Intent.EXTRA_STREAM, uri)
                    clipData = ClipData.newUri(context.contentResolver, "VibeSync export", uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                runCatching { context.startActivity(Intent.createChooser(shareIntent, "Share exported note")) }
                status = StringCatalog.text("backup.savedExport", selectedLanguage, export.fileName)
            } catch (failure: Exception) {
                status = StringCatalog.text("backup.exportFailed", selectedLanguage, failure.message ?: StringCatalog.text("backup.destinationUnavailable", selectedLanguage))
            } finally {
                export.bytes.fill(0)
                pendingExport = null
            }
        }
    }

    val backupCreateLauncher = rememberLauncherForActivityResult(
        LocalOnlyCreateDocument("application/octet-stream")
    ) { uri ->
        val bytes = pendingArchiveBytes
        pendingArchiveBytes = null
        if (uri != null && bytes != null) {
            scope.launch {
                try {
                    DeviceLocalStoragePolicy.requireDeviceLocal(uri)
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(bytes) }
                            ?: error("Android could not write the backup file.")
                    }
                    status = StringCatalog.text("backup.savedEncryptedBackup", selectedLanguage)
                    ScheduledLocalBackup.markCompleted(context)
                    backupDueAt = 0L
                } catch (failure: Exception) {
                    status = StringCatalog.text("backup.backupSaveFailed", selectedLanguage, failure.message ?: StringCatalog.text("backup.destinationUnavailable", selectedLanguage))
                } finally {
                    bytes.fill(0)
                }
            }
        } else {
            bytes?.fill(0)
        }
    }

    val restoreOpenLauncher = rememberLauncherForActivityResult(LocalOnlyOpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    val bytes = withContext(Dispatchers.IO) { readUri(uri) }
                    selectedArchiveBytes = bytes
                    passwordAction = BackupPasswordAction.RESTORE_ARCHIVE
                } catch (failure: Exception) {
                    status = StringCatalog.text("backup.readBackupFailed", selectedLanguage, failure.message ?: StringCatalog.text("backup.fileAccessFailed", selectedLanguage))
                }
            }
        }
    }

    val importOpenLauncher = rememberLauncherForActivityResult(LocalOnlyOpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    importSourceName = fileName(uri)
                    importBytes = withContext(Dispatchers.IO) { readUri(uri) }
                    val extension = importSourceName.substringAfterLast('.', "").lowercase()
                    if (extension == "backup" || extension == "doc") {
                        passwordAction = BackupPasswordAction.IMPORT_COLORNOTE
                    } else {
                        val lastModified = DocumentFile.fromSingleUri(context, uri)
                            ?.lastModified()?.takeIf { it > 0L } ?: System.currentTimeMillis()
                        val parsed = withContext(Dispatchers.IO) {
                            ColorNoteImporter.parse(importSourceName, requireNotNull(importBytes), lastModified)
                        }
                        importPreview = parsed
                    }
                } catch (failure: Exception) {
                    importBytes?.fill(0)
                    importBytes = null
                    status = StringCatalog.text("backup.importOpenFailed", selectedLanguage, failure.message ?: StringCatalog.text("backup.unsupportedFile", selectedLanguage))
                }
            }
        }
    }

    LaunchedEffect(startColorNoteImport, database) {
        if (startColorNoteImport && database != null) {
            // The welcome CTA enters this same local-only picker used by the Backup & Vault screen.
            importOpenLauncher.launch(arrayOf("*/*"))
            onWelcomeImportStarted()
        }
    }

    val folderOpenLauncher = rememberLauncherForActivityResult(LocalOnlyOpenDocumentTree()) { uri ->
        if (uri != null) {
            try {
                DeviceLocalStoragePolicy.requireDeviceLocal(uri)
                context.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
                selectedTreeUri = uri
                status = StringCatalog.text("backup.folderSelected", selectedLanguage)
            } catch (failure: Exception) {
                status = StringCatalog.text("backup.folderPermissionFailed", selectedLanguage, failure.message ?: StringCatalog.text("backup.accessDenied", selectedLanguage))
            }
        }
    }

    val noteTxtLauncher = rememberLauncherForActivityResult(LocalOnlyCreateDocument("text/plain")) {
        saveAndShare(it, "text/plain")
    }
    val noteMdLauncher = rememberLauncherForActivityResult(LocalOnlyCreateDocument("text/markdown")) {
        saveAndShare(it, "text/markdown")
    }
    val notePdfLauncher = rememberLauncherForActivityResult(LocalOnlyCreateDocument("application/pdf")) {
        saveAndShare(it, "application/pdf")
    }

    fun beginNoteExport(note: Note, format: String) {
        val repo = repository ?: return
        scope.launch {
            try {
                val items = withContext(Dispatchers.IO) { repo.listChecklistItems(note.id) }
                val content = when (format) {
                    "txt" -> OfflineNoteExporter.plainText(note, items).toByteArray(Charsets.UTF_8)
                    "md" -> OfflineNoteExporter.markdown(note, items).toByteArray(Charsets.UTF_8)
                    // Formatted PDF rendering remains entirely on-device.
                    "pdf" -> withContext(Dispatchers.Default) { OfflineNoteExporter.pdf(note, items) }
                    else -> error("Unsupported export format.")
                }
                val base = safeFileName(note.title.ifBlank { "VibeSync-Note" })
                val export = PendingNoteExport(content, "$base.$format")
                pendingExport = export
                when (format) {
                    "txt" -> noteTxtLauncher.launch(export.fileName)
                    "md" -> noteMdLauncher.launch(export.fileName)
                    "pdf" -> notePdfLauncher.launch(export.fileName)
                }
            } catch (failure: Exception) {
                status = StringCatalog.text("backup.noteExportFailed", selectedLanguage, failure.message ?: StringCatalog.text("backup.renderingError", selectedLanguage))
            }
        }
    }

    fun startBackup(action: BackupPasswordAction) {
        passwordAction = action
        passwordValue = ""
    }

    fun runBackup(password: CharArray, scheduled: Boolean) {
        val db = database ?: return
        scope.launch {
            var archive: ByteArray? = null
            try {
                archive = withContext(Dispatchers.IO) { VibeSyncBackupArchive.create(db, password) }
                if (scheduled) {
                    val treeUri = ScheduledLocalBackup.destination(context)
                        ?: error("Choose a local backup folder before scheduling.")
                    DeviceLocalStoragePolicy.requireDeviceLocal(treeUri)
                    withContext(Dispatchers.IO) {
                        val tree = DocumentFile.fromTreeUri(context, treeUri)
                            ?: error("The selected backup folder is no longer available.")
                        check(tree.canWrite()) { "The selected backup folder is not writable." }
                        val name = "VibeSync-${SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())}.vibesync"
                        val target = tree.createFile("application/octet-stream", name)
                            ?: error("Could not create a backup file in the selected folder.")
                        context.contentResolver.openOutputStream(target.uri, "wt")?.use { it.write(requireNotNull(archive)) }
                            ?: error("Could not write the scheduled backup.")
                    }
                    ScheduledLocalBackup.markCompleted(context)
                    backupDueAt = 0L
                    status = StringCatalog.text("backup.scheduledBackupSaved", selectedLanguage)
                } else {
                    pendingArchiveBytes = archive
                    archive = null // The SAF result callback now owns and clears this buffer.
                    pendingArchiveName = "VibeSync-${SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())}.vibesync"
                    backupCreateLauncher.launch(pendingArchiveName)
                }
            } catch (failure: Exception) {
                status = StringCatalog.text("backup.backupFailed", selectedLanguage, failure.message ?: StringCatalog.text("backup.storageFailure", selectedLanguage))
            } finally {
                archive?.fill(0)
            }
        }
    }

    fun applyRestore(mode: BackupRestoreMode) {
        val db = database ?: return
        val backup = decodedBackup ?: return
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    VibeSyncBackupArchive.restore(db, backup, mode)
                }
                repository?.notifyExternalDatabaseMutation()
                withContext(Dispatchers.IO) { rescheduleAllLocalReminders(context) }
                withContext(Dispatchers.IO) {
                    if (mode == BackupRestoreMode.REPLACE) {
                        vaultManager.clearAllNoteKeysForReplaceRestore()
                    }
                    repository?.let(vaultManager::cleanupDeletedNoteKeys)
                }
                status = buildString {
                    append(StringCatalog.text("backup.restoreComplete", selectedLanguage, result.importedNotes, result.checklistItems, result.tags, result.reminders, result.revisions))
                    if (result.skippedNoteConflicts > 0) {
                        append(" ").append(StringCatalog.text("backup.duplicateNoteIds", selectedLanguage, result.skippedNoteConflicts))
                    }
                    if (result.restoredLockedNotesAsUnlocked > 0) {
                        append(" ").append(StringCatalog.text("backup.restoredLockedNotes", selectedLanguage, result.restoredLockedNotesAsUnlocked))
                    }
                }
                decodedBackup = null
                selectedArchiveBytes?.fill(0)
                selectedArchiveBytes = null
                reloadNotes()
            } catch (failure: Exception) {
                status = StringCatalog.text("backup.restoreNotApplied", selectedLanguage, failure.message ?: StringCatalog.text("backup.archiveValidationFailed", selectedLanguage))
            }
        }
    }

    fun commitImport(preview: ColorNoteImportPreview) {
        val db = database ?: return
        scope.launch {
            try {
                val inserted = withContext(Dispatchers.IO) { ColorNoteImporter.commit(db, preview) }
                repository?.notifyExternalDatabaseMutation()
                withContext(Dispatchers.IO) { rescheduleAllLocalReminders(context) }
                status = StringCatalog.text("backup.importedNotes", selectedLanguage, inserted, preview.sourceName, preview.skippedRecords)
                if (preview.warnings.isNotEmpty()) status += " " + preview.warnings.joinToString(" ")
                importPreview = null
                importBytes?.fill(0)
                importBytes = null
                reloadNotes()
            } catch (failure: Exception) {
                status = StringCatalog.text("backup.importRolledBack", selectedLanguage, failure.message ?: StringCatalog.text("backup.databaseWriteFailed", selectedLanguage))
            }
        }
    }

    fun importFolder(uri: Uri) {
        scope.launch {
            try {
                val previews = withContext(Dispatchers.IO) {
                    val sourceFiles = mutableListOf<LocalImportSourceFile>()
                    var skipped = 0
                    var count = 0
                    var bytesRead = 0L
                    fun visit(directory: DocumentFile, depth: Int) {
                        require(depth <= 12) { "Selected folder nesting is too deep." }
                        directory.listFiles().forEach { child ->
                            if (child.isDirectory) {
                                visit(child, depth + 1)
                            } else {
                                count++
                                require(count <= 10_000) { "Selected folder contains too many files." }
                                val name = child.name ?: "import.txt"
                                val extension = name.substringAfterLast('.', "").lowercase()
                                if (extension !in setOf("md", "txt")) {
                                    skipped++
                                } else {
                                    val raw = context.contentResolver.openInputStream(child.uri)?.use {
                                        readBounded(it, 32L * 1024L * 1024L)
                                    } ?: error("Could not read $name.")
                                    bytesRead += raw.size.toLong()
                                    require(bytesRead <= 256L * 1024L * 1024L) { "Selected folder is larger than 256 MB." }
                                    sourceFiles += LocalImportSourceFile(name, raw, child.lastModified())
                                }
                            }
                        }
                    }
                    val root = DocumentFile.fromTreeUri(context, uri) ?: error("Selected folder is unavailable.")
                    visit(root, 0)
                    ColorNoteImporter.parseFolder(root.name ?: "Selected folder", sourceFiles, skipped)
                }
                importPreview = previews
            } catch (failure: Exception) {
                status = StringCatalog.text("backup.folderImportFailed", selectedLanguage, failure.message ?: StringCatalog.text("backup.localFileAccessFailed", selectedLanguage))
            }
        }
    }

    // The import folder picker is intentionally local-only and uses SAF persisted read permission.
    val importFolderPicker = rememberLauncherForActivityResult(LocalOnlyOpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching {
                DeviceLocalStoragePolicy.requireDeviceLocal(uri)
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                importFolder(uri)
            }.onFailure { status = StringCatalog.text("backup.folderAccessFailed", selectedLanguage, it.message ?: StringCatalog.text("backup.accessDenied", selectedLanguage)) }
        }
    }

    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(StringCatalog.text("backup.screenTitle", selectedLanguage), modifier = Modifier.testTag("backup-tools-screen-title"), style = MaterialTheme.typography.titleLarge)
        Text(
            "Backups are encrypted before they leave the app. The password is used only in memory and is never saved. Import and export run locally.",
            style = MaterialTheme.typography.bodyMedium
        )

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(StringCatalog.text("backup.portableTitle", selectedLanguage), modifier = Modifier.testTag("backup-vibesync-section-title"), style = MaterialTheme.typography.titleMedium)
                Button(
            modifier = Modifier.vibeButtonTarget(),
                    onClick = { startBackup(BackupPasswordAction.EXPORT_FILE) },
                    enabled = database != null,
            contentPadding = VibeFilledButtonContentPadding,
        ) { VibeButtonLabel(StringCatalog.text("backup.createEncrypted", selectedLanguage)) }
                OutlinedButton(
            modifier = Modifier.vibeButtonTarget(),
                    onClick = { restoreOpenLauncher.launch(arrayOf("application/octet-stream", "*/*")) },
                    enabled = database != null,
            contentPadding = VibeFilledButtonContentPadding,
        ) { VibeButtonLabel(StringCatalog.text("backup.restoreArchive", selectedLanguage)) }
                Text(StringCatalog.text("backup.portableDescription", selectedLanguage), modifier = Modifier.testTag("backup-vibesync-restore-helper"))
                if (backupDueAt > 0L) {
                    Text(StringCatalog.text("backup.scheduledDue", selectedLanguage), color = MaterialTheme.colorScheme.primary)
                    Button(
            modifier = Modifier.vibeButtonTarget(),onClick = { startBackup(BackupPasswordAction.EXPORT_SCHEDULED) },
            contentPadding = VibeFilledButtonContentPadding,
        ) {
                        VibeButtonLabel(StringCatalog.text("backup.completeScheduledNow", selectedLanguage))
                    }
                }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(StringCatalog.text("backup.scheduledTitle", selectedLanguage), style = MaterialTheme.typography.titleMedium)
                Text(StringCatalog.text("backup.scheduledDescription", selectedLanguage))
                Text(StringCatalog.text("backup.destination", selectedLanguage, selectedTreeUri?.lastPathSegment ?: StringCatalog.text("common.notSelected", selectedLanguage)))
                    OutlinedButton(
            modifier = Modifier.vibeButtonTarget(),onClick = { folderOpenLauncher.launch(null) },
            contentPadding = VibeFilledButtonContentPadding,
        ) { VibeButtonLabel(StringCatalog.text("backup.chooseFolder", selectedLanguage)) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RadioButton(selected = frequency == ScheduledBackupFrequency.DAILY, onClick = { frequency = ScheduledBackupFrequency.DAILY })
                        Text(StringCatalog.text("reminder.recurrence.daily", selectedLanguage), modifier = Modifier.align(Alignment.CenterVertically))
                        RadioButton(selected = frequency == ScheduledBackupFrequency.WEEKLY, onClick = { frequency = ScheduledBackupFrequency.WEEKLY })
                        Text(StringCatalog.text("reminder.recurrence.weekly", selectedLanguage), modifier = Modifier.align(Alignment.CenterVertically))
                    }
                    Button(
            modifier = Modifier.vibeButtonTarget(),
                        enabled = selectedTreeUri != null,
                        onClick = {
                            runCatching {
                                ScheduledLocalBackup.schedule(context, requireNotNull(selectedTreeUri), frequency)
                                status = StringCatalog.text("backup.scheduleCreated", selectedLanguage, StringCatalog.text("reminder.recurrence.${frequency.name.lowercase()}", selectedLanguage))
                            }.onFailure { status = StringCatalog.text("backup.scheduleFailed", selectedLanguage, it.message ?: StringCatalog.text("backup.schedulingFailed", selectedLanguage)) }
                        },
            contentPadding = VibeFilledButtonContentPadding,
        ) { VibeButtonLabel(StringCatalog.text("backup.scheduleLocal", selectedLanguage)) }
                    TextButton(
            modifier = Modifier.vibeButtonTarget(),onClick = {
                        ScheduledLocalBackup.cancel(context)
                        selectedTreeUri = null
                        backupDueAt = 0L
                        status = StringCatalog.text("backup.scheduleCancelled", selectedLanguage)
                    },
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel(StringCatalog.text("backup.cancelSchedule", selectedLanguage)) }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(StringCatalog.text("backup.importTitle", selectedLanguage), modifier = Modifier.testTag("backup-import-from-another-app-title"), style = MaterialTheme.typography.titleMedium)
                Text(StringCatalog.text("backup.importDescription", selectedLanguage), modifier = Modifier.testTag("backup-import-from-another-app-description"))
                Button(
            modifier = Modifier.vibeButtonTarget(),onClick = { importOpenLauncher.launch(arrayOf("*/*")) }, enabled = database != null,
            contentPadding = VibeFilledButtonContentPadding,
        ) {
                    VibeButtonLabel(StringCatalog.text("backup.importOneFile", selectedLanguage))
                }
                OutlinedButton(
            modifier = Modifier.vibeButtonTarget(),onClick = {
                    // A separate open-tree contract is registered below for import.
                    importFolderPicker.launch(null)
                }, enabled = database != null,
            contentPadding = VibeFilledButtonContentPadding,
        ) { VibeButtonLabel(StringCatalog.text("backup.importFolder", selectedLanguage)) }
            }
        }

        Text(StringCatalog.text("backup.exportTitle", selectedLanguage), style = MaterialTheme.typography.titleMedium)
        Text(StringCatalog.text("backup.exportDescription", selectedLanguage))
        OutlinedTextField(
            value = noteFilter,
            onValueChange = { noteFilter = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(StringCatalog.text("backup.filterNotes", selectedLanguage)) },
            singleLine = true
        )
        val exportNotes = notes.filter { !it.isLocked && (
            noteFilter.isBlank() || it.title.contains(noteFilter, ignoreCase = true) ||
                it.body.contains(noteFilter, ignoreCase = true)
        ) }
        if (exportNotes.isEmpty()) {
            Text(StringCatalog.text("backup.noExportableNotes", selectedLanguage))
        } else {
            exportNotes.forEach { note ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(note.title.ifBlank { StringCatalog.text("common.untitledNote", selectedLanguage) }, style = MaterialTheme.typography.titleSmall)
                        Text(if (note.type == NoteType.CHECKLIST) StringCatalog.text("feed.checklist", selectedLanguage) else StringCatalog.text("feed.textNote", selectedLanguage))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(
            modifier = Modifier.vibeButtonTarget(),onClick = { beginNoteExport(note, "txt") },
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel(".txt") }
                            TextButton(
            modifier = Modifier.vibeButtonTarget(),onClick = { beginNoteExport(note, "md") },
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel(".md") }
                            TextButton(
            modifier = Modifier.vibeButtonTarget(),onClick = { beginNoteExport(note, "pdf") },
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel(".pdf") }
                        }
                    }
                }
            }
        }
        if (status.isNotBlank()) {
            Text(status, color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.bodySmall)
        }
    }

    if (passwordAction != null) {
        val action = requireNotNull(passwordAction)
        AlertDialog(
            onDismissRequest = {
                passwordAction = null
                passwordValue = ""
                selectedArchiveBytes?.fill(0)
                selectedArchiveBytes = null
                importBytes?.fill(0)
                importBytes = null
            },
            title = {
                Text(
                    when (action) {
                        BackupPasswordAction.EXPORT_FILE, BackupPasswordAction.EXPORT_SCHEDULED -> "Set backup password"
                        BackupPasswordAction.RESTORE_ARCHIVE -> "Enter backup password"
                        BackupPasswordAction.IMPORT_COLORNOTE -> "Import password"
                    }
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        when (action) {
                            BackupPasswordAction.EXPORT_FILE, BackupPasswordAction.EXPORT_SCHEDULED ->
                                "Use at least 8 characters. VibeSync will not store this password; keep it somewhere safe."
                            BackupPasswordAction.RESTORE_ARCHIVE -> "The archive is not changed unless its authentication tag validates and all records pass schema checks."
                            BackupPasswordAction.IMPORT_COLORNOTE -> "Used only to decrypt this local backup. Leave blank when no master password was configured. It is not stored."
                        }
                    )
                    OutlinedTextField(
                        value = passwordValue,
                        onValueChange = { passwordValue = it },
                        label = { Text(StringCatalog.text("common.password", selectedLanguage)) },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                TextButton(
            modifier = Modifier.vibeButtonTarget(),onClick = {
                    val chars = passwordValue.toCharArray()
                    passwordValue = ""
                    passwordAction = null
                    when (action) {
                        BackupPasswordAction.EXPORT_FILE -> runBackup(chars, scheduled = false)
                        BackupPasswordAction.EXPORT_SCHEDULED -> runBackup(chars, scheduled = true)
                        BackupPasswordAction.RESTORE_ARCHIVE -> {
                            val bytes = selectedArchiveBytes
                            scope.launch {
                                try {
                                    decodedBackup = withContext(Dispatchers.IO) {
                                        VibeSyncBackupArchive.decode(requireNotNull(bytes), chars)
                                    }
                                } catch (failure: Exception) {
                                    chars.fill('\u0000')
                                    status = StringCatalog.text("backup.backupRejected", selectedLanguage, failure.message ?: StringCatalog.text("backup.wrongPasswordOrDamagedArchive", selectedLanguage))
                                    selectedArchiveBytes?.fill(0)
                                    selectedArchiveBytes = null
                                }
                            }
                        }
                        BackupPasswordAction.IMPORT_COLORNOTE -> {
                            val bytes = importBytes
                            scope.launch {
                                try {
                                    importPreview = withContext(Dispatchers.IO) {
                                        ColorNoteImporter.parse(importSourceName, requireNotNull(bytes), System.currentTimeMillis(), chars)
                                    }
                                } catch (failure: Exception) {
                                    chars.fill('\u0000')
                                    status = StringCatalog.text("backup.importRejected", selectedLanguage, failure.message ?: StringCatalog.text("backup.wrongPasswordOrUnsupportedFile", selectedLanguage))
                                    importBytes?.fill(0)
                                    importBytes = null
                                }
                            }
                        }
                    }
                }, enabled = passwordValue.isNotEmpty() || action == BackupPasswordAction.IMPORT_COLORNOTE,
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel(StringCatalog.text("common.continue", selectedLanguage)) }
            },
            dismissButton = {
                TextButton(
            modifier = Modifier.vibeButtonTarget(),onClick = {
                    passwordAction = null
                    passwordValue = ""
                    selectedArchiveBytes?.fill(0)
                    selectedArchiveBytes = null
                    importBytes?.fill(0)
                    importBytes = null
                },
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel(StringCatalog.text("editor.cancel", selectedLanguage)) }
            }
        )
    }

    decodedBackup?.let { backup ->
        AlertDialog(
            onDismissRequest = { decodedBackup = null; selectedArchiveBytes?.fill(0); selectedArchiveBytes = null },
            title = { Text(StringCatalog.text("backup.restorePreview", selectedLanguage)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(StringCatalog.text("backup.restoreCounts", selectedLanguage, backup.counts.notes, backup.counts.checklistItems))
                    Text(StringCatalog.text("backup.restoreCountsDetails", selectedLanguage, backup.counts.tags, backup.counts.reminders, backup.counts.revisions))
                    if (backup.lockedNoteCount > 0) {
                        Text(
                            "${backup.lockedNoteCount} note(s) were Vault-locked on the source device. Device-bound Android Keystore keys are not portable; these notes will be restored unlocked.",
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    Text(StringCatalog.text("backup.restorePrompt", selectedLanguage))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = restoreMode == BackupRestoreMode.MERGE, onClick = { restoreMode = BackupRestoreMode.MERGE })
                        Text(StringCatalog.text("backup.restoreMergeChoice", selectedLanguage))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = restoreMode == BackupRestoreMode.REPLACE, onClick = { restoreMode = BackupRestoreMode.REPLACE })
                        Text(StringCatalog.text("backup.restoreReplaceChoice", selectedLanguage))
                    }
                    if (restoreMode == BackupRestoreMode.MERGE) Text(StringCatalog.text("backup.restoreMergeExplanation", selectedLanguage))
                    else Text(StringCatalog.text("backup.restoreReplaceWarning", selectedLanguage), color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                TextButton(
            modifier = Modifier.vibeButtonTarget(),onClick = {
                    if (restoreMode == BackupRestoreMode.REPLACE) confirmReplace = true
                    else applyRestore(BackupRestoreMode.MERGE)
                },
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel(if (restoreMode == BackupRestoreMode.REPLACE) StringCatalog.text("common.continue", selectedLanguage) + "…" else StringCatalog.text("backup.mergeRestore", selectedLanguage)) }
            },
            dismissButton = { TextButton(
            modifier = Modifier.vibeButtonTarget(),onClick = { decodedBackup = null; selectedArchiveBytes?.fill(0); selectedArchiveBytes = null },
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel(StringCatalog.text("editor.cancel", selectedLanguage)) } }
        )
    }

    if (confirmReplace) {
        AlertDialog(
            onDismissRequest = { confirmReplace = false },
            title = { Text(StringCatalog.text("backup.replaceAllTitle", selectedLanguage)) },
            text = { Text(StringCatalog.text("backup.replaceAllBody", selectedLanguage)) },
            confirmButton = {
                TextButton(
            modifier = Modifier.vibeButtonTarget(),onClick = { confirmReplace = false; applyRestore(BackupRestoreMode.REPLACE) },
            contentPadding = VibeTextButtonContentPadding,
        ) {
                    VibeButtonLabel(StringCatalog.text("backup.replaceLibrary", selectedLanguage))
                }
            },
            dismissButton = { TextButton(
            modifier = Modifier.vibeButtonTarget(),onClick = { confirmReplace = false },
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel(StringCatalog.text("backup.keepCurrentLibrary", selectedLanguage)) } }
        )
    }

    importPreview?.let { preview ->
        AlertDialog(
            onDismissRequest = { importPreview = null; importBytes?.fill(0); importBytes = null },
            title = { Text(StringCatalog.text("backup.importPreview", selectedLanguage)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(preview.sourceName)
                    Text(StringCatalog.text("backup.importPreviewCounts", selectedLanguage, preview.notes.size, preview.checklistCount, preview.reminderCount))
                    Text(StringCatalog.text("backup.importSkippedRecords", selectedLanguage, preview.skippedRecords))
                    preview.warnings.forEach { Text(it, color = MaterialTheme.colorScheme.secondary) }
                    Text(StringCatalog.text("backup.importExistingAddOnly", selectedLanguage))
                }
            },
            confirmButton = {
                TextButton(
            modifier = Modifier.vibeButtonTarget(),onClick = { commitImport(preview) }, enabled = preview.notes.isNotEmpty(),
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel(StringCatalog.text("backup.importTitle", selectedLanguage)) }
            },
            dismissButton = { TextButton(
            modifier = Modifier.vibeButtonTarget(),onClick = { importPreview = null; importBytes?.fill(0); importBytes = null },
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel(StringCatalog.text("editor.cancel", selectedLanguage)) } }
        )
    }
}

private fun readBounded(input: InputStream, maxBytes: Long): ByteArray {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(16 * 1024)
    var total = 0L
    while (true) {
        val count = input.read(buffer)
        if (count < 0) break
        total += count
        require(total <= maxBytes) { "Selected file exceeds the maximum supported size." }
        output.write(buffer, 0, count)
    }
    buffer.fill(0)
    return output.toByteArray()
}

private fun safeFileName(value: String): String =
    value.replace(Regex("[^A-Za-z0-9._ -]"), "_").trim().take(80).ifBlank { "VibeSync-Note" }
