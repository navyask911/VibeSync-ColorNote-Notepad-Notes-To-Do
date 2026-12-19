package com.vibesync.android.navigation

import android.app.AlarmManager
import android.app.Notification
import com.vibesync.shared.StringCatalog

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.vibesync.shared.data.AndroidEncryptedDatabase
import com.vibesync.shared.data.LocalReminder
import com.vibesync.shared.data.Note
import com.vibesync.shared.data.NoteStatus
import com.vibesync.shared.data.NotesRepository
import com.vibesync.shared.data.ReminderType
import java.util.Calendar
import java.util.TimeZone

enum class ReminderScheduleResult {
    SCHEDULED,
    NOTIFICATION_PERMISSION_REQUIRED,
    NOTIFICATIONS_DISABLED,
    EXACT_ALARM_PERMISSION_REQUIRED,
    SCHEDULING_FAILED
}

/** Pure permission policy can be exercised on API 30 emulators for Android 13+ paths. */
object ReminderSchedulingPolicy {
    fun blockingReason(
        sdkInt: Int,
        notificationPermissionGranted: Boolean,
        notificationsEnabled: Boolean,
        exactAlarmsAllowed: Boolean
    ): ReminderScheduleResult? {
        if (sdkInt >= 33 && !notificationPermissionGranted) {
            return ReminderScheduleResult.NOTIFICATION_PERMISSION_REQUIRED
        }
        if (!notificationsEnabled) return ReminderScheduleResult.NOTIFICATIONS_DISABLED
        if (!exactAlarmsAllowed) return ReminderScheduleResult.EXACT_ALARM_PERMISSION_REQUIRED
        return null
    }
}

interface ReminderAlarmGateway {
    fun canScheduleExactAlarms(): Boolean
    fun schedule(reminderId: String, triggerAt: Long)
    fun cancel(reminderId: String)
}

/** Injectable policy boundary used by Android instrumentation tests. */
class ReminderAlarmScheduler(
    private val gateway: ReminderAlarmGateway,
    private val notificationPermissionGranted: () -> Boolean,
    private val notificationsEnabled: () -> Boolean
) {
    fun schedule(reminder: LocalReminder): ReminderScheduleResult {
        val exactAllowed = runCatching { gateway.canScheduleExactAlarms() }.getOrDefault(false)
        val blocked = ReminderSchedulingPolicy.blockingReason(
            sdkInt = Build.VERSION.SDK_INT,
            notificationPermissionGranted = notificationPermissionGranted(),
            notificationsEnabled = notificationsEnabled(),
            exactAlarmsAllowed = exactAllowed
        )
        if (blocked != null) return blocked
        return try {
            gateway.schedule(reminder.id, reminder.triggerAt)
            ReminderScheduleResult.SCHEDULED
        } catch (_: SecurityException) {
            ReminderScheduleResult.EXACT_ALARM_PERMISSION_REQUIRED
        } catch (_: RuntimeException) {
            ReminderScheduleResult.SCHEDULING_FAILED
        }
    }

    fun cancel(reminderId: String) = gateway.cancel(reminderId)

    companion object {
        fun forContext(context: Context): ReminderAlarmScheduler {
            val app = context.applicationContext
            return ReminderAlarmScheduler(
                gateway = AndroidReminderAlarmGateway(app),
                notificationPermissionGranted = {
                    Build.VERSION.SDK_INT < 33 ||
                        app.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
                        PackageManager.PERMISSION_GRANTED
                },
                notificationsEnabled = {
                    val manager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                    manager.areNotificationsEnabled()
                }
            )
        }
    }
}

private class AndroidReminderAlarmGateway(private val context: Context) : ReminderAlarmGateway {
    private val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    override fun canScheduleExactAlarms(): Boolean =
        Build.VERSION.SDK_INT < 31 || alarmManager.canScheduleExactAlarms()

