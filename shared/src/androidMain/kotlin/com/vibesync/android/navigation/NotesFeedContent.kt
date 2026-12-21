package com.vibesync.android.navigation

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibesync.android.monetization.AdMobFeedBanner
import com.vibesync.shared.StickyNotePalette
import com.vibesync.shared.StringCatalog
import com.vibesync.shared.data.*
import com.vibesync.shared.security.AndroidVaultManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

private enum class FeedPresentationMode(val label: String) {
    LIST("List"), DETAILS("Details"), GRID("Grid"), LARGE_GRID("Large grid")
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun NotesFeedContent(
    modifier: Modifier,
    repository: NotesRepository?,
    status: NoteStatus,
    databaseLoading: Boolean,
    databaseFailed: Boolean,
    selectedLanguage: String,
    onOpenNote: (String) -> Unit,
    onOpenDrawer: () -> Unit = {},
    onOpenLanguagePicker: () -> Unit = {},
    isPremium: Boolean = false,
    adsReady: Boolean = false,
    feedBannerContent: @Composable () -> Unit = {
        AdMobFeedBanner(Modifier.fillMaxWidth().height(50.dp).testTag("feed-ad-banner"))
    }
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val vaultManager = remember(context) { AndroidVaultManager(context.applicationContext) }
    var searchExpanded by rememberSaveable(status) { mutableStateOf(false) }
    var searchText by rememberSaveable(status) { mutableStateOf("") }
    var selectedColor by rememberSaveable(status) { mutableStateOf<String?>(null) }
    var selectedTagId by rememberSaveable(status) { mutableStateOf<String?>(null) }
    var presentation by rememberSaveable { mutableStateOf(FeedPresentationMode.DETAILS) }
    var sortOrder by rememberSaveable { mutableStateOf(NoteSortOrder.MODIFIED_DATE) }
    var selectedIds by rememberSaveable(status) { mutableStateOf(emptyList<String>()) }
    var tagMenuExpanded by remember { mutableStateOf(false) }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var createPickerVisible by rememberSaveable { mutableStateOf(false) }
    var viewDialogVisible by rememberSaveable { mutableStateOf(false) }
    var colorSheetVisible by rememberSaveable { mutableStateOf(false) }
    var moreActionsExpanded by remember { mutableStateOf(false) }
    var emptyTrashConfirmation by rememberSaveable(status) { mutableStateOf(false) }
    var reminderPickerVisible by rememberSaveable { mutableStateOf(false) }
    var existingReminder by remember { mutableStateOf<LocalReminder?>(null) }

    val viewMode = when (presentation) {
        FeedPresentationMode.LIST -> FeedViewMode.COMPACT_LIST
        FeedPresentationMode.DETAILS -> FeedViewMode.DETAILED_LIST
        FeedPresentationMode.GRID, FeedPresentationMode.LARGE_GRID -> FeedViewMode.STICKY_GRID
    }
    val query = remember(status, searchText, selectedColor, selectedTagId, sortOrder) {
        FeedQuery(status, searchText, selectedColor, selectedTagId, sortOrder)
    }
    val snapshot by produceState(FeedSnapshot(), repository, query) {
        val target = repository ?: return@produceState
        target.observeFeed(query).flowOn(Dispatchers.IO).collect { value = it }
    }
    val colorCounts by produceState(emptyList<FeedColorCount>(), repository, status) {
        val target = repository ?: return@produceState
        target.observeColorCounts(status).flowOn(Dispatchers.IO).collect { value = it }
    }
    val tagCounts by produceState(emptyList<FeedTagCount>(), repository, status) {
        val target = repository ?: return@produceState
        target.observeTagCounts(status).flowOn(Dispatchers.IO).collect { value = it }
    }
    LaunchedEffect(repository, status) {
        if (repository != null && status == NoteStatus.TRASH) withContext(Dispatchers.IO) { repository.purgeExpiredTrash() }
    }
    val allCount = remember(colorCounts) { colorCounts.sumOf { it.count } }
    val selectedTag = remember(tagCounts, selectedTagId) {
        tagCounts.firstOrNull { it.tag.tagId == selectedTagId }?.tag?.name
    }
    val selectedNotes = remember(snapshot.all, selectedIds) {
        snapshot.all.filter { it.note.id in selectedIds }.map { it.note }
    }
    val hasSelectedLockedNotes = selectedNotes.any { it.isLocked }
    val hasSelectedUnlockedNotes = selectedNotes.any { !it.isLocked }
    val allSelectedPinned = selectedNotes.isNotEmpty() &&
        selectedNotes.size == selectedIds.size &&
        selectedNotes.all { it.isPinned }
    val feedTopBarColors = TopAppBarDefaults.topAppBarColors(
        containerColor = Color.White,
        titleContentColor = Color(0xFF26313C),
        navigationIconContentColor = Color(0xFF26313C),
        actionIconContentColor = Color(0xFF26313C)
    )

    fun runBulk(action: (NotesRepository, Collection<String>) -> Unit) {
        val target = repository ?: return
        val ids = selectedIds.toList()
        if (ids.isEmpty()) return
        scope.launch {
            withContext(Dispatchers.IO) { action(target, ids) }
            selectedIds = emptyList()
        }
    }
    fun toggleSelectedPin() {
        val unpin = allSelectedPinned
        runBulk { target, ids ->
            if (unpin) {
                ids.forEach { id -> target.updateNote(id) { it.copy(isPinned = false) } }
            } else {
                target.bulkPin(ids)
            }
        }
    }
    fun createNote(type: NoteType, voice: Boolean = false) {
        val target = repository ?: return
        scope.launch {
            val created = withContext(Dispatchers.IO) {
                target.createNote(type = type, title = if (voice) StringCatalog.text("feed.voiceNote", selectedLanguage) else "", colorId = selectedColor ?: "yellow")
            }
            createPickerVisible = false
            onOpenNote(created.id)
        }
    }
    suspend fun showFeedToast(message: String, duration: Int = Toast.LENGTH_SHORT) {
        withContext(Dispatchers.Main.immediate) {
            Toast.makeText(context, message, duration).show()
        }
    }

    fun duplicateSelected() {
        val target = repository ?: return
        val ids = selectedIds.toList()
        scope.launch {
            withContext(Dispatchers.IO) {
                ids.mapNotNull(target::getNote).filterNot { it.isLocked }.forEach { original ->
                    val copy = target.createNote(
                        type = original.type,
                        title = if (original.title.isBlank()) StringCatalog.text("feed.copyTitle", selectedLanguage) else StringCatalog.text("feed.copyOfTitle", selectedLanguage, original.title),
                        body = original.body,
                        colorId = original.colorId
                    )
                    target.updateNote(copy.id) { it.copy(bodyFormat = original.bodyFormat, isComplete = original.isComplete) }
                    target.listChecklistItems(original.id).forEachIndexed { index, item ->
                        target.upsertChecklistItem(item.copy(
                            id = UUID.randomUUID().toString(), noteId = copy.id, sortOrder = index.toLong()
                        ))
                    }
                }
            }
            withContext(Dispatchers.Main.immediate) {
                selectedIds = emptyList()
                showFeedToast("Notes duplicated.")
            }
        }
    }
    fun checkSelected() {
        val target = repository ?: return
        val ids = selectedIds.toList()
        scope.launch {
            withContext(Dispatchers.IO) {
                ids.mapNotNull(target::getNote).filter { !it.isLocked && it.type == NoteType.CHECKLIST }.forEach { note ->
                    val checked = target.listChecklistItems(note.id).map { it.copy(isChecked = true) }
                    target.saveEditorSnapshot(EditorSnapshot(
                        noteId = note.id, type = note.type, title = note.title, body = note.body,
                        colorId = note.colorId, isPinned = note.isPinned, isLocked = note.isLocked,
                        items = checked, isComplete = checked.isNotEmpty(), bodyFormat = note.bodyFormat
                    ))
                }
            }
            withContext(Dispatchers.Main.immediate) {
                selectedIds = emptyList()
                showFeedToast("Selected checklists marked complete.")
            }
        }
    }
    fun sendSelected() {
        val target = repository ?: return
        scope.launch {
            val text = withContext(Dispatchers.IO) {
                selectedIds.mapNotNull(target::getNote).filterNot { it.isLocked }.joinToString("\n\n") { note ->
                    buildString {
                        append(note.title.ifBlank { StringCatalog.text("common.untitledNote", selectedLanguage) })
                        if (note.body.isNotBlank()) append("\n").append(note.body)
                        if (note.type == NoteType.CHECKLIST) target.listChecklistItems(note.id).forEach { item ->
                            append("\n").append(if (item.isChecked) "[x] " else "[ ] ").append(item.content)
                        }
                    }
                }
            }
            withContext(Dispatchers.Main.immediate) {
                if (text.isBlank()) showFeedToast("Unlock a note before sharing it.")
                else runCatching {
                    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, text)
                    }, "Share notes"))
                }.onFailure { showFeedToast("No app is available to share these notes.") }
                selectedIds = emptyList()
            }
        }
    }
    fun openReminderPicker() {
        val target = repository ?: return
        val first = selectedIds.firstOrNull() ?: return
        scope.launch {
            existingReminder = withContext(Dispatchers.IO) {
                target.listReminders(first).firstOrNull { it.isActive }
            }
            reminderPickerVisible = true
        }
    }
    fun lockSelected() {
        if (!vaultManager.hasMasterPin()) {
            Toast.makeText(context, StringCatalog.text("feed.masterPinRequired", selectedLanguage), Toast.LENGTH_LONG).show()
            return
        }
        val target = repository ?: return
        val ids = selectedIds.toList()
        scope.launch {
            val locked = withContext(Dispatchers.IO) {
                runCatching {
                    val store = AndroidNotesContainer.get(context.applicationContext)
                    ids.mapNotNull(target::getNote).filterNot { it.isLocked }.forEach { note ->
                        vaultManager.ensureNoteKey(store.database, note.id)
                        target.updateNote(note.id) { it.copy(isLocked = true) }
                    }
                }.isSuccess
            }
            withContext(Dispatchers.Main.immediate) {
                selectedIds = emptyList()
                showFeedToast(
                    if (locked) "Selected notes locked." else "One or more notes could not be locked.",
                    Toast.LENGTH_LONG
                )
            }
        }
    }

    // Unlock through the same guarded note route as a normal card tap. Never clear
    // isLocked directly from the feed; VaultUnlockDialog verifies the PIN and note key.
    fun unlockSelected() {
        val lockedNoteId = selectedNotes.firstOrNull { it.isLocked }?.id ?: return
        selectedIds = emptyList()
        onOpenNote(lockedNoteId)
    }

    fun updateFeedChecklistItem(item: ChecklistItem, checked: Boolean) {
        val target = repository ?: return
        scope.launch {
            withContext(Dispatchers.IO) {
                target.upsertChecklistItem(item.copy(isChecked = checked))
                val currentItems = target.listChecklistItems(item.noteId)
                target.updateNote(item.noteId) { note ->
                    note.copy(isComplete = currentItems.isNotEmpty() && currentItems.all { it.isChecked })
                }
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize().testTag("feed-scaffold"),
        topBar = {
            if (status == NoteStatus.ACTIVE) {
                Column {
                    if (selectedIds.isNotEmpty()) {
                        TopAppBar(
                            modifier = Modifier.testTag("feed-top-bar"),
                            navigationIcon = {
                                IconButton(onClick = { selectedIds = emptyList() }, modifier = (Modifier.testTag("multiselect-close")).vibeIconButtonTarget()) { VibeIconGlyph("×") }
                            },
                            title = { Text(selectedIds.size.toString() + "/" + snapshot.all.size, modifier = Modifier.testTag("multiselect-count")) },
                            actions = {
                                TextButton(
                                    onClick = { selectedIds = snapshot.all.map { it.note.id } },
                                    modifier = (Modifier.testTag("multiselect-select-all")).vibeButtonTarget(),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                ) { VibeButtonLabel(StringCatalog.text("feed.selectAll", selectedLanguage)) }
                            },
                            colors = feedTopBarColors
                        )
                    } else {
                        BoxWithConstraints(Modifier.fillMaxWidth()) {
                            val screenWidthDp = LocalConfiguration.current.screenWidthDp
                            if (screenWidthDp < 480) {
                                // A compact fixed-slot row avoids TopAppBar's title-slot
                                // measurement squeezing the full product title on 320dp screens.
                                Surface(
                                    modifier = Modifier.fillMaxWidth().testTag("feed-top-bar"),
                                    color = Color.White,
                                    contentColor = Color(0xFF26313C)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().height(64.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        IconButton(
                                            onClick = onOpenDrawer,
                                            modifier = Modifier.testTag("open-navigation-drawer").vibeIconButtonTarget()
                                        ) { VibeIconGlyph("☰") }
                                        Text(
                                            "VibeSync Notes",
                                            style = MaterialTheme.typography.titleMedium.copy(
                                                fontSize = if (screenWidthDp < 360) 14.sp else MaterialTheme.typography.titleMedium.fontSize,
                                                fontWeight = FontWeight.SemiBold
                                            ),
                                            modifier = Modifier.weight(1f).padding(horizontal = 4.dp).testTag("feed-app-title"),
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Clip
                                        )
                                        if (screenWidthDp >= 360) {
                                            IconButton(
                                                onClick = onOpenLanguagePicker,
                                                modifier = Modifier.testTag("open-language-picker")
                                                    .semantics { contentDescription = StringCatalog.text("settings.language", selectedLanguage) }
                                                    .vibeIconButtonTarget()
                                            ) { VibeIconGlyph("language") }
                                        }
                                        IconButton(
                                            onClick = {
                                                searchExpanded = !searchExpanded
                                                if (!searchExpanded) searchText = ""
                                            },
                                            modifier = Modifier.testTag("toggle-feed-search")
                                                .semantics { contentDescription = StringCatalog.text("feed.searchAccessibility", selectedLanguage) }
                                                .vibeIconButtonTarget()
                                        ) { VibeIconGlyph("⌕") }
                                        IconButton(
                                            onClick = { viewDialogVisible = true },
                                            modifier = Modifier.testTag("view-color-options")
                                                .semantics { contentDescription = StringCatalog.text("feed.viewOptionsAccessibility", selectedLanguage) }
                                                .vibeIconButtonTarget()
                                        ) { VibeIconGlyph("▦") }
                                    }
                                }
                            } else {
                                TopAppBar(
                                    modifier = Modifier.testTag("feed-top-bar"),
                                    navigationIcon = {
                                        IconButton(onClick = onOpenDrawer, modifier = (Modifier.testTag("open-navigation-drawer")).vibeIconButtonTarget()) { VibeIconGlyph("☰") }
                                    },
                                    title = {
                                        Text(
                                            "VibeSync Notes",
                                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                                            modifier = Modifier.testTag("feed-app-title"),
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Clip
                                        )
                                    },
                                    actions = {
                                        IconButton(
                                            onClick = onOpenLanguagePicker,
                                            modifier = Modifier.testTag("open-language-picker")
                                                .semantics { contentDescription = StringCatalog.text("settings.language", selectedLanguage) }
                                                .vibeIconButtonTarget()
                                        ) { VibeIconGlyph("language") }
                                        IconButton(
                                            onClick = {
                                                searchExpanded = !searchExpanded
                                                if (!searchExpanded) searchText = ""
                                            },
                                            modifier = (Modifier.testTag("toggle-feed-search")
                                                .semantics { contentDescription = StringCatalog.text("feed.searchAccessibility", selectedLanguage) }).vibeIconButtonTarget()
                                        ) { VibeIconGlyph("⌕") }
                                        IconButton(
                                            onClick = { viewDialogVisible = true },
                                            modifier = Modifier.testTag("view-color-options")
                                                .semantics { contentDescription = StringCatalog.text("feed.viewOptionsAccessibility", selectedLanguage) }
                                                .vibeIconButtonTarget()
                                        ) { VibeIconGlyph("▦") }
                                    },
                                    colors = feedTopBarColors
                                )
                            }
                        }
                    }
                    HorizontalDivider(
                        modifier = Modifier.fillMaxWidth().testTag("feed-top-divider"),
                        thickness = 1.dp,
                        color = Color(0xFFE3E7EB)
                    )
                }
            }
        },
        bottomBar = {
            Column(Modifier.fillMaxWidth()) {
                if (selectedIds.isNotEmpty() && status == NoteStatus.ACTIVE) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp)
                            .testTag("multiselect-bottom-actions"),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BulkActionButton(StringCatalog.text("navigation.archive", selectedLanguage), "archive", "bulk-archive") {
                            runBulk { repo, ids -> repo.bulkArchive(ids) }
                        }
                        BulkActionButton(StringCatalog.text("editor.delete", selectedLanguage), "trash", "bulk-trash") {
                            runBulk { repo, ids -> repo.bulkMoveToTrash(ids) }
                        }
                        BulkActionButton(StringCatalog.text("editor.color", selectedLanguage), "color", "bulk-color") {
                            colorSheetVisible = true
                        }
                        BulkActionButton(StringCatalog.text("editor.reminder", selectedLanguage), "reminder", "bulk-reminder") {
                            openReminderPicker()
                        }
                        val moreOptionsLabel = StringCatalog.text("feed.moreOptionsAccessibility", selectedLanguage)
                        val moreActionsDescription = StringCatalog.text("feed.moreActionsAccessibility", selectedLanguage)
                        Box(
                            Modifier.weight(1f)
                                .widthIn(min = 48.dp)
                                .heightIn(min = 56.dp)
                                .clickable(
                                    onClickLabel = moreActionsDescription,
                                    role = Role.Button
                                ) { moreActionsExpanded = true }
                                .semantics { contentDescription = moreActionsDescription }
                                .testTag("bulk-more"),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(1.dp)
                            ) {
                                VibeIconGlyph("more", Modifier.testTag("bulk-more-icon"))
                                Text(
                                    moreOptionsLabel,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            DropdownMenu(
                                moreActionsExpanded,
                                onDismissRequest = { moreActionsExpanded = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text(StringCatalog.text(if (allSelectedPinned) "editor.unpin" else "editor.pin", selectedLanguage)) },
                                    leadingIcon = { VibeIconGlyph("pin", Modifier.testTag("bulk-pin-icon")) },
                                    onClick = {
                                        moreActionsExpanded = false
                                        toggleSelectedPin()
                                    },
                                    modifier = Modifier.testTag("bulk-pin")
                                )
                                DropdownMenuItem(
                                    text = { Text(StringCatalog.text("feed.check", selectedLanguage)) },
                                    leadingIcon = { VibeIconGlyph("check", Modifier.testTag("bulk-check-icon")) },
                                    onClick = {
                                        moreActionsExpanded = false
                                        checkSelected()
                                    },
                                    modifier = Modifier.testTag("bulk-check")
                                )
                                DropdownMenuItem(
                                    text = { Text(StringCatalog.text("feed.duplicate", selectedLanguage)) },
                                    leadingIcon = { VibeIconGlyph("duplicate", Modifier.testTag("bulk-duplicate-icon")) },
                                    onClick = {
                                        moreActionsExpanded = false
                                        duplicateSelected()
                                    },
                                    modifier = Modifier.testTag("bulk-duplicate")
                                )
                                DropdownMenuItem(
                                    text = { Text(StringCatalog.text("feed.send", selectedLanguage)) },
                                    leadingIcon = { VibeIconGlyph("send", Modifier.testTag("bulk-send-icon")) },
                                    onClick = {
                                        moreActionsExpanded = false
                                        sendSelected()
                                    },
                                    modifier = Modifier.testTag("bulk-send")
                                )
                                if (hasSelectedUnlockedNotes) {
                                    DropdownMenuItem(
                                        text = { Text(StringCatalog.text("editor.lock", selectedLanguage)) },
                                        leadingIcon = { VibeIconGlyph("lock", Modifier.testTag("bulk-lock-icon")) },
                                        onClick = {
                                            moreActionsExpanded = false
                                            lockSelected()
                                        },
                                        modifier = Modifier.testTag("bulk-lock")
                                    )
                                }
                                if (hasSelectedLockedNotes) {
                                    DropdownMenuItem(
                                        text = { Text(StringCatalog.text("editor.unlock", selectedLanguage)) },
                                        leadingIcon = { VibeIconGlyph("unlock", Modifier.testTag("bulk-unlock-icon")) },
                                        onClick = {
                                            moreActionsExpanded = false
                                            unlockSelected()
                                        },
                                        modifier = Modifier.testTag("bulk-unlock")
                                    )
                                }
                            }
                        }
                    }
                } else if (adsReady && status == NoteStatus.ACTIVE && searchText.isBlank()) {
                    Box(Modifier.fillMaxWidth().height(50.dp).testTag("feed-ad-compact-slot"), contentAlignment = Alignment.Center) {
                        feedBannerContent()
                    }
                }
            }
        },
        floatingActionButton = {
            if (status == NoteStatus.ACTIVE && selectedIds.isEmpty()) {
                FloatingActionButton(
                    onClick = { createPickerVisible = true },
                    modifier = Modifier.testTag("feed-create-fab"),
                    shape = RoundedCornerShape(14.dp),
                    containerColor = androidx.compose.ui.graphics.Color(0xFF263F5B),
                    contentColor = androidx.compose.ui.graphics.Color.White
                ) { VibeIconGlyph("+") }
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (searchExpanded) OutlinedTextField(
                value = searchText, onValueChange = { searchText = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp).testTag("feed-search"),
                singleLine = true, label = { Text(StringCatalog.text("feed.searchAccessibility", selectedLanguage)) }, placeholder = { Text(StringCatalog.text("feed.searchPlaceholder", selectedLanguage)) },
                trailingIcon = {
                    IconButton(onClick = { searchText = ""; searchExpanded = false }, modifier = (Modifier.testTag("dismiss-feed-search")).vibeIconButtonTarget()) { VibeIconGlyph("×") }
                }
            )
            if (status == NoteStatus.ACTIVE) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp).testTag("feed-filter-strip"),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box {
                        TextButton(
                            onClick = { sortMenuExpanded = true },
                            modifier = (Modifier.testTag("sort-menu")).vibeButtonTarget(),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    "Sort by " + sortOrder.sortLabel(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFF59636D),
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text("⌄", style = MaterialTheme.typography.bodyMedium, color = Color(0xFF59636D))
                            }
                        }
                        DropdownMenu(sortMenuExpanded, onDismissRequest = { sortMenuExpanded = false }) {
                            NoteSortOrder.entries.forEach { item ->
                                DropdownMenuItem(text = { Text(item.menuLabel()) }, onClick = { sortOrder = item; sortMenuExpanded = false },
                                    modifier = Modifier.testTag("sort-option-" + item.name.lowercase()))
                            }
                        }
                    }
                    Text("·", style = MaterialTheme.typography.bodyMedium, color = Color(0xFF9AA3AB), modifier = Modifier.testTag("feed-filter-separator"))
                    Box(
                        modifier = Modifier
                            .widthIn(min = 48.dp, max = 88.dp)
                            .heightIn(min = 48.dp)
                            .clickable(role = Role.Checkbox) { tagMenuExpanded = true }
                            .semantics { selected = selectedTagId != null }
                            .testTag("tag-filter"),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            modifier = Modifier
                                .widthIn(min = 48.dp, max = 88.dp)
                                .height(32.dp)
                                .testTag("tag-filter-pill"),
                            shape = RoundedCornerShape(50),
                            color = if (selectedTagId != null) MaterialTheme.colorScheme.secondaryContainer else Color.White,
                            contentColor = if (selectedTagId != null) MaterialTheme.colorScheme.onSecondaryContainer else Color(0xFF59636D),
                            border = BorderStroke(
                                1.dp,
                                if (selectedTagId != null) MaterialTheme.colorScheme.secondary else Color(0xFFDCE2E7)
                            )
                        ) {
                            Box(Modifier.padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                                Text(
                                    selectedTag?.let { "#${it}" } ?: "#tag",
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        DropdownMenu(tagMenuExpanded, onDismissRequest = { tagMenuExpanded = false }) {
                            DropdownMenuItem(text = { Text(StringCatalog.text("feed.allTags", selectedLanguage)) }, onClick = { selectedTagId = null; tagMenuExpanded = false })
                            tagCounts.forEach { item ->
                                DropdownMenuItem(
                                    text = { Text("#" + item.tag.name + " (" + item.count + ")") },
                                    onClick = { selectedTagId = item.tag.tagId; tagMenuExpanded = false }
                                )
                            }
                        }
                    }

                    if (selectedColor != null) {
                        val color = StickyNotePalette.colors.first { it.name.equals(selectedColor, true) }
                        TextButton(
                            onClick = { selectedColor = null },
                            modifier = (Modifier.testTag("clear-color-filter")).vibeButtonTarget(),
                            contentPadding = VibeTextButtonContentPadding
                        ) { VibeButtonLabel(color.displayName + " ×") }
                    }
                    Spacer(Modifier.weight(1f))
                    Box(
                        Modifier.heightIn(min = 48.dp).testTag("feed-count-details"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            presentation.label + " · " + snapshot.all.size,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF7B858E),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            } else Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(StringCatalog.text(if (status == NoteStatus.ARCHIVED) "feed.archivedNotes" else "feed.trashRetention", selectedLanguage), style = MaterialTheme.typography.titleSmall)
                if (status == NoteStatus.TRASH) TextButton(enabled = repository != null && snapshot.all.isNotEmpty(),
                    onClick = { emptyTrashConfirmation = true }, modifier = (Modifier.testTag("empty-trash")).vibeButtonTarget(),
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel(StringCatalog.text("feed.emptyTrash", selectedLanguage)) }
            }

            Box(Modifier.fillMaxWidth().weight(1f)) {
                when {
                    databaseLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(StringCatalog.text("navigation.databaseLoading", selectedLanguage))
                    }
                    databaseFailed -> Text(StringCatalog.text("navigation.databaseFailure", selectedLanguage),
                        modifier = Modifier.padding(24.dp), color = MaterialTheme.colorScheme.error)
                    repository == null -> Text(StringCatalog.text("feed.notesUnavailable", selectedLanguage), modifier = Modifier.padding(24.dp))
                    snapshot.all.isEmpty() -> {
                        if (status == NoteStatus.ACTIVE && searchText.isBlank()) {
                            FeedEmptyState(
                                onCreateTextNote = { createNote(NoteType.TEXT) },
                                onCreateChecklist = { createNote(NoteType.CHECKLIST) }
                            )
                        } else {
                            Box(Modifier.fillMaxSize().testTag("feed-empty"), contentAlignment = Alignment.Center) {
                                Text(if (searchText.isNotBlank()) StringCatalog.text("feed.noMatchingNotes", selectedLanguage) else when (status) {
                                    NoteStatus.ACTIVE -> StringCatalog.text("navigation.emptyNotes", selectedLanguage)
                                    NoteStatus.ARCHIVED -> StringCatalog.text("feed.noArchivedNotes", selectedLanguage)
                                    NoteStatus.TRASH -> StringCatalog.text("feed.trashIsEmpty", selectedLanguage)
                                })
                            }
                        }
                    }
                    else -> FeedResults(
                        snapshot = snapshot, repository = repository, viewMode = viewMode, largeGrid = presentation == FeedPresentationMode.LARGE_GRID,
                        selectedIds = selectedIds.toSet(), status = status,
                        onCardClick = { item ->
                            if (selectedIds.isNotEmpty()) selectedIds = if (item.note.id in selectedIds) selectedIds - item.note.id else selectedIds + item.note.id
                            else onOpenNote(item.note.id)
                        },
                        onLongPress = { item ->
                            if (status == NoteStatus.ACTIVE) selectedIds = if (item.note.id in selectedIds) selectedIds - item.note.id else selectedIds + item.note.id
                        },
                        onRestore = { id -> scope.launch { withContext(Dispatchers.IO) { repository.restoreFromTrash(id) } } },
                        onUnarchive = { id -> scope.launch { withContext(Dispatchers.IO) { repository.setStatus(id, NoteStatus.ACTIVE) } } },
                        onChecklistItemChecked = ::updateFeedChecklistItem,
                        selectedLanguage = selectedLanguage
                    )
                }
            }
        }
    }

    if (createPickerVisible) AlertDialog(
        onDismissRequest = { createPickerVisible = false }, title = { Text(StringCatalog.text("feed.createNote", selectedLanguage)) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = { createNote(NoteType.TEXT) }, modifier = (Modifier.fillMaxWidth().testTag("create-text-note")).vibeButtonTarget(),
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel(StringCatalog.text("feed.textNote", selectedLanguage)) }
            TextButton(onClick = { createNote(NoteType.CHECKLIST) }, modifier = (Modifier.fillMaxWidth().testTag("create-checklist-note")).vibeButtonTarget(),
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel(StringCatalog.text("feed.checklist", selectedLanguage)) }
            TextButton(onClick = { createNote(NoteType.TEXT, true) }, modifier = (Modifier.fillMaxWidth().testTag("quick-voice-note")).vibeButtonTarget(),
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel(StringCatalog.text("feed.voiceNote", selectedLanguage)) }
        } },
        confirmButton = { TextButton(
            modifier = Modifier.vibeButtonTarget(),onClick = { createPickerVisible = false },
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel(StringCatalog.text("editor.cancel", selectedLanguage)) } }
    )

    if (viewDialogVisible) AlertDialog(
        onDismissRequest = { viewDialogVisible = false }, title = { Text(StringCatalog.text("feed.viewAndColor", selectedLanguage)) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(StringCatalog.text("feed.viewMode", selectedLanguage), style = MaterialTheme.typography.titleSmall)
            FeedPresentationMode.entries.forEach { mode ->
                TextButton(onClick = { presentation = mode; viewDialogVisible = false },
                    modifier = (Modifier.fillMaxWidth().testTag("feed-view-" + mode.name.lowercase().replace('_','-'))).vibeButtonTarget(),
            contentPadding = VibeTextButtonContentPadding,
        ) {
                    VibeButtonLabel((if (presentation == mode) "✓  " else "") + StringCatalog.text("viewMode.${mode.name.lowercase()}", selectedLanguage))
                }
            }
            Text(StringCatalog.text("feed.filterByColor", selectedLanguage), style = MaterialTheme.typography.titleSmall)
            StickyNotePalette.colors.chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    row.forEach { token ->
                        val id = token.name.lowercase()
                        Column(Modifier.testTag("color-filter-" + id).clickable {
                            selectedColor = if (selectedColor == id) null else id
                            viewDialogVisible = false
                        }.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Surface(Modifier.size(28.dp), shape = CircleShape, color = token.background,
                                border = BorderStroke(if (selectedColor == id) 3.dp else 1.dp, token.foreground)) {}
                            Text(StringCatalog.text("color.${token.name.lowercase()}", selectedLanguage), style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                    }
                }
            }
            TextButton(
            modifier = Modifier.vibeButtonTarget(),onClick = { selectedColor = null; viewDialogVisible = false },
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel(StringCatalog.text("feed.allColors", selectedLanguage, allCount)) }
        } },
        confirmButton = { TextButton(
            modifier = Modifier.vibeButtonTarget(),onClick = { viewDialogVisible = false },
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel(StringCatalog.text("feed.done", selectedLanguage)) } }
    )

    if (colorSheetVisible) ModalBottomSheet(onDismissRequest = { colorSheetVisible = false }) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(StringCatalog.text("feed.changeSelectedColor", selectedLanguage), style = MaterialTheme.typography.titleMedium)
            StickyNotePalette.colors.chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    row.forEach { token ->
                        Column(Modifier.testTag("bulk-color-" + token.name.lowercase()).clickable {
                            runBulk { repo, ids -> repo.bulkSetColor(ids, token.name.lowercase()) }
                            colorSheetVisible = false
                        }.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Surface(Modifier.size(34.dp), shape = CircleShape, color = token.background,
                                border = BorderStroke(1.dp, token.foreground)) {}
                            Text(token.displayName, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }

    if (reminderPickerVisible) {
        val firstId = selectedIds.firstOrNull()
        if (firstId != null) ReminderPickerSheet(
            noteId = firstId, existing = existingReminder,
            onSave = { reminder ->
                val target = repository
                if (target != null) scope.launch {
                    val ids = selectedIds.toList()
                    withContext(Dispatchers.IO) {
                        ids.forEach { id -> target.upsertReminder(reminder.copy(
                            id = if (id == firstId) reminder.id else UUID.randomUUID().toString(), noteId = id
                        )) }
                    }
                    ids.forEach { id -> target.listReminders(id).firstOrNull { it.isActive && it.triggerAt == reminder.triggerAt }
                        ?.let { ReminderAlarmScheduler.forContext(context).schedule(it) } }
                    reminderPickerVisible = false
                    selectedIds = emptyList()
                }
            },
            onDelete = { reminderId ->
                scope.launch {
                    val target = repository ?: return@launch
                    val ids = selectedIds.toList()
                    withContext(Dispatchers.IO) {
                        ids.forEach { id -> target.listReminders(id).firstOrNull {
                            it.id == reminderId || it.triggerAt == existingReminder?.triggerAt
                        }?.let { target.deleteReminder(it.id) } }
                    }
                    reminderPickerVisible = false
                    selectedIds = emptyList()
                }
            },
            onDismiss = { reminderPickerVisible = false }
        )
    }

    if (emptyTrashConfirmation) AlertDialog(
        onDismissRequest = { emptyTrashConfirmation = false }, title = { Text(StringCatalog.text("feed.emptyTrashTitle", selectedLanguage)) },
        text = { Text(StringCatalog.text("feed.emptyTrashBody", selectedLanguage)) },
        confirmButton = { TextButton(onClick = {
            emptyTrashConfirmation = false
            repository?.let { target -> scope.launch { withContext(Dispatchers.IO) { target.emptyTrash() } } }
        }, modifier = (Modifier.testTag("confirm-empty-trash")).vibeButtonTarget(),
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel(StringCatalog.text("feed.deletePermanently", selectedLanguage)) } },
        dismissButton = { TextButton(
            modifier = Modifier.vibeButtonTarget(),onClick = { emptyTrashConfirmation = false },
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel(StringCatalog.text("editor.cancel", selectedLanguage)) } }
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RowScope.BulkActionButton(
    label: String,
    glyph: String,
    tag: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .weight(1f)
            .widthIn(min = 48.dp)
            .heightIn(min = 56.dp)
            .clickable(
                onClickLabel = label,
                role = Role.Button,
                onClick = onClick
            )
            .semantics { contentDescription = label }
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            VibeIconGlyph(glyph, Modifier.testTag("$tag-icon"))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun FeedResults(
    snapshot: FeedSnapshot, repository: NotesRepository?, viewMode: FeedViewMode, largeGrid: Boolean, selectedIds: Set<String>,
    status: NoteStatus, onCardClick: (FeedNote) -> Unit, onLongPress: (FeedNote) -> Unit,
    onRestore: (String) -> Unit, onUnarchive: (String) -> Unit,
    onChecklistItemChecked: (ChecklistItem, Boolean) -> Unit,
    selectedLanguage: String
) {
    if (viewMode == FeedViewMode.STICKY_GRID) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val cells = if (maxWidth >= 600.dp) StaggeredGridCells.Adaptive(200.dp)
            else StaggeredGridCells.Fixed(if (largeGrid && maxWidth >= 360.dp) 3 else 2)
            LazyVerticalStaggeredGrid(
                columns = cells, modifier = Modifier.fillMaxSize().testTag(if (largeGrid) "feed-large-grid" else "feed-sticky-grid"),
                verticalItemSpacing = 10.dp, horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 16.dp)
            ) {
                if (snapshot.pinned.isNotEmpty()) {
                    item(span = StaggeredGridItemSpan.FullLine) { Text(StringCatalog.text("feed.pinned", selectedLanguage), style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag("pinned-header")) }
                    items(snapshot.pinned, key = { it.note.id }) { item ->
                        FeedNoteCard(item, repository, viewMode, item.note.id in selectedIds, status, { onCardClick(item) }, { onLongPress(item) }, onRestore, onUnarchive, onChecklistItemChecked, selectedLanguage)
                    }
                }
                if (snapshot.standard.isNotEmpty()) {
                    if (snapshot.pinned.isNotEmpty()) item(span = StaggeredGridItemSpan.FullLine) { Text(StringCatalog.text("feed.notesHeading", selectedLanguage), style = MaterialTheme.typography.titleMedium) }
                    items(snapshot.standard, key = { it.note.id }) { item ->
                        FeedNoteCard(item, repository, viewMode, item.note.id in selectedIds, status, { onCardClick(item) }, { onLongPress(item) }, onRestore, onUnarchive, onChecklistItemChecked, selectedLanguage)
                    }
                }
            }
        }
    } else LazyColumn(
        modifier = Modifier.fillMaxSize().testTag(if (viewMode == FeedViewMode.COMPACT_LIST) "notes-feed-list" else "feed-detailed-list"),
        state = rememberLazyListState(), verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(vertical = 8.dp)
    ) {
        if (snapshot.pinned.isNotEmpty()) {
            item { Text(StringCatalog.text("feed.pinned", selectedLanguage), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 16.dp).testTag("pinned-header")) }
            items(snapshot.pinned, key = { it.note.id }) { item ->
                FeedNoteCard(item, repository, viewMode, item.note.id in selectedIds, status, { onCardClick(item) }, { onLongPress(item) }, onRestore, onUnarchive, onChecklistItemChecked, selectedLanguage)
            }
        }
        if (snapshot.standard.isNotEmpty()) {
            if (snapshot.pinned.isNotEmpty()) item { Text(StringCatalog.text("feed.notesHeading", selectedLanguage), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 16.dp)) }
            items(snapshot.standard, key = { it.note.id }) { item ->
                FeedNoteCard(item, repository, viewMode, item.note.id in selectedIds, status, { onCardClick(item) }, { onLongPress(item) }, onRestore, onUnarchive, onChecklistItemChecked, selectedLanguage)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FeedNoteCard(
    item: FeedNote, repository: NotesRepository?, viewMode: FeedViewMode, selected: Boolean, status: NoteStatus,
    onClick: () -> Unit, onLongPress: () -> Unit, onRestore: (String) -> Unit, onUnarchive: (String) -> Unit,
    onChecklistItemChecked: (ChecklistItem, Boolean) -> Unit,
    selectedLanguage: String
) {
    val note = item.note
    val token = StickyNotePalette.colors.firstOrNull { it.name.equals(note.colorId, true) }
    val locked = note.isLocked
    val title = if (locked) StringCatalog.text("feed.lockedNoteTitle", selectedLanguage) else note.title.ifBlank { StringCatalog.text("common.untitledNote", selectedLanguage) }
    val preview = if (locked) "" else item.snippet ?: note.body
    val checklistItems by produceState(
        initialValue = emptyList<ChecklistItem>(),
        repository, note.id, note.type, note.updatedAt, locked
    ) {
        value = if (repository != null && note.type == NoteType.CHECKLIST && !locked) {
            withContext(Dispatchers.IO) { repository.listChecklistItems(note.id) }
        } else emptyList()
    }
    val cardColor = token?.background?.let {
        androidx.compose.ui.graphics.lerp(it, MaterialTheme.colorScheme.surface, 0.16f)
    } ?: MaterialTheme.colorScheme.surface
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("feed-note-" + note.id).combinedClickable(
            onClickLabel = StringCatalog.text("feed.openNoteAccessibility", selectedLanguage),
            onLongClickLabel = StringCatalog.text("feed.selectNoteAccessibility", selectedLanguage),
            onClick = onClick,
            onLongClick = onLongPress
        ),
        color = cardColor,
        shape = RoundedCornerShape(20.dp),
        shadowElevation = 2.dp,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.weight(1f).then(
                        if (!locked && note.isComplete) Modifier.testTag("feed-title-strikethrough-" + note.id)
                        else Modifier
                    )
                ) {
                    Text(title, modifier = Modifier.testTag("feed-title-" + note.id),
                        color = token?.foreground ?: MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.titleMedium.copy(textDecoration = if (!locked && note.isComplete) TextDecoration.LineThrough else TextDecoration.None),
                        maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
                if (selected) Text("✓", color = MaterialTheme.colorScheme.primary)
                else if (note.isPinned) Text(StringCatalog.text("feed.pinned", selectedLanguage), color = token?.foreground ?: MaterialTheme.colorScheme.onSurface)
            }
            if (locked) Text(StringCatalog.text("feed.lockedNoteHint", selectedLanguage), modifier = Modifier.testTag("feed-locked-shield-" + note.id),
                color = token?.foreground ?: MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.labelMedium)
            else {
                if (item.snippet != null && preview.isNotBlank()) {
                    Text(
                        highlightSnippet(preview, token?.foreground ?: MaterialTheme.colorScheme.primary),
                        modifier = Modifier.testTag("feed-preview-" + note.id),
                        color = token?.foreground ?: MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = when (viewMode) {
                            FeedViewMode.COMPACT_LIST -> 2
                            FeedViewMode.DETAILED_LIST -> 3
                            FeedViewMode.STICKY_GRID -> 5
                        },
                        overflow = TextOverflow.Ellipsis
                    )
                } else if (note.type == NoteType.CHECKLIST && checklistItems.isNotEmpty()) {
                    checklistItems.take(5).forEachIndexed { index, checklistItem ->
                        Row(
                            Modifier.fillMaxWidth().testTag("feed-checklist-preview-${note.id}-${index}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Checkbox(
                                checked = checklistItem.isChecked,
                                onCheckedChange = { checked -> onChecklistItemChecked(checklistItem, checked) },
                                enabled = status == NoteStatus.ACTIVE,
                                modifier = Modifier.testTag("feed-checklist-checkbox-${note.id}-${index}")
                            )
                            Text(
                                checklistItem.content,
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyLarge,
                                color = token?.foreground ?: MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                textDecoration = if (checklistItem.isChecked) TextDecoration.LineThrough else TextDecoration.None
                            )
                        }
                    }
                } else if (note.type != NoteType.CHECKLIST && viewMode != FeedViewMode.COMPACT_LIST && preview.isNotBlank()) {
                    Text(
                        preview,
                        modifier = Modifier.testTag("feed-preview-" + note.id),
                        color = token?.foreground ?: MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = if (viewMode == FeedViewMode.DETAILED_LIST) 3 else 5,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (note.type == NoteType.CHECKLIST && item.checklistTotal > 0) {
                    LinearProgressIndicator(progress = { (item.checklistChecked.toFloat() / item.checklistTotal).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().testTag("feed-progress-" + note.id))
                    Text(StringCatalog.text("feed.checklistProgress", selectedLanguage, item.checklistChecked, item.checklistTotal),
                        style = MaterialTheme.typography.labelSmall, color = token?.foreground ?: MaterialTheme.colorScheme.onSurface)
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!locked && item.tagNames.isNotEmpty()) {
                    Text(item.tagNames.joinToString(" ") { "#$it" },
                        style = MaterialTheme.typography.labelSmall,
                        color = token?.foreground ?: MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                } else Spacer(Modifier.weight(1f))
                Text(
                    SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(note.updatedAt)),
                    style = MaterialTheme.typography.bodySmall,
                    color = token?.foreground?.copy(alpha = 0.62f) ?: MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.testTag("feed-note-date-" + note.id)
                )
            }
            if (status == NoteStatus.TRASH) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                Text(StringCatalog.text("feed.trashDaysLeft", selectedLanguage, item.trashDaysRemaining ?: 0), style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.testTag("trash-countdown-" + note.id))
                TextButton(onClick = { onRestore(note.id) }, modifier = (Modifier.testTag("restore-" + note.id)).vibeButtonTarget(),
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel(StringCatalog.text("feed.restore", selectedLanguage)) }
            } else if (status == NoteStatus.ARCHIVED) TextButton(onClick = { onUnarchive(note.id) },
                modifier = (Modifier.testTag("unarchive-" + note.id)).vibeButtonTarget(),
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel(StringCatalog.text("feed.unarchive", selectedLanguage)) }
        }
    }
}

private fun NoteSortOrder.sortLabel(): String = when (this) {
    NoteSortOrder.COLOR -> "color"
    NoteSortOrder.MODIFIED_DATE -> "modified time"
    NoteSortOrder.CREATED_DATE -> "created time"
    NoteSortOrder.ALPHABETICAL -> "alphabetical"
    NoteSortOrder.NEXT_REMINDER -> "next reminder time"
}

private fun NoteSortOrder.menuLabel(): String = when (this) {
    NoteSortOrder.COLOR -> "Color"
    NoteSortOrder.MODIFIED_DATE -> "Modified Date"
    NoteSortOrder.CREATED_DATE -> "Created Date"
    NoteSortOrder.ALPHABETICAL -> "Alphabetical"
    NoteSortOrder.NEXT_REMINDER -> "Next Reminder Time"
}

private fun highlightSnippet(raw: String, highlightColor: Color): AnnotatedString = buildAnnotatedString {
    var cursor = 0
    while (cursor < raw.length) {
        val start = raw.indexOf("<mark>", cursor)
        if (start < 0) { append(raw.substring(cursor)); break }
        append(raw.substring(cursor, start))
        val end = raw.indexOf("</mark>", start + 6)
        if (end < 0) { append(raw.substring(start)); break }
        pushStyle(SpanStyle(fontWeight = FontWeight.Bold, background = highlightColor.copy(alpha = 0.22f)))
        append(raw.substring(start + 6, end))
        pop()
        cursor = end + 7
    }
}

@Composable
private fun FeedEmptyState(
    onCreateTextNote: () -> Unit,
    onCreateChecklist: () -> Unit
) {
    val titleColor = Color(0xFF26313C)
    Box(
        Modifier.fillMaxSize()
            .background(Color(0xFFF8F9FA))
            .testTag("feed-empty"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                modifier = Modifier.size(56.dp),
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFFF0F2F4),
                contentColor = Color(0xFF596571),
                border = BorderStroke(1.dp, Color(0xFFE2E6EA))
            ) {
                Box(contentAlignment = Alignment.Center) {
                    VibeIconGlyph("notes")
                }
            }
            Text(
                "Your local notes will appear here.",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = titleColor,
                textAlign = TextAlign.Center,
                modifier = Modifier.testTag("feed-empty-title")
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onCreateTextNote,
                    modifier = Modifier.weight(1f).height(48.dp).testTag("empty-create-text-note"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF1F5173),
                        contentColor = Color.White
                    ),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                ) {
                    Text(
                        "New text note",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        softWrap = false
                    )
                }
                OutlinedButton(
                    onClick = onCreateChecklist,
                    modifier = Modifier.weight(1f).height(48.dp).testTag("empty-create-checklist"),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, Color(0xFFD5DBE1)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = Color.White,
                        contentColor = titleColor
                    ),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                ) {
                    Text(
                        "New checklist",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

