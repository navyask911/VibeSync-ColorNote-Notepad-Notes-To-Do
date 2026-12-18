package com.vibesync.android.navigation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import com.vibesync.android.monetization.AdMobFeedBanner
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vibesync.shared.StickyNotePalette
import com.vibesync.shared.StringCatalog
import com.vibesync.shared.data.FeedNote
import com.vibesync.shared.data.FeedQuery
import com.vibesync.shared.data.FeedSnapshot
import com.vibesync.shared.data.FeedColorCount
import com.vibesync.shared.data.FeedTagCount
import com.vibesync.shared.data.FeedViewMode
import com.vibesync.shared.data.NoteSortOrder
import com.vibesync.shared.data.NoteStatus
import com.vibesync.shared.data.NoteType
import com.vibesync.shared.data.NotesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    adsReady: Boolean = false,
    feedBannerContent: @Composable () -> Unit = {
        AdMobFeedBanner(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)
                .testTag("feed-ad-banner")
        )
    }
) {
    var searchText by rememberSaveable(status) { mutableStateOf("") }
    var selectedColor by rememberSaveable(status) { mutableStateOf<String?>(null) }
    var selectedTagId by rememberSaveable(status) { mutableStateOf<String?>(null) }
    var viewMode by rememberSaveable { mutableStateOf(FeedViewMode.COMPACT_LIST) }
    var sortOrder by rememberSaveable { mutableStateOf(NoteSortOrder.MODIFIED_DATE) }
    var selectedIds by rememberSaveable(status) { mutableStateOf(emptyList<String>()) }
    var tagMenuExpanded by remember { mutableStateOf(false) }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var colorMenuExpanded by remember { mutableStateOf(false) }
    var emptyTrashConfirmation by rememberSaveable(status) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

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
        if (repository != null && status == NoteStatus.TRASH) {
            withContext(Dispatchers.IO) { repository.purgeExpiredTrash() }
        }
    }

    val colorCountById = remember(colorCounts) { colorCounts.associate { it.colorId to it.count } }
    val allCount = remember(colorCounts) { colorCounts.sumOf { it.count } }
    val selectedTag = remember(tagCounts, selectedTagId) {
        tagCounts.firstOrNull { it.tag.tagId == selectedTagId }?.tag?.name
    }

    fun runBulk(action: (NotesRepository, Collection<String>) -> Unit) {
        val target = repository ?: return
        val ids = selectedIds
        if (ids.isEmpty()) return
        scope.launch {
            withContext(Dispatchers.IO) { action(target, ids) }
            selectedIds = emptyList()
        }
    }

    Column(modifier.fillMaxSize()) {
        if (status == NoteStatus.ACTIVE) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    enabled = repository != null,
                    onClick = {
                        val target = repository ?: return@Button
                        scope.launch {
                            val created = withContext(Dispatchers.IO) { target.createNote(type = NoteType.TEXT) }
                            onOpenNote(created.id)
                        }
                    },
                    modifier = Modifier.weight(1f).testTag("create-text-note")
                ) { Text(StringCatalog.text("editor.newText", selectedLanguage)) }
                OutlinedButton(
                    enabled = repository != null,
                    onClick = {
                        val target = repository ?: return@OutlinedButton
                        scope.launch {
                            val created = withContext(Dispatchers.IO) { target.createNote(type = NoteType.CHECKLIST) }
                            onOpenNote(created.id)
                        }
                    },
                    modifier = Modifier.weight(1f).testTag("create-checklist-note")
                ) { Text(StringCatalog.text("editor.newChecklist", selectedLanguage)) }
            }
            OutlinedButton(
                enabled = repository != null,
                onClick = {
                    val target = repository ?: return@OutlinedButton
                    scope.launch {
                        val created = withContext(Dispatchers.IO) {
                            target.createNote(type = NoteType.TEXT, title = "Voice note")
                        }
                        onOpenNote(created.id)
                    }
                },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("quick-voice-note")
            ) { Text("🎙 Voice note") }
        } else {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (status == NoteStatus.ARCHIVED) "Archived notes" else "Trash · retained for 30 days",
                    style = MaterialTheme.typography.titleSmall
                )
                if (status == NoteStatus.TRASH) {
                    TextButton(
                        enabled = repository != null && snapshot.all.isNotEmpty(),
                        onClick = { emptyTrashConfirmation = true },
                        modifier = Modifier.testTag("empty-trash")
                    ) { Text("Empty Trash") }
                }
            }
        }

        OutlinedTextField(
            value = searchText,
            onValueChange = { searchText = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                .testTag("feed-search"),
            singleLine = true,
            label = { Text("Search notes") },
            placeholder = { Text("Search titles, text and checklist items") }
        )

        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 4.dp).testTag("color-filter-bar"),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = selectedColor == null,
                onClick = { selectedColor = null },
                label = { Text("All (" + allCount + ")") },
                modifier = Modifier.testTag("color-filter-all")
            )
            StickyNotePalette.colors.forEach { token ->
                val colorId = token.name.lowercase()
                Row(
                    modifier = Modifier
                        .background(
                            if (selectedColor == colorId) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                            CircleShape
                        )
                        .combinedClickable(onClick = {
                            selectedColor = if (selectedColor == colorId) null else colorId
                        })
                        .padding(horizontal = 9.dp, vertical = 8.dp)
                        .testTag("color-filter-" + colorId),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        modifier = Modifier.size(16.dp),
                        shape = CircleShape,
                        color = token.background,
                        border = BorderStroke(1.dp, token.foreground.copy(alpha = 0.45f))
                    ) {}
                    Text((colorCountById[colorId] ?: 0).toString())
                }
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box {
                FilterChip(
                    selected = selectedTagId != null,
                    onClick = { tagMenuExpanded = true },
                    label = { Text(selectedTag?.let { "#" + it } ?: "#tag") },
                    modifier = Modifier.testTag("tag-filter")
                )
                DropdownMenu(tagMenuExpanded, onDismissRequest = { tagMenuExpanded = false }) {
                    DropdownMenuItem(text = { Text("All tags") }, onClick = {
                        selectedTagId = null
                        tagMenuExpanded = false
                    })
                    tagCounts.forEach { item ->
                        DropdownMenuItem(
                            text = { Text("#" + item.tag.name + " (" + item.count + ")") },
                            onClick = {
                                selectedTagId = item.tag.tagId
                                tagMenuExpanded = false
                            }
                        )
                    }
                }
            }
            TextButton(
                onClick = { viewMode = viewMode.next() },
                modifier = Modifier.testTag("view-switcher")
            ) { Text(viewMode.label) }
            Box {
                TextButton(onClick = { sortMenuExpanded = true }, modifier = Modifier.testTag("sort-menu")) {
                    Text("Sort")
                }
                DropdownMenu(sortMenuExpanded, onDismissRequest = { sortMenuExpanded = false }) {
                    NoteSortOrder.entries.forEach { item ->
                        DropdownMenuItem(
                            text = { Text(item.label()) },
                            onClick = { sortOrder = item; sortMenuExpanded = false }
                        )
                    }
                }
            }
        }

        if (selectedIds.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(selectedIds.size.toString() + " selected", style = MaterialTheme.typography.labelMedium)
                Box {
                    TextButton(onClick = { colorMenuExpanded = true }) { Text("Bulk Change Color") }
                    DropdownMenu(colorMenuExpanded, onDismissRequest = { colorMenuExpanded = false }) {
                        StickyNotePalette.colors.forEach { token ->
                            DropdownMenuItem(text = { Text(token.displayName) }, onClick = {
                                runBulk { repo, ids -> repo.bulkSetColor(ids, token.name.lowercase()) }
                                colorMenuExpanded = false
                            })
                        }
                    }
                }
                TextButton(onClick = { runBulk { repo, ids -> repo.bulkPin(ids) } }, modifier = Modifier.testTag("bulk-pin")) {
                    Text("Bulk Pin")
                }
                if (status == NoteStatus.ACTIVE) {
                    TextButton(
                        onClick = { runBulk { repo, ids -> repo.bulkArchive(ids) } },
                        modifier = Modifier.testTag("bulk-archive")
                    ) { Text("Bulk Archive") }
                    TextButton(
                        onClick = { runBulk { repo, ids -> repo.bulkMoveToTrash(ids) } },
                        modifier = Modifier.testTag("bulk-trash")
                    ) { Text("Bulk Delete to Trash") }
                }
                TextButton(onClick = { selectedIds = emptyList() }) { Text("Cancel") }
            }
        }

        Column(Modifier.fillMaxWidth().weight(1f)) {
            Box(Modifier.fillMaxWidth().weight(1f)) {
                when {
            databaseLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(StringCatalog.text("navigation.databaseLoading", selectedLanguage))
            }
            databaseFailed -> Text(
                StringCatalog.text("navigation.databaseFailure", selectedLanguage),
                modifier = Modifier.padding(24.dp),
                color = MaterialTheme.colorScheme.error
            )
            repository == null -> Text("Notes are unavailable.", modifier = Modifier.padding(24.dp))
            snapshot.all.isEmpty() -> Box(
                Modifier.fillMaxSize().testTag("feed-empty"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    if (searchText.isNotBlank()) "No matching notes" else when (status) {
                        NoteStatus.ACTIVE -> StringCatalog.text("navigation.emptyNotes", selectedLanguage)
                        NoteStatus.ARCHIVED -> "No archived notes."
                        NoteStatus.TRASH -> "Trash is empty."
                    }
                )
            }
            else -> FeedResults(
                snapshot = snapshot,
                viewMode = viewMode,
                selectedIds = selectedIds.toSet(),
                status = status,
                onCardClick = { item ->
                    if (selectedIds.isNotEmpty()) {
                        selectedIds = if (item.note.id in selectedIds) selectedIds - item.note.id
                        else selectedIds + item.note.id
                    } else {
                        onOpenNote(item.note.id)
                    }
                },
                onLongPress = { item ->
                    selectedIds = if (item.note.id in selectedIds) selectedIds - item.note.id
                    else selectedIds + item.note.id
                },
                onRestore = { id ->
                    scope.launch { withContext(Dispatchers.IO) { repository.restoreFromTrash(id) } }
                },
                onUnarchive = { id ->
                    scope.launch { withContext(Dispatchers.IO) { repository.setStatus(id, NoteStatus.ACTIVE) } }
                }
            )
                }
            }
            if (adsReady && status == NoteStatus.ACTIVE && searchText.isBlank()) {
                feedBannerContent()
            }
        }
    }

    if (emptyTrashConfirmation) {
        AlertDialog(
            onDismissRequest = { emptyTrashConfirmation = false },
            title = { Text("Empty Trash?") },
            text = { Text("This permanently deletes every note currently in Trash. This action cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    emptyTrashConfirmation = false
                    val target = repository
                    if (target != null) scope.launch {
                        withContext(Dispatchers.IO) { target.emptyTrash() }
                    }
                }, modifier = Modifier.testTag("confirm-empty-trash")) { Text("Delete permanently") }
            },
            dismissButton = { TextButton(onClick = { emptyTrashConfirmation = false }) { Text("Cancel") } }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FeedResults(
    snapshot: FeedSnapshot,
    viewMode: FeedViewMode,
    selectedIds: Set<String>,
    status: NoteStatus,
    onCardClick: (FeedNote) -> Unit,
    onLongPress: (FeedNote) -> Unit,
    onRestore: (String) -> Unit,
    onUnarchive: (String) -> Unit
) {
    if (viewMode == FeedViewMode.STICKY_GRID) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val gridColumns = if (maxWidth >= 600.dp) {
                StaggeredGridCells.Adaptive(200.dp)
            } else {
                StaggeredGridCells.Fixed(2)
            }
            LazyVerticalStaggeredGrid(
                columns = gridColumns,
                modifier = Modifier.fillMaxSize().testTag("feed-sticky-grid"),
                verticalItemSpacing = 10.dp,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 12.dp, end = 12.dp, top = 8.dp, bottom = 16.dp
                )
            ) {
                if (snapshot.pinned.isNotEmpty()) {
                    item(span = StaggeredGridItemSpan.FullLine) {
                        Text("Pinned", style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag("pinned-header"))
                    }
                    items(snapshot.pinned, key = { it.note.id }) { item ->
                        FeedNoteCard(item, viewMode, item.note.id in selectedIds, status,
                            { onCardClick(item) }, { onLongPress(item) }, onRestore, onUnarchive)
                    }
                }
                if (snapshot.standard.isNotEmpty()) {
                    if (snapshot.pinned.isNotEmpty()) item(span = StaggeredGridItemSpan.FullLine) {
                        Text("Notes", style = MaterialTheme.typography.titleMedium)
                    }
                    items(snapshot.standard, key = { it.note.id }) { item ->
                        FeedNoteCard(item, viewMode, item.note.id in selectedIds, status,
                            { onCardClick(item) }, { onLongPress(item) }, onRestore, onUnarchive)
                    }
                }
            }
        }
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag(
                if (viewMode == FeedViewMode.COMPACT_LIST) "notes-feed-list" else "feed-detailed-list"
            ),
            state = rememberLazyListState(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 8.dp)
        ) {
            if (snapshot.pinned.isNotEmpty()) {
                item { Text("Pinned", style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 16.dp).testTag("pinned-header")) }
                items(snapshot.pinned, key = { it.note.id }) { item ->
                    FeedNoteCard(item, viewMode, item.note.id in selectedIds, status,
                        { onCardClick(item) }, { onLongPress(item) }, onRestore, onUnarchive)
                }
            }
            if (snapshot.standard.isNotEmpty()) {
                if (snapshot.pinned.isNotEmpty()) item {
                    Text("Notes", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 16.dp))
                }
                items(snapshot.standard, key = { it.note.id }) { item ->
                    FeedNoteCard(item, viewMode, item.note.id in selectedIds, status,
                        { onCardClick(item) }, { onLongPress(item) }, onRestore, onUnarchive)
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FeedNoteCard(
    item: FeedNote,
    viewMode: FeedViewMode,
    selected: Boolean,
    status: NoteStatus,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    onRestore: (String) -> Unit,
    onUnarchive: (String) -> Unit
) {
    val note = item.note
    val token = StickyNotePalette.colors.firstOrNull { it.name.equals(note.colorId, ignoreCase = true) }
    val locked = note.isLocked
    val title = if (locked) "Locked Note" else note.title.ifBlank { "Untitled note" }
    val preview = if (locked) "" else item.snippet ?: note.body
    val headlineDecoration = if (!locked && note.isComplete) TextDecoration.LineThrough else TextDecoration.None

    Card(
        modifier = Modifier.fillMaxWidth()
            .testTag("feed-note-" + note.id)
            .combinedClickable(onClick = onClick, onLongClick = onLongPress),
        colors = CardDefaults.cardColors(containerColor = token?.background ?: MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            if (selected) 2.dp else 1.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier.weight(1f).then(
                        if (!locked && note.isComplete) {
                            Modifier.testTag("feed-title-strikethrough-" + note.id)
                        } else {
                            Modifier
                        }
                    )
                ) {
                    Text(
                        title,
                        modifier = Modifier.testTag("feed-title-" + note.id),
                        color = token?.foreground ?: MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.titleMedium.copy(textDecoration = headlineDecoration),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (selected) Text("✓", color = MaterialTheme.colorScheme.primary)
                else if (note.isPinned) Text("Pinned", color = token?.foreground ?: MaterialTheme.colorScheme.onSurface)
            }
            if (locked) {
                Text(
                    "Locked Note • Tap to Unlock",
                    color = token?.foreground ?: MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.testTag("feed-locked-shield-" + note.id)
                )
            } else {
                Text(
                    if (note.type == NoteType.CHECKLIST) "Checklist" else "Text note",
                    color = token?.foreground ?: MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.labelSmall
                )
                if ((viewMode != FeedViewMode.COMPACT_LIST || item.snippet != null) && preview.isNotBlank()) {
                    Text(
                        highlightSnippet(preview, token?.foreground ?: MaterialTheme.colorScheme.primary),
                        modifier = Modifier.testTag("feed-preview-" + note.id),
                        color = token?.foreground ?: MaterialTheme.colorScheme.onSurface,
                        maxLines = when (viewMode) {
                            FeedViewMode.COMPACT_LIST -> 2
                            FeedViewMode.DETAILED_LIST -> 3
                            FeedViewMode.STICKY_GRID -> 5
                        },
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (note.type == NoteType.CHECKLIST && item.checklistTotal > 0) {
                    val progress = item.checklistChecked.toFloat() / item.checklistTotal.toFloat()
                    LinearProgressIndicator(
                        progress = { progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().testTag("feed-progress-" + note.id)
                    )
                    Text(
                        item.checklistChecked.toString() + "/" + item.checklistTotal + " completed",
                        style = MaterialTheme.typography.labelSmall,
                        color = token?.foreground ?: MaterialTheme.colorScheme.onSurface
                    )
                }
                if (item.tagNames.isNotEmpty()) {
                    Text(
                        item.tagNames.joinToString(" ") { "#" + it },
                        style = MaterialTheme.typography.labelSmall,
                        color = token?.foreground ?: MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            if (status == NoteStatus.TRASH) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    Text((item.trashDaysRemaining ?: 0).toString() + " days left",
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.testTag("trash-countdown-" + note.id))
                    TextButton(onClick = { onRestore(note.id) },
                        modifier = Modifier.testTag("restore-" + note.id)) { Text("Restore") }
                }
            } else if (status == NoteStatus.ARCHIVED) {
                TextButton(onClick = { onUnarchive(note.id) },
                    modifier = Modifier.testTag("unarchive-" + note.id)) { Text("Unarchive") }
            }
        }
    }
}

private fun NoteSortOrder.label(): String = when (this) {
    NoteSortOrder.COLOR -> "Sort by Color"
    NoteSortOrder.MODIFIED_DATE -> "Modified Date"
    NoteSortOrder.CREATED_DATE -> "Created Date"
    NoteSortOrder.ALPHABETICAL -> "Alphabetical (A–Z)"
    NoteSortOrder.NEXT_REMINDER -> "Next Reminder Time"
}

private fun highlightSnippet(raw: String, highlightColor: Color): AnnotatedString = buildAnnotatedString {
    var cursor = 0
    while (cursor < raw.length) {
        val start = raw.indexOf("<mark>", cursor)
        if (start < 0) {
            append(raw.substring(cursor))
            break
        }
        append(raw.substring(cursor, start))
        val end = raw.indexOf("</mark>", start + 6)
        if (end < 0) {
            append(raw.substring(start))
            break
        }
        pushStyle(SpanStyle(fontWeight = FontWeight.Bold, background = highlightColor.copy(alpha = 0.22f)))
        append(raw.substring(start + 6, end))
        pop()
        cursor = end + 7
    }
}