    override fun schedule(reminderId: String, triggerAt: Long) {
        val intent = Intent(context, ReminderActionReceiver::class.java).apply {
            action = ACTION_FIRE
            data = Uri.parse("vibesync://reminder/$reminderId/fire")
            putExtra(EXTRA_REMINDER_ID, reminderId)
        }
        val pending = PendingIntent.getBroadcast(
            context, reminderId.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
    }

    override fun cancel(reminderId: String) {
        val intent = Intent(context, ReminderActionReceiver::class.java).apply {
            action = ACTION_FIRE
            data = Uri.parse("vibesync://reminder/$reminderId/fire")
        }
        val pending = PendingIntent.getBroadcast(
            context, reminderId.hashCode(), intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pending != null) {
            alarmManager.cancel(pending)
            pending.cancel()
        }
    }
}

object ReminderSettings {
    fun exactAlarmSettingsIntent(context: Context): Intent =
        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
}

const val ACTION_FIRE = "com.vibesync.android.action.REMINDER_FIRE"
const val ACTION_DONE = "com.vibesync.android.action.REMINDER_DONE"
const val ACTION_SNOOZE = "com.vibesync.android.action.REMINDER_SNOOZE"
private const val EXTRA_REMINDER_ID = "reminder_id"
private const val EXTRA_SNOOZE = "snooze"
private const val CHANNEL_ID = "vibesync_local_reminders"

class ReminderActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val reminderId = intent.getStringExtra(EXTRA_REMINDER_ID) ?: return
        val pending = goAsync()
        Thread {
            try {
                handleAction(context.applicationContext, intent.action, reminderId,
                    intent.getStringExtra(EXTRA_SNOOZE))
            } finally {
                pending.finish()
            }
        }.start()
    }
}

class ReminderSystemReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in setOf(
                Intent.ACTION_BOOT_COMPLETED,
                Intent.ACTION_TIME_CHANGED,
                Intent.ACTION_TIMEZONE_CHANGED,
                AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED
            )
        ) return
        val pending = goAsync()
        Thread {
            try {
                runCatching { rescheduleAfterSystemChange(context.applicationContext) }
            } finally {
                pending.finish()
            }
        }.start()
    }
}

/**
 * Notification side effects are isolated from reminder persistence and scheduling so
 * the Mark Done and snooze command paths can be verified without Android UI automation.
 */
interface ReminderNotificationSink {
    fun post(note: Note, reminder: LocalReminder, persistent: Boolean)
    fun cancel(reminderId: String)
}

class AndroidReminderNotificationSink(
    private val context: Context
) : ReminderNotificationSink {
    override fun post(note: Note, reminder: LocalReminder, persistent: Boolean) {
        postReminderNotification(context, note, reminder, persistent)
    }

    override fun cancel(reminderId: String) {
        notificationManager(context).cancel(notificationId(reminderId))
    }
}

class ReminderActionProcessor(
    private val repository: NotesRepository,
    private val scheduler: ReminderAlarmScheduler,
    private val notifications: ReminderNotificationSink,
    private val nowMillis: () -> Long = System::currentTimeMillis
) {
    fun handle(action: String?, reminderId: String, snooze: String? = null) {
        val pair = findReminder(repository, reminderId) ?: run {
            scheduler.cancel(reminderId)
            notifications.cancel(reminderId)
            return
        }
        val (note, reminder) = pair
        if (!reminder.isActive) return
        if (note.status == NoteStatus.TRASH) {
            scheduler.cancel(reminderId)
            repository.upsertReminder(reminder.copy(isActive = false))
            notifications.cancel(reminderId)
            return
        }

        when (action) {
            ACTION_FIRE -> {
                val notificationReminder = if (reminder.reminderType == ReminderType.PIN) {
                    reminder.copy(rrule = ReminderRules.markPinPosted(reminder.rrule))
                } else reminder
                notifications.post(
                    note, notificationReminder,
                    persistent = reminder.reminderType == ReminderType.PIN
                )
                val next = ReminderRules.nextAfter(reminder.rrule, reminder.triggerAt)
                if (next != null) {
                    val nextRule = ReminderRules.encode(
                        ReminderRules.recurrenceOf(reminder.rrule),
                        next,
                        recurrenceAnchorAt = ReminderRules.anchorAt(reminder.rrule) ?: reminder.triggerAt
                    )
                    val updated = notificationReminder.copy(
                        triggerAt = next,
                        rrule = if (reminder.reminderType == ReminderType.PIN) {
                            ReminderRules.markPinPosted(nextRule)
                        } else nextRule
                    )
                    repository.upsertReminder(updated)
                    scheduler.schedule(updated)
                } else if (reminder.reminderType == ReminderType.PIN) {
                    // Reboot recovery restores the ongoing pin from this marker.
                    repository.upsertReminder(notificationReminder)
                } else {
                    // Keep the delivered one-shot in the existing row, but do not replay it on reboot.
                    repository.upsertReminder(reminder.copy(
                        rrule = ReminderRules.markOneShotFired(reminder.rrule)
                    ))
                }
            }
            ACTION_DONE -> {
                scheduler.cancel(reminderId)
                repository.upsertReminder(reminder.copy(isActive = false))
                notifications.cancel(reminderId)
            }
            ACTION_SNOOZE -> {
                if (reminder.reminderType != ReminderType.ALARM) return
                val choice = runCatching {
                    ReminderSnooze.valueOf(snooze ?: ReminderSnooze.TEN_MINUTES.name)
                }.getOrDefault(ReminderSnooze.TEN_MINUTES)
                val newTime = ReminderRules.snoozeAt(choice, nowMillis())
                val updated = reminder.copy(
                    triggerAt = newTime,
                    rrule = ReminderRules.encode(
                        ReminderRules.recurrenceOf(reminder.rrule),
                        newTime,
                        recurrenceAnchorAt = ReminderRules.anchorAt(reminder.rrule) ?: reminder.triggerAt
                    )
                )
                repository.upsertReminder(updated)
                notifications.cancel(reminderId)
                scheduler.schedule(updated)
            }
        }
    }
}

