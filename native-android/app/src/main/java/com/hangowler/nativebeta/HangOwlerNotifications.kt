package com.hangowler.nativebeta

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.SharedPreferences
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build

/**
 * Single source of truth for notification preferences, the HangOwler owl-hoot sounds and the
 * Android notification channels that carry them.
 *
 * Android freezes a channel's sound and vibration after creation, so each combination of
 * (sound choice, vibration) gets its own channel id. The id is derived from the saved Settings
 * preferences every time a notification is posted, which makes Settings changes take effect
 * immediately without asking the person to edit channel settings by hand.
 */
object HangOwlerNotifications {
    const val PREFS = "hangowler_notification_preferences"
    const val SOUND_OWL = "owl"
    const val SOUND_SYSTEM = "system"
    const val SOUND_MUTE = "mute"
    private const val LEGACY_CHANNEL_ID = "hangowler_messages"

    fun prefs(context: Context): SharedPreferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun rememberFcmToken(context: Context, token: String) {
        if (token.isNotBlank()) prefs(context).edit().putString("fcm_token", token).apply()
    }

    fun savedFcmToken(context: Context): String? = prefs(context).getString("fcm_token", null)

    fun clearFcmToken(context: Context) {
        prefs(context).edit().remove("fcm_token").apply()
    }

    /** Effective message sound mode; independent from incoming-call ringtone. */
    fun soundMode(context: Context): String {
        val p = prefs(context)
        if (!p.getBoolean("sound", true)) return SOUND_MUTE
        return when (p.getString("sound_choice", SOUND_OWL)) {
            SOUND_SYSTEM -> SOUND_SYSTEM
            else -> SOUND_OWL
        }
    }

    /** Incoming-call ringtone; message notification sound settings do not affect this. */
    fun callSoundMode(context: Context): String {
        val p = prefs(context)
        // Preserve the previous shared sound choice for existing installs, then keep
        // message and call sounds independent after the user changes the ringtone.
        val saved = p.getString("call_sound_choice", null)
        val selected = saved
            ?: if (!p.getBoolean("sound", true)) SOUND_MUTE else p.getString("sound_choice", SOUND_OWL)
        if (saved == null) p.edit().putString("call_sound_choice", selected).apply()
        return when (selected) {
            SOUND_SYSTEM -> SOUND_SYSTEM
            SOUND_MUTE -> SOUND_MUTE
            else -> SOUND_OWL
        }
    }

    fun vibrationEnabled(context: Context): Boolean = prefs(context).getBoolean("vibration", true)

    fun owlNotificationUri(context: Context): Uri =
        Uri.parse("android.resource://${context.packageName}/${R.raw.owl_hoot}")

    fun owlRingUri(context: Context): Uri =
        Uri.parse("android.resource://${context.packageName}/${R.raw.owl_hoot_ring}")

    /** Sound URI for a notification in the current mode, or null when muted. */
    fun notificationSoundUri(context: Context): Uri? = when (soundMode(context)) {
        SOUND_OWL -> owlNotificationUri(context)
        SOUND_SYSTEM -> RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        else -> null
    }

    fun inChatSoundEnabled(context: Context): Boolean = prefs(context).getBoolean("in_chat_sound", true)

    fun playInChatSound(context: Context) {
        if (!inChatSoundEnabled(context)) return
        playSound(context, owlNotificationUri(context))
    }

    fun playSoundPreview(context: Context, mode: String) {
        val uri = if (mode == SOUND_SYSTEM) RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION) else owlNotificationUri(context)
        playSound(context, uri)
    }

    private fun playSound(context: Context, uri: Uri?) {
        if (uri == null) return
        runCatching {
            MediaPlayer.create(context.applicationContext, uri)?.apply {
                setOnCompletionListener { player -> player.release() }
                setOnErrorListener { player, _, _ -> player.release(); true }
                start()
            }
        }
    }

    /** Creates (if needed) and returns the message channel matching the saved preferences. */
    fun messageChannelId(context: Context): String {
        val mode = soundMode(context)
        val vibrate = vibrationEnabled(context)
        val id = "hangowler_messages_${mode}_${if (vibrate) "vib" else "novib"}"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            runCatching { manager.deleteNotificationChannel(LEGACY_CHANNEL_ID) }
            if (manager.getNotificationChannel(id) == null) {
                val name = when (mode) {
                    SOUND_OWL -> "HangOwler messages (owl hoot)"
                    SOUND_SYSTEM -> "HangOwler messages (system sound)"
                    else -> "HangOwler messages (silent)"
                }
                val channel = NotificationChannel(id, name, NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "New messages and conversation activity"
                    enableVibration(vibrate)
                    if (vibrate) vibrationPattern = longArrayOf(0, 250, 120, 250)
                    val uri = notificationSoundUri(context)
                    if (uri == null) {
                        setSound(null, null)
                    } else {
                        setSound(
                            uri,
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                .build()
                        )
                    }
                }
                manager.createNotificationChannel(channel)
            }
        }
        return id
    }

    /** Incoming-call channel uses the selected owl/system ringtone and call vibration pattern. */
    fun callChannelId(context: Context): String {
        val mode = callSoundMode(context)
        val vibrate = vibrationEnabled(context)
        val id = "hangowler_calls_${mode}_${if (vibrate) "vib" else "novib"}"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (manager.getNotificationChannel(id) == null) {
                val name = when (mode) {
                    SOUND_OWL -> "HangOwler incoming calls (owl hoot)"
                    SOUND_SYSTEM -> "HangOwler incoming calls (system ringtone)"
                    else -> "HangOwler incoming calls (silent)"
                }
                val channel = NotificationChannel(id, name, NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Incoming HangOwler audio and video calls"
                    enableVibration(vibrate)
                    if (vibrate) vibrationPattern = longArrayOf(0, 800, 500, 800, 500)
                    val uri = when (mode) {
                        SOUND_OWL -> owlRingUri(context)
                        SOUND_SYSTEM -> RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                        else -> null
                    }
                    if (uri == null) {
                        setSound(null, null)
                    } else {
                        setSound(
                            uri,
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                .build()
                        )
                    }
                }
                manager.createNotificationChannel(channel)
            }
        }
        return id
    }
}
