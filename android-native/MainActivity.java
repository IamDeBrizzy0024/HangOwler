package com.hangowler.beta;

import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.view.Window;
import android.view.WindowManager;
import android.view.View;
import android.webkit.CookieManager;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
  @Override
  public void onCreate(Bundle savedInstanceState) {
    registerPlugin(ApkUpdatePlugin.class);
    registerPlugin(HangOwlerPushPlugin.class);
    super.onCreate(savedInstanceState);
    HangOwlerFirebaseMessagingService.ensureChannel(this);

    // Keep Android system chrome visually integrated with HangOwler and let
    // the native keyboard resize the app instead of covering focused fields.
    Window window = getWindow();
    window.setStatusBarColor(Color.rgb(16, 13, 25));
    window.setNavigationBarColor(Color.rgb(16, 13, 25));
    window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    window.getDecorView().setSystemUiVisibility(0);
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      window.setStatusBarContrastEnforced(false);
      window.setNavigationBarContrastEnforced(false);
    }
  }

  // Android keeps cookies in memory and writes them lazily; flush so the 30-day login survives the app being closed or killed.
  @Override
  public void onPause() { CookieManager.getInstance().flush(); super.onPause(); }

  @Override
  public void onStop() { CookieManager.getInstance().flush(); super.onStop(); }
}