private fun handleAction(
    context: Context,
    action: String?,
    reminderId: String,
    snooze: String?
) {
    val database = runCatching { AndroidEncryptedDatabase.open(context) }.getOrNull() ?: return
    try {
        val repository = NotesRepository(database) { System.currentTimeMillis() }
        ReminderActionProcessor(
            repository = repository,
            scheduler = ReminderAlarmScheduler.forContext(context),
            notifications = AndroidReminderNotificationSink(context)
        ).handle(action, reminderId, snooze)
    } finally {
        database.close()
    }
}

fun rescheduleAllLocalReminders(context: Context) =
    rescheduleAfterSystemChange(context.applicationContext)

data class ReminderRecoveryItem(
    val note: Note,
    val reminder: LocalReminder,
    val shouldPostPin: Boolean,
    val shouldSchedule: Boolean
)

/** Pure reboot/time-change planner so the recovery rules can be tested without Android alarms. */
object ReminderRecoveryPlan {
    private fun nextFutureOccurrence(rule: String?, afterMillis: Long, nowMillis: Long): Long? {
        var next = ReminderRules.nextAfter(rule, afterMillis)
        var attempts = 0
        while (next != null && next <= nowMillis && attempts < 5_000) {
            next = ReminderRules.nextAfter(rule, next)
            attempts += 1
        }
        return next
    }

    fun build(
        reminders: List<Pair<Note, LocalReminder>>,
        nowMillis: Long
    ): List<ReminderRecoveryItem> = reminders.mapNotNull { (note, source) ->
        if (!source.isActive || note.status == NoteStatus.TRASH) return@mapNotNull null
        if (source.reminderType == ReminderType.ALARM &&
            ReminderRules.isOneShotFired(source.rrule)
        ) return@mapNotNull null

        if (source.triggerAt > nowMillis && source.reminderType == ReminderType.PIN) {
            ReminderRecoveryItem(
                note, source,
                shouldPostPin = ReminderRules.isPinPosted(source.rrule),
                shouldSchedule = true
            )
        } else if (source.triggerAt > nowMillis) {
            ReminderRecoveryItem(note, source, shouldPostPin = false, shouldSchedule = true)
        } else if (source.reminderType == ReminderType.PIN) {
            val next = nextFutureOccurrence(source.rrule, source.triggerAt, nowMillis)
            if (next == null) {
                ReminderRecoveryItem(
                    note,
                    source.copy(rrule = ReminderRules.markPinPosted(source.rrule)),
                    shouldPostPin = true,
                    shouldSchedule = false
                )
            } else {
                val nextRule = ReminderRules.encode(
                    ReminderRules.recurrenceOf(source.rrule),
                    next,
                    recurrenceAnchorAt = ReminderRules.anchorAt(source.rrule) ?: source.triggerAt
                )
                val nextReminder = source.copy(
                    triggerAt = next,
                    rrule = ReminderRules.markPinPosted(nextRule)
                )
                ReminderRecoveryItem(note, nextReminder, shouldPostPin = true, shouldSchedule = true)
            }
        } else {
            val next = nextFutureOccurrence(source.rrule, source.triggerAt, nowMillis)
            val nextReminder = source.copy(
                triggerAt = next ?: (nowMillis + 1_000L),
                rrule = if (next == null) source.rrule
                    else ReminderRules.encode(
                        ReminderRules.recurrenceOf(source.rrule),
                        next,
                        recurrenceAnchorAt = ReminderRules.anchorAt(source.rrule) ?: source.triggerAt
                    )
            )
            ReminderRecoveryItem(note, nextReminder, shouldPostPin = false, shouldSchedule = true)
        }
    }
}

