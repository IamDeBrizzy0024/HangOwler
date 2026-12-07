import type { CapacitorConfig } from "@capacitor/cli";

// Beta-only runtime: keep the app identity/native plugins, but load the test
// Preview from its own origin so authenticated API, cookies and WebSockets are
// same-origin. The normal capacitor.config.ts remains bundled for production.
const config: CapacitorConfig = {
  appId: "com.hangowler.beta",
  appName: "HangOwler",
  server: {
    url: "https://test-firebase-auth-verification-hangowler.iamdebrizzy.workers.dev",
    cleartext: false
  },
  android: { allowMixedContent: false },
  plugins: { FirebaseAuthentication: { providers: ["google.com"] } }
};

export default config;
