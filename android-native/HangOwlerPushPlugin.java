package com.hangowler.beta;

import android.Manifest;
import android.os.Build;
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