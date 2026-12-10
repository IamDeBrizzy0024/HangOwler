package com.hangowler.nativebeta

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * Native FCM receiver for NativeBeta 2.0.
 *
 * The Worker sends data notifications; this service owns Android channel creation,
 * foreground notification display, and safe token refresh registration. The app's
 * authenticated startup also registers the current token, covering tokens refreshed
 * while the user was signed out.
 */
class HangOwlerMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        super.onNewToken(token)
        if (token.isBlank()) return
        // Do not attempt an unauthenticated registration. HangOwlerNativeApp registers
        // the latest FCM token as soon as an authenticated session is restored.
        val api = HangOwlerApi(applicationContext)
        if (!api.sessionCookieHeader().isNullOrBlank()) {
            Thread {
                runCatching { kotlinx.coroutines.runBlocking { api.registerFcmToken(token) } }
                    .onFailure { android.util.Log.w(TAG, "FCM token refresh registration failed.", it) }
            }.start()
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val data = message.data
        val title = data["title"]
            ?: message.notification?.title
            ?: getString(R.string.app_name)
        val body = data["body"]
            ?: message.notification?.body
            ?: return
        val conversationId = data["conversationId"].orEmpty()
        val messageId = data["messageId"].orEmpty()
        showNotification(title, body, conversationId, messageId)
    }

    private fun showNotification(title: String, body: String, conversationId: String, messageId: String) {
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "HangOwler messages",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "New messages and conversation activity"
                    enableVibration(true)
                }
            )
        }

        val launch = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            if (conversationId.isNotBlank()) putExtra(EXTRA_CONVERSATION_ID, conversationId)
            if (messageId.isNotBlank()) putExtra(EXTRA_MESSAGE_ID, messageId)
        }
        val pending = PendingIntent.getActivity(
            this,
            (conversationId + messageId).hashCode(),
            launch,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle(title.take(80))
            .setContentText(body.take(240))
            .setStyle(NotificationCompat.BigTextStyle().bigText(body.take(1000)))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .build()
        val id = (conversationId + messageId).hashCode().let { if (it == 0) 1 else it }
        runCatching { NotificationManagerCompat.from(this).notify(id, notification) }
            .onFailure { android.util.Log.w(TAG, "Unable to display incoming message notification.", it) }
    }

    companion object {
        const val EXTRA_CONVERSATION_ID = "hangowler.conversation_id"
        const val EXTRA_MESSAGE_ID = "hangowler.message_id"
        private const val CHANNEL_ID = "hangowler_messages"
        private const val TAG = "HangOwlerPush"
    }
}