private fun rescheduleAfterSystemChange(context: Context) {
    val database = runCatching { AndroidEncryptedDatabase.open(context) }.getOrNull() ?: return
    try {
        val repository = NotesRepository(database) { System.currentTimeMillis() }
        val scheduler = ReminderAlarmScheduler.forContext(context)
        val now = System.currentTimeMillis()
        val timeZoneChanged = intentTimeZoneWasChanged(context)
        val current = collectActiveLocalReminders(repository).map { (note, reminder) ->
            if (timeZoneChanged &&
                !(reminder.reminderType == ReminderType.ALARM &&
                    ReminderRules.isOneShotFired(reminder.rrule))
            ) {
                val anchor = ReminderRules.reanchorForTimeZoneChange(reminder.rrule, now)
                if (anchor != null) {
                    val adjustedRule = ReminderRules.encode(
                        ReminderRules.recurrenceOf(reminder.rrule),
                        anchor,
                        recurrenceAnchorAt = ReminderRules.anchorAt(reminder.rrule) ?: anchor
                    )
                    val adjusted = reminder.copy(
                        triggerAt = anchor,
                        rrule = if (reminder.reminderType == ReminderType.PIN &&
                            ReminderRules.isPinPosted(reminder.rrule)
                        ) ReminderRules.markPinPosted(adjustedRule) else adjustedRule
                    )
                    repository.upsertReminder(adjusted)
                    note to adjusted
                } else note to reminder
            } else note to reminder
        }

        ReminderRecoveryPlan.build(current, now).forEach { item ->
            if (item.reminder != current.firstOrNull { it.second.id == item.reminder.id }?.second) {
                repository.upsertReminder(item.reminder)
            }
            if (item.shouldPostPin) {
                postReminderNotification(context, item.note, item.reminder, persistent = true)
            }
            if (item.shouldSchedule) scheduler.schedule(item.reminder)
        }
    } finally {
        database.close()
    }
}
private fun intentTimeZoneWasChanged(context: Context): Boolean =
    // The same receiver is used for boot and wall-clock changes. Reanchoring is harmless
    // when no local anchor exists; only reminders carrying X-LOCAL metadata are adjusted.
    context.getSharedPreferences("reminder_system_state", Context.MODE_PRIVATE)
        .getString("tz", null) != TimeZone.getDefault().id.also {
            context.getSharedPreferences("reminder_system_state", Context.MODE_PRIVATE)
                .edit().putString("tz", it).apply()
        }

private fun findReminder(
    repository: NotesRepository,
    reminderId: String
): Pair<Note, LocalReminder>? {
    repository.listNotes().forEach { note ->
        repository.listReminders(note.id).firstOrNull { it.id == reminderId }?.let {
            return note to it
        }
    }
    return null
}


data class ReminderNotificationPresentation(
    val title: String,
    val ongoing: Boolean,
    val actions: List<String>
)

fun reminderNotificationPresentation(
    note: Note,
    reminder: LocalReminder
): ReminderNotificationPresentation {
    val title = if (note.isLocked) currentAndroidUiText("calendar.reminderFallbackTitle") else note.title.ifBlank { currentAndroidUiText("common.untitledNote") }
    val actions = if (reminder.reminderType == ReminderType.PIN) {
        listOf("Mark Done")
    } else {
        listOf("10m", "30m", "1h", "Tomorrow", "Mark Done")
    }
    return ReminderNotificationPresentation(
        title = title,
        ongoing = reminder.reminderType == ReminderType.PIN,
        actions = actions
    )
}

