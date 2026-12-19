package com.vibesync.android.navigation

import android.icu.util.ChineseCalendar
import android.icu.util.TimeZone as IcuTimeZone
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import com.vibesync.shared.LanguageCatalog
import com.vibesync.shared.StringCatalog

enum class ReminderRecurrence(val label: String) {
    NONE(StringCatalog.text("reminder.recurrence.none", LanguageCatalog.DEFAULT_LANGUAGE_TAG)),
    DAILY(StringCatalog.text("reminder.recurrence.daily", LanguageCatalog.DEFAULT_LANGUAGE_TAG)),
    WEEKDAYS(StringCatalog.text("reminder.recurrence.weekdays", LanguageCatalog.DEFAULT_LANGUAGE_TAG)),
    WEEKLY(StringCatalog.text("reminder.recurrence.weekly", LanguageCatalog.DEFAULT_LANGUAGE_TAG)),
    MONTHLY(StringCatalog.text("reminder.recurrence.monthly", LanguageCatalog.DEFAULT_LANGUAGE_TAG)),
    YEARLY(StringCatalog.text("reminder.recurrence.yearly", LanguageCatalog.DEFAULT_LANGUAGE_TAG)),
    LUNAR(StringCatalog.text("reminder.recurrence.lunar", LanguageCatalog.DEFAULT_LANGUAGE_TAG))
}

enum class ReminderPreset(val label: String) {
    LATER_TODAY(StringCatalog.text("reminder.preset.later_today", LanguageCatalog.DEFAULT_LANGUAGE_TAG)),
    TOMORROW_MORNING(StringCatalog.text("reminder.preset.tomorrow_morning", LanguageCatalog.DEFAULT_LANGUAGE_TAG)),
    NEXT_WEEK(StringCatalog.text("reminder.preset.next_week", LanguageCatalog.DEFAULT_LANGUAGE_TAG)),
    CUSTOM(StringCatalog.text("reminder.preset.custom", LanguageCatalog.DEFAULT_LANGUAGE_TAG))
}

enum class ReminderSnooze(val label: String, val minutes: Int?) {
    TEN_MINUTES(StringCatalog.text("reminder.snooze.ten_minutes", LanguageCatalog.DEFAULT_LANGUAGE_TAG), 10),
    THIRTY_MINUTES(StringCatalog.text("reminder.snooze.thirty_minutes", LanguageCatalog.DEFAULT_LANGUAGE_TAG), 30),
    ONE_HOUR(StringCatalog.text("reminder.snooze.one_hour", LanguageCatalog.DEFAULT_LANGUAGE_TAG), 60),
    TOMORROW(StringCatalog.text("reminder.snooze.tomorrow", LanguageCatalog.DEFAULT_LANGUAGE_TAG), null)
}

object ReminderRules {
    private const val LOCAL_ANCHOR_KEY = "X-LOCAL"
    private const val TIME_ZONE_KEY = "X-TZID"

    fun encode(
        recurrence: ReminderRecurrence,
        triggerAt: Long,
        timeZone: TimeZone = TimeZone.getDefault(),
        recurrenceAnchorAt: Long = triggerAt
    ): String {
        val frequency = when (recurrence) {
            ReminderRecurrence.NONE -> "FREQ=NONE"
            ReminderRecurrence.DAILY -> "FREQ=DAILY"
            ReminderRecurrence.WEEKDAYS -> "FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR"
            ReminderRecurrence.WEEKLY -> "FREQ=WEEKLY"
            ReminderRecurrence.MONTHLY -> "FREQ=MONTHLY"
            ReminderRecurrence.YEARLY -> "FREQ=YEARLY"
            ReminderRecurrence.LUNAR -> "FREQ=YEARLY;X-CALENDAR=CHINESE-LUNISOLAR"
        }
        val anchor = SimpleDateFormat("yyyyMMdd'T'HHmm", Locale.US).apply {
            this.timeZone = timeZone
        }.format(recurrenceAnchorAt)
        return "$frequency;$LOCAL_ANCHOR_KEY=$anchor;$TIME_ZONE_KEY=${timeZone.id}"
    }

    fun recurrenceOf(rule: String?): ReminderRecurrence {
        val value = rule.orEmpty().uppercase(Locale.ROOT)
        return when {
            "X-CALENDAR=CHINESE-LUNISOLAR" in value -> ReminderRecurrence.LUNAR
            "FREQ=DAILY" in value -> ReminderRecurrence.DAILY
            "BYDAY=MO,TU,WE,TH,FR" in value -> ReminderRecurrence.WEEKDAYS
            "FREQ=WEEKLY" in value -> ReminderRecurrence.WEEKLY
            "FREQ=MONTHLY" in value -> ReminderRecurrence.MONTHLY
            "FREQ=YEARLY" in value -> ReminderRecurrence.YEARLY
            else -> ReminderRecurrence.NONE
        }
    }

