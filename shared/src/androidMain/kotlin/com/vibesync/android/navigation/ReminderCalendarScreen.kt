package com.vibesync.android.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import com.vibesync.shared.LanguageCatalog
import com.vibesync.shared.StringCatalog
import com.vibesync.shared.StickyNotePalette
import com.vibesync.shared.data.ChecklistItem
import com.vibesync.shared.data.LocalReminder
import com.vibesync.shared.data.Note
import com.vibesync.shared.data.NoteStatus
import com.vibesync.shared.data.NoteType
import com.vibesync.shared.data.NotesRepository
import com.vibesync.shared.data.ReminderType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun ReminderCalendarScreen(
    modifier: Modifier,
    repository: NotesRepository?,
    onOpenNote: (String) -> Unit,
    selectedLanguage: String = LanguageCatalog.DEFAULT_LANGUAGE_TAG
) {
    val now = System.currentTimeMillis()
    val initialMonth = remember {
        Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
    var monthMillis by rememberSaveable { mutableStateOf(initialMonth) }
    var notes by remember { mutableStateOf(emptyList<Note>()) }
    var reminders by remember { mutableStateOf(emptyList<Pair<Note, LocalReminder>>()) }
    var checklistItems by remember { mutableStateOf(emptyMap<String, List<ChecklistItem>>()) }
    var selectedDay by remember { mutableStateOf<Long?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(repository, monthMillis) {
        if (repository != null) {
            val loaded = withContext(Dispatchers.IO) {
                val visibleNotes = repository.listNotes().filter { it.status != NoteStatus.TRASH }
                val tasksByNote = visibleNotes
                    .filter { it.type == NoteType.CHECKLIST && !it.isLocked }
                    .associate { note -> note.id to repository.listChecklistItems(note.id) }
                Triple(visibleNotes, collectActiveLocalReminders(repository), tasksByNote)
            }
            notes = loaded.first
            reminders = loaded.second
            checklistItems = loaded.third
        } else {
            notes = emptyList()
            reminders = emptyList()
            checklistItems = emptyMap()
        }
    }

    val month = Calendar.getInstance().apply { timeInMillis = monthMillis }
    val monthLabel = SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(Date(monthMillis))
    val firstWeekday = month.get(Calendar.DAY_OF_WEEK)
    val offset = (firstWeekday - Calendar.MONDAY + 7) % 7
    val daysInMonth = month.getActualMaximum(Calendar.DAY_OF_MONTH)
    val grid = buildList<Long?> {
        repeat(offset) { add(null) }
        for (day in 1..daysInMonth) {
            add(Calendar.getInstance().apply {
                timeInMillis = monthMillis
                set(Calendar.DAY_OF_MONTH, day)
            }.timeInMillis)
        }
        while (size < 42) add(null)
    }
    val todayKey = dayKey(now)
    val daysOfWeek = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

    Box(modifier.fillMaxSize()) {
    Column(
        Modifier.fillMaxSize().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = {
                monthMillis = Calendar.getInstance().apply {
                    timeInMillis = monthMillis
                    add(Calendar.MONTH, -1)
                    set(Calendar.DAY_OF_MONTH, 1)
                }.timeInMillis
            }, modifier = (Modifier.testTag("calendar-previous-month")).vibeButtonTarget(),
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel("‹") }
            Text(monthLabel, style = MaterialTheme.typography.titleLarge, modifier = Modifier.testTag("calendar-month-title"))
            TextButton(onClick = {
                monthMillis = Calendar.getInstance().apply {
                    timeInMillis = monthMillis
                    add(Calendar.MONTH, 1)
                    set(Calendar.DAY_OF_MONTH, 1)
                }.timeInMillis
            }, modifier = (Modifier.testTag("calendar-next-month")).vibeButtonTarget(),
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel("›") }
        }
        Row(Modifier.fillMaxWidth()) {
            daysOfWeek.forEach { day ->
                Text(day, modifier = Modifier.weight(1f), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        grid.chunked(7).forEachIndexed { weekIndex, week ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                week.forEachIndexed { dayIndex, timestamp ->
                    if (timestamp == null) {
                        Spacer(Modifier.weight(1f).height(56.dp))
                    } else {
                        val key = dayKey(timestamp)
                        val dayNotes = notes.filter { dayKey(it.createdAt) == key }
                        val dayReminders = reminders.filter { dayKey(it.second.triggerAt) == key }
                        val selected = selectedDay?.let { dayKey(it) == key } == true
                        val isToday = todayKey == key
                        val dayNumber = Calendar.getInstance().apply { timeInMillis = timestamp }.get(Calendar.DAY_OF_MONTH)
                        Column(
                            Modifier.weight(1f).height(56.dp)
                                .background(
                                    if (selected) MaterialTheme.colorScheme.secondaryContainer
                                    else Color.Transparent,
                                    MaterialTheme.shapes.small
                                )
                                .selectable(selected = selected, onClick = { selectedDay = timestamp }, role = Role.Button)
                                .testTag("calendar-day-$key")
                                .padding(vertical = 3.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                dayNumber.toString(),
                                modifier = if (selected) Modifier.testTag("calendar-day-selected") else Modifier,
                                color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                style = if (isToday) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                dayNotes.take(3).forEachIndexed { dotIndex, note ->
                                    val color = StickyNotePalette.colors.firstOrNull {
                                        it.name.equals(note.colorId, ignoreCase = true)
                                    }?.background ?: MaterialTheme.colorScheme.tertiary
                                    Box(
                                        Modifier.size(5.dp)
                                            .background(color, CircleShape)
                                            .testTag("calendar-note-dot-$key-$dotIndex")
                                    )
                                }
                                if (dayReminders.isNotEmpty()) {
                                    Box(
                                        Modifier.size(5.dp)
                                            .background(MaterialTheme.colorScheme.primary, CircleShape)
                                            .testTag("calendar-reminder-dot-$key")
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        Text(
            "Colored dots mark notes and scheduled reminders. Select a date to view its day.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (repository == null) {
            Text(StringCatalog.text("calendar.databaseUnavailable", selectedLanguage), color = MaterialTheme.colorScheme.error)
        }
    }

    selectedDay?.let { day ->
        val selected = Calendar.getInstance().apply { timeInMillis = day }
        selected.set(Calendar.HOUR_OF_DAY, 0)
        selected.set(Calendar.MINUTE, 0)
        selected.set(Calendar.SECOND, 0)
        selected.set(Calendar.MILLISECOND, 0)
        val start = selected.timeInMillis
        val end = Calendar.getInstance().apply {
            timeInMillis = start
            add(Calendar.DAY_OF_MONTH, 1)
        }.timeInMillis
        val selectedNotes = notes.filter { it.createdAt >= start && it.createdAt < end }
        val selectedReminders = reminders.filter { it.second.triggerAt >= start && it.second.triggerAt < end }
        val label = SimpleDateFormat("EEEE, d MMMM yyyy", Locale.getDefault()).format(Date(start))

        // In-layout bottom drawer: it remains in the same Compose semantics tree as
        // the calendar, so date selection and accessibility actions are deterministic.
        Box(
            Modifier.fillMaxSize()
                .background(Color.Black.copy(alpha = 0.32f))
                .clickable { selectedDay = null }
                .testTag("calendar-day-drawer-scrim")
        )
        Surface(
            modifier = Modifier.align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(8.dp)
                .heightIn(max = 360.dp)
                .testTag("calendar-day-drawer"),
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp,
            shadowElevation = 12.dp
        ) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(label, style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f))
                    TextButton(
            modifier = Modifier.vibeButtonTarget(),onClick = { selectedDay = null },
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel(StringCatalog.text("editor.close", selectedLanguage)) }
                }
                Text(StringCatalog.text("calendar.notesAndTasks", selectedLanguage), style = MaterialTheme.typography.titleSmall)
                if (selectedNotes.isEmpty() && selectedReminders.isEmpty()) {
                    Text(StringCatalog.text("calendar.emptyDay", selectedLanguage), style = MaterialTheme.typography.bodyMedium)
                }
                LazyColumn(Modifier.heightIn(max = 180.dp)) {
                    items(selectedNotes, key = { "note-${it.id}" }) { note ->
                        Column(Modifier.fillMaxWidth()) {
                            TextButton(
                                onClick = { selectedDay = null; onOpenNote(note.id) },
                                modifier = (Modifier.fillMaxWidth().testTag("calendar-note-${note.id}")).vibeButtonTarget(),
            contentPadding = VibeTextButtonContentPadding,
        ) {
                                Text(if (note.isLocked) StringCatalog.text("feed.lockedNoteHint", selectedLanguage) else note.title.ifBlank { StringCatalog.text("common.untitledNote", selectedLanguage) },
                                    modifier = Modifier.fillMaxWidth(), style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            }
                            // Checklist contents are part of the selected day view, but
                            // remain masked whenever the parent note is locked.
                            if (note.type == NoteType.CHECKLIST && !note.isLocked) {
                                checklistItems[note.id].orEmpty().forEach { task ->
                                    Text(
                                        text = "${if (task.isChecked) "✓" else "○"} ${task.content}",
                                        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 2.dp, bottom = 2.dp),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                    items(selectedReminders, key = { "reminder-${it.second.id}" }) { pair ->
                        val title = if (pair.first.isLocked) StringCatalog.text("calendar.reminderFallbackTitle", selectedLanguage) else pair.first.title.ifBlank { StringCatalog.text("common.untitledNote", selectedLanguage) }
                        Text(
                            "${if (pair.second.reminderType == ReminderType.PIN) "📌" else "⏰"} $title",
                            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
                TextButton(
                    enabled = repository != null,
                    onClick = {
                        val repo = repository ?: return@TextButton
                        scope.launch {
                            val note = withContext(Dispatchers.IO) {
                                repo.createNoteAt(
                                    createdAt = start,
                                    title = StringCatalog.text("calendar.dailyJournalTitle", selectedLanguage, dayKey(start))
                                )
                            }
                            selectedDay = null
                            onOpenNote(note.id)
                        }
                    },
                    modifier = (Modifier.fillMaxWidth().testTag("calendar-create-journal")).vibeButtonTarget(),
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel(StringCatalog.text("calendar.writeDailyJournal", selectedLanguage)) }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}
}

private fun dayKey(epochMillis: Long): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(epochMillis))
