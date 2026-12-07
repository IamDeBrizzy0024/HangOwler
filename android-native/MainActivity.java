package com.hangowler.beta;

import android.os.Bundle;
import android.webkit.CookieManager;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
  @Override
  public void onCreate(Bundle savedInstanceState) {
    registerPlugin(ApkUpdatePlugin.class);
    registerPlugin(HangOwlerPushPlugin.class);
    super.onCreate(savedInstanceState);
  }

  // Android keeps cookies in memory and writes them lazily; flush so the 30-day login survives the app being closed or killed.
  @Override
  public void onPause() { CookieManager.getInstance().flush(); super.onPause(); }

  @Override
  public void onStop() { CookieManager.getInstance().flush(); super.onStop(); }
}
