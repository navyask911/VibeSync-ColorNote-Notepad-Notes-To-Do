package com.vibesync.android.navigation

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.ClickableText
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibesync.shared.StickyNoteColor
import com.vibesync.shared.StickyNotePalette
import com.vibesync.shared.StringCatalog
import com.vibesync.shared.data.AutoSaveEngine
import com.vibesync.shared.data.ChecklistItem
import com.vibesync.shared.data.EditorSnapshot
import com.vibesync.shared.data.LocalReminder
import com.vibesync.shared.data.Note
import com.vibesync.shared.data.NoteType
import com.vibesync.shared.data.NotesRepository
import com.vibesync.shared.data.SqlDatabase
import com.vibesync.shared.data.AndroidNotesContainer
import com.vibesync.shared.security.AndroidVaultManager
import com.vibesync.shared.data.ReminderType
import com.vibesync.shared.data.SaveState
import com.vibesync.shared.data.UndoRedoStack
import com.vibesync.shared.editor.ChecklistEditorOperations
import com.vibesync.shared.editor.EditorTextRules
import com.vibesync.shared.editor.NoteLinkTarget
import com.vibesync.shared.editor.ResolvedWikiLink
import com.vibesync.shared.editor.WikiLinkParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import android.widget.Toast
import java.util.UUID
import kotlin.math.abs

private sealed interface EditorLoadState {
    data object Loading : EditorLoadState
    data object Missing : EditorLoadState
    data class Ready(val note: Note, val items: List<ChecklistItem>, val reminders: List<LocalReminder>) : EditorLoadState
}

@Composable
fun NoteEditorScreen(
    repository: NotesRepository?,
    database: SqlDatabase? = null,
    noteId: String,
    selectedLanguage: String,
    noteTextSizeSp: Float = AndroidNoteTextSizePreferences.DEFAULT_SP,
    onNoteTextSizeSpChange: (Float) -> Unit = {},
    onBack: () -> Unit,
    onOpenNote: (String) -> Unit,
) {
    val loadState by produceState<EditorLoadState>(EditorLoadState.Loading, repository, noteId) {
        value = if (repository == null) EditorLoadState.Missing else withContext(Dispatchers.IO) {
            runCatching {
                val note = repository.getNote(noteId) ?: return@runCatching null
                EditorLoadState.Ready(note, repository.listChecklistItems(noteId), repository.listReminders(noteId))
            }.getOrNull() ?: EditorLoadState.Missing
        }
    }
    when (val state = loadState) {
        EditorLoadState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(StringCatalog.text("editor.loading", selectedLanguage))
        }
        EditorLoadState.Missing -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(StringCatalog.text("editor.noteMissing", selectedLanguage))
        }
        is EditorLoadState.Ready -> ActiveNoteEditor(
            repository = repository!!,
            database = database,
            note = state.note,
            initialItems = state.items,
            initialReminders = state.reminders,
            selectedLanguage = selectedLanguage,
            noteTextSizeSp = noteTextSizeSp,
            onNoteTextSizeSpChange = onNoteTextSizeSpChange,
            onBack = onBack,
            onOpenNote = onOpenNote
        )
    }
}

private data class TextRevision(
    val title: String,
    val body: String,
    val bodyFormat: String,
    val items: List<ChecklistItem> = emptyList()
)

private fun encodeLocalRevision(revision: TextRevision): ByteArray {
    val checklist = JSONArray()
    revision.items.sortedBy { it.sortOrder }.forEach { item ->
        checklist.put(
            JSONObject()
                .put("id", item.id)
                .put("content", item.content)
                .put("checked", item.isChecked)
                .put("sortOrder", item.sortOrder)
                .put("updatedAt", item.updatedAt)
        )
    }
    return JSONObject()
        .put("title", revision.title)
        .put("body", revision.body)
        .put("bodyFormat", revision.bodyFormat)
        .put("checklist", checklist)
        .toString()
        .toByteArray(Charsets.UTF_8)
}

