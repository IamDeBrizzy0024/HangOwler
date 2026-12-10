# NativeBeta 2.0 production activation

This file records the provider-side requirements for a production NativeBeta build. Never commit provider secrets or signing files.

## Cloudflare Realtime TURN

The native call engine now requests short-lived ICE server credentials from the authenticated Worker route `GET /api/calls/turn-credentials`. Configure both Worker secrets:

- `TURN_KEY_ID`: Cloudflare Realtime TURN key UID.
- `TURN_KEY_API_TOKEN`: secret returned when creating that TURN key.

Create the TURN key in Cloudflare Dashboard > Realtime > TURN Server, or with the Cloudflare Calls TURN API. The Worker requests 24-hour credentials and returns only the ephemeral ICE server list. Without both secrets, calls fall back to STUN and may fail on symmetric NATs, carrier-grade NAT, or restrictive networks.

## Firebase Android identity and Google sign-in

The existing checked-in `android-native/google-services.json` registers `com.hangowler.beta`, not `com.hangowler.nativebeta`. Do not copy or rename that app registration: Firebase app IDs and Android OAuth clients are project-issued.

In Firebase project `nightowler-15dd5`:
1. Register a new Android app with package `com.hangowler.nativebeta`.
2. Add the SHA-1 and SHA-256 fingerprints for the exact NativeBeta release signing certificate.
3. Enable Email/Password and Google under Authentication > Sign-in method.
4. Download the newly generated `google-services.json` and place it at `native-android/app/google-services.json`.
5. Confirm the web OAuth client ID used by Credential Manager belongs to this same Firebase project.

The app's current Google Credential Manager flow exchanges the Google ID token with Firebase. A visible button is not proof of a successful OAuth exchange; test on a device with the registered signing certificate.

## Firebase Cloud Messaging

The Worker already has FCM delivery logic and the `fcm_device_tokens` table. It requires the Firebase service-account JSON as the Worker secret `FCM_SERVICE_ACCOUNT_JSON`. The native app still needs its Firebase Android registration and Firebase Messaging SDK/token registration path before native push delivery can be called complete. Do not insert fabricated FCM tokens.

## Orion in-app update feed

The Worker reads:
- KV key `nativebeta-latest.json`
- APK object key `nativebeta-latest.apk` from the configured update object store.

Publish the APK and matching metadata only after a signed release build has passed. Metadata must include integer `versionCode`, string `versionName`, lowercase SHA-256 `sha256`, `releaseNotes`, and `publishedAt`. The APK must be signed by the same release certificate as the installed app; Android will reject updates signed by a different key.

The existing NativeBeta CI workflow creates a debug APK on push. Debug APKs are not release updates. Release signing requires GitHub Actions secrets:
- `ANDROID_KEYSTORE_BASE64`
- `ANDROID_KEYSTORE_PASSWORD`
- `ANDROID_KEY_ALIAS`
- `ANDROID_KEY_PASSWORD`
- `NATIVEBETA_CERT_SHA256`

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
