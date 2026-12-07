package com.hangowler.beta;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Build;
import androidx.core.app.ActivityCompat;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.google.firebase.messaging.FirebaseMessaging;

@CapacitorPlugin(name = "HangOwlerPush")
public class HangOwlerPushPlugin extends Plugin {
  @PluginMethod
  public void requestPermission(PluginCall call) {
    if (Build.VERSION.SDK_INT < 33 || getContext().checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
      JSObject result = new JSObject(); result.put("granted", true); call.resolve(result); return;
    }
    ActivityCompat.requestPermissions(getActivity(), new String[]{Manifest.permission.POST_NOTIFICATIONS}, 7301);
    JSObject result = new JSObject(); result.put("granted", false); result.put("requested", true); call.resolve(result);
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