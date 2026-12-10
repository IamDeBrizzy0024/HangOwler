package com.hangowler.nativebeta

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
            ?: "HangOwler"
        val body = data["body"]
            ?: message.notification?.body
            ?: return
        val conversationId = data["conversationId"].orEmpty()
        val messageId = data["messageId"].orEmpty()
        showNotification(title, body, conversationId, messageId, data["isGroup"] == "true" || data["kind"] == "group")
    }

    private fun showNotification(title: String, body: String, conversationId: String, messageId: String, isGroup: Boolean) {
        val prefs = HangOwlerNotifications.prefs(this)
        // Respect the person's Settings: private-chat and group alerts can be switched off.
        if (!prefs.getBoolean(if (isGroup) "groups" else "messages", true)) return
        val language = AppLanguage.fromCode(
            getSharedPreferences("hangowler_preferences", MODE_PRIVATE).getString("app_language", "en") ?: "en"
        )
        val showPreview = prefs.getBoolean("previews", true)
        val shownBody = if (showPreview) body else appText("New message", language)
        val channelId = HangOwlerNotifications.messageChannelId(this)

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
        val builder = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle(title.take(80))
            .setContentText(shownBody.take(240))
            .setStyle(NotificationCompat.BigTextStyle().bigText(shownBody.take(1000)))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            // Before Android 8 there are no channels, so apply sound and vibration per notification.
            HangOwlerNotifications.notificationSoundUri(this)?.let { builder.setSound(it) }
            if (HangOwlerNotifications.vibrationEnabled(this)) builder.setVibrate(longArrayOf(0, 250, 120, 250))
        }
        val notification = builder.build()
        val id = (conversationId + messageId).hashCode().let { if (it == 0) 1 else it }
        runCatching { NotificationManagerCompat.from(this).notify(id, notification) }
            .onFailure { android.util.Log.w(TAG, "Unable to display incoming message notification.", it) }
    }

    companion object {
        const val EXTRA_CONVERSATION_ID = "hangowler.conversation_id"
        const val EXTRA_MESSAGE_ID = "hangowler.message_id"
        private const val TAG = "HangOwlerPush"
    }
}
