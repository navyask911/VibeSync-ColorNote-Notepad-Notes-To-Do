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
import com.vibesync.android.monetization.PremiumFeatureAccess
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
    isPremium: Boolean = false,
    entitlementResolved: Boolean = false,
    onPremiumUpgrade: () -> Unit = {},
    startColorNoteImport: Boolean = false,
    onWelcomeImportStarted: () -> Unit = {},
    modifier: Modifier = Modifier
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
    LaunchedEffect(isPremium, entitlementResolved) {
        if (entitlementResolved && !isPremium) {
            ScheduledLocalBackup.cancel(context)
            backupDueAt = 0L
        }
    }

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
                status = "Saved ${export.fileName}. The original note remains in the encrypted library."
            } catch (failure: Exception) {
                status = "Export failed: ${failure.message ?: "destination unavailable"}"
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
                    status = "Encrypted backup saved. Keep the password separately; VibeSync does not store it."
                    ScheduledLocalBackup.markCompleted(context)
                    backupDueAt = 0L
                } catch (failure: Exception) {
                    status = "Backup save failed: ${failure.message ?: "destination unavailable"}"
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
                    status = "Could not read backup: ${failure.message ?: "file access failed"}"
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
                    status = "Import could not be opened: ${failure.message ?: "unsupported file"}"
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
                status = "Local backup folder selected. Choose Daily or Weekly to schedule a due reminder."
            } catch (failure: Exception) {
                status = "Folder permission could not be saved: ${failure.message ?: "access denied"}"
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
        if (format == "pdf" && !PremiumFeatureAccess.canExportPdf(isPremium)) {
            onPremiumUpgrade()
            status = "Formatted PDF export is a Premium feature."
            return
        }
        val repo = repository ?: return
        scope.launch {
            try {
                val items = withContext(Dispatchers.IO) { repo.listChecklistItems(note.id) }
                val content = when (format) {
                    "txt" -> OfflineNoteExporter.plainText(note, items).toByteArray(Charsets.UTF_8)
                    "md" -> OfflineNoteExporter.markdown(note, items).toByteArray(Charsets.UTF_8)
                    // Premium-only PDF rendering remains entirely on-device.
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
                status = "Note export failed: ${failure.message ?: "rendering error"}"
            }
        }
    }

    fun startBackup(action: BackupPasswordAction) {
        passwordAction = action
        passwordValue = ""
    }

    fun runBackup(password: CharArray, scheduled: Boolean) {
        if (scheduled && !PremiumFeatureAccess.canScheduleBackups(isPremium)) {
            password.fill('\u0000')
            onPremiumUpgrade()
            status = "Automated scheduled local backups require Premium."
            return
        }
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
                    status = "Scheduled encrypted backup saved to the selected local folder."
                } else {
                    pendingArchiveBytes = archive
                    archive = null // The SAF result callback now owns and clears this buffer.
                    pendingArchiveName = "VibeSync-${SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())}.vibesync"
                    backupCreateLauncher.launch(pendingArchiveName)
                }
            } catch (failure: Exception) {
                status = "Backup failed: ${failure.message ?: "encryption or local storage error"}"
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
                    append("Restore complete: ${result.importedNotes} notes, ${result.checklistItems} checklist items, ")
                    append("${result.tags} new tags, ${result.reminders} reminders, and ${result.revisions} revisions.")
                    if (result.skippedNoteConflicts > 0) append(" ${result.skippedNoteConflicts} duplicate note IDs were left unchanged.")
                    if (result.restoredLockedNotesAsUnlocked > 0) {
                        append(" ${result.restoredLockedNotesAsUnlocked} Vault-locked notes were restored unlocked because Android Keystore keys are device-bound.")
                    }
                }
                decodedBackup = null
                selectedArchiveBytes?.fill(0)
                selectedArchiveBytes = null
                reloadNotes()
            } catch (failure: Exception) {
                status = "Restore was not applied: ${failure.message ?: "archive validation failed"}"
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
                status = "Imported $inserted notes from ${preview.sourceName}; ${preview.skippedRecords} unsupported/deleted/folder records skipped."
                if (preview.warnings.isNotEmpty()) status += " " + preview.warnings.joinToString(" ")
                importPreview = null
                importBytes?.fill(0)
                importBytes = null
                reloadNotes()
            } catch (failure: Exception) {
                status = "Import was rolled back: ${failure.message ?: "database write failed"}"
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
                status = "Folder import could not be prepared: ${failure.message ?: "local file access failed"}"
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
            }.onFailure { status = "Could not access selected folder: ${it.message}" }
        }
    }

    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Encrypted backups & offline migration", style = MaterialTheme.typography.titleLarge)
        Text(
            "Backups are encrypted before they leave the app. The password is used only in memory and is never saved. Import and export run locally.",
            style = MaterialTheme.typography.bodyMedium
        )

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Portable .vibesync backup", style = MaterialTheme.typography.titleMedium)
                Text("Includes notes, checklist states, tags, reminders, and local revisions. AES-256-GCM protects the complete archive.")
                Button(
            modifier = Modifier.vibeButtonTarget(),
                    onClick = { startBackup(BackupPasswordAction.EXPORT_FILE) },
                    enabled = database != null,
            contentPadding = VibeFilledButtonContentPadding,
        ) { VibeButtonLabel("Create encrypted backup…") }
                OutlinedButton(
            modifier = Modifier.vibeButtonTarget(),
                    onClick = { restoreOpenLauncher.launch(arrayOf("application/octet-stream", "*/*")) },
                    enabled = database != null,
            contentPadding = VibeFilledButtonContentPadding,
        ) { VibeButtonLabel("Restore a .vibesync archive…") }
                if (isPremium && backupDueAt > 0L) {
                    Text("A scheduled backup is due. Enter the password to complete it.", color = MaterialTheme.colorScheme.primary)
                    Button(
            modifier = Modifier.vibeButtonTarget(),onClick = { startBackup(BackupPasswordAction.EXPORT_SCHEDULED) },
            contentPadding = VibeFilledButtonContentPadding,
        ) {
                        VibeButtonLabel("Complete scheduled backup now")
                    }
                }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Scheduled local backups", style = MaterialTheme.typography.titleMedium)
                Text("Automatic daily and weekly backups are a Premium feature. The background worker only marks a backup as due; open the app and enter the archive password to complete it. No password or key is stored.")
                if (!isPremium) {
                    Button(onClick = onPremiumUpgrade, modifier = (Modifier.testTag("premium-scheduled-backup-upgrade")).vibeButtonTarget(),
            contentPadding = VibeFilledButtonContentPadding,
        ) {
                        VibeButtonLabel("Unlock scheduled backups")
                    }
                } else {
                    Text("Destination: ${selectedTreeUri?.lastPathSegment ?: "Not selected"}")
                    OutlinedButton(
            modifier = Modifier.vibeButtonTarget(),onClick = { folderOpenLauncher.launch(null) },
            contentPadding = VibeFilledButtonContentPadding,
        ) { VibeButtonLabel("Choose local folder / SD card…") }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RadioButton(selected = frequency == ScheduledBackupFrequency.DAILY, onClick = { frequency = ScheduledBackupFrequency.DAILY })
                        Text("Daily", modifier = Modifier.align(Alignment.CenterVertically))
                        RadioButton(selected = frequency == ScheduledBackupFrequency.WEEKLY, onClick = { frequency = ScheduledBackupFrequency.WEEKLY })
                        Text("Weekly", modifier = Modifier.align(Alignment.CenterVertically))
                    }
                    Button(
            modifier = Modifier.vibeButtonTarget(),
                        enabled = selectedTreeUri != null,
                        onClick = {
                            if (!PremiumFeatureAccess.canScheduleBackups(isPremium)) {
                                onPremiumUpgrade()
                                return@Button
                            }
                            runCatching {
                                ScheduledLocalBackup.schedule(context, requireNotNull(selectedTreeUri), frequency, isPremium)
                                status = "${frequency.name.lowercase().replaceFirstChar { it.uppercase() }} local backup due reminder scheduled."
                            }.onFailure { status = "Could not schedule local backup: ${it.message}" }
                        },
            contentPadding = VibeFilledButtonContentPadding,
        ) { VibeButtonLabel("Schedule local backup") }
                    TextButton(
            modifier = Modifier.vibeButtonTarget(),onClick = {
                        ScheduledLocalBackup.cancel(context)
                        selectedTreeUri = null
                        backupDueAt = 0L
                        status = "Local backup schedule cancelled."
                    },
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel("Cancel schedule") }
                }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Import notes", style = MaterialTheme.typography.titleMedium)
                Text("Supports compatible encrypted backup files, local JSON records, UTF-8 text files, and folders of Markdown or TXT files. Unsupported versions, damaged files, locked entries and unrepresentable metadata are disclosed; source files are never changed.")
                Button(
            modifier = Modifier.vibeButtonTarget(),onClick = { importOpenLauncher.launch(arrayOf("*/*")) }, enabled = database != null,
            contentPadding = VibeFilledButtonContentPadding,
        ) {
                    VibeButtonLabel("Import one file…")
                }
                OutlinedButton(
            modifier = Modifier.vibeButtonTarget(),onClick = {
                    // A separate open-tree contract is registered below for import.
                    importFolderPicker.launch(null)
                }, enabled = database != null,
            contentPadding = VibeFilledButtonContentPadding,
        ) { VibeButtonLabel("Import Markdown / TXT folder…") }
            }
        }

        Text("Export an individual note or checklist", style = MaterialTheme.typography.titleMedium)
        Text("TXT and Markdown exports are Free. Formatted PDF export is Premium and is rendered locally on this device.")
        OutlinedTextField(
            value = noteFilter,
            onValueChange = { noteFilter = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Filter notes by title or content") },
            singleLine = true
        )
        val exportNotes = notes.filter { !it.isLocked && (
            noteFilter.isBlank() || it.title.contains(noteFilter, ignoreCase = true) ||
                it.body.contains(noteFilter, ignoreCase = true)
        ) }
        if (exportNotes.isEmpty()) {
            Text("No matching unlocked notes are available to export. Unlock a Vault note before exporting it.")
        } else {
            exportNotes.forEach { note ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(note.title.ifBlank { "Untitled note" }, style = MaterialTheme.typography.titleSmall)
                        Text(if (note.type == NoteType.CHECKLIST) "Checklist" else "Text note")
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
        ) { VibeButtonLabel(if (isPremium) ".pdf" else ".pdf · Premium") }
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
                        label = { Text("Password") },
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
                                    status = "Backup rejected: ${failure.message ?: "wrong password or damaged archive"}"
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
                                    status = "Import rejected: ${failure.message ?: "wrong password or unsupported file"}"
                                    importBytes?.fill(0)
                                    importBytes = null
                                }
                            }
                        }
                    }
                }, enabled = passwordValue.isNotEmpty() || action == BackupPasswordAction.IMPORT_COLORNOTE,
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel("Continue") }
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
        ) { VibeButtonLabel("Cancel") }
            }
        )
    }

    decodedBackup?.let { backup ->
        AlertDialog(
            onDismissRequest = { decodedBackup = null; selectedArchiveBytes?.fill(0); selectedArchiveBytes = null },
            title = { Text("Restore preview") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("${backup.counts.notes} notes · ${backup.counts.checklistItems} checklist items")
                    Text("${backup.counts.tags} tags · ${backup.counts.reminders} reminders · ${backup.counts.revisions} revisions")
                    if (backup.lockedNoteCount > 0) {
                        Text(
                            "${backup.lockedNoteCount} note(s) were Vault-locked on the source device. Device-bound Android Keystore keys are not portable; these notes will be restored unlocked.",
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    Text("Choose how to apply this validated archive:")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = restoreMode == BackupRestoreMode.MERGE, onClick = { restoreMode = BackupRestoreMode.MERGE })
                        Text("Merge (keep existing note IDs)")
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = restoreMode == BackupRestoreMode.REPLACE, onClick = { restoreMode = BackupRestoreMode.REPLACE })
                        Text("Replace the complete local library")
                    }
                    if (restoreMode == BackupRestoreMode.MERGE) Text("Matching note IDs already on this device are skipped unchanged.")
                    else Text("Replace deletes existing notes and tags after your confirmation. This cannot be undone.", color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                TextButton(
            modifier = Modifier.vibeButtonTarget(),onClick = {
                    if (restoreMode == BackupRestoreMode.REPLACE) confirmReplace = true
                    else applyRestore(BackupRestoreMode.MERGE)
                },
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel(if (restoreMode == BackupRestoreMode.REPLACE) "Continue…" else "Merge restore") }
            },
            dismissButton = { TextButton(
            modifier = Modifier.vibeButtonTarget(),onClick = { decodedBackup = null; selectedArchiveBytes?.fill(0); selectedArchiveBytes = null },
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel("Cancel") } }
        )
    }

    if (confirmReplace) {
        AlertDialog(
            onDismissRequest = { confirmReplace = false },
            title = { Text("Replace all local notes?") },
            text = { Text("This permanently removes the current notes, checklist items, reminders, tags, and revisions before applying the validated archive. Export a backup first if you need to keep them.") },
            confirmButton = {
                TextButton(
            modifier = Modifier.vibeButtonTarget(),onClick = { confirmReplace = false; applyRestore(BackupRestoreMode.REPLACE) },
            contentPadding = VibeTextButtonContentPadding,
        ) {
                    VibeButtonLabel("Replace library")
                }
            },
            dismissButton = { TextButton(
            modifier = Modifier.vibeButtonTarget(),onClick = { confirmReplace = false },
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel("Keep current library") } }
        )
    }

    importPreview?.let { preview ->
        AlertDialog(
            onDismissRequest = { importPreview = null; importBytes?.fill(0); importBytes = null },
            title = { Text("Import preview") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(preview.sourceName)
                    Text("${preview.notes.size} notes · ${preview.checklistCount} checklist items · ${preview.reminderCount} reminders")
                    Text("${preview.skippedRecords} unsupported/deleted/folder/settings records skipped")
                    preview.warnings.forEach { Text(it, color = MaterialTheme.colorScheme.secondary) }
                    Text("Imported notes will be added as new records. Existing notes are not replaced.")
                }
            },
            confirmButton = {
                TextButton(
            modifier = Modifier.vibeButtonTarget(),onClick = { commitImport(preview) }, enabled = preview.notes.isNotEmpty(),
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel("Import notes") }
            },
            dismissButton = { TextButton(
            modifier = Modifier.vibeButtonTarget(),onClick = { importPreview = null; importBytes?.fill(0); importBytes = null },
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel("Cancel") } }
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
