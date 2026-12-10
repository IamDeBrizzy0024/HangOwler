package com.hangowler.nativebeta

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/**
 * Keeps an accepted or outgoing call in a foreground execution state while the UI is backgrounded.
 * The WebRTC engine remains owned by the app runtime; this service supplies Android's required
 * microphone/camera foreground-service declaration and an ongoing return-to-call notification.
 */
class NativeCallForegroundService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val callId = intent?.getStringExtra(EXTRA_CALL_ID).orEmpty()
        val peerName = intent?.getStringExtra(EXTRA_PEER_NAME).orEmpty().ifBlank { "HangOwler call" }
        val video = intent?.getBooleanExtra(EXTRA_VIDEO, false) == true
        ensureChannel()

        val returnIntent = Intent(this, MainActivity::class.java).apply {
            setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(HangOwlerMessagingService.EXTRA_CALL_ID, callId)
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            callId.hashCode(),
            returnIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.sym_call_outgoing)
            .setContentTitle(peerName)
            .setContentText(if (video) "Video call in progress" else "Audio call in progress")
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(pendingIntent)
            .build()

        val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or
                (if (video) ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA else 0)
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, serviceType)
        return START_NOT_STICKY
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Ongoing calls",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }
    }

    companion object {
        private const val CHANNEL_ID = "hangowler_active_calls"
        private const val NOTIFICATION_ID = 8601
        private const val EXTRA_CALL_ID = "com.hangowler.nativebeta.extra.ACTIVE_CALL_ID"
        private const val EXTRA_PEER_NAME = "com.hangowler.nativebeta.extra.ACTIVE_CALL_PEER"
        private const val EXTRA_VIDEO = "com.hangowler.nativebeta.extra.ACTIVE_CALL_VIDEO"

        private const val TAG = "HangOwlerCallService"

        fun start(context: Context, callId: String, peerName: String, video: Boolean): Boolean {
            val intent = Intent(context, NativeCallForegroundService::class.java).apply {
                putExtra(EXTRA_CALL_ID, callId)
                putExtra(EXTRA_PEER_NAME, peerName)
                putExtra(EXTRA_VIDEO, video)
            }
            return try {
                ContextCompat.startForegroundService(context, intent)
                true
            } catch (failure: Exception) {
                Log.e(TAG, "Android refused to start the active-call foreground service.", failure)
                false
            }
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, NativeCallForegroundService::class.java)) }
                .onFailure { Log.w(TAG, "Could not stop the active-call foreground service.", it) }
        }
    }
}
