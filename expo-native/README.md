# HangOwler Expo staged migration

This is an additive Expo shell. The existing Vite/React + Cloudflare Worker + D1 + Firebase application remains the source of truth while native screens are migrated incrementally.

## Stage 1 — compatibility shell
- Expo SDK 58 / React Native 0.88.
- Includes the SDK-matched `expo-dev-client` dependency.
- Loads the existing beta web application in a WebView, preserving its current UI and same-origin Worker API.
- The beta URL can be overridden with `EXPO_PUBLIC_HANGOWLER_WEB_URL`.
- No database, Firebase identity, API, or existing Capacitor files are changed by this scaffold.

## Local development setup
Use Node.js 22.13+ and npm from this directory:

```bash
npm install
npx expo install expo-dev-client
npx expo install --fix
npx expo-doctor
npm install --global eas-cli
eas --version
eas login
eas whoami
```

Link the EAS project once:

```bash
eas build:configure
```

This creates/links the EAS project and writes its project ID into the Expo config. Do not invent a project ID or commit an ID from another Expo account.

## Development builds (local)

Android APK (requires Android SDK/Android Studio command-line tools, Java, and a connected emulator/device):

```bash
eas build --platform android --profile development --local
```

iOS Simulator archive (requires macOS and Xcode; simulator flag is enabled only when choosing this target):

```bash
eas build --platform ios --profile development --local
```

After a successful build, install the generated APK on Android with `adb install -r <path-to-apk>`. For iOS Simulator, install the generated .app with the simulator tooling. Then start Metro from this directory:

```bash
npx expo start
```

For an iOS Simulator profile, set `ios.simulator: true` under `build.development` in `eas.json` before building. Do not set it for a physical iOS device build.

## Signing and package safety
**Not used for releases. Do not build this with EAS.** Releases are built from the repository root: see [docs/ANDROID_RELEASE.md](../docs/ANDROID_RELEASE.md).

The Android application ID is intentionally retained as `com.hangowler.beta`. **Do not install an EAS-built APK over the existing HangOwler APK until the EAS Android signing key has been securely imported from the existing permanent release keystore and its SHA-256 certificate fingerprint has been verified against the installed app.** Never generate a replacement production key for this migration. For the first test, use a separate temporary application ID if the existing key cannot be imported.

## Stage 2 — native migration
Replace WebView routes one at a time with React Native screens, keeping the Worker API contract and Firebase account identity. First candidates: app shell/navigation, contacts, conversation list. Keep WebView fallback until each native route passes parity and regression tests.

## Not yet done
This scaffold is not a release build, does not yet bridge native Firebase Google sign-in, push notification registration, calls, camera, location, file upload, or native APK update logic. Those require explicit implementation and device tests before the app can replace the Capacitor build.
