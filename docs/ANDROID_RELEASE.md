# Android build and release (Expo EAS)

EAS builds the existing Capacitor app, so Google sign-in, push, calls, location and the in-app
updater are the same code as the GitHub-built releases. **Status: not yet run on EAS.**

## Which installed copies can be updated

| Installed copy | Package | Signed with | Update in place? |
|---|---|---|---|
| Signed release, GitHub builds #28-#227 | `com.hangowler.beta` | release key | Yes, with the same key and a higher versionCode |
| `HangOwler-Beta-Test-APK-*` (debug) artifacts | `com.hangowler.beta` | debug key generated on the CI runner (expected, not verified) | No: one uninstall needed |
| `apk/older-beta` build | `com.iamdebrizzy.hangowler` | debug key | No: different package, installs side by side |

Release certificate (public):

    SHA-256  18:90:A4:0C:73:FE:1A:AE:6F:F5:16:44:EE:EF:39:E1:C9:A7:97:24:6C:21:FF:AE:48:D8:ED:BF:69:FF:45:9C
    SHA-1    19:B8:69:91:4B:A1:75:67:30:25:3C:EC:63:28:2D:90:7A:16:38:A0

## 1. Import the release key into EAS (once)

GitHub secrets cannot be read back, so you need your own copy of the keystore file.
If EAS offers to **generate** a keystore, answer no.

1. `keytool -list -v -keystore hangowler-release.jks` must show the SHA-256 above.
2. At the repository root create `credentials.json` (git-ignored, never commit it):

       { "android": { "keystore": {
           "keystorePath": "hangowler-release.jks",
           "keystorePassword": "...", "keyAlias": "...", "keyPassword": "..." } } }

3. `eas credentials -p android`, then update the credentials on Expo servers from `credentials.json`.
4. Check that the SHA-256 EAS shows matches, delete `credentials.json`, and keep an offline backup of the key.

## 2. Build (from the repository root, not `expo-native/`)

    eas build -p android --profile preview      # signed release APK
    eas build -p android --profile development  # debug APK, spare devices only

The release build fails, and uploads no APK, if the certificate, package or versionCode is wrong.
versionCode comes from the EAS remote counter, seeded from `app.json` (1000); GitHub releases used
the workflow run number. Once a device has an EAS APK, lower-numbered GitHub APKs cannot update it.
`preview` and `production` are currently identical.

Both load the preview Worker, as the released app does. Changing that URL changes the web origin
and signs users out, so treat it as a separate migration.

## 3. Test the upgrade on a real device

1. Install signed release #227 and sign in with a test account (include one Google sign-in).
2. `adb install -r new.apk` (no uninstall).
3. Confirm you are still signed in; profile, username, contacts, chats and call history load.
4. Check a push notification, a call and location sharing.

## 4. Publish to users

    CLOUDFLARE_API_TOKEN=... bash .eas/scripts/publish-apk.sh downloaded.apk

## Updates

- Interface and web code: deploy the Cloudflare Worker. The app loads it live, so no APK is needed.
- Anything under `android-native/`, Capacitor plugins, permissions, icons or Android config: new APK.
- EAS Update does not apply to a Capacitor app and is not used.

## Retiring the GitHub APK workflow

Only after step 3 passes: remove `.github/workflows/android-beta-apk.yml`. Keep the Cloudflare
deploy and D1 migration workflows. Until then, a change to the Android setup has to be made in both
that workflow and `.eas/scripts/prepare-android.sh`.

## `expo-native/`

An unfinished WebView shell, not used for releases. Do not build it with EAS: it shares this
project, package name, signing key and version counter, and lacks the native features.


## Orion update engine for nativebeta

The native Android package `com.hangowler.nativebeta` uses a separate update feed from the legacy
Capacitor package `com.hangowler.beta`. The Worker routes are:

- `GET /api/nativebeta/app-update` — nativebeta version metadata.
- `GET /api/nativebeta/app-update/apk` — nativebeta APK bytes.

The native Kotlin implementation keeps Android application ID `com.hangowler.beta` to preserve in-place upgrades, while using Kotlin namespace `com.hangowler.nativebeta`. Orion uses isolated keys `nativebeta-latest.json` and chunk objects `nativebeta-release-<version>-part-0000...`; the legacy updater continues to use `latest.json` and `latest.apk`.

After a **signed release** nativebeta APK has been built and verified, publish it explicitly with:

```bash
CLOUDFLARE_API_TOKEN=... bash .eas/scripts/publish-nativebeta-apk.sh app-release.apk
```

The publisher and release workflow must verify the original HangOwler release certificate (SHA-256 beginning `18:90:A4:0C`) and the existing `com.hangowler.beta` application ID. Do not publish debug APKs, change the package ID, or substitute the newer EAS key. The workflow's chunked KV upload is the supported Orion transport.