private fun decodeLocalRevision(noteId: String, snapshot: ByteArray): TextRevision? = runCatching {
    val json = JSONObject(String(snapshot, Charsets.UTF_8))
    val rows = json.optJSONArray("checklist") ?: JSONArray()
    val items = buildList {
        for (index in 0 until rows.length()) {
            val row = rows.getJSONObject(index)
            add(
                ChecklistItem(
                    id = row.getString("id"),
                    noteId = noteId,
                    content = row.optString("content"),
                    isChecked = row.optBoolean("checked"),
                    sortOrder = row.optLong("sortOrder"),
                    updatedAt = row.optLong("updatedAt")
                )
            )
        }
    }
    TextRevision(
        title = json.optString("title"),
        body = json.optString("body"),
        bodyFormat = json.optString("bodyFormat"),
        items = items
    )
}.getOrNull()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ActiveNoteEditor(
    repository: NotesRepository,
    database: SqlDatabase?,
    note: Note,
    initialItems: List<ChecklistItem>,
    initialReminders: List<LocalReminder>,
    selectedLanguage: String,
    noteTextSizeSp: Float,
    onNoteTextSizeSpChange: (Float) -> Unit,
    onBack: () -> Unit,
    onOpenNote: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val bodyTextSizeSp = AndroidNoteTextSizePreferences.normalize(noteTextSizeSp)
    val vaultManager = remember(context) { AndroidVaultManager(context.applicationContext) }
    val engine = remember(note.id, repository) { AutoSaveEngine(repository) }
    val saveState by engine.state.collectAsState()
    val initialColor = StickyNotePalette.colors.firstOrNull { it.name.equals(note.colorId, true) } ?: StickyNoteColor.YELLOW
    var revisionBaseline by remember(note.id) {
        mutableStateOf(TextRevision(note.title, note.body, note.bodyFormat, initialItems.sortedBy { it.sortOrder }))
    }
    var revisionPending by remember(note.id) { mutableStateOf<TextRevision?>(null) }
    var revisionJob by remember(note.id) { mutableStateOf<Job?>(null) }
    var revisionRows by remember(note.id) { mutableStateOf(emptyList<com.vibesync.shared.data.LocalRevision>()) }
    var showVersionHistory by remember(note.id) { mutableStateOf(false) }
    LaunchedEffect(note.id) {
        val cutoff = System.currentTimeMillis() - 90L * 24L * 60L * 60L * 1000L
        withContext(Dispatchers.IO) {
            repository.pruneAndroidRevisions(database, note.id, cutoff, 0)
        }
    }
    var title by remember(note.id) { mutableStateOf(note.title) }
    var body by remember(note.id) { mutableStateOf(TextFieldValue(note.body)) }
    var ruledLineLayoutHeightPx by remember(note.id) { mutableIntStateOf(0) }
    var ruledLineBottomsPx by remember(note.id) { mutableStateOf(emptyList<Float>()) }
    var ruledLineMeasuredSizeSp by remember(note.id) { mutableStateOf(0f) }
    var bodyFormat by remember(note.id) { mutableStateOf(note.bodyFormat) }
    var items by remember(note.id) { mutableStateOf(initialItems.sortedBy { it.sortOrder }) }
    var colorId by remember(note.id) { mutableStateOf(note.colorId) }
    var pinned by remember(note.id) { mutableStateOf(note.isPinned) }
    var locked by remember(note.id) { mutableStateOf(note.isLocked) }
    var editMode by remember(note.id) { mutableStateOf(true) }
    var ruledLines by remember(note.id) { mutableStateOf(true) }
    var bold by remember(note.id) { mutableStateOf('b' in note.bodyFormat) }
    var italic by remember(note.id) { mutableStateOf('i' in note.bodyFormat) }
    var underline by remember(note.id) { mutableStateOf('u' in note.bodyFormat) }
    var highlighted by remember(note.id) { mutableStateOf('h' in note.bodyFormat) }
    var bulletMode by remember(note.id) { mutableStateOf(false) }
    var findVisible by remember(note.id) { mutableStateOf(false) }
    var findQuery by remember(note.id) { mutableStateOf("") }
    var colorSheetVisible by remember(note.id) { mutableStateOf(false) }
    var reminderDialogVisible by remember(note.id) { mutableStateOf(false) }
    var overflowExpanded by remember(note.id) { mutableStateOf(false) }
    var lastEditedAt by remember(note.id) { mutableStateOf(note.updatedAt) }
    var reminder by remember(note.id) { mutableStateOf(initialReminders.firstOrNull { it.isActive }) }
    var saveError by remember(note.id) { mutableStateOf(false) }
    var historyTick by remember { mutableIntStateOf(0) }
    val history = remember(note.id) {
        UndoRedoStack(TextRevision(note.title, note.body, note.bodyFormat, initialItems.sortedBy { it.sortOrder }))
    }
    var pendingTextRevision by remember(note.id) { mutableStateOf<TextRevision?>(null) }
    var pendingTextField by remember(note.id) { mutableStateOf<String?>(null) }
    val canUndo = historyTick >= 0 && (history.canUndo || pendingTextRevision != null)
    val canRedo = historyTick >= 0 && history.canRedo && pendingTextRevision == null
    val currentColor = StickyNotePalette.colors.firstOrNull { it.name.equals(colorId, true) } ?: initialColor
    val checklist = note.type == NoteType.CHECKLIST
    val completed = checklist && ChecklistEditorOperations.isComplete(items)

    var linkQuery by remember(note.id) { mutableStateOf<com.vibesync.shared.editor.WikiLinkQuery?>(null) }
    var linkSuggestions by remember(note.id) { mutableStateOf(emptyList<NoteLinkTarget>()) }
    var resolvedWikiLinks by remember(note.id) { mutableStateOf(emptyList<ResolvedWikiLink>()) }
    var backlinks by remember(note.id) { mutableStateOf(emptyList<NoteLinkTarget>()) }
    var backlinksExpanded by remember(note.id) { mutableStateOf(false) }
    var voiceState by remember(note.id) { mutableStateOf<OfflineSpeechState?>(null) }
    var showOfflineLanguagePrompt by remember(note.id) { mutableStateOf(false) }
    val voiceController = remember(note.id) { OfflineSpeechController() }

    LaunchedEffect(repository, note.id, linkQuery) {
        val activeQuery = linkQuery
        linkSuggestions = if (activeQuery == null) emptyList() else withContext(Dispatchers.IO) {
            repository.searchWikiLinkTargets(activeQuery.query, note.id)
        }
    }
    LaunchedEffect(repository, note.id, editMode, body.text) {
        if (!editMode) {
            resolvedWikiLinks = withContext(Dispatchers.IO) { repository.resolveWikiLinks(body.text) }
        } else {
            resolvedWikiLinks = emptyList()
        }
    }
    LaunchedEffect(repository, note.id, title, body.text) {
        backlinks = withContext(Dispatchers.IO) { repository.listBacklinks(note.id) }
    }
    DisposableEffect(voiceController) {
        onDispose { voiceController.destroy() }
    }

    fun queueSave(
        nextTitle: String = title,
        nextBody: String = body.text,
        nextFormat: String = bodyFormat,
        nextItems: List<ChecklistItem> = items,
        nextColor: String = colorId,
        nextPinned: Boolean = pinned,
        nextLocked: Boolean = locked
    ) {
        lastEditedAt = System.currentTimeMillis()
        val snapshot = EditorSnapshot(
            noteId = note.id, type = note.type, title = nextTitle, body = nextBody,
            colorId = nextColor, isPinned = nextPinned, isLocked = nextLocked,
            items = nextItems,
            isComplete = checklist && ChecklistEditorOperations.isComplete(nextItems),
            bodyFormat = nextFormat
        )
        val nextRevision = TextRevision(nextTitle, nextBody, nextFormat, nextItems.sortedBy { it.sortOrder })
        if (nextRevision != revisionBaseline) {
            revisionPending = nextRevision
            revisionJob?.cancel()
            revisionJob = scope.launch {
                delay(1_200L)
                val pending = revisionPending ?: return@launch
                val previous = revisionBaseline
                if (pending != previous) {
                    withContext(Dispatchers.IO) {
                        repository.saveRevision(note.id, encodeLocalRevision(previous))
                        val cutoff = System.currentTimeMillis() - 90L * 24L * 60L * 60L * 1000L
                        repository.pruneAndroidRevisions(database, note.id, cutoff, 0)
                    }
                    revisionBaseline = pending
                    revisionPending = null
                    revisionRows = withContext(Dispatchers.IO) { repository.listRevisions(note.id) }
                }
            }
        }
        scope.launch { engine.schedule(snapshot) }
    }

    suspend fun flushRevisionCapture() {
        revisionJob?.cancel()
        val pending = revisionPending ?: return
        val previous = revisionBaseline
        if (pending != previous) {
            withContext(Dispatchers.IO) {
                repository.saveRevision(note.id, encodeLocalRevision(previous))
                val cutoff = System.currentTimeMillis() - 90L * 24L * 60L * 60L * 1000L
                repository.pruneAndroidRevisions(database, note.id, cutoff, 0)
            }
            revisionBaseline = pending
            revisionPending = null
            revisionRows = withContext(Dispatchers.IO) { repository.listRevisions(note.id) }
        }
    }

    fun openVersionHistory() {
        scope.launch {
            val cutoff = System.currentTimeMillis() - 90L * 24L * 60L * 60L * 1000L
            revisionRows = withContext(Dispatchers.IO) {
                repository.pruneAndroidRevisions(database, note.id, cutoff, 0)
                repository.listRevisions(note.id)
            }
            showVersionHistory = true
        }
    }

    fun updateItems(next: List<ChecklistItem>) {
        items = next
        queueSave(nextItems = next)
    }

    fun flushPendingTextRevision() {
        val pendingRevision = pendingTextRevision ?: return
        history.push(pendingRevision)
        pendingTextRevision = null
        pendingTextField = null
        historyTick += 1
    }

    fun recordText(
        nextTitle: String = title,
        nextBody: String = body.text,
        deferTextEdit: Boolean = false,
        editField: String? = null
    ) {
        val revision = TextRevision(nextTitle, nextBody, bodyFormat, items)
        if (deferTextEdit) {
            require(!editField.isNullOrBlank()) { "A deferred text edit must identify its editor field" }
            // A platform text input may emit multiple callbacks for one committed phrase.
            // Retain the last state per field until an explicit editor action is invoked.
            // Switching from title to body (or vice versa) closes the previous edit group.
            if (pendingTextField != null && pendingTextField != editField) {
                flushPendingTextRevision()
            }
            pendingTextRevision = revision
            pendingTextField = editField
            historyTick += 1
        } else {
            flushPendingTextRevision()
            history.push(revision)
            historyTick += 1
        }
    }

    fun updateFormatting(flag: Char, enabled: Boolean) {
        flushPendingTextRevision()
        val nextFormat = if (enabled) {
            (bodyFormat + flag).toSortedSet().joinToString("")
        } else {
            bodyFormat.filterNot { it == flag }
        }
        bodyFormat = nextFormat
        history.push(TextRevision(title, body.text, nextFormat, items))
        historyTick += 1
        queueSave(nextFormat = nextFormat)
    }

    fun applyVoiceState(state: OfflineSpeechState) {
        voiceState = state
        when (state) {
            is OfflineSpeechState.Transcript -> {
                val current = body
                val start = minOf(current.selection.start, current.selection.end).coerceIn(0, current.text.length)
                val end = maxOf(current.selection.start, current.selection.end).coerceIn(start, current.text.length)
                val before = current.text.substring(0, start)
                val after = current.text.substring(end)
                val leadingSpace = if (before.isNotEmpty() && !before.last().isWhitespace()) " " else ""
                val trailingSpace = if (after.isNotEmpty() && !after.first().isWhitespace()) " " else ""
                val inserted = leadingSpace + state.text + trailingSpace
                val nextText = before + inserted + after
                val nextCursor = before.length + inserted.length
                body = TextFieldValue(nextText, selection = TextRange(nextCursor))
                linkQuery = WikiLinkParser.activeQuery(nextText, nextCursor)
                recordText(nextBody = nextText)
                queueSave(nextBody = nextText)
            }
            OfflineSpeechState.OfflineLanguagePackMissing -> showOfflineLanguagePrompt = true
            else -> Unit
        }
    }

    val microphonePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            voiceController.start(context, true, ::applyVoiceState)
        } else {
            voiceController.permissionDenied(::applyVoiceState)
        }
    }

    fun startOfflineVoiceInput() {
        val permissionGranted = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (permissionGranted) {
            voiceController.start(context, true, ::applyVoiceState)
        } else {
            microphonePermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    DisposableEffect(engine) {
        onDispose {
            CoroutineScope(SupervisorJob() + Dispatchers.Default).launch { runCatching { engine.close() } }
        }
    }
    BackHandler(enabled = true) {
        scope.launch {
            flushRevisionCapture()
            if (engine.onScreenExit()) onBack() else saveError = true
        }
    }

    Column(Modifier.fillMaxSize().background(currentColor.background).padding(horizontal = 8.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        TopAppBar(
            modifier = Modifier.fillMaxWidth().testTag("editor-top-bar"),
            colors = androidx.compose.material3.TopAppBarDefaults.topAppBarColors(
                containerColor = currentColor.background
            ),
            navigationIcon = {
                IconButton(
                    onClick = {
                        scope.launch {
                            flushRevisionCapture()
                            if (engine.onScreenExit()) onBack() else saveError = true
                        }
                    },
                    modifier = (Modifier.testTag("editor-save")).vibeIconButtonTarget()
                ) { VibeIconGlyph("✓") }
            },
            title = {
                Box(
                    Modifier.fillMaxWidth().testTag("editor-title-size-${bodyTextSizeSp.toInt()}sp")
                ) {
                    BasicTextField(
                        value = title,
                        onValueChange = { next ->
                            title = next
                            recordText(nextTitle = next, deferTextEdit = true, editField = "title")
                            queueSave(nextTitle = next)
                        },
                        modifier = Modifier.fillMaxWidth().testTag("editor-title"),
                        enabled = editMode,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.titleLarge.copy(
                            color = currentColor.foreground,
                            fontSize = bodyTextSizeSp.sp,
                            lineHeight = (bodyTextSizeSp * 1.5f).sp,
                            textDecoration = if (completed) TextDecoration.LineThrough else TextDecoration.None
                        ),
                        decorationBox = { innerTextField ->
                            if (title.isEmpty()) Text(
                                StringCatalog.text("editor.title", selectedLanguage),
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontSize = bodyTextSizeSp.sp,
                                    lineHeight = (bodyTextSizeSp * 1.5f).sp
                                ),
                                color = currentColor.foreground.copy(alpha = 0.62f)
                            )
                            innerTextField()
                        }
                    )
                }
            },
            actions = {
                Surface(
                    modifier = Modifier.size(48.dp).testTag("editor-color-swatch")
                        .clickable { colorSheetVisible = true },
                    shape = MaterialTheme.shapes.small,
                    color = currentColor.background,
                    border = androidx.compose.foundation.BorderStroke(2.dp, currentColor.foreground)
                ) {}
                Box {
                    IconButton(
                        onClick = { overflowExpanded = !overflowExpanded },
                        modifier = (Modifier.testTag("editor-overflow")).vibeIconButtonTarget()
                    ) { VibeIconGlyph("⋮") }
                    DropdownMenu(overflowExpanded, onDismissRequest = { overflowExpanded = false }) {
                        DropdownMenuItem(
                            text = { Text(StringCatalog.text("settings.noteTextSizeValue", selectedLanguage, bodyTextSizeSp.toInt())) },
                            onClick = {},
                            enabled = false,
                            modifier = Modifier.testTag("editor-text-size-current")
                        )
                        DropdownMenuItem(
                            text = { Text("A−", fontWeight = FontWeight.SemiBold) },
                            onClick = {
                                onNoteTextSizeSpChange(AndroidNoteTextSizePreferences.normalize(bodyTextSizeSp - 1f))
                                overflowExpanded = false
                            },
                            enabled = bodyTextSizeSp > AndroidNoteTextSizePreferences.MIN_SP,
                            modifier = Modifier.testTag("editor-text-size-decrease")
                                .semantics {
                                    contentDescription = StringCatalog.text("settings.noteTextSize", selectedLanguage) + " −"
                                }
                        )
                        DropdownMenuItem(
                            text = { Text("A+", fontWeight = FontWeight.SemiBold) },
                            onClick = {
                                onNoteTextSizeSpChange(AndroidNoteTextSizePreferences.normalize(bodyTextSizeSp + 1f))
                                overflowExpanded = false
                            },
                            enabled = bodyTextSizeSp < AndroidNoteTextSizePreferences.MAX_SP,
                            modifier = Modifier.testTag("editor-text-size-increase")
                                .semantics {
                                    contentDescription = StringCatalog.text("settings.noteTextSize", selectedLanguage) + " +"
                                }
                        )
                        DropdownMenuItem(text = { Text(StringCatalog.text(if (pinned) "editor.unpin" else "editor.pin", selectedLanguage)) }, onClick = {
                            pinned = !pinned
                            queueSave(nextPinned = pinned)
                            overflowExpanded = false
                        }, modifier = Modifier.testTag("editor-menu-pin"))
                        DropdownMenuItem(text = { Text(StringCatalog.text("editor.reminder", selectedLanguage)) }, onClick = {
                            reminderDialogVisible = true
                            overflowExpanded = false
                        }, modifier = Modifier.testTag("editor-menu-reminder"))
                        DropdownMenuItem(text = { Text(StringCatalog.text(if (locked) "editor.unlock" else "editor.lock", selectedLanguage)) }, onClick = {
                            overflowExpanded = false
                            val nextLocked = !locked
                            if (nextLocked && !vaultManager.hasMasterPin()) {
                                saveError = true
                            } else {
                                scope.launch {
                                    val result = withContext(Dispatchers.IO) {
                                        runCatching {
                                            val store = AndroidNotesContainer.get(context.applicationContext)
                                            if (nextLocked) vaultManager.ensureNoteKey(store.database, note.id)
                                            else if (vaultManager.hasNoteKeyRow(store.database, note.id)) {
                                                check(vaultManager.verifyNoteKey(store.database, note.id)) {
                                                    "Per-note Vault key is missing or malformed"
                                                }
                                            }
                                        }
                                    }
                                    if (result.isSuccess) {
                                        locked = nextLocked
                                        queueSave(nextLocked = nextLocked)
                                        saveError = false
                                    } else saveError = true
                                }
                            }
                        }, modifier = Modifier.testTag("editor-menu-lock"))
                        DropdownMenuItem(text = { Text(StringCatalog.text("navigation.archive", selectedLanguage)) }, onClick = {
                            overflowExpanded = false
                            scope.launch {
                                withContext(Dispatchers.IO) { repository.setStatus(note.id, com.vibesync.shared.data.NoteStatus.ARCHIVED) }
                                flushRevisionCapture()
                                engine.onScreenExit()
                                onBack()
                            }
                        }, modifier = Modifier.testTag("editor-menu-archive"))
                        DropdownMenuItem(text = { Text(StringCatalog.text("editor.delete", selectedLanguage)) }, onClick = {
                            overflowExpanded = false
                            scope.launch {
                                withContext(Dispatchers.IO) { repository.setStatus(note.id, com.vibesync.shared.data.NoteStatus.TRASH) }
                                flushRevisionCapture()
                                engine.onScreenExit()
                                onBack()
                            }
                        }, modifier = Modifier.testTag("editor-menu-delete"))
                        DropdownMenuItem(text = { Text(StringCatalog.text("editor.exportSend", selectedLanguage)) }, onClick = {
                            overflowExpanded = false
                            val shareText = buildString {
                                append(title.ifBlank { StringCatalog.text("common.untitledNote", selectedLanguage) })
                                if (body.text.isNotBlank()) append("\n").append(body.text)
                                if (checklist) items.forEach { item ->
                                    append("\n").append(if (item.isChecked) "[x] " else "[ ] ").append(item.content)
                                }
                            }
                            runCatching {
                                context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, shareText)
                                }, "Share note"))
                            }.onFailure { Toast.makeText(context, StringCatalog.text("editor.noAppToShare", selectedLanguage), Toast.LENGTH_SHORT).show() }
                        }, modifier = Modifier.testTag("editor-menu-export"))
                        DropdownMenuItem(text = { Text(StringCatalog.text(if (editMode) "editor.view" else "editor.edit", selectedLanguage)) }, onClick = {
                            editMode = !editMode
                            overflowExpanded = false
                        })
                        if (!checklist) {
                            DropdownMenuItem(text = { Text(StringCatalog.text(if (ruledLines) "editor.hideRuledLines" else "editor.showRuledLines", selectedLanguage)) }, onClick = {
                                ruledLines = !ruledLines
                                overflowExpanded = false
                            })
                            DropdownMenuItem(text = { Text(StringCatalog.text("editor.find", selectedLanguage)) }, onClick = {
                                findVisible = !findVisible
                                overflowExpanded = false
                            })
                            DropdownMenuItem(text = { Text(StringCatalog.text(if (bold) "editor.removeBold" else "editor.bold", selectedLanguage)) }, onClick = {
                                val next = !bold; bold = next; updateFormatting('b', next); overflowExpanded = false
                            })
                            DropdownMenuItem(text = { Text(StringCatalog.text(if (italic) "editor.removeItalic" else "editor.italic", selectedLanguage)) }, onClick = {
                                val next = !italic; italic = next; updateFormatting('i', next); overflowExpanded = false
                            })
                            DropdownMenuItem(text = { Text(StringCatalog.text(if (underline) "editor.removeUnderline" else "editor.underline", selectedLanguage)) }, onClick = {
                                val next = !underline; underline = next; updateFormatting('u', next); overflowExpanded = false
                            })
                            DropdownMenuItem(text = { Text(StringCatalog.text(if (highlighted) "editor.removeHighlight" else "editor.highlight", selectedLanguage)) }, onClick = {
                                val next = !highlighted; highlighted = next; updateFormatting('h', next); overflowExpanded = false
                            })
                            DropdownMenuItem(text = { Text(StringCatalog.text("editor.bulletedLine", selectedLanguage)) }, onClick = {
                                bulletMode = !bulletMode
                                val raw = body.text
                                val cursor = body.selection.start.coerceIn(0, raw.length)
                                val lineStart = raw.lastIndexOf('\n', (cursor - 1).coerceAtLeast(0)) + 1
                                val prefix = if (raw.substring(lineStart).startsWith("• ")) "" else "• "
                                val next = raw.substring(0, lineStart) + prefix + raw.substring(lineStart)
                                body = TextFieldValue(next, selection = TextRange((cursor + prefix.length).coerceAtMost(next.length)))
                                recordText(nextBody = next)
                                queueSave(nextBody = next)
                                overflowExpanded = false
                            })
                            DropdownMenuItem(text = { Text(StringCatalog.text("editor.voiceInput", selectedLanguage)) }, onClick = {
                                overflowExpanded = false
                                startOfflineVoiceInput()
                            }, modifier = Modifier.testTag("editor-voice-input"))
                        } else {
                            DropdownMenuItem(text = { Text(StringCatalog.text("editor.moveChecked", selectedLanguage)) }, onClick = {
                                updateItems(ChecklistEditorOperations.moveCheckedToBottom(items))
                                overflowExpanded = false
                            }, modifier = Modifier.testTag("checklist-move-checked"))
                            DropdownMenuItem(text = { Text(StringCatalog.text("editor.uncheckAll", selectedLanguage)) }, onClick = {
                                updateItems(ChecklistEditorOperations.uncheckAll(items))
                                overflowExpanded = false
                            }, modifier = Modifier.testTag("checklist-uncheck-all"))
                        }
                        DropdownMenuItem(text = { Text(StringCatalog.text("editor.versionHistory", selectedLanguage)) }, onClick = {
                            overflowExpanded = false
                            openVersionHistory()
                        }, modifier = Modifier.testTag("version-history"))
                    }
                }
            }
        )
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp).testTag("editor-status-row"),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(StringCatalog.text("editor.editing", selectedLanguage), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(Date(lastEditedAt)),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false
            )
        }
        if (!checklist && findVisible) {
            OutlinedTextField(
                value = findQuery, onValueChange = { findQuery = it },
                modifier = Modifier.fillMaxWidth().testTag("editor-find-bar"),
                singleLine = true, label = { Text(StringCatalog.text("editor.findPlaceholder", selectedLanguage)) }
            )
            val count = EditorTextRules.matchingRanges(body.text, findQuery).size
            Text(if (findQuery.isBlank()) " " else "$count ${StringCatalog.text("editor.matches", selectedLanguage)}", style = MaterialTheme.typography.labelSmall)
        }

        if (checklist) {
            ChecklistEditorContent(
                noteId = note.id, items = items, editMode = editMode, accent = currentColor,
                selectedLanguage = selectedLanguage, noteTextSizeSp = bodyTextSizeSp,
                onItemsChanged = ::updateItems
            )
            Text(
                if (completed) StringCatalog.text("editor.completed", selectedLanguage) else StringCatalog.text("editor.checklistProgressSpaced", selectedLanguage, items.count { it.isChecked }, items.size),
                style = MaterialTheme.typography.labelMedium, color = currentColor.foreground
            )
        } else if (editMode) {
            BoxWithConstraints(
                Modifier.fillMaxWidth().weight(1f)
                    .background(currentColor.background.copy(alpha = if (highlighted) 0.62f else 0.18f))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                val viewportHeight = maxHeight
                val measuredTextHeight = with(LocalDensity.current) { ruledLineLayoutHeightPx.toDp() }
                val contentHeight = maxOf(viewportHeight, measuredTextHeight)
                val ruledLineScrollState = rememberScrollState()
                Box(
                    Modifier.fillMaxWidth()
                        .heightIn(min = viewportHeight)
                        .verticalScroll(ruledLineScrollState)
                        .testTag("editor-ruled-scroll")
                ) {
                    Box(
                        Modifier.fillMaxWidth().heightIn(min = contentHeight)
                            .testTag("editor-content-size-${bodyTextSizeSp.toInt()}sp")
                    ) {
                        if (ruledLines) {
                            // This empty draw-only layer sits below BasicTextField. It has no
                            // pointerInput/clickable modifier, so long-press selection, handles,
                            // cursor placement and the platform clipboard toolbar remain on the field.
                            Box(
                                Modifier.matchParentSize()
                                    .drawBehind {
                                        if (ruledLineMeasuredSizeSp == bodyTextSizeSp) {
                                            val strokeWidth = 1.dp.toPx()
                                            ruledLineBottomsPx.forEach { lineBottom ->
                                                if (lineBottom >= 0f && lineBottom <= size.height) {
                                                    drawLine(
                                                        color = currentColor.foreground.copy(alpha = 0.20f),
                                                        start = Offset(0f, lineBottom),
                                                        end = Offset(size.width, lineBottom),
                                                        strokeWidth = strokeWidth
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    .testTag("editor-ruled-lines")
                            )
                        }
                        BasicTextField(
                            value = body,
                            onValueChange = { next ->
                                body = next
                                linkQuery = WikiLinkParser.activeQuery(next.text, next.selection.start)
                                recordText(nextBody = next.text, deferTextEdit = true, editField = "body")
                                queueSave(nextBody = next.text)
                            },
                            onTextLayout = { layout ->
                                val lineBottoms = List(layout.lineCount) { line -> layout.getLineBottom(line) }
                                if (ruledLineBottomsPx != lineBottoms) ruledLineBottomsPx = lineBottoms
                                if (ruledLineLayoutHeightPx != layout.size.height) {
                                    ruledLineLayoutHeightPx = layout.size.height
                                }
                                ruledLineMeasuredSizeSp = bodyTextSizeSp
                            },
                            modifier = Modifier.fillMaxWidth().heightIn(min = contentHeight).testTag("editor-body"),
                            visualTransformation = WikiLinkVisualTransformation(),
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                color = currentColor.foreground,
                                fontSize = bodyTextSizeSp.sp,
                                fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
                                fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal,
                                textDecoration = if (underline) TextDecoration.Underline else TextDecoration.None,
                                lineHeight = (bodyTextSizeSp * 1.5f).sp
                            ),
                            decorationBox = { inner ->
                                if (body.text.isEmpty()) {
                                    Text(
                                        StringCatalog.text("editor.body", selectedLanguage),
                                        style = MaterialTheme.typography.bodyLarge.copy(
                                            fontSize = bodyTextSizeSp.sp,
                                            lineHeight = (bodyTextSizeSp * 1.5f).sp
                                        ),
                                        color = currentColor.foreground.copy(alpha = 0.62f)
                                    )
                                }
                                inner()
                            }
                        )
                    }
                }
            }
                DropdownMenu(
                    expanded = linkQuery != null,
                    onDismissRequest = { linkQuery = null }
                ) {
                    if (linkSuggestions.isEmpty()) {
                        DropdownMenuItem(
                            text = { Text(StringCatalog.text("editor.noMatchingLocalNotes", selectedLanguage)) },
                            onClick = { linkQuery = null },
                            enabled = false
                        )
                    } else {
                        linkSuggestions.forEach { target ->
                            DropdownMenuItem(
                                text = { Text(target.title) },
                                onClick = {
                                    val active = linkQuery ?: return@DropdownMenuItem
                                    val insertion = WikiLinkParser.insert(body.text, active, target.title)
                                    body = TextFieldValue(insertion.text, selection = TextRange(insertion.cursor))
                                    linkQuery = null
                                    recordText(nextBody = insertion.text)
                                    queueSave(nextBody = insertion.text)
                                },
                                modifier = Modifier.testTag("wiki-suggestion-" + target.id)
                            )
                        }
                    }
                }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${EditorTextRules.wordCount(body.text)} ${StringCatalog.text("editor.words", selectedLanguage)}")
                Text("${EditorTextRules.characterCount(body.text)} ${StringCatalog.text("editor.characters", selectedLanguage)}")
            }
        } else {
            Column(
                Modifier.fillMaxWidth().weight(1f)
                    .background(currentColor.background.copy(alpha = if (highlighted) 0.62f else 0.18f))
                    .padding(10.dp)
            ) {
                EntityAwareBody(body.text, currentColor.foreground, bold, italic, underline, resolvedWikiLinks, onOpenNote, bodyTextSizeSp, selectedLanguage)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${EditorTextRules.wordCount(body.text)} ${StringCatalog.text("editor.words", selectedLanguage)}")
                Text("${EditorTextRules.characterCount(body.text)} ${StringCatalog.text("editor.characters", selectedLanguage)}")
            }
        }
        TextButton(
            onClick = { backlinksExpanded = !backlinksExpanded },
            modifier = (Modifier.fillMaxWidth().testTag("wiki-backlinks-toggle")).vibeButtonTarget(),
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel(StringCatalog.text("editor.linkedBacklinks", selectedLanguage, backlinks.size) + " " + if (backlinksExpanded) "▾" else "▸") }
        if (backlinksExpanded) {
            if (backlinks.isEmpty()) {
                Text(StringCatalog.text("editor.noIncomingLinks", selectedLanguage), style = MaterialTheme.typography.bodySmall)
            } else {
                backlinks.forEach { source ->
                    TextButton(
                        onClick = { onOpenNote(source.id) },
                        modifier = (Modifier.fillMaxWidth().testTag("wiki-backlink-" + source.id)).vibeButtonTarget(),
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel(source.title.ifBlank { StringCatalog.text("common.untitledNote", selectedLanguage) }) }
                }
            }
        }
        when (val currentVoiceState = voiceState) {
            OfflineSpeechState.Listening -> Text(StringCatalog.text("editor.listening", selectedLanguage), style = MaterialTheme.typography.bodySmall)
            OfflineSpeechState.PermissionDenied -> Text(StringCatalog.text("editor.microphonePermissionDenied", selectedLanguage), color = MaterialTheme.colorScheme.error)
            OfflineSpeechState.PermissionRequired -> Text(StringCatalog.text("editor.microphonePermissionRequired", selectedLanguage), color = MaterialTheme.colorScheme.error)
            OfflineSpeechState.OfflineLanguagePackMissing -> Text(StringCatalog.text("editor.offlineSpeechPackMissing", selectedLanguage), color = MaterialTheme.colorScheme.error)
            is OfflineSpeechState.Failed -> Text(StringCatalog.text("editor.offlineSpeechFailed", selectedLanguage, currentVoiceState.errorCode), color = MaterialTheme.colorScheme.error)
            is OfflineSpeechState.Transcript -> Text(StringCatalog.text("editor.voiceTextInserted", selectedLanguage), color = MaterialTheme.colorScheme.secondary)
            null -> Unit
        }

        if (voiceState == OfflineSpeechState.PermissionDenied) {
            TextButton(
            modifier = Modifier.vibeButtonTarget(),onClick = {
                val appSettings = Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", context.packageName, null)
                )
                runCatching { context.startActivity(appSettings) }
            },
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel(StringCatalog.text("editor.openAppPermissionSettings", selectedLanguage)) }
        }
        if (saveError || saveState is SaveState.Failed) {
            Text(StringCatalog.text("editor.saveFailed", selectedLanguage), color = MaterialTheme.colorScheme.error)
        }
        if (checklist) Spacer(Modifier.weight(1f))
        Row(
            Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag("editor-bottom-actions"),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(enabled = canUndo, onClick = {
                flushPendingTextRevision()
                history.undo()?.let {
                    title = it.title
                    body = TextFieldValue(it.body)
                    bodyFormat = it.bodyFormat
                    items = it.items
                    bold = 'b' in it.bodyFormat
                    italic = 'i' in it.bodyFormat
                    underline = 'u' in it.bodyFormat
                    highlighted = 'h' in it.bodyFormat
                    historyTick += 1
                    queueSave(nextTitle = it.title, nextBody = it.body, nextFormat = it.bodyFormat, nextItems = it.items)
                }
            }, modifier = (Modifier.testTag("editor-undo")).vibeIconButtonTarget()) { VibeIconGlyph("↶") }
            Spacer(Modifier.width(12.dp))
            IconButton(enabled = canRedo, onClick = {
                flushPendingTextRevision()
                history.redo()?.let {
                    title = it.title
                    body = TextFieldValue(it.body)
                    bodyFormat = it.bodyFormat
                    items = it.items
                    bold = 'b' in it.bodyFormat
                    italic = 'i' in it.bodyFormat
                    underline = 'u' in it.bodyFormat
                    highlighted = 'h' in it.bodyFormat
                    historyTick += 1
                    queueSave(nextTitle = it.title, nextBody = it.body, nextFormat = it.bodyFormat, nextItems = it.items)
                }
            }, modifier = (Modifier.testTag("editor-redo")).vibeIconButtonTarget()) { VibeIconGlyph("↷") }
        }
    }

    if (showOfflineLanguagePrompt) {
        AlertDialog(
            onDismissRequest = { showOfflineLanguagePrompt = false },
            title = { Text(StringCatalog.text("editor.offlineSpeechPackRequiredTitle", selectedLanguage)) },
            text = {
                Text(StringCatalog.text("editor.offlineSpeechPackRequiredDescription", selectedLanguage))
            },
            confirmButton = {
                TextButton(
            modifier = Modifier.vibeButtonTarget(),onClick = {
                    showOfflineLanguagePrompt = false
                    val voiceSettings = Intent("android.settings.VOICE_INPUT_SETTINGS")
                    val opened = runCatching { context.startActivity(voiceSettings) }.isSuccess
                    if (!opened) runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS)) }
                },
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel(StringCatalog.text("editor.openVoiceSettings", selectedLanguage)) }
            },
            dismissButton = {
                TextButton(
            modifier = Modifier.vibeButtonTarget(),onClick = { showOfflineLanguagePrompt = false },
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel(StringCatalog.text("editor.cancel", selectedLanguage)) }
            }
        )
    }

    if (colorSheetVisible) {
        ModalBottomSheet(onDismissRequest = { colorSheetVisible = false }) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(StringCatalog.text("editor.color", selectedLanguage), style = MaterialTheme.typography.titleMedium)
                StickyNotePalette.colors.chunked(3).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        row.forEach { token ->
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.clickable {
                                    colorId = token.name.lowercase()
                                    queueSave(nextColor = colorId)
                                    colorSheetVisible = false
                                }.padding(8.dp).testTag("editor-color-${token.name.lowercase()}")
                            ) {
                                Surface(
                                    modifier = Modifier.size(42.dp), shape = CircleShape, color = token.background,
                                    border = androidx.compose.foundation.BorderStroke(
                                        if (token.name.equals(colorId, true)) 3.dp else 1.dp, token.foreground
                                    )
                                ) {}
                                Text(StringCatalog.text("color.${token.name.lowercase()}", selectedLanguage), style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        Toast.makeText(
            context,
            if (granted) StringCatalog.text("editor.notificationsEnabled", selectedLanguage)
            else StringCatalog.text("editor.notificationsDisabled", selectedLanguage),
            Toast.LENGTH_LONG
        ).show()
    }

    if (reminderDialogVisible) {
        ReminderPickerSheet(
            noteId = note.id,
            selectedLanguage = selectedLanguage,
            existing = reminder,
            onSave = { record ->
                scope.launch {
                    withContext(Dispatchers.IO) { repository.upsertReminder(record) }
                    reminder = record
                    when (ReminderAlarmScheduler.forContext(context).schedule(record)) {
                        ReminderScheduleResult.SCHEDULED -> {
                            reminderDialogVisible = false
                            Toast.makeText(context, StringCatalog.text("editor.localReminderScheduled", selectedLanguage), Toast.LENGTH_SHORT).show()
                        }
                        ReminderScheduleResult.NOTIFICATION_PERMISSION_REQUIRED -> {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        ReminderScheduleResult.NOTIFICATIONS_DISABLED -> {
                            Toast.makeText(context, StringCatalog.text("editor.enableNotifications", selectedLanguage), Toast.LENGTH_LONG).show()
                            val settingsIntent = if (android.os.Build.VERSION.SDK_INT >= 26) {
                                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                            } else {
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                                    .setData(Uri.parse("package:${context.packageName}"))
                            }
                            runCatching { context.startActivity(settingsIntent) }
                        }
                        ReminderScheduleResult.EXACT_ALARM_PERMISSION_REQUIRED -> {
                            Toast.makeText(context, StringCatalog.text("editor.allowExactAlarms", selectedLanguage), Toast.LENGTH_LONG).show()
                            runCatching { context.startActivity(ReminderSettings.exactAlarmSettingsIntent(context)) }
                        }
                        ReminderScheduleResult.SCHEDULING_FAILED -> {
                            Toast.makeText(context, StringCatalog.text("editor.reminderSchedulingFailed", selectedLanguage), Toast.LENGTH_LONG).show()
                        }
                    }
                }
            },
            onDelete = { id ->
                scope.launch {
                    withContext(Dispatchers.IO) {
                        ReminderAlarmScheduler.forContext(context).cancel(id)
                        repository.deleteReminder(id)
                    }
                    reminder = null
                    reminderDialogVisible = false
                }
            },
            onDismiss = { reminderDialogVisible = false }
        )
    }

    if (showVersionHistory) {
        AlertDialog(
            onDismissRequest = { showVersionHistory = false },
            title = { Text(StringCatalog.text("editor.versionHistoryTitle", selectedLanguage)) },
            text = {
                if (revisionRows.isEmpty()) {
                    Text(StringCatalog.text("editor.noSavedVersions", selectedLanguage))
                } else {
                    LazyColumn(Modifier.heightIn(max = 320.dp)) {
                        itemsIndexed(revisionRows, key = { _, revision -> revision.revisionId }) { _, revision ->
                            val saved = java.text.DateFormat.getDateTimeInstance().format(java.util.Date(revision.savedAt))
                            TextButton(
                                onClick = {
                                    val restored = decodeLocalRevision(note.id, revision.snapshot)
                                    if (restored != null) {
                                        scope.launch {
                                            val current = TextRevision(title, body.text, bodyFormat, items)
                                            withContext(Dispatchers.IO) {
                                                repository.saveRevision(note.id, encodeLocalRevision(current))
                                                val cutoff = System.currentTimeMillis() - 90L * 24L * 60L * 60L * 1000L
                                                repository.pruneAndroidRevisions(database, note.id, cutoff, 0)
                                            }
                                            title = restored.title
                                            body = TextFieldValue(restored.body)
                                            bodyFormat = restored.bodyFormat
                                            items = restored.items
                                            bold = 'b' in restored.bodyFormat
                                            italic = 'i' in restored.bodyFormat
                                            underline = 'u' in restored.bodyFormat
                                            highlighted = 'h' in restored.bodyFormat
                                            revisionBaseline = restored
                                            revisionPending = null
                                            queueSave(
                                                nextTitle = restored.title,
                                                nextBody = restored.body,
                                                nextFormat = restored.bodyFormat,
                                                nextItems = restored.items
                                            )
                                            showVersionHistory = false
                                        }
                                    }
                                },
                                modifier = (Modifier.fillMaxWidth().testTag("restore-local-revision-" + revision.revisionId)).vibeButtonTarget(),
            contentPadding = VibeTextButtonContentPadding,
        ) {
                                VibeButtonLabel(StringCatalog.text("editor.restoreVersion", selectedLanguage, saved))
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(
            modifier = Modifier.vibeButtonTarget(),onClick = { showVersionHistory = false },
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel(StringCatalog.text("editor.close", selectedLanguage)) }
            }
        )
    }
}

@Composable
private fun ChecklistEditorContent(
    noteId: String,
    items: List<ChecklistItem>,
    editMode: Boolean,
    accent: StickyNoteColor,
    selectedLanguage: String,
    noteTextSizeSp: Float,
    onItemsChanged: (List<ChecklistItem>) -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val checklistLineSpacingPx = with(LocalDensity.current) { (noteTextSizeSp * 1.5f).sp.toPx() }
    val ids = items.map { it.id }
    val focusRequesters = remember(ids) { ids.associateWith { FocusRequester() } }
    val draftFocusRequester = remember(noteId) { FocusRequester() }
    var draftText by remember(noteId) { mutableStateOf("") }
    var focusTargetId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(focusTargetId, ids) {
        val id = focusTargetId
        if (id != null) {
            focusRequesters[id]?.requestFocus()
            focusTargetId = null
        }
    }
    fun commitDraft() {
        val content = draftText.trimEnd()
        if (content.isNotBlank()) {
            val nextOrder = (items.maxOfOrNull { it.sortOrder } ?: -1L) + 1L
            val row = ChecklistItem(UUID.randomUUID().toString(), noteId, content, false, nextOrder, System.currentTimeMillis())
            draftText = ""
            onItemsChanged(items + row)
        }
        draftFocusRequester.requestFocus()
    }

    LaunchedEffect(editMode, ids) {
        if (editMode) draftFocusRequester.requestFocus()
    }

    LazyColumn(
        modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 520.dp)
            .drawBehind {
                var y = checklistLineSpacingPx
                while (y < size.height) {
                    drawLine(
                        color = accent.foreground.copy(alpha = 0.14f),
                        start = Offset(0f, y), end = Offset(size.width, y),
                        strokeWidth = 1.dp.toPx()
                    )
                    y += checklistLineSpacingPx
                }
            }
            .testTag("checklist-items"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        itemsIndexed(items, key = { _, item -> item.id }) { index, item ->
            Row(
                Modifier.fillMaxWidth()
                    .background(accent.background.copy(alpha = 0.28f))
                    .padding(4.dp)
                    .testTag("checklist-item-row-size-${noteTextSizeSp.toInt()}sp"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (editMode) {
                    Box(
                        Modifier.size(48.dp).pointerInput(item.id, items.size) {
                            var accumulated = 0f
                            var moved = false
                            detectDragGestures(
                                onDragEnd = { accumulated = 0f; moved = false },
                                onDragCancel = { accumulated = 0f; moved = false }
                            ) { change, amount ->
                                change.consume()
                                accumulated += amount.y
                                if (!moved && abs(accumulated) > 40.dp.toPx() && items.size > 1) {
                                    val target = (index + if (accumulated > 0f) 1 else -1).coerceIn(items.indices)
                                    onItemsChanged(ChecklistEditorOperations.reorder(items, index, target))
                                    moved = true
                                }
                            }
                        },
                        contentAlignment = Alignment.Center
                    ) { Text("↕", fontSize = 22.sp, color = accent.foreground) }
                    Checkbox(checked = item.isChecked, onCheckedChange = { checked ->
                        onItemsChanged(items.map { if (it.id == item.id) it.copy(isChecked = checked) else it })
                    })
                    BasicTextField(
                        value = item.content,
                        onValueChange = { value -> onItemsChanged(items.map { if (it.id == item.id) it.copy(content = value) else it }) },
                        modifier = Modifier.weight(1f).focusRequester(focusRequesters[item.id]!!).testTag("checklist-item-$index"),
                        singleLine = false,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = accent.foreground,
                            fontSize = noteTextSizeSp.sp,
                            lineHeight = (noteTextSizeSp * 1.5f).sp,
                            textDecoration = if (item.isChecked) TextDecoration.LineThrough else TextDecoration.None
                        ),
                        decorationBox = { innerTextField ->
                            if (item.content.isEmpty()) Text(
                                StringCatalog.text("editor.checklistAdd", selectedLanguage),
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontSize = noteTextSizeSp.sp,
                                    lineHeight = (noteTextSizeSp * 1.5f).sp
                                ),
                                color = accent.foreground.copy(alpha = 0.62f)
                            )
                            innerTextField()
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        keyboardActions = KeyboardActions(
                            onNext = { draftFocusRequester.requestFocus() },
                            onDone = { draftFocusRequester.requestFocus() }
                        )
                    )
                    TextButton(
            modifier = Modifier.vibeButtonTarget(),onClick = {
                        onItemsChanged(items.filterNot { it.id == item.id }.mapIndexed { order, row -> row.copy(sortOrder = order.toLong()) })
                    },
            contentPadding = VibeTextButtonContentPadding,
        ) { Text("×", color = MaterialTheme.colorScheme.error) }
                } else {
                    Row(
                        Modifier.weight(1f).clickable {
                            onItemsChanged(ChecklistEditorOperations.toggle(items, item.id))
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }.padding(vertical = 10.dp, horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = item.isChecked, onCheckedChange = {
                            onItemsChanged(ChecklistEditorOperations.toggle(items, item.id))
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        })
                        Text(
                            item.content,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontSize = noteTextSizeSp.sp,
                                lineHeight = (noteTextSizeSp * 1.5f).sp
                            ),
                            color = accent.foreground,
                            textDecoration = if (item.isChecked) TextDecoration.LineThrough else TextDecoration.None
                        )
                    }
                }
            }
        }
        if (editMode) {
            item(key = "checklist-active-input") {
                BasicTextField(
                    value = draftText,
                    onValueChange = { draftText = it },
                    modifier = Modifier.fillMaxWidth()
                        .padding(start = 60.dp, end = 12.dp, top = 8.dp, bottom = 8.dp)
                        .focusRequester(draftFocusRequester)
                        .testTag("checklist-new-item"),
                    singleLine = false,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = accent.foreground,
                        fontSize = noteTextSizeSp.sp,
                        lineHeight = (noteTextSizeSp * 1.5f).sp
                    ),
                    decorationBox = { innerTextField ->
                        if (draftText.isEmpty()) {
                            Text(
                                StringCatalog.text("editor.checklistAdd", selectedLanguage),
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontSize = noteTextSizeSp.sp,
                                    lineHeight = (noteTextSizeSp * 1.5f).sp
                                ),
                                color = accent.foreground.copy(alpha = 0.62f)
                            )
                        }
                        innerTextField()
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { commitDraft() }, onNext = { commitDraft() })
                )
            }
        }
    }
}

@Composable
private fun EntityAwareBody(
    text: String,
    contentColor: Color,
    bold: Boolean,
    italic: Boolean,
    underline: Boolean,
    wikiLinks: List<ResolvedWikiLink>,
    onOpenNote: (String) -> Unit,
    fontSizeSp: Float,
    selectedLanguage: String
) {
    val context = LocalContext.current
    val annotated = remember(text, contentColor, wikiLinks) {
        AnnotatedString.Builder().apply {
            append(text)
            wikiLinks.forEach { link ->
                val reference = link.reference
                if (link.targetId != null) {
                    addStringAnnotation("wiki-link", link.targetId, reference.start, reference.endExclusive)
                    addStyle(
                        SpanStyle(
                            color = Color(0xFF1565C0),
                            fontWeight = FontWeight.SemiBold,
                            textDecoration = TextDecoration.Underline,
                            background = contentColor.copy(alpha = 0.10f)
                        ),
                        reference.start,
                        reference.endExclusive
                    )
                } else {
                    addStringAnnotation("wiki-unresolved", reference.title, reference.start, reference.endExclusive)
                    addStyle(
                        SpanStyle(color = Color(0xFFB3261E), textDecoration = TextDecoration.Underline),
                        reference.start,
                        reference.endExclusive
                    )
                }
            }
            EditorTextRules.detectEntities(text).filter { entity ->
                wikiLinks.none { entity.start < it.reference.endExclusive && entity.endExclusive > it.reference.start }
            }.forEach { entity ->
                addStringAnnotation("entity", entity.value, entity.start, entity.endExclusive)
                addStyle(SpanStyle(color = contentColor, textDecoration = TextDecoration.Underline), entity.start, entity.endExclusive)
            }
        }.toAnnotatedString()
    }
    ClickableText(
        annotated,
        modifier = Modifier.testTag("wiki-body"),
        style = MaterialTheme.typography.bodyLarge.copy(
            color = contentColor,
            fontSize = fontSizeSp.sp,
            lineHeight = (fontSizeSp * 1.5f).sp,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal,
            textDecoration = if (underline) TextDecoration.Underline else TextDecoration.None
        ),
        onClick = { offset ->
        val linkedNoteId = annotated.getStringAnnotations("wiki-link", offset, offset).firstOrNull()?.item
        if (linkedNoteId != null) {
            onOpenNote(linkedNoteId)
            return@ClickableText
        }
        val unresolved = annotated.getStringAnnotations("wiki-unresolved", offset, offset).firstOrNull()?.item
        if (unresolved != null) {
            Toast.makeText(context, StringCatalog.text("editor.linkedNoteUnavailable", selectedLanguage), Toast.LENGTH_SHORT).show()
            return@ClickableText
        }
        val value = annotated.getStringAnnotations("entity", offset, offset).firstOrNull()?.item ?: return@ClickableText
        val target = when {
            value.startsWith("http://", true) || value.startsWith("https://", true) -> value
            value.startsWith("www.", true) -> "https://$value"
            value.contains('@') -> "mailto:$value"
            else -> "tel:${value.filter { it.isDigit() || it == '+' }}"
        }
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target))) }
    })
}

/** Styles wiki-link tokens in the editable field without changing text or cursor offsets. */
private class WikiLinkVisualTransformation : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val styled = AnnotatedString.Builder().apply {
            append(text)
            WikiLinkParser.parse(text.text).forEach { reference ->
                addStyle(
                    SpanStyle(
                        color = Color(0xFF1565C0),
                        fontWeight = FontWeight.SemiBold,
                        textDecoration = TextDecoration.Underline
                    ),
                    reference.start,
                    reference.endExclusive
                )
            }
        }.toAnnotatedString()
        return TransformedText(styled, OffsetMapping.Identity)
    }
}
