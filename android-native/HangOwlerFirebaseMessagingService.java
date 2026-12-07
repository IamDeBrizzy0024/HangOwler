package com.hangowler.beta;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;

public class HangOwlerFirebaseMessagingService extends FirebaseMessagingService {
  private static final String CHANNEL_ID = "hangowler_messages";

  @Override
  public void onMessageReceived(RemoteMessage message) {
    String title = message.getNotification() != null && message.getNotification().getTitle() != null
      ? message.getNotification().getTitle() : "New HangOwler message";
    String body = message.getNotification() != null && message.getNotification().getBody() != null
      ? message.getNotification().getBody() : message.getData().getOrDefault("body", "You have a new message");
    createChannel();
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

  private void createChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "Messages", NotificationManager.IMPORTANCE_HIGH);
      channel.setDescription("New HangOwler messages");
      getSystemService(NotificationManager.class).createNotificationChannel(channel);
    }
  }
}