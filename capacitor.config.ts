import type { CapacitorConfig } from "@capacitor/cli";

const config: CapacitorConfig = {
  appId: "com.hangowler.beta",
  appName: "HangOwler",
  // Package the built app inside the APK. Do not point the native app at the
  // Preview website: Android should launch its bundled app assets directly.
  webDir: "dist",
  android: {
    allowMixedContent: false
  },
  plugins: {
    FirebaseAuthentication: {
      providers: ["google.com"]
    }
  }
};

export default config;
