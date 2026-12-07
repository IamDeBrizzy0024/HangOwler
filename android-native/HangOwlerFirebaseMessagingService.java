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
  private static final String CHANNEL_ID = "hangowler_messages_owl_v1";

  @Override
  public void onMessageReceived(RemoteMessage message) {
    String title = message.getData().getOrDefault("title",
      message.getNotification() != null && message.getNotification().getTitle() != null
        ? message.getNotification().getTitle() : "New HangOwler message");
    String body = message.getData().getOrDefault("body",
      message.getNotification() != null && message.getNotification().getBody() != null
        ? message.getNotification().getBody() : "You have a new message");
    ensureChannel(this);
    Intent launch = getPackageManager().getLaunchIntentForPackage(getPackageName());
    PendingIntent pending = launch == null ? null : PendingIntent.getActivity(this, 0, launch, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    NotificationCompat.Builder notification = new NotificationCompat.Builder(this, CHANNEL_ID)
      .setSmallIcon(getApplicationInfo().icon)
      .setContentTitle(title).setContentText(body).setStyle(new NotificationCompat.BigTextStyle().bigText(body))
      .setPriority(NotificationCompat.PRIORITY_HIGH).setAutoCancel(true);
    if (pending != null) notification.setContentIntent(pending);
    try { NotificationManagerCompat.from(this).notify((int) (System.currentTimeMillis() & 0x7fffffff), notification.build()); }
    catch (SecurityException ignored) { }
  }

  public static void ensureChannel(Context context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      NotificationManager manager = context.getSystemService(NotificationManager.class);
      if (manager == null) return;
      if (manager.getNotificationChannel(CHANNEL_ID) != null) return;
      Uri sound = Uri.parse("android.resource://" + context.getPackageName() + "/raw/hangowler_owl_hoot");
      AudioAttributes attributes = new AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_NOTIFICATION)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build();
      NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "Messages · Owl hoot", NotificationManager.IMPORTANCE_HIGH);
      channel.setDescription("New HangOwler messages with the HangOwler owl hoot");
      channel.setSound(sound, attributes);
      manager.createNotificationChannel(channel);
    }
  }
}
