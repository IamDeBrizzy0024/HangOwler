package com.hangowler.nativebeta

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.media.SoundPool
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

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

    /**
     * Channel generation. Android freezes a channel's sound at creation, so channels created by
     * earlier builds can never be repaired in code. Bumping this creates brand-new channels that
     * carry the owl sound and retires every older HangOwler channel.
     */
    private const val CHANNEL_GENERATION = "v2"
    private const val MESSAGE_CHANNEL_PREFIX = "hangowler_messages_"
    private const val CALL_CHANNEL_PREFIX = "hangowler_calls_"

    /** Conversation currently on screen in the foreground, or null. Used to avoid double alerts. */
    @Volatile
    var openConversationId: String? = null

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

    /** Short owl sounds while a conversation is open (received / sent). */
    fun inChatSoundsEnabled(context: Context): Boolean = prefs(context).getBoolean("inchat_sounds", true)

    /** True when the phone's ringer is silent or vibrate-only, so notification sounds are muted by Android. */
    fun deviceRingerSilent(context: Context): Boolean {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        return audio.ringerMode != AudioManager.RINGER_MODE_NORMAL ||
            audio.getStreamVolume(AudioManager.STREAM_NOTIFICATION) == 0
    }

    private var chatPool: SoundPool? = null
    private var chatInId = 0
    private var chatOutId = 0
    private val chatLoaded = HashSet<Int>()

    @Synchronized
    private fun ensureChatPool(context: Context): SoundPool {
        chatPool?.let { return it }
        val app = context.applicationContext
        val pool = SoundPool.Builder()
            .setMaxStreams(2)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_COMMUNICATION_INSTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .build()
        pool.setOnLoadCompleteListener { _, sampleId, status ->
            if (status == 0) synchronized(chatLoaded) { chatLoaded.add(sampleId) }
        }
        chatInId = pool.load(app, R.raw.owl_chat_in, 1)
        chatOutId = pool.load(app, R.raw.owl_chat_out, 1)
        chatPool = pool
        return pool
    }

    /** Plays the short in-chat owl sound. Follows the notification volume and the ringer mode. */
    fun playInChat(context: Context, incoming: Boolean) {
        if (!inChatSoundsEnabled(context)) return
        runCatching {
            val pool = ensureChatPool(context)
            val id = if (incoming) chatInId else chatOutId
            val ready = synchronized(chatLoaded) { chatLoaded.contains(id) }
            if (ready) pool.play(id, 1f, 1f, 1, 0, 1f)
        }
    }

    private var previewTone: Ringtone? = null

    /** Plays a one-off preview of the chosen sound so people can hear it from Settings. */
    @Synchronized
    fun preview(context: Context, mode: String, call: Boolean) {
        runCatching { previewTone?.stop() }
        previewTone = null
        val uri = when (mode) {
            SOUND_OWL -> if (call) owlRingUri(context) else owlNotificationUri(context)
            SOUND_SYSTEM -> RingtoneManager.getDefaultUri(if (call) RingtoneManager.TYPE_RINGTONE else RingtoneManager.TYPE_NOTIFICATION)
            else -> null
        } ?: return
        runCatching {
            RingtoneManager.getRingtone(context.applicationContext, uri)?.let { tone ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) tone.isLooping = false
                tone.audioAttributes = AudioAttributes.Builder()
                    .setUsage(if (call) AudioAttributes.USAGE_NOTIFICATION_RINGTONE else AudioAttributes.USAGE_NOTIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                previewTone = tone
                tone.play()
            }
        }
    }

    /** Id of the channel a message notification uses right now, without creating it. */
    fun currentMessageChannelId(context: Context): String =
        "${MESSAGE_CHANNEL_PREFIX}${CHANNEL_GENERATION}_${soundMode(context)}_${if (vibrationEnabled(context)) "vib" else "novib"}"

    private fun retireOldChannels(manager: NotificationManager) {
        runCatching {
            manager.notificationChannels.forEach { channel ->
                val id = channel.id
                val stale = (id.startsWith(MESSAGE_CHANNEL_PREFIX) || id.startsWith(CALL_CHANNEL_PREFIX)) &&
                    !id.startsWith("$MESSAGE_CHANNEL_PREFIX${CHANNEL_GENERATION}_") &&
                    !id.startsWith("$CALL_CHANNEL_PREFIX${CHANNEL_GENERATION}_")
                if (stale) manager.deleteNotificationChannel(id)
            }
        }
    }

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

    /** Creates (if needed) and returns the message channel matching the saved preferences. */
    fun messageChannelId(context: Context): String {
        val mode = soundMode(context)
        val vibrate = vibrationEnabled(context)
        val id = "${MESSAGE_CHANNEL_PREFIX}${CHANNEL_GENERATION}_${mode}_${if (vibrate) "vib" else "novib"}"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            runCatching { manager.deleteNotificationChannel(LEGACY_CHANNEL_ID) }
            retireOldChannels(manager)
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

    /** Posts a sample message notification on the real message channel so people can hear it. */
    fun postTestNotification(context: Context, title: String) {
        val channelId = messageChannelId(context)
        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle(title.take(80))
            .setContentText("HangOwler")
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            notificationSoundUri(context)?.let { builder.setSound(it) }
            if (vibrationEnabled(context)) builder.setVibrate(longArrayOf(0, 250, 120, 250))
        }
        runCatching { NotificationManagerCompat.from(context).notify(TEST_NOTIFICATION_ID, builder.build()) }
            .onFailure { android.util.Log.w("HangOwlerNotifications", "Unable to post the test notification.", it) }
    }

    private const val TEST_NOTIFICATION_ID = 0x0A11

    private fun launch(context: Context, intent: Intent) {
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { android.util.Log.w("HangOwlerNotifications", "Unable to open system settings.", it) }
    }

    /** Opens Android's own sound/importance page for the message channel (falls back to app settings). */
    fun openChannelSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            launch(
                context,
                Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    .putExtra(Settings.EXTRA_CHANNEL_ID, messageChannelId(context))
            )
        } else {
            openAppNotificationSettings(context)
        }
    }

    fun openAppNotificationSettings(context: Context) {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
        }
        launch(context, intent)
    }

    /** Opens the system battery-optimization list so HangOwler can be set to Unrestricted. */
    fun openBatterySettings(context: Context) {
        launch(context, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
    }

    /** Incoming-call channel uses the selected owl/system ringtone and call vibration pattern. */
    fun callChannelId(context: Context): String {
        val mode = callSoundMode(context)
        val vibrate = vibrationEnabled(context)
        val id = "${CALL_CHANNEL_PREFIX}${CHANNEL_GENERATION}_${mode}_${if (vibrate) "vib" else "novib"}"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            retireOldChannels(manager)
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