    /** Advances calendar fields rather than adding fixed milliseconds, preserving local wall time over DST. */
    private fun localAnchorCalendar(
        rule: String?,
        timeZone: TimeZone
    ): Calendar? {
        val anchor = rule.orEmpty().split(';')
            .firstOrNull { it.startsWith("$LOCAL_ANCHOR_KEY=") }
            ?.substringAfter('=')
            ?: return null
        val parsed = runCatching {
            SimpleDateFormat("yyyyMMdd'T'HHmm", Locale.US).apply {
                this.timeZone = timeZone
                isLenient = false
            }.parse(anchor)?.time
        }.getOrNull() ?: return null
        return Calendar.getInstance(timeZone).apply { timeInMillis = parsed }
    }

    /** Original wall-clock anchor, interpreted in the current device timezone. */
    fun anchorAt(
        rule: String?,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long? = localAnchorCalendar(rule, timeZone)?.timeInMillis

    private fun Calendar.applyAnchorTime(anchor: Calendar?) {
        if (anchor == null) return
        set(Calendar.HOUR_OF_DAY, anchor.get(Calendar.HOUR_OF_DAY))
        set(Calendar.MINUTE, anchor.get(Calendar.MINUTE))
        set(Calendar.SECOND, anchor.get(Calendar.SECOND))
        set(Calendar.MILLISECOND, anchor.get(Calendar.MILLISECOND))
    }

    /**
     * Advances calendar fields while retaining the original local time and month/day anchor.
     * This avoids DST drift and prevents Jan-31 / Feb-29 recurrences from drifting permanently
     * to the clamped February date.
     */
    fun nextAfter(
        rule: String?,
        afterMillis: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long? {
        val recurrence = recurrenceOf(rule)
        if (recurrence == ReminderRecurrence.NONE) return null
        val anchor = localAnchorCalendar(rule, timeZone)
        var cursor = anchor?.timeInMillis ?: afterMillis
        if (cursor > afterMillis) return cursor
        val anchorDay = anchor?.get(Calendar.DAY_OF_MONTH)
            ?: Calendar.getInstance(timeZone).apply { timeInMillis = afterMillis }
                .get(Calendar.DAY_OF_MONTH)
        val anchorMonth = anchor?.get(Calendar.MONTH)
            ?: Calendar.getInstance(timeZone).apply { timeInMillis = afterMillis }
                .get(Calendar.MONTH)

        // Walk from the original occurrence, rather than the snoozed triggerAt. This keeps
        // weekly weekdays and monthly/yearly dates stable after snoozing or delayed delivery.
        repeat(100_000) {
            val next = when (recurrence) {
                ReminderRecurrence.NONE -> return null
                ReminderRecurrence.DAILY -> Calendar.getInstance(timeZone).apply {
                    timeInMillis = cursor
                    add(Calendar.DAY_OF_MONTH, 1)
                    applyAnchorTime(anchor)
                }.timeInMillis
                ReminderRecurrence.WEEKDAYS -> Calendar.getInstance(timeZone).apply {
                    timeInMillis = cursor
                    do {
                        add(Calendar.DAY_OF_MONTH, 1)
                    } while (get(Calendar.DAY_OF_WEEK) == Calendar.SATURDAY ||
                        get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY)
                    applyAnchorTime(anchor)
                }.timeInMillis
                ReminderRecurrence.WEEKLY -> Calendar.getInstance(timeZone).apply {
                    timeInMillis = cursor
                    add(Calendar.WEEK_OF_YEAR, 1)
                    applyAnchorTime(anchor)
                }.timeInMillis
                ReminderRecurrence.MONTHLY -> Calendar.getInstance(timeZone).apply {
                    timeInMillis = cursor
                    set(Calendar.DAY_OF_MONTH, 1)
                    add(Calendar.MONTH, 1)
                    set(Calendar.DAY_OF_MONTH, anchorDay.coerceAtMost(getActualMaximum(Calendar.DAY_OF_MONTH)))
                    applyAnchorTime(anchor)
                }.timeInMillis
                ReminderRecurrence.YEARLY -> Calendar.getInstance(timeZone).apply {
                    timeInMillis = cursor
                    add(Calendar.YEAR, 1)
                    set(Calendar.MONTH, anchorMonth)
                    set(Calendar.DAY_OF_MONTH, 1)
                    set(Calendar.DAY_OF_MONTH, anchorDay.coerceAtMost(getActualMaximum(Calendar.DAY_OF_MONTH)))
                    applyAnchorTime(anchor)
                }.timeInMillis
                ReminderRecurrence.LUNAR -> ChineseCalendar(
                    IcuTimeZone.getTimeZone(timeZone.id),
                    Locale.CHINA
                ).apply {
                    timeInMillis = cursor
                    add(android.icu.util.Calendar.YEAR, 1)
                    if (anchor != null) {
                        set(android.icu.util.Calendar.HOUR_OF_DAY, anchor.get(Calendar.HOUR_OF_DAY))
                        set(android.icu.util.Calendar.MINUTE, anchor.get(Calendar.MINUTE))
                        set(android.icu.util.Calendar.SECOND, anchor.get(Calendar.SECOND))
                        set(android.icu.util.Calendar.MILLISECOND, anchor.get(Calendar.MILLISECOND))
                    }
                }.timeInMillis
            }
            if (next > afterMillis) return next
            cursor = next
        }
        return null
    }

    fun presetAt(
        preset: ReminderPreset,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long {
        val calendar = Calendar.getInstance(timeZone).apply { timeInMillis = nowMillis }
        when (preset) {
            ReminderPreset.LATER_TODAY -> {
                calendar.set(Calendar.HOUR_OF_DAY, 18)
                calendar.set(Calendar.MINUTE, 0)
                calendar.set(Calendar.SECOND, 0)
                calendar.set(Calendar.MILLISECOND, 0)
                if (calendar.timeInMillis <= nowMillis) {
                    calendar.timeInMillis = nowMillis
                    calendar.add(Calendar.MINUTE, 30)
                }
            }
            ReminderPreset.TOMORROW_MORNING -> {
                calendar.add(Calendar.DAY_OF_MONTH, 1)
                calendar.set(Calendar.HOUR_OF_DAY, 9)
                calendar.set(Calendar.MINUTE, 0)
                calendar.set(Calendar.SECOND, 0)
                calendar.set(Calendar.MILLISECOND, 0)
            }
            ReminderPreset.NEXT_WEEK -> {
                val weekday = calendar.get(Calendar.DAY_OF_WEEK)
                val daysUntilMonday = (Calendar.MONDAY - weekday + 7) % 7
                calendar.add(Calendar.DAY_OF_MONTH, if (daysUntilMonday == 0) 7 else daysUntilMonday)
                calendar.set(Calendar.HOUR_OF_DAY, 9)
                calendar.set(Calendar.MINUTE, 0)
                calendar.set(Calendar.SECOND, 0)
                calendar.set(Calendar.MILLISECOND, 0)
            }
            ReminderPreset.CUSTOM -> Unit
        }
        return calendar.timeInMillis
    }

    fun snoozeAt(
        option: ReminderSnooze,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long = Calendar.getInstance(timeZone).run {
        timeInMillis = nowMillis
        val minutes = option.minutes
        if (minutes != null) {
            add(Calendar.MINUTE, minutes)
        } else {
            add(Calendar.DAY_OF_MONTH, 1)
        }
        timeInMillis
    }

    /** Rebuilds an epoch timestamp from the stored local anchor after a device timezone change. */
    fun reanchorForTimeZoneChange(
        rule: String?,
        nowMillis: Long,
        newTimeZone: TimeZone = TimeZone.getDefault()
    ): Long? {
        val parsed = anchorAt(rule, newTimeZone) ?: return null
        if (parsed > nowMillis) return parsed
        return nextAfter(rule, nowMillis, newTimeZone)
    }

    fun localAnchor(
        triggerAt: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): String = SimpleDateFormat("yyyyMMdd'T'HHmm", Locale.US).apply {
        this.timeZone = timeZone
    }.format(triggerAt)

    fun markOneShotFired(rule: String?): String {
        val value = rule.orEmpty().split(';').filterNot { it == "X-FIRED=1" }
        return (value + "X-FIRED=1").joinToString(";")
    }

    fun isOneShotFired(rule: String?): Boolean =
        rule.orEmpty().split(';').any { it == "X-FIRED=1" }

    fun markPinPosted(rule: String?): String {
        val values = rule.orEmpty().split(';').filter { it.isNotBlank() && it != "X-PIN-POSTED=1" }
        return (values + "X-PIN-POSTED=1").joinToString(";")
    }

    fun isPinPosted(rule: String?): Boolean =
        rule.orEmpty().split(';').any { it == "X-PIN-POSTED=1" }
}
