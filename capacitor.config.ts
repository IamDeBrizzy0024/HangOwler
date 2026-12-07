import type { CapacitorConfig } from "@capacitor/cli";

const config: CapacitorConfig = {
  appId: "com.hangowler.beta",
  appName: "HangOwler",
  webDir: "dist",
  server: {
    // Beta APK loads the isolated Preview deployment so web releases can update in-app.
    url: "https://test-firebase-auth-verification-hangowler.iamdebrizzy.workers.dev",
    cleartext: false,
    androidScheme: "https"
  },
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
