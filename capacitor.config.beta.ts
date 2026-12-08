import type { CapacitorConfig } from "@capacitor/cli";

// Native beta APK: bundle the built HangOwler interface inside the APK.
// Do not use server.url here; that would turn the installed app into a
// remote website wrapper instead of a self-contained Capacitor application.
const config: CapacitorConfig = {
  appId: "com.hangowler.beta",
  appName: "HangOwler",
  webDir: "dist",
  android: { allowMixedContent: false },
  plugins: {
    FirebaseAuthentication: {
      providers: ["google.com"]
    }
  }
};

export default config;
