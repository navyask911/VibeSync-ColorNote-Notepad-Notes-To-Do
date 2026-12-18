package com.vibesync.android

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.vibesync.android.navigation.ACTION_DONE
import com.vibesync.android.navigation.ACTION_FIRE
import com.vibesync.android.navigation.ACTION_SNOOZE
import com.vibesync.android.navigation.AndroidReminderNotificationSink
import com.vibesync.android.navigation.ReminderActionProcessor
import com.vibesync.android.navigation.ReminderNotificationSink
import com.vibesync.android.navigation.ReminderAlarmGateway
import com.vibesync.android.navigation.ReminderAlarmScheduler
import com.vibesync.android.navigation.ReminderCalendarScreen
import com.vibesync.android.navigation.ReminderNotificationPresentation
import com.vibesync.android.navigation.ReminderPickerSheet
import com.vibesync.android.navigation.ReminderPreset
import com.vibesync.android.navigation.ReminderRecurrence
import com.vibesync.android.navigation.ReminderRecoveryPlan
import com.vibesync.android.navigation.ReminderRules
import com.vibesync.android.navigation.ReminderScheduleResult
import com.vibesync.android.navigation.ReminderSchedulingPolicy
import com.vibesync.android.navigation.ReminderSnooze
import com.vibesync.android.navigation.reminderNotificationPresentation
import com.vibesync.android.navigation.VibeSyncNavigationShell
import com.vibesync.shared.LanguageCatalog
import com.vibesync.shared.VibeTheme
import com.vibesync.shared.data.AndroidEncryptedDatabase
import com.vibesync.shared.data.ChecklistItem
import com.vibesync.shared.data.LocalReminder
import com.vibesync.shared.data.Note
import com.vibesync.shared.data.NoteStatus
import com.vibesync.shared.data.NoteType
import com.vibesync.shared.data.NotesRepository
import com.vibesync.shared.data.NotesSchema
import com.vibesync.shared.data.ReminderType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class Phase3Step1WorkflowTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    @Test
    fun reminderPresetsCreateFutureLocalDatesAndCustomDateTimeIsAccepted() {
        val zone = TimeZone.getTimeZone("UTC")
        val now = Calendar.getInstance(zone).apply {
            set(2026, Calendar.JANUARY, 5, 16, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val laterToday = Calendar.getInstance(zone).apply {
            timeInMillis = ReminderRules.presetAt(ReminderPreset.LATER_TODAY, now, zone)
        }
        assertEquals(2026, laterToday.get(Calendar.YEAR))
        assertEquals(Calendar.JANUARY, laterToday.get(Calendar.MONTH))
        assertEquals(5, laterToday.get(Calendar.DAY_OF_MONTH))
        assertEquals(18, laterToday.get(Calendar.HOUR_OF_DAY))

        val tomorrow = Calendar.getInstance(zone).apply {
            timeInMillis = ReminderRules.presetAt(ReminderPreset.TOMORROW_MORNING, now, zone)
        }
        assertEquals(6, tomorrow.get(Calendar.DAY_OF_MONTH))
        assertEquals(9, tomorrow.get(Calendar.HOUR_OF_DAY))

        val nextWeek = Calendar.getInstance(zone).apply {
            timeInMillis = ReminderRules.presetAt(ReminderPreset.NEXT_WEEK, now, zone)
        }
        assertEquals(Calendar.MONDAY, nextWeek.get(Calendar.DAY_OF_WEEK))
        assertEquals(12, nextWeek.get(Calendar.DAY_OF_MONTH))
        assertEquals(9, nextWeek.get(Calendar.HOUR_OF_DAY))
        assertTrue(ReminderRules.presetAt(ReminderPreset.CUSTOM, now, zone) == now)

        val saved = java.util.concurrent.atomic.AtomicReference<LocalReminder?>(null)
        composeRule.setContent {
            ReminderPickerSheet(
                noteId = "custom-note",
                existing = null,
                onSave = { saved.set(it) },
                onDelete = {},
                onDismiss = {}
            )
        }
        composeRule.waitUntil(10_000) {
            composeRule.onAllNodesWithTag("reminder-picker-sheet").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("reminder-preset-tomorrow_morning").performClick()
        composeRule.onNodeWithText("Custom Date & Time").performScrollTo().performClick()
        composeRule.onNodeWithTag("reminder-custom-date-picker").fetchSemanticsNode()
        composeRule.onNodeWithTag("reminder-time").performScrollTo()
        composeRule.onNodeWithTag("reminder-time").performTextReplacement("14:35")
        composeRule.onNodeWithText("Persistent Status-Bar Pin — stays until Mark Done")
            .performScrollTo().performClick()
        composeRule.onNodeWithText("Lunar calendar (Chinese lunisolar)")
            .performScrollTo().performClick()
        composeRule.onNodeWithTag("reminder-save").performScrollTo().performClick()

        composeRule.waitUntil(5_000) { saved.get() != null }
        val record = requireNotNull(saved.get())
        assertEquals(ReminderType.PIN, record.reminderType)
        assertEquals(ReminderRecurrence.LUNAR, ReminderRules.recurrenceOf(record.rrule))
        val local = Calendar.getInstance().apply { timeInMillis = record.triggerAt }
        assertEquals(14, local.get(Calendar.HOUR_OF_DAY))
        assertEquals(35, local.get(Calendar.MINUTE))
        assertTrue(record.triggerAt > System.currentTimeMillis())
    }

    @Test
    fun recurrenceRulesCoverNoneDailyWeekdaysWeeklyMonthlyYearlyAndLunar() {
        val zone = TimeZone.getTimeZone("UTC")
        val base = Calendar.getInstance(zone).apply {
            set(2026, Calendar.JANUARY, 5, 9, 30, 0) // Monday
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        fun next(rule: ReminderRecurrence): Calendar? =
            ReminderRules.nextAfter(ReminderRules.encode(rule, base, zone), base, zone)
                ?.let { Calendar.getInstance(zone).apply { timeInMillis = it } }

        assertEquals(null, next(ReminderRecurrence.NONE))
        assertEquals(6, requireNotNull(next(ReminderRecurrence.DAILY)).get(Calendar.DAY_OF_MONTH))
        assertEquals(Calendar.TUESDAY, requireNotNull(next(ReminderRecurrence.WEEKDAYS)).get(Calendar.DAY_OF_WEEK))
        assertEquals(12, requireNotNull(next(ReminderRecurrence.WEEKLY)).get(Calendar.DAY_OF_MONTH))

        val monthlyBase = Calendar.getInstance(zone).apply {
            set(2026, Calendar.JANUARY, 31, 9, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val monthly = ReminderRules.nextAfter(
            ReminderRules.encode(ReminderRecurrence.MONTHLY, monthlyBase, zone),
            monthlyBase, zone
        )!!
        val monthlyCalendar = Calendar.getInstance(zone).apply { timeInMillis = monthly }
        assertEquals(Calendar.FEBRUARY, monthlyCalendar.get(Calendar.MONTH))
        assertEquals(28, monthlyCalendar.get(Calendar.DAY_OF_MONTH))
        val marchMonthly = Calendar.getInstance(zone).apply {
            timeInMillis = ReminderRules.nextAfter(
                ReminderRules.encode(ReminderRecurrence.MONTHLY, monthlyBase, zone),
                monthly, zone
            )!!
        }
        assertEquals(Calendar.MARCH, marchMonthly.get(Calendar.MONTH))
        assertEquals(31, marchMonthly.get(Calendar.DAY_OF_MONTH))

        val yearlyBase = Calendar.getInstance(zone).apply {
            set(2024, Calendar.FEBRUARY, 29, 9, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val yearly = ReminderRules.nextAfter(
            ReminderRules.encode(ReminderRecurrence.YEARLY, yearlyBase, zone),
            yearlyBase, zone
        )!!
        val yearlyCalendar = Calendar.getInstance(zone).apply { timeInMillis = yearly }
        assertEquals(2025, yearlyCalendar.get(Calendar.YEAR))
        assertEquals(Calendar.FEBRUARY, yearlyCalendar.get(Calendar.MONTH))
        assertEquals(28, yearlyCalendar.get(Calendar.DAY_OF_MONTH))
        val year2026 = ReminderRules.nextAfter(
            ReminderRules.encode(ReminderRecurrence.YEARLY, yearlyBase, zone), yearly, zone
        )!!
        val year2027 = ReminderRules.nextAfter(
            ReminderRules.encode(ReminderRecurrence.YEARLY, yearlyBase, zone), year2026, zone
        )!!
        val leapCycle = Calendar.getInstance(zone).apply {
            timeInMillis = ReminderRules.nextAfter(
                ReminderRules.encode(ReminderRecurrence.YEARLY, yearlyBase, zone), year2027, zone
            )!!
        }
        assertEquals(2028, leapCycle.get(Calendar.YEAR))
        assertEquals(Calendar.FEBRUARY, leapCycle.get(Calendar.MONTH))
        assertEquals(29, leapCycle.get(Calendar.DAY_OF_MONTH))

        val lunarRule = ReminderRules.encode(ReminderRecurrence.LUNAR, base, zone)
        assertEquals(ReminderRecurrence.LUNAR, ReminderRules.recurrenceOf(lunarRule))
        assertTrue(requireNotNull(ReminderRules.nextAfter(lunarRule, base, zone)) > base)
        assertEquals(ReminderRecurrence.WEEKDAYS, ReminderRules.recurrenceOf(
            ReminderRules.encode(ReminderRecurrence.WEEKDAYS, base, zone)
        ))

        val friday = Calendar.getInstance(zone).apply {
            set(2026, Calendar.JANUARY, 9, 9, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val monday = Calendar.getInstance(zone).apply {
            timeInMillis = ReminderRules.nextAfter(
                ReminderRules.encode(ReminderRecurrence.WEEKDAYS, friday, zone), friday, zone
            )!!
        }
        assertEquals(Calendar.MONDAY, monday.get(Calendar.DAY_OF_WEEK))
        assertEquals(12, monday.get(Calendar.DAY_OF_MONTH))

        val newYork = TimeZone.getTimeZone("America/New_York")
        val beforeDst = Calendar.getInstance(newYork).apply {
            set(2026, Calendar.MARCH, 7, 9, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val afterDst = Calendar.getInstance(newYork).apply {
            timeInMillis = ReminderRules.nextAfter(
                ReminderRules.encode(ReminderRecurrence.DAILY, beforeDst, newYork),
                beforeDst, newYork
            )!!
        }
        assertEquals(Calendar.MARCH, afterDst.get(Calendar.MONTH))
        assertEquals(8, afterDst.get(Calendar.DAY_OF_MONTH))
        assertEquals(9, afterDst.get(Calendar.HOUR_OF_DAY))
    }

    @Test
    fun snoozeOptionsAdvanceByTenThirtySixtyMinutesOrOneLocalDay() {
        val zone = TimeZone.getTimeZone("UTC")
        val base = Calendar.getInstance(zone).apply {
            set(2026, Calendar.JANUARY, 5, 23, 45, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        assertEquals(10 * 60_000L, ReminderRules.snoozeAt(ReminderSnooze.TEN_MINUTES, base, zone) - base)
        assertEquals(30 * 60_000L, ReminderRules.snoozeAt(ReminderSnooze.THIRTY_MINUTES, base, zone) - base)
        assertEquals(60 * 60_000L, ReminderRules.snoozeAt(ReminderSnooze.ONE_HOUR, base, zone) - base)
        val tomorrow = Calendar.getInstance(zone).apply {
            timeInMillis = ReminderRules.snoozeAt(ReminderSnooze.TOMORROW, base, zone)
        }
        assertEquals(6, tomorrow.get(Calendar.DAY_OF_MONTH))
        assertEquals(23, tomorrow.get(Calendar.HOUR_OF_DAY))
        assertEquals(45, tomorrow.get(Calendar.MINUTE))
    }

    @Test
    fun exactAlarmPermissionAndNotificationDenialReturnGracefulSchedulingResults() {
        val reminder = reminder("alarm", ReminderType.ALARM, System.currentTimeMillis() + 60_000L)
        val gateway = FakeAlarmGateway()
        var notificationPermission = true
        var notificationsEnabled = true
        val scheduler = ReminderAlarmScheduler(
            gateway = gateway,
            notificationPermissionGranted = { notificationPermission },
            notificationsEnabled = { notificationsEnabled }
        )

        notificationsEnabled = false
        assertEquals(ReminderScheduleResult.NOTIFICATIONS_DISABLED, scheduler.schedule(reminder))
        notificationsEnabled = true

        if (android.os.Build.VERSION.SDK_INT >= 33) {
            notificationPermission = false
            assertEquals(
                ReminderScheduleResult.NOTIFICATION_PERMISSION_REQUIRED,
                scheduler.schedule(reminder)
            )
            notificationPermission = true
        }

        gateway.exactAlarmsAllowed = false
        assertEquals(
            ReminderScheduleResult.EXACT_ALARM_PERMISSION_REQUIRED,
            scheduler.schedule(reminder)
        )
        gateway.exactAlarmsAllowed = true
        assertEquals(ReminderScheduleResult.SCHEDULED, scheduler.schedule(reminder))
        assertEquals("alarm", gateway.scheduledId)
        assertEquals(reminder.triggerAt, gateway.scheduledAt)
        scheduler.cancel(reminder.id)
        assertEquals(reminder.id, gateway.cancelledId)

        assertEquals(
            ReminderScheduleResult.NOTIFICATION_PERMISSION_REQUIRED,
            ReminderSchedulingPolicy.blockingReason(
                sdkInt = 33,
                notificationPermissionGranted = false,
                notificationsEnabled = true,
                exactAlarmsAllowed = true
            )
        )
        assertEquals(
            ReminderScheduleResult.NOTIFICATIONS_DISABLED,
            ReminderSchedulingPolicy.blockingReason(
                sdkInt = 36,
                notificationPermissionGranted = true,
                notificationsEnabled = false,
                exactAlarmsAllowed = true
            )
        )
        assertEquals(
            ReminderScheduleResult.EXACT_ALARM_PERMISSION_REQUIRED,
            ReminderSchedulingPolicy.blockingReason(
                sdkInt = 36,
                notificationPermissionGranted = true,
                notificationsEnabled = true,
                exactAlarmsAllowed = false
            )
        )
        assertEquals(
            null,
            ReminderSchedulingPolicy.blockingReason(
                sdkInt = 36,
                notificationPermissionGranted = true,
                notificationsEnabled = true,
                exactAlarmsAllowed = true
            )
        )
    }


    @Test
    fun exactAlarmNotificationAndPersistentPinActionsAreDistinctAndRespectLockedTitles() {
        val alarmNote = note("alarm-note", title = "Take medicine")
        val alarm = reminder("alarm", ReminderType.ALARM, 100L)
        val alarmPresentation = reminderNotificationPresentation(alarmNote, alarm)
        assertFalse(alarmPresentation.ongoing)
        assertEquals(listOf("10m", "30m", "1h", "Tomorrow", "Mark Done"), alarmPresentation.actions)
        assertEquals("Take medicine", alarmPresentation.title)

        val lockedPinNote = alarmNote.copy(title = "Private title", isLocked = true)
        val pin = reminder("pin", ReminderType.PIN, 200L)
        val pinPresentation = reminderNotificationPresentation(lockedPinNote, pin)
        assertTrue(pinPresentation.ongoing)
        assertEquals(listOf("Mark Done"), pinPresentation.actions)
        assertEquals("Reminder", pinPresentation.title)
    }

    @Test
    fun persistentPinPostsAnOngoingNotificationAndMarkDoneCompletesTheStoredReminder() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "phase3-pin-action-${UUID.randomUUID()}.db"
        val database = AndroidEncryptedDatabase.open(context, databaseName)
        val repository = NotesRepository(database) { System.currentTimeMillis() }
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        var notificationToClean: Int? = null
        try {
            val note = repository.createNote(title = "Persistent reminder")
            val record = reminder(
                "pin-action-${UUID.randomUUID()}",
                ReminderType.PIN,
                System.currentTimeMillis() - 1_000L,
                noteId = note.id
            )
            repository.upsertReminder(record)
            notificationToClean = record.id.hashCode()
            val gateway = FakeAlarmGateway()
            val scheduler = ReminderAlarmScheduler(gateway, { true }, { true })
            val sink = AndroidReminderNotificationSink(context)
            val processor = ReminderActionProcessor(repository, scheduler, sink)

            processor.handle(ACTION_FIRE, record.id)
            composeRule.waitUntil(5_000) {
                manager.activeNotifications.any { it.id == record.id.hashCode() }
            }
            val posted = manager.activeNotifications.single { it.id == record.id.hashCode() }.notification
            assertTrue(
                "Persistent pin notification must be ongoing",
                (posted.flags and Notification.FLAG_ONGOING_EVENT) != 0
            )
            assertEquals(
                listOf("Mark Done"),
                posted.actions.orEmpty().map { it.title.toString() }
            )

            processor.handle(ACTION_DONE, record.id)
            assertFalse(repository.listReminders(note.id).single().isActive)
            // NotificationManager applies cancellation asynchronously through system_server.
            composeRule.waitUntil(5_000) {
                manager.activeNotifications.none { it.id == record.id.hashCode() }
            }
            assertFalse(manager.activeNotifications.any { it.id == record.id.hashCode() })
            assertEquals(record.id, gateway.cancelledId)
        } finally {
            notificationToClean?.let { manager.cancel(it) }
            database.close()
            context.deleteDatabase(databaseName)
        }
    }

    @Test
    fun snoozeActionsPersistAndRescheduleTenThirtySixtyMinutesAndTomorrow() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "phase3-snooze-action-${UUID.randomUUID()}.db"
        val database = AndroidEncryptedDatabase.open(context, databaseName)
        val now = 1_800_000_000_000L
        val repository = NotesRepository(database) { now }
        try {
            val note = repository.createNote(title = "Snooze actions")
            val gateway = FakeAlarmGateway()
            val scheduler = ReminderAlarmScheduler(gateway, { true }, { true })
            val sink = RecordingReminderNotificationSink()
            val processor = ReminderActionProcessor(repository, scheduler, sink) { now }

            ReminderSnooze.entries.forEach { option ->
                val record = reminder(
                    id = "snooze-${option.name}",
                    type = ReminderType.ALARM,
                    triggerAt = now - 1_000L,
                    noteId = note.id
                )
                repository.upsertReminder(record)
                processor.handle(ACTION_SNOOZE, record.id, option.name)
                val updated = repository.listReminders(note.id).single { it.id == record.id }
                assertEquals(ReminderRules.snoozeAt(option, now), updated.triggerAt)
                assertEquals(record.id, gateway.scheduledId)
                assertEquals(updated.triggerAt, gateway.scheduledAt)
                assertEquals(record.id, sink.cancelledId)
            }
        } finally {
            database.close()
            context.deleteDatabase(databaseName)
        }
    }

    @Test
    fun rebootRecoveryReschedulesFutureAndRecurringAlarmsAndRestoresDuePins() {
        val now = 1_800_000_000_000L
        val activeNote = note("active", title = "Active")
        val trashNote = activeNote.copy(id = "trash", status = NoteStatus.TRASH)

        val futureAlarm = reminder("future-alarm", ReminderType.ALARM, now + 60_000L)
        val dueRecurringAlarm = reminder(
            "daily-alarm", ReminderType.ALARM, now - 60_000L,
            ReminderRules.encode(ReminderRecurrence.DAILY, now - 60_000L, TimeZone.getTimeZone("UTC"))
        )
        val duePin = reminder("due-pin", ReminderType.PIN, now - 60_000L)
        val postedFuturePin = reminder(
            "posted-future-pin", ReminderType.PIN, now + 60_000L,
            ReminderRules.markPinPosted(
                ReminderRules.encode(ReminderRecurrence.DAILY, now + 60_000L, TimeZone.getTimeZone("UTC"))
            )
        )
        val firedOnce = reminder(
            "fired-once", ReminderType.ALARM, now - 60_000L,
            ReminderRules.markOneShotFired(ReminderRules.encode(ReminderRecurrence.NONE, now - 60_000L))
        )
        val inactive = reminder("inactive", ReminderType.ALARM, now + 1_000L).copy(isActive = false)
        val trashed = reminder("trashed", ReminderType.ALARM, now + 1_000L)

        val plan = ReminderRecoveryPlan.build(
            listOf(
                activeNote to futureAlarm,
                activeNote to dueRecurringAlarm,
                activeNote to duePin,
                activeNote to postedFuturePin,
                activeNote to firedOnce,
                activeNote to inactive,
                trashNote to trashed
            ),
            now
        ).associateBy { it.reminder.id }

        assertTrue("future alarm should be rescheduled", plan.getValue("future-alarm").shouldSchedule)
        val recurring = plan.getValue("daily-alarm")
        assertTrue(recurring.shouldSchedule)
        assertTrue(recurring.reminder.triggerAt > now)
        assertEquals(ReminderRecurrence.DAILY, ReminderRules.recurrenceOf(recurring.reminder.rrule))
        val pinRecovery = plan.getValue("due-pin")
        assertTrue(pinRecovery.shouldPostPin)
        assertFalse(pinRecovery.shouldSchedule)
        val rebootedPin = plan.getValue("posted-future-pin")
        assertTrue("ongoing pin notification must be restored after reboot", rebootedPin.shouldPostPin)
        assertTrue("future recurrence remains scheduled after restoring the pin", rebootedPin.shouldSchedule)
        assertFalse("already fired one-shot is not re-fired", "fired-once" in plan)
        assertFalse("inactive records are not scheduled", "inactive" in plan)
        assertFalse("trashed note reminders are not scheduled", "trashed" in plan)
    }

    @Test
    fun reminderRecordsStayInExistingEncryptedSchemaV4() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "phase3-reminders-${UUID.randomUUID()}.db"
        val database = AndroidEncryptedDatabase.open(context, databaseName)
        val repository = NotesRepository(database) { System.currentTimeMillis() }
        try {
            assertEquals(4, NotesSchema.VERSION)
            assertEquals(4L, database.query("PRAGMA user_version").single().long("user_version"))
            val note = repository.createNote(title = "Existing reminder table")
            val record = reminder("existing-row", ReminderType.ALARM, System.currentTimeMillis() + 30_000L, noteId = note.id)
            repository.upsertReminder(record)
            assertEquals(record, repository.listReminders(note.id).single())
            val tableNames = database.query(
                "SELECT name FROM sqlite_master WHERE type = 'table'"
            ).map { it.text("name") }
            assertTrue("reminders" in tableNames)
            assertFalse("no parallel reminder store", tableNames.any { it.contains("reminder_schedule") })
        } finally {
            database.close()
            context.deleteDatabase(databaseName)
        }
    }

    @Test
    fun calendarDateDotOpensDailyDrawerAndJournalIsPreDatedToSelectedDay() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "phase3-calendar-${UUID.randomUUID()}.db"
        val database = AndroidEncryptedDatabase.open(context, databaseName)
        val repository = NotesRepository(database) { System.currentTimeMillis() }
        try {
            val note = repository.createNote(title = "Calendar test note")
            val checklist = repository.createNoteAt(
                createdAt = note.createdAt,
                type = NoteType.CHECKLIST,
                title = "Calendar task list"
            )
            repository.upsertChecklistItem(
                ChecklistItem(
                    id = "calendar-test-task",
                    noteId = checklist.id,
                    content = "Calendar task for selected day",
                    isChecked = false,
                    sortOrder = 0,
                    updatedAt = note.createdAt
                )
            )
            val dayKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(note.createdAt))
            val dayStartForReminder = Calendar.getInstance().apply {
                timeInMillis = note.createdAt
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            repository.upsertReminder(
                LocalReminder(
                    id = "calendar-test-reminder",
                    noteId = note.id,
                    triggerAt = dayStartForReminder + 12 * 60 * 60 * 1000L,
                    reminderType = ReminderType.PIN,
                    rrule = null,
                    isActive = true
                )
            )
            val dayStart = Calendar.getInstance().apply {
                timeInMillis = note.createdAt
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            composeRule.setContent {
                VibeSyncNavigationShell(
                    repository = repository,
                    initialRoute = "vibesync://calendar",
                    selectedTheme = VibeTheme.PRIVACY_CLARITY,
                    onThemeSelected = {},
                    selectedLanguage = LanguageCatalog.DEFAULT_LANGUAGE_TAG,
                    onLanguageSelected = {}
                )
            }
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithTag("calendar-day-$dayKey").fetchSemanticsNodes().isNotEmpty()
            }
            // Dots are descendants of a clickable date cell. Inspect the unmerged tree
            // so their tags remain independently addressable by instrumentation.
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithTag(
                    "calendar-note-dot-$dayKey-0",
                    useUnmergedTree = true
                ).fetchSemanticsNodes().isNotEmpty() &&
                    composeRule.onAllNodesWithTag(
                        "calendar-reminder-dot-$dayKey",
                        useUnmergedTree = true
                    ).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("calendar-day-$dayKey", useUnmergedTree = true).performClick()
            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithTag(
                    "calendar-day-selected",
                    useUnmergedTree = true
                ).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithTag(
                    "calendar-day-drawer",
                    useUnmergedTree = true
                ).fetchSemanticsNodes().isNotEmpty() &&
                    composeRule.onAllNodesWithTag(
                        "calendar-create-journal",
                        useUnmergedTree = true
                    ).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("calendar-note-${note.id}", useUnmergedTree = true).fetchSemanticsNode()
            composeRule.onNodeWithText("📌 Calendar test note").fetchSemanticsNode()
            composeRule.onNodeWithTag("calendar-note-${checklist.id}", useUnmergedTree = true).fetchSemanticsNode()
            composeRule.onNodeWithText("Calendar task list").fetchSemanticsNode()
            composeRule.onNodeWithText(
                "○ Calendar task for selected day",
                useUnmergedTree = true
            ).fetchSemanticsNode()
            composeRule.onNodeWithTag(
                "calendar-create-journal",
                useUnmergedTree = true
            ).performClick()
            composeRule.waitUntil(10_000) {
                repository.listNotes().any { it.title == "Daily Journal — $dayKey" }
            }
            val journal = repository.listNotes().single { it.title == "Daily Journal — $dayKey" }
            assertEquals(dayStart, journal.createdAt)
            assertTrue(journal.type == NoteType.TEXT)
        } finally {
            composeRule.runOnUiThread { composeRule.activity.finish() }
            composeRule.waitForIdle()
            database.close()
            context.deleteDatabase(databaseName)
        }
    }


    @Test
    fun manifestDeclaresLocalAlarmPermissionsAndReceiversWithSeparateMonetizationNetworking() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val info = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS or PackageManager.GET_RECEIVERS
        )
        val permissions = info.requestedPermissions?.toSet().orEmpty()
        assertTrue("Android 13 notification runtime permission is declared",
            "android.permission.POST_NOTIFICATIONS" in permissions)
        assertTrue("User-managed exact alarm permission is declared",
            "android.permission.SCHEDULE_EXACT_ALARM" in permissions)
        assertTrue("Reboot rescheduling permission is declared",
            "android.permission.RECEIVE_BOOT_COMPLETED" in permissions)
        assertTrue("Notification vibration permission is declared",
            "android.permission.VIBRATE" in permissions)
        assertTrue(
            "INTERNET is declared for Free-tier ads and Play Billing, not local reminder delivery",
            "android.permission.INTERNET" in permissions
        )
        assertFalse("Local reminders and advertising do not require coarse location",
            "android.permission.ACCESS_COARSE_LOCATION" in permissions)
        assertFalse("Local reminders and advertising do not require fine location",
            "android.permission.ACCESS_FINE_LOCATION" in permissions)
        val receivers = info.receivers.orEmpty().map { it.name }.toSet()
        assertTrue(receivers.any { it.endsWith("ReminderActionReceiver") })
        assertTrue(receivers.any { it.endsWith("ReminderSystemReceiver") })
    }

    private fun reminder(
        id: String,
        type: ReminderType,
        triggerAt: Long,
        rrule: String? = null,
        noteId: String = "active"
    ) = LocalReminder(id, noteId, triggerAt, type, rrule, true)

    private fun note(
        id: String,
        title: String = id,
        status: NoteStatus = NoteStatus.ACTIVE
    ) = Note(
        id = id,
        type = NoteType.TEXT,
        title = title,
        body = "",
        colorId = "yellow",
        isPinned = false,
        isLocked = false,
        status = status,
        createdAt = 1L,
        updatedAt = 1L
    )

    private class RecordingReminderNotificationSink : ReminderNotificationSink {
        var postedId: String? = null
        var cancelledId: String? = null
        override fun post(note: Note, reminder: LocalReminder, persistent: Boolean) {
            postedId = reminder.id
        }
        override fun cancel(reminderId: String) {
            cancelledId = reminderId
        }
    }

    private class FakeAlarmGateway : ReminderAlarmGateway {
        var exactAlarmsAllowed = true
        var scheduledId: String? = null
        var scheduledAt: Long? = null
        var cancelledId: String? = null
        override fun canScheduleExactAlarms() = exactAlarmsAllowed
        override fun schedule(reminderId: String, triggerAt: Long) {
            scheduledId = reminderId
            scheduledAt = triggerAt
        }
        override fun cancel(reminderId: String) {
            cancelledId = reminderId
        }
    }
}
