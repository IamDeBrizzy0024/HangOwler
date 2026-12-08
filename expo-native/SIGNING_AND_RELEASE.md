# Android signing and release

**Do not publish an EAS-built APK to users yet.** See "Release blockers".

## What installed copies can be updated

| Installed copy | Package | Signed with | Update in place? |
|---|---|---|---|
| Signed release, GitHub builds #28-#227 | `com.hangowler.beta` | release key | Yes, with the same key and a higher versionCode |
| `HangOwler-Beta-Test-APK-*` (debug) artifacts | `com.hangowler.beta` | debug key generated on the CI runner (expected, not verified) | No: one uninstall needed |
| `apk/older-beta` build | `com.iamdebrizzy.hangowler` | debug key | No: different package, installs side by side |

Release certificate (public):

    SHA-256  18:90:A4:0C:73:FE:1A:AE:6F:F5:16:44:EE:EF:39:E1:C9:A7:97:24:6C:21:FF:AE:48:D8:ED:BF:69:FF:45:9C
    SHA-1    19:B8:69:91:4B:A1:75:67:30:25:3C:EC:63:28:2D:90:7A:16:38:A0

The SHA-1 matches the Android OAuth client in `android-native/google-services.json`.

## Import the release key into EAS (once, before any EAS build)

GitHub secrets cannot be read back, so you need your own copy of the keystore file.
If EAS offers to **generate** a keystore, answer no.

1. Check your copy: `keytool -list -v -keystore hangowler-release.jks` must show the SHA-256 above.
2. In `expo-native/`, create `credentials.json` (git-ignored, never commit it):

       { "android": { "keystore": {
           "keystorePath": "hangowler-release.jks",
           "keystorePassword": "...", "keyAlias": "...", "keyPassword": "..." } } }

3. `eas credentials -p android`, then choose to update the credentials on Expo servers from `credentials.json`.
4. Confirm the SHA-256 that EAS shows equals the one above, then delete `credentials.json` and the keystore copy.
5. Keep an offline backup of the keystore and passwords.

## Versions

GitHub releases use the workflow run number as versionCode (227 is the last published).
EAS uses its remote counter, seeded from `app.json` (1000) on the first build and incremented
for preview and production builds. Check it with `eas build:version:get -p android`.
After a device installs an EAS APK, GitHub-built APKs (lower numbers) can no longer update it.

## Lockfile

Run `yarn install` in `expo-native/`, then `npx expo-doctor`, and commit `yarn.lock`.
The previous `yarn.lock` held only comments and was removed.

## Build and verify

    eas build -p android --profile preview
    scripts/verify-apk.sh downloaded.apk

## EAS Update

    eas update --channel preview --message "..."

Updates reach only APKs with the same runtime version (`fingerprint` policy), so a native change
(dependency, permission, config plugin, SDK upgrade) needs a new APK.
The HangOwler UI itself is loaded from Cloudflare, so UI changes ship by deploying the Worker;
EAS Update only changes the Expo shell.

## Release blockers

The Expo app is a WebView shell. Compared with the released Capacitor app it lacks:

- native Google sign-in (Google blocks OAuth inside embedded WebViews)
- push notifications, the owl notification sound and call ringing
- camera, microphone and location permissions (calls, location sharing)
- the in-app APK updater, so users would receive no further APKs from inside the app
- the HangOwler launcher icons

It also loads the **preview** Worker by default; decide the production URL before a production release.

Keep `.github/workflows/android-beta-apk.yml` until these are closed and an upgrade test passes.

## Upgrade test (physical device)

1. Install the signed release #227 and sign in with a test account.
2. `adb install -r new.apk` (no uninstall).
3. Confirm you are still signed in and profile, username, contacts, chats and call history load.
4. Publish an `eas update` to the same channel; confirm the banner appears and Restart applies it.
