package com.hangowler.nativebeta

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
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
        when (val result = OrionUpdateEngine.check(applicationContext)) {
            is OrionCheck.Available -> {
                val prefs = applicationContext.getSharedPreferences(
                    "hangowler_notification_preferences", Context.MODE_PRIVATE
                )
                if (!prefs.getBoolean("update_remind_later", false)) {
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
        Result.retry()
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
            .setConstraints(constraints).build()
        val launch = OneTimeWorkRequestBuilder<OrionUpdateCheckWorker>()
            .setConstraints(constraints).build()
        val manager = WorkManager.getInstance(context.applicationContext)
        manager.enqueueUniquePeriodicWork(PERIODIC_WORK, ExistingPeriodicWorkPolicy.UPDATE, periodic)
        manager.enqueueUniqueWork(LAUNCH_WORK, ExistingWorkPolicy.REPLACE, launch)
    }
}
