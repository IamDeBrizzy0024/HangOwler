# NativeBeta 2.0 production activation

This file records the provider-side requirements for a production NativeBeta build. Never commit provider secrets or signing files.

## Cloudflare Realtime TURN

The native call engine now requests short-lived ICE server credentials from the authenticated Worker route `GET /api/calls/turn-credentials`. Configure both Worker secrets:

- `TURN_KEY_ID`: Cloudflare Realtime TURN key UID.
- `TURN_KEY_API_TOKEN`: secret returned when creating that TURN key.

Create the TURN key in Cloudflare Dashboard > Realtime > TURN Server, or with the Cloudflare Calls TURN API. The Worker requests 24-hour credentials and returns only the ephemeral ICE server list. Without both secrets, calls fall back to STUN and may fail on symmetric NATs, carrier-grade NAT, or restrictive networks.

## Firebase Android identity and Google sign-in

The native Kotlin app deliberately keeps `applicationId = com.hangowler.beta` so it can update the existing HangOwler installation in place. `com.hangowler.nativebeta` is the Kotlin namespace only; it is NOT the Android application ID. Keep the Firebase Android app registration on `com.hangowler.beta`.

The checked-in Firebase OAuth SHA-1 is `19:B8:69:91:4B:A1:75:67:30:25:3C:EC:63:28:2D:90:7A:16:38:A0`, matching the original release certificate SHA-256 `18:90:A4:0C:73:FE:1A:AE:6F:F5:16:44:EE:EF:39:E1:C9:A7:97:24:6C:21:FF:AE:48:D8:ED:BF:69:FF:45:9C`. Do not add the replacement EAS certificate fingerprint as a workaround: that would make Google OAuth work for a different signer but would not make its APK update the existing installation.

In Firebase project `nightowler-15dd5`:
1. Keep the Android app package as `com.hangowler.beta`.
2. Verify the original release certificate SHA-1 and SHA-256 are registered.
3. Enable Email/Password and Google under Authentication > Sign-in method.
4. Keep the generated `google-services.json` at `native-android/app/google-services.json`.
5. Confirm the web OAuth client ID used by Credential Manager belongs to this same Firebase project.

The app's current Google Credential Manager flow exchanges the Google ID token with Firebase. A visible button is not proof of a successful OAuth exchange; test on a device with the registered signing certificate.

## Firebase Cloud Messaging

The Worker already has FCM delivery logic and the `fcm_device_tokens` table. It requires the Firebase service-account JSON as the Worker secret `FCM_SERVICE_ACCOUNT_JSON`. The native app includes Firebase Messaging SDK and a messaging service, but native token registration and end-to-end delivery must still be verified on a physical device. Do not insert fabricated FCM tokens.

## Orion in-app update feed

The NativeBeta publisher and Worker use bounded Cloudflare KV chunks (not a single APK object):
- Manifest key: `nativebeta-latest.json`
- APK chunks: `nativebeta-release-<versionCode>-part-0000`, then sequential zero-padded chunk keys.
- Each chunk is at most 20 MiB; the Worker streams the chunks from `GET /api/nativebeta/app-update/apk`.
- The legacy Capacitor bridge uses `latest.json` and `GET /api/app-update/apk` so the currently distributed EAS APK can receive the same signed release.

Publish the APK and matching metadata only after a signed release build has passed. The manifest must include integer `versionCode`, string `versionName`, lowercase SHA-256 `sha256`, integer `sizeBytes`, `apkStorage: "kv-chunks"`, `apkKeyPrefix`, `chunkCount`, `chunkSizeBytes`, `releaseNotes`, and `publishedAt`. The publisher reads every uploaded chunk back, reconstructs the APK, and verifies exact size and SHA-256 before publishing the manifest last. The Android updater then downloads the streamed APK and independently verifies its size, SHA-256, package identity, and signing certificate before invoking Android's installer.

The APK must be signed by the same release certificate as the installed app; Android will reject updates signed by a different key.

The NativeBeta CI workflow creates signed release APKs only when the original release key is available. Debug APKs are not release updates. The workflow retrieves the EAS keystore and rejects it unless it matches the original release certificate. Never substitute a new signing key. Required GitHub Actions secret:
- `EXPO_TOKEN` (read-only access to the EAS credentials for the original HangOwler signing key)

## Attachments and free-tier limits

R2 supports multipart objects up to its provider-defined 5 TiB object ceiling, but that is not an unlimited free-storage promise. The application intentionally enforces a finite quota and operation budget to avoid unexpected charges. Cloudflare's free allowance is shared at account level and can change; monitor actual account usage and billing before increasing the cap. Do not remove quota enforcement or silently allow billable overages.

## Release acceptance checks

A release is not complete until:
- NativeBeta debug and signed release builds compile and package.
- Firebase email/password and Google sign-in both succeed on a physical device.
- Profile, contacts, messages and account call history load from a real account.
- TURN relay candidates are observed on at least two different networks.
- FCM token registration and delivery work on a physical Android device.
- An APK update installs over an existing APK signed by the same release key.
- Multipart uploads resume after app/process interruption and downloads verify integrity.

## Release workflow

A deliberate commit on `nativebeta-2.0` whose message contains `[nativebeta-release]` runs the signed NativeBeta release workflow. The workflow verifies the existing EAS keystore against the signer on distributed preview build 1005 before building or publishing. It then verifies both the NativeBeta and legacy update manifests and APK download routes against the same APK size and SHA-256. Never bypass the signer check or publish a debug APK as an update.
