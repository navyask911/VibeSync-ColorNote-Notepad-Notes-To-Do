package com.vibesync.shared.backup

import android.content.Context
import com.vibesync.android.monetization.PremiumFeatureAccess
import android.net.Uri
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.Worker
import androidx.work.WorkerParameters
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/**
 * Only built-in Android on-device document providers are accepted. This is a second
 * guard after EXTRA_LOCAL_ONLY so a cloud-backed DocumentsProvider cannot initiate
 * remote downloads or uploads through a SAF URI.
 */
object DeviceLocalStoragePolicy {
    private val allowedAuthorities = setOf(
        "com.android.externalstorage.documents",
        "com.android.providers.downloads.documents",
        "com.android.providers.media.documents"
    )

    fun requireDeviceLocal(uri: Uri) {
        require(uri.scheme == "content" && uri.authority in allowedAuthorities) {
            "Choose a folder or file on this device or an SD card. Cloud and remote storage providers are not supported."
        }
    }
}

enum class ScheduledBackupFrequency(val intervalDays: Long) {
    DAILY(1L),
    WEEKLY(7L)
}

/**
 * PREMIUM CAPABILITY (entitlement enforcement intentionally deferred to Phase 4 Step 2):
 * WorkManager schedules a local due event, not a credential-bearing silent export.
 * Since the backup password and derived key may never be persisted, a periodic worker
 * cannot safely create a password-encrypted archive without the user present. The worker
 * records the due time only; the app asks the user for the password and writes into the
 * chosen SAF directory on the next foreground visit.
 */
object ScheduledLocalBackup {
    const val UNIQUE_WORK_NAME = "vibesync-local-backup-due"
    private const val PREFS = "vibesync.local.backup.schedule"
    private const val KEY_DESTINATION = "destination_tree_uri"
    private const val KEY_FREQUENCY = "frequency"
    private const val KEY_DUE_AT = "backup_due_at"
    private const val KEY_COMPLETED_AT = "backup_completed_at"

    fun schedule(
        context: Context,
        destination: Uri,
        frequency: ScheduledBackupFrequency,
        isPremium: Boolean
    ) {
        require(PremiumFeatureAccess.canScheduleBackups(isPremium)) {
            "Automated scheduled local backups require VibeSync Premium."
        }
        DeviceLocalStoragePolicy.requireDeviceLocal(destination)
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        check(prefs.edit()
            .putString(KEY_DESTINATION, destination.toString())
            .putString(KEY_FREQUENCY, frequency.name)
            .remove(KEY_DUE_AT)
            .commit()) { "Unable to save local backup schedule metadata." }

        val request = PeriodicWorkRequestBuilder<BackupDueWorker>(
            frequency.intervalDays, TimeUnit.DAYS
        ).setInputData(
            androidx.work.workDataOf(KEY_DESTINATION to destination.toString(), KEY_FREQUENCY to frequency.name)
        ).build()

        WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
            UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.REPLACE,
            request
        )
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UNIQUE_WORK_NAME)
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    fun destination(context: Context): Uri? =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_DESTINATION, null)?.let(Uri::parse)

    fun frequency(context: Context): ScheduledBackupFrequency? =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_FREQUENCY, null)?.let { runCatching { ScheduledBackupFrequency.valueOf(it) }.getOrNull() }

    fun backupDueAt(context: Context): Long =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getLong(KEY_DUE_AT, 0L)

    fun markCompleted(context: Context) {
        val now = System.currentTimeMillis()
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().remove(KEY_DUE_AT).putLong(KEY_COMPLETED_AT, now).commit()
    }

    internal fun markDue(context: Context, destinationUri: String?) {
        if (destinationUri.isNullOrBlank()) return
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putLong(KEY_DUE_AT, System.currentTimeMillis()).commit()
    }

    internal const val INPUT_DESTINATION = KEY_DESTINATION
}

class BackupDueWorker(context: Context, parameters: WorkerParameters) : Worker(context, parameters) {
    override fun doWork(): Result {
        ScheduledLocalBackup.markDue(
            applicationContext,
            inputData.getString(ScheduledLocalBackup.INPUT_DESTINATION)
        )
        return Result.success()
    }
}
