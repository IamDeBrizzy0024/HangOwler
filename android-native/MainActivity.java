package com.hangowler.beta;

import android.os.Bundle;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
  @Override
  public void onCreate(Bundle savedInstanceState) {
    registerPlugin(ApkUpdatePlugin.class);
    registerPlugin(HangOwlerPushPlugin.class);
    super.onCreate(savedInstanceState);
  }
}