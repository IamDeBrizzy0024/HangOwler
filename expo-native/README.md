# HangOwler Expo staged migration

This is an additive Expo shell. The existing Vite/React + Cloudflare Worker + D1 + Firebase application remains the source of truth while native screens are migrated incrementally.

## Stage 1 — compatibility shell
- Expo SDK 58 / React Native 0.88.
- Loads the existing beta web application in a WebView, preserving its current UI and same-origin Worker API.
- The beta URL can be overridden with `EXPO_PUBLIC_HANGOWLER_WEB_URL`.
- No database, Firebase identity, API, or existing Capacitor files are changed by this scaffold.

## Local / EAS setup
From this directory:
1. Run `npm install`.
2. Run `npx expo install --fix` and `npx expo-doctor`.
3. Run `npx eas-cli login`, then `npx eas-cli build:configure` (link the project and fill the EAS project ID in app.json).
4. Run `npx eas-cli build --platform android --profile preview`.

## Signing and package safety
The Android application ID is intentionally retained as `com.hangowler.beta`. **Do not install an EAS-built APK over the existing HangOwler APK until the EAS Android signing key has been securely imported from the existing permanent release keystore and its SHA-256 certificate fingerprint has been verified against the installed app.** Never generate a replacement production key for this migration. For the first test, use a separate temporary application ID if the existing key cannot be imported.

## Stage 2 — native migration
Replace WebView routes one at a time with React Native screens, keeping the Worker API contract and Firebase account identity. First candidates: app shell/navigation, contacts, conversation list. Keep WebView fallback until each native route passes parity and regression tests.

## Not yet done
This scaffold is not a release build, does not yet bridge native Firebase Google sign-in, push notification registration, calls, camera, location, file upload, or native APK update logic. Those require explicit implementation and device tests before the app can replace the Capacitor build.
