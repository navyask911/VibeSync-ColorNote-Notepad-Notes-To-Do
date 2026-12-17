package com.vibesync.android.navigation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.vibesync.shared.data.LocalReminder
import com.vibesync.shared.data.ReminderType
import java.util.Calendar
import java.util.TimeZone
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReminderPickerSheet(
    noteId: String,
    existing: LocalReminder?,
    onSave: (LocalReminder) -> Unit,
    onDelete: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val initial = existing?.triggerAt ?: ReminderRules.presetAt(ReminderPreset.TOMORROW_MORNING)
    val initialDateMillis = utcMidnight(initial)
    val dateState = rememberDatePickerState(initialSelectedDateMillis = initialDateMillis)
    var timeText by rememberSaveable(noteId) { mutableStateOf(formatLocalTime(initial)) }
    var reminderType by rememberSaveable(noteId) {
        mutableStateOf(existing?.reminderType ?: ReminderType.ALARM)
    }
    var recurrence by rememberSaveable(noteId) {
        mutableStateOf(ReminderRules.recurrenceOf(existing?.rrule))
    }
    var showDatePicker by rememberSaveable(noteId) { mutableStateOf(existing == null) }
    var timeError by rememberSaveable(noteId) { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("reminder-picker-sheet")
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Set a reminder", style = MaterialTheme.typography.titleLarge)
            Text("Quick presets", style = MaterialTheme.typography.titleSmall)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                ReminderPreset.entries.take(3).forEach { preset ->
                    TextButton(
                        onClick = {
                            val value = ReminderRules.presetAt(preset)
                            dateState.selectedDateMillis = utcMidnight(value)
                            timeText = formatLocalTime(value)
                            showDatePicker = false
                            timeError = false
                        },
                        modifier = Modifier.testTag("reminder-preset-${preset.name.lowercase()}")
                    ) { Text(preset.label) }
                }
            }
            TextButton(
                onClick = { showDatePicker = true },
                modifier = Modifier.align(Alignment.Start).testTag("reminder-preset-custom")
            ) { Text(ReminderPreset.CUSTOM.label) }
            if (showDatePicker) {
                DatePicker(
                    state = dateState,
                    showModeToggle = false,
                    modifier = Modifier.testTag("reminder-custom-date-picker")
                )
            }
            OutlinedTextField(
                value = timeText,
                onValueChange = {
                    timeText = it
                    timeError = false
                },
                modifier = Modifier.fillMaxWidth().testTag("reminder-time"),
                label = { Text("Local time (HH:mm, 24-hour)") },
                singleLine = true,
                isError = timeError
            )
            if (timeError) {
                Text("Enter a valid 24-hour time, for example 09:30.", color = MaterialTheme.colorScheme.error)
            }

            Text("Reminder mode", style = MaterialTheme.typography.titleSmall)
            ReminderModeOption(
                selected = reminderType == ReminderType.ALARM,
                label = "Exact Time Alarm — sound, vibration and snooze",
                tag = "reminder-mode-alarm",
                onClick = { reminderType = ReminderType.ALARM }
            )
            ReminderModeOption(
                selected = reminderType == ReminderType.PIN,
                label = "Persistent Status-Bar Pin — stays until Mark Done",
                tag = "reminder-mode-pin",
                onClick = { reminderType = ReminderType.PIN }
            )

            Text("Repeat", style = MaterialTheme.typography.titleSmall)
            ReminderRecurrence.entries.forEach { option ->
                ReminderModeOption(
                    selected = recurrence == option,
                    label = option.label,
                    tag = "reminder-repeat-${option.name.lowercase()}",
                    onClick = { recurrence = option }
                )
            }

            Text(
                "Reminders are stored on this device. Exact delivery depends on Android alarm and notification permissions.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (existing != null) {
                    TextButton(onClick = { onDelete(existing.id) }) { Text("Delete") }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
                TextButton(
                    onClick = {
                        val selectedDate = dateState.selectedDateMillis
                        val localTime = parseLocalTime(timeText)
                        if (selectedDate == null || localTime == null) {
                            timeError = true
                            return@TextButton
                        }
                        val triggerAt = localDateTimeToEpoch(selectedDate, localTime.first, localTime.second)
                        if (triggerAt <= System.currentTimeMillis()) {
                            timeError = true
                            return@TextButton
                        }
                        onSave(
                            LocalReminder(
                                id = existing?.id ?: UUID.randomUUID().toString(),
                                noteId = noteId,
                                triggerAt = triggerAt,
                                reminderType = reminderType,
                                rrule = ReminderRules.encode(recurrence, triggerAt),
                                isActive = true
                            )
                        )
                    },
                    modifier = Modifier.testTag("reminder-save")
                ) { Text("Save reminder") }
            }
        }
    }
}

@Composable
private fun ReminderModeOption(
    selected: Boolean,
    label: String,
    tag: String,
    onClick: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().testTag(tag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onClick)
        TextButton(onClick = onClick, modifier = Modifier.weight(1f)) {
            Text(label, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

private fun utcMidnight(epochMillis: Long): Long {
    val local = Calendar.getInstance().apply { timeInMillis = epochMillis }
    return Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        set(Calendar.YEAR, local.get(Calendar.YEAR))
        set(Calendar.MONTH, local.get(Calendar.MONTH))
        set(Calendar.DAY_OF_MONTH, local.get(Calendar.DAY_OF_MONTH))
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}

private fun formatLocalTime(epochMillis: Long): String =
    Calendar.getInstance().apply { timeInMillis = epochMillis }.let {
        "%02d:%02d".format(it.get(Calendar.HOUR_OF_DAY), it.get(Calendar.MINUTE))
    }

private fun parseLocalTime(value: String): Pair<Int, Int>? {
    val match = Regex("^(\\d{1,2}):(\\d{2})$").matchEntire(value.trim()) ?: return null
    val hour = match.groupValues[1].toIntOrNull() ?: return null
    val minute = match.groupValues[2].toIntOrNull() ?: return null
    if (hour !in 0..23 || minute !in 0..59) return null
    return hour to minute
}

private fun localDateTimeToEpoch(dateMillis: Long, hour: Int, minute: Int): Long {
    val date = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        timeInMillis = dateMillis
    }
    return Calendar.getInstance().apply {
        set(Calendar.YEAR, date.get(Calendar.YEAR))
        set(Calendar.MONTH, date.get(Calendar.MONTH))
        set(Calendar.DAY_OF_MONTH, date.get(Calendar.DAY_OF_MONTH))
        set(Calendar.HOUR_OF_DAY, hour)
        set(Calendar.MINUTE, minute)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}
