package com.hangowler.beta;

import android.content.Intent;
import android.net.Uri;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.provider.Settings;
import android.content.pm.PackageManager;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.Context;
import android.util.Base64;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import androidx.core.content.FileProvider;
import java.io.File;
import java.io.InputStream;
import java.io.FileOutputStream;
import java.net.URL;
import java.security.MessageDigest;

@CapacitorPlugin(name = "ApkUpdate")
public class ApkUpdatePlugin extends Plugin {
  @PluginMethod
  public void getVersion(PluginCall call) {
    try {
      PackageInfo info = getContext().getPackageManager().getPackageInfo(getContext().getPackageName(), 0);
      JSObject result = new JSObject();
      if (Build.VERSION.SDK_INT >= 28) {
        result.put("versionCode", info.getLongVersionCode());
      } else {
        result.put("versionCode", info.versionCode);
      }
      result.put("versionName", info.versionName == null ? "" : info.versionName);
      call.resolve(result);
    } catch (Exception e) { call.reject("Could not read installed app version", e); }
  }

  @PluginMethod
  public void installUpdate(PluginCall call) {
    String url = call.getString("url");
    String expected = call.getString("sha256");
    String networkPolicy = call.getString("networkPolicy", "wifi");
    if (url == null || !url.startsWith("https://") || expected == null || !expected.matches("(?i)[a-f0-9]{64}")) {
      call.reject("Invalid update URL or checksum"); return;
    }
    if (Build.VERSION.SDK_INT >= 26 && !getContext().getPackageManager().canRequestPackageInstalls()) {
      Intent settings = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getContext().getPackageName()));
      settings.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
      getContext().startActivity(settings);
      JSObject result = new JSObject(); result.put("needsPermission", true); call.resolve(result); return;
    }
    if ("wifi".equals(networkPolicy)) {
      ConnectivityManager cm = (ConnectivityManager) getContext().getSystemService(Context.CONNECTIVITY_SERVICE);
      Network active = cm == null ? null : cm.getActiveNetwork();
      NetworkCapabilities caps = cm == null || active == null ? null : cm.getNetworkCapabilities(active);
      if (caps == null || !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
        call.reject("Wi-Fi only is enabled. Connect to Wi-Fi before downloading this update."); return;
      }
    }
    new Thread(() -> {
      File apk = new File(getContext().getCacheDir(), "hangowler-update.apk");
      String stage = "download";
      java.net.HttpURLConnection conn = null;
      try {
        if (apk.exists()) apk.delete();
        conn = (java.net.HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(20000);
        conn.setReadTimeout(60000);
        conn.setInstanceFollowRedirects(true);
        conn.setRequestProperty("Accept-Encoding", "identity");
        conn.setRequestProperty("Cache-Control", "no-cache");
        conn.setRequestProperty("User-Agent", "HangOwler-Android-Updater");
        int status = conn.getResponseCode();
        if (status != 200) throw new java.io.IOException("server answered HTTP " + status);
        try (InputStream in = conn.getInputStream(); FileOutputStream out = new FileOutputStream(apk)) {
          byte[] buffer = new byte[16384]; int count;
          while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
        }
        stage = "verification";
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream check = new java.io.FileInputStream(apk)) {
          byte[] buffer = new byte[16384]; int count;
          while ((count = check.read(buffer)) != -1) digest.update(buffer, 0, count);
        }
        StringBuilder actual = new StringBuilder();
        for (byte b : digest.digest()) actual.append(String.format("%02x", b));
        if (!actual.toString().equalsIgnoreCase(expected)) throw new SecurityException("checksum mismatch (downloaded " + apk.length() + " bytes)");
        stage = "install";
        Uri contentUri = FileProvider.getUriForFile(getContext(), getContext().getPackageName() + ".fileprovider", apk);
        Intent install = new Intent(Intent.ACTION_VIEW);
        install.setDataAndType(contentUri, "application/vnd.android.package-archive");
        install.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        getContext().startActivity(install);
        call.resolve(new JSObject());
      } catch (Exception e) {
        String reason = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        call.reject("Could not download or verify HangOwler update (" + stage + ": " + reason + ")", e);
      } finally { if (conn != null) conn.disconnect(); }
    }).start();
  }
}
