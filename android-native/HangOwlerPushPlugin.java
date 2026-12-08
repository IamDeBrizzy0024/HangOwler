package com.hangowler.beta;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.os.Build;
import android.provider.Settings;
import com.getcapacitor.JSObject;
import com.getcapacitor.PermissionState;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.Permission;
import com.getcapacitor.annotation.PermissionCallback;
import com.google.firebase.messaging.FirebaseMessaging;

@CapacitorPlugin(name = "HangOwlerPush", permissions = {
  @Permission(alias = "notifications", strings = { Manifest.permission.POST_NOTIFICATIONS })
})
public class HangOwlerPushPlugin extends Plugin {
  private Ringtone incomingRingtone;
  private Vibrator incomingVibrator;

  @PluginMethod
  public void startIncomingAlert(PluginCall call) {
    try {
      Uri ringtoneUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
      if (ringtoneUri == null) ringtoneUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
      if (incomingRingtone == null && ringtoneUri != null) {
        incomingRingtone = RingtoneManager.getRingtone(getContext(), ringtoneUri);
        if (Build.VERSION.SDK_INT >= 28) incomingRingtone.setLooping(true);
      }
      if (incomingRingtone != null && !incomingRingtone.isPlaying()) incomingRingtone.play();
      if (Build.VERSION.SDK_INT >= 31) {
        VibratorManager manager = (VibratorManager) getContext().getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
        incomingVibrator = manager == null ? null : manager.getDefaultVibrator();
      } else {
        incomingVibrator = (Vibrator) getContext().getSystemService(Context.VIBRATOR_SERVICE);
      }
      if (incomingVibrator != null && incomingVibrator.hasVibrator()) {
        long[] pattern = {0, 700, 450, 700, 900};
        if (Build.VERSION.SDK_INT >= 26) incomingVibrator.vibrate(VibrationEffect.createWaveform(pattern, 0));
        else incomingVibrator.vibrate(pattern, 0);
      }
      call.resolve();
    } catch (Exception error) {
      call.reject("Could not start incoming-call ringtone and vibration.", error);
    }
  }

  @PluginMethod
  public void stopIncomingAlert(PluginCall call) {
    stopAlert();
    call.resolve();
  }

  private void stopAlert() {
    try { if (incomingRingtone != null && incomingRingtone.isPlaying()) incomingRingtone.stop(); } catch (Exception ignored) { }
    try { if (incomingVibrator != null) incomingVibrator.cancel(); } catch (Exception ignored) { }
  }

  @Override
  protected void handleOnDestroy() {
    stopAlert();
    super.handleOnDestroy();
  }



  @PluginMethod
  public void openNotificationSettings(PluginCall call) {
    try {
      Intent intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
      intent.putExtra(Settings.EXTRA_APP_PACKAGE, getContext().getPackageName());
      getActivity().startActivity(intent);
      call.resolve();
    } catch (Exception error) {
      call.reject("Could not open Android notification settings.", error);
    }
  }

  @PluginMethod
  public void openRingtoneSettings(PluginCall call) {
    try {
      Intent intent = new Intent(Settings.ACTION_SOUND_SETTINGS);
      getActivity().startActivity(intent);
      call.resolve();
    } catch (Exception error) {
      call.reject("Could not open Android sound settings.", error);
    }
  }

  @PluginMethod
  public void openNotificationChannelSettings(PluginCall call) {
    try {
      String channelId = call.getString("channelId", "");
      if (channelId == null || !channelId.matches("hangowler_[a-z_]+_v[0-9]+")) {
        call.reject("Invalid notification category."); return;
      }
      Intent intent;
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        intent = new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS);
        intent.putExtra(Settings.EXTRA_APP_PACKAGE, getContext().getPackageName());
        intent.putExtra(Settings.EXTRA_CHANNEL_ID, channelId);
      } else {
        intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
        intent.putExtra(Settings.EXTRA_APP_PACKAGE, getContext().getPackageName());
      }
      getActivity().startActivity(intent);
      call.resolve();
    } catch (Exception error) {
      call.reject("Could not open this notification category's settings.", error);
    }
  }

  @PluginMethod
  public void requestPermission(PluginCall call) {
    if (Build.VERSION.SDK_INT < 33) {
      JSObject result = new JSObject(); result.put("granted", true); call.resolve(result); return;
    }
    if (getPermissionState("notifications") == PermissionState.GRANTED) {
      JSObject result = new JSObject(); result.put("granted", true); call.resolve(result); return;
    }
    requestPermissionForAlias("notifications", call, "notificationPermsCallback");
  }

  @PermissionCallback
  private void notificationPermsCallback(PluginCall call) {
    JSObject result = new JSObject();
    result.put("granted", getPermissionState("notifications") == PermissionState.GRANTED);
    call.resolve(result);
  }

  @PluginMethod
  public void getToken(PluginCall call) {
    FirebaseMessaging.getInstance().getToken()
      .addOnSuccessListener(token -> { JSObject result = new JSObject(); result.put("token", token); call.resolve(result); })
      .addOnFailureListener(error -> call.reject("Could not get this device's notification token.", error));
  }

  @PluginMethod
  public void deleteToken(PluginCall call) {
    FirebaseMessaging.getInstance().deleteToken()
      .addOnSuccessListener(unused -> call.resolve())
      .addOnFailureListener(error -> call.reject("Could not unregister this device.", error));
  }
}