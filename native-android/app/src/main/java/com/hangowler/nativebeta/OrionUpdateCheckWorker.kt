package com.hangowler.nativebeta

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

/** Checks the NativeBeta-only Orion feed while the app is closed or backgrounded. */
class OrionUpdateCheckWorker(context: Context, parameters: WorkerParameters) :
    CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = try {
        if (!OrionPrefs.autoCheck(applicationContext)) {
            clearUpdateNotification()
        } else when (val result = OrionUpdateEngine.check(applicationContext)) {
            is OrionCheck.Available -> {
                if (OrionPrefs.shouldNotify(applicationContext, result.release)) {
                    showUpdateNotification(result.release)
                } else {
                    clearUpdateNotification()
                }
            }
            OrionCheck.Current, OrionCheck.NotPublished -> clearUpdateNotification()
        }
        Result.success()
    } catch (cancelled: CancellationException) {
        // WorkManager cancellation is a lifecycle signal, not a transient network failure.
        throw cancelled
    } catch (error: Exception) {
        android.util.Log.w("HangOwlerOrion", "Background update check failed; WorkManager will retry.", error)
        // Stop hammering the feed: the next periodic run will try again in 12 hours.
        if (runAttemptCount >= 4) Result.success() else Result.retry()
    }

    private fun clearUpdateNotification() {
        runCatching { NotificationManagerCompat.from(applicationContext).cancel(NOTIFICATION_ID) }
            .onFailure { android.util.Log.w("HangOwlerOrion", "Could not clear stale update notification.", it) }
    }

    private fun showUpdateNotification(release: OrionRelease) {
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "HangOwler updates", NotificationManager.IMPORTANCE_DEFAULT)
                    .apply { description = "New NativeBeta releases and security updates" }
            )
        }
        val launch = applicationContext.packageManager.getLaunchIntentForPackage(applicationContext.packageName) ?: return
        launch.addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP)
        launch.putExtra(EXTRA_OPEN_UPDATE_CENTER, true)
        val pending = PendingIntent.getActivity(
            applicationContext, NOTIFICATION_ID, launch,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val details = release.releaseNotes.take(220).ifBlank { "A newer version of HangOwler is ready to install." }
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("HangOwler ${release.versionName} is available")
            .setContentText(details)
            .setStyle(NotificationCompat.BigTextStyle().bigText(details))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        runCatching { NotificationManagerCompat.from(applicationContext).notify(NOTIFICATION_ID, notification) }
            .onFailure { android.util.Log.w("HangOwlerOrion", "Could not show update notification.", it) }
    }

    companion object {
        const val EXTRA_OPEN_UPDATE_CENTER = "com.hangowler.nativebeta.OPEN_UPDATE_CENTER"
        private const val CHANNEL_ID = "hangowler_orion_updates"
        private const val NOTIFICATION_ID = 24020
    }
}

object OrionUpdateScheduler {
    private const val PERIODIC_WORK = "hangowler_orion_periodic_check"
    private const val LAUNCH_WORK = "hangowler_orion_launch_check"

    fun schedule(context: Context) {
        val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        val periodic = PeriodicWorkRequestBuilder<OrionUpdateCheckWorker>(12, TimeUnit.HOURS)
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES).build()
        val launch = OneTimeWorkRequestBuilder<OrionUpdateCheckWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES).build()
        val manager = WorkManager.getInstance(context.applicationContext)
        manager.enqueueUniquePeriodicWork(PERIODIC_WORK, ExistingPeriodicWorkPolicy.UPDATE, periodic)
        manager.enqueueUniqueWork(LAUNCH_WORK, ExistingWorkPolicy.REPLACE, launch)
    }
}

/** Device-local update preferences shared by the worker, the launch prompt and the Update Center. */
object OrionPrefs {
    private const val FILE = "hangowler_notification_preferences"
    private const val AUTO_CHECK = "update_auto_check"
    private const val SNOOZED_VERSION = "update_snoozed_version"
    private const val SNOOZED_UNTIL = "update_snoozed_until"
    private const val LEGACY_REMIND_LATER = "update_remind_later"

    fun of(context: Context) = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** The old boolean silenced every future release forever; drop it so nobody stays stuck. */
    fun migrateLegacy(context: Context) {
        val prefs = of(context)
        if (prefs.contains(LEGACY_REMIND_LATER)) prefs.edit().remove(LEGACY_REMIND_LATER).apply()
    }

    fun autoCheck(context: Context): Boolean = of(context).getBoolean(AUTO_CHECK, true)
    fun setAutoCheck(context: Context, enabled: Boolean) { of(context).edit().putBoolean(AUTO_CHECK, enabled).apply() }

    fun shouldNotify(context: Context, release: OrionRelease): Boolean {
        val prefs = of(context)
        return OrionPolicy.shouldNotify(
            prefs.getInt(SNOOZED_VERSION, 0), prefs.getLong(SNOOZED_UNTIL, 0L), release, System.currentTimeMillis()
        )
    }

    fun snooze(context: Context, release: OrionRelease) {
        of(context).edit()
            .putInt(SNOOZED_VERSION, release.versionCode)
            .putLong(SNOOZED_UNTIL, System.currentTimeMillis() + OrionPolicy.SNOOZE_MILLIS)
            .apply()
    }
}
