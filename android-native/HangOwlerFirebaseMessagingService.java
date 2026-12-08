package com.hangowler.beta;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.net.Uri;
import android.os.Build;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;

public class HangOwlerFirebaseMessagingService extends FirebaseMessagingService {
  // Versioned ID is intentional: Android locks a channel's sound after first creation.
  private static final String CHANNEL_ID = "hangowler_messages_owl_v2";

  @Override
  public void onMessageReceived(RemoteMessage message) {
    String title = message.getData().getOrDefault("title",
      message.getNotification() != null && message.getNotification().getTitle() != null
        ? message.getNotification().getTitle() : "New HangOwler message");
    String body = message.getData().getOrDefault("body",
      message.getNotification() != null && message.getNotification().getBody() != null
        ? message.getNotification().getBody() : "You have a new message");
    String category = message.getData().getOrDefault("category", message.getData().getOrDefault("type", "message")).toLowerCase();\n    String channelId = channelFor(category);\n    ensureChannels(this);
    Intent launch = getPackageManager().getLaunchIntentForPackage(getPackageName());
    PendingIntent pending = launch == null ? null : PendingIntent.getActivity(this, 0, launch, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    NotificationCompat.Builder notification = new NotificationCompat.Builder(this, channelId)
      .setSmallIcon(getApplicationInfo().icon)
      .setContentTitle(title).setContentText(body).setStyle(new NotificationCompat.BigTextStyle().bigText(body))
      .setPriority(NotificationCompat.PRIORITY_HIGH).setAutoCancel(true);
    if (pending != null) notification.setContentIntent(pending);
    try { NotificationManagerCompat.from(this).notify((int) (System.currentTimeMillis() & 0x7fffffff), notification.build()); }
    catch (SecurityException ignored) { }
  }

  private static String channelFor(String category) {
    if (category.contains("call")) return "hangowler_calls_v1";
    if (category.contains("mention") || category.contains("reply")) return "hangowler_mentions_v1";
    if (category.contains("group")) return "hangowler_groups_v1";
    if (category.contains("contact")) return "hangowler_contacts_v1";
    if (category.contains("invite")) return "hangowler_invites_v1";
    if (category.contains("update")) return "hangowler_updates_v1";
    return CHANNEL_ID;
  }

  public static void ensureChannel(Context context) { ensureChannels(context); }

  public static void ensureChannels(Context context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
    NotificationManager manager = context.getSystemService(NotificationManager.class);
    if (manager == null) return;
    Uri sound = Uri.parse("android.resource://" + context.getPackageName() + "/raw/hangowler_owl_hoot");
    AudioAttributes attributes = new AudioAttributes.Builder()
      .setUsage(AudioAttributes.USAGE_NOTIFICATION)
      .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
      .build();
    createChannel(manager, CHANNEL_ID, "Private messages · Owl hoot", "One-to-one messages", sound, attributes);
    createChannel(manager, "hangowler_groups_v1", "Group messages", "New messages in group conversations", sound, attributes);
    createChannel(manager, "hangowler_mentions_v1", "Replies & mentions", "Direct replies and mentions", sound, attributes);
    createChannel(manager, "hangowler_calls_v1", "Incoming calls", "Incoming audio and video call alerts", RingtoneManagerSound(context), attributes, NotificationManager.IMPORTANCE_HIGH);
    createChannel(manager, "hangowler_contacts_v1", "New contacts", "Contact and connection activity", null, attributes);
    createChannel(manager, "hangowler_invites_v1", "Group invitations", "Invitations and group activity", null, attributes);
    createChannel(manager, "hangowler_updates_v1", "App updates", "HangOwler app update information", null, attributes);
  }

  private static Uri RingtoneManagerSound(Context context) {
    return android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_RINGTONE);
  }

  private static void createChannel(NotificationManager manager, String id, String name, String description, Uri sound, AudioAttributes attributes) {
    createChannel(manager, id, name, description, sound, attributes, NotificationManager.IMPORTANCE_HIGH);
  }

  private static void createChannel(NotificationManager manager, String id, String name, String description, Uri sound, AudioAttributes attributes, int importance) {
    if (manager.getNotificationChannel(id) != null) return;
    NotificationChannel channel = new NotificationChannel(id, name, importance);
    channel.setDescription(description);
    channel.setSound(sound, sound == null ? null : attributes);
    channel.setShowBadge(true);
    manager.createNotificationChannel(channel);
  }
}