internal fun postReminderNotification(
    context: Context,
    note: Note,
    reminder: LocalReminder,
    persistent: Boolean
) {
    val manager = notificationManager(context)
    createReminderChannel(context, manager)
    if (Build.VERSION.SDK_INT >= 33 &&
        context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
        PackageManager.PERMISSION_GRANTED
    ) return
    if (!manager.areNotificationsEnabled()) return

    // Resolve the app's existing vibesync deep-link activity without coupling
    // shared Android source to the application module's MainActivity class.
    val openIntent = Intent(Intent.ACTION_VIEW).apply {
        data = Uri.parse("vibesync://notes/${note.id}")
        setPackage(context.packageName)
        addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }
    val openPending = PendingIntent.getActivity(
        context, note.id.hashCode(), openIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
    val presentation = reminderNotificationPresentation(note, reminder)
    val message = currentAndroidUiText(if (note.isLocked) "notification.youHaveReminder" else "notification.noteDue")
    val builder = if (Build.VERSION.SDK_INT >= 26) {
        Notification.Builder(context, CHANNEL_ID)
    } else {
        Notification.Builder(context).setPriority(Notification.PRIORITY_MAX)
            .setSound(android.provider.Settings.System.DEFAULT_NOTIFICATION_URI)
            .setVibrate(longArrayOf(0, 400, 250, 400))
    }
    builder.setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
        .setContentTitle(presentation.title)
        .setContentText(message)
        .setContentIntent(openPending)
        .setCategory(Notification.CATEGORY_ALARM)
        .setVisibility(Notification.VISIBILITY_PRIVATE)
        .setOngoing(presentation.ongoing)
        .setAutoCancel(false)

    if (persistent) {
        builder.addAction(notificationAction(context, reminder.id, currentAndroidUiText("notification.markDone"), ACTION_DONE))
    } else {
        ReminderSnooze.entries.forEach { option ->
            builder.addAction(
                notificationAction(
                    context, reminder.id, currentAndroidUiText("reminder.snooze.${option.name.lowercase()}"), ACTION_SNOOZE,
                    option.name
                )
            )
        }
        builder.addAction(notificationAction(context, reminder.id, currentAndroidUiText("notification.markDone"), ACTION_DONE))
    }
    runCatching { manager.notify(notificationId(reminder.id), builder.build()) }
}

private fun notificationAction(
    context: Context,
    reminderId: String,
    label: String,
    action: String,
    snooze: String? = null
): Notification.Action {
    val intent = Intent(context, ReminderActionReceiver::class.java).apply {
        this.action = action
        data = Uri.parse("vibesync://reminder/$reminderId/$action/${snooze.orEmpty()}")
        putExtra(EXTRA_REMINDER_ID, reminderId)
        if (snooze != null) putExtra(EXTRA_SNOOZE, snooze)
    }
    val pending = PendingIntent.getBroadcast(
        context,
        (reminderId + action + snooze.orEmpty()).hashCode(),
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
    return Notification.Action.Builder(
        Icon.createWithResource(context, android.R.drawable.ic_lock_idle_alarm),
        label,
        pending
    ).build()
}

private fun createReminderChannel(context: Context, manager: NotificationManager) {
    if (Build.VERSION.SDK_INT < 26) return
    if (manager.getNotificationChannel(CHANNEL_ID) != null) return
    val channel = NotificationChannel(
        CHANNEL_ID, currentAndroidUiText("notification.channelName"), NotificationManager.IMPORTANCE_HIGH
    ).apply {
        description = currentAndroidUiText("notification.channelDescription")
        enableVibration(true)
        vibrationPattern = longArrayOf(0, 400, 250, 400)
        setSound(
            android.provider.Settings.System.DEFAULT_NOTIFICATION_URI,
            android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_ALARM)
                .build()
        )
        lockscreenVisibility = Notification.VISIBILITY_PRIVATE
    }
    manager.createNotificationChannel(channel)
}

private fun notificationManager(context: Context) =
    context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

internal fun notificationId(reminderId: String): Int = reminderId.hashCode()

/** Exposed for Android tests and UI summaries without adding a second persistence store. */
fun collectActiveLocalReminders(repository: NotesRepository): List<Pair<Note, LocalReminder>> =
    repository.listNotes().flatMap { note ->
        repository.listReminders(note.id).filter { it.isActive }.map { note to it }
    }
