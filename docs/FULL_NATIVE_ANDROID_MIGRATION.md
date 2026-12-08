# HangOwler full-native Android migration

## Decision
The release target is a genuinely native Android application built with Kotlin and Jetpack Compose. A React Native shell that embeds the existing site in WebView is not an acceptable final implementation.

## Safety rules
- Work only on `test/firebase-auth-verification`; never merge to or modify `main` as part of this migration.
- Keep the current Capacitor beta available as a rollback path until the native APK passes acceptance.
- Do not change Cloudflare Worker APIs, D1 schema, Firebase project, account identifiers, or production data merely to make the client migration easier.
- Never generate a replacement release signing key. Before any same-package upgrade, verify the original release certificate and versionCode.
- Do not ship a placeholder screen or a WebView wrapper as a completed native app.

## Native Android package identity

- Every APK built from `native-android/` must use `com.hangowler.nativebeta` as both the Gradle namespace and Android `applicationId`.
- The older Capacitor beta remains a separate rollback app under `com.hangowler.beta`; it is not the native Compose APK and must not be mistaken for it.
- The current Firebase Android configuration is registered for `com.hangowler.beta`, not `com.hangowler.nativebeta`. Do not copy or edit that JSON as if it were valid for the native package. Register `com.hangowler.nativebeta` in Firebase and add the actual signing certificate fingerprints before enabling native Google sign-in.
- The existing signed-APK update feed belongs to the Capacitor beta. Do not publish a nativebeta APK to that feed until the native app has its own verified updater and package/signature validation.

## Target architecture
- Android app: Kotlin, Jetpack Compose, Material 3, Navigation Compose, lifecycle-aware state, coroutines/Flow.
- Identity: existing Firebase project `nightowler-15dd5`; preserve Firebase UID as the account identity. Implement email/password, verification, Google sign-in, and mandatory username completion.
- Backend: retain the existing Cloudflare Worker API and D1 data model. Create typed Kotlin API/repository layers that match the actual current endpoints and response contracts; do not guess endpoint shapes.
- Messaging: native Compose conversation list, conversation screen, message composer, attachments and delivery/loading/error states; realtime transport must follow the backend's existing supported protocol.
- Contacts/groups: native contacts list, HangOwler-user/invite distinction, private/group creation, enforce 250-member maximum in UI and backend.
- Calls: do not expose call actions as working until a real call service/signaling/media implementation and Android permission/ringing tests pass.
- Device integration: Android notification channels/FCM, sound/vibration, runtime permissions, camera/microphone, file picker, location-sharing consent, and secure APK installer/update flow.
- Updates: preserve in-app APK update delivery for native binary releases. Use remote configuration/server-side changes for compatible non-binary changes only; do not claim OTA can replace Kotlin/native code.

## Migration sequence
1. Inventory and document current Worker routes, auth flows, database entities, realtime events, and existing native integrations from source code and tests.
2. Create an independent Kotlin/Compose Android project and CI build on this branch with a temporary application ID for test installs until signing-key parity is proven.
3. Implement the native design system and app shell/navigation (Chats, Calls, Contacts, Settings, Profile) with accessibility, loading, empty, error, and success states.
4. Implement Firebase authentication and mandatory username flow; verify returning sessions and account continuity.
5. Implement profile/account loading, contacts, groups and conversation list against verified API contracts.
6. Implement conversation messaging, attachments and notifications.
7. Implement calls, camera, location-sharing approval and other device capabilities only with real service support and device tests.
8. Port and verify the in-app APK update mechanism; test signature, package, version ordering, download integrity, installer handoff and rollback behavior.
9. Run automated tests, Android build, simulator/device interaction tests, backend regression tests and a migration acceptance checklist.
10. Only after all critical tests pass, prepare a signed beta APK and a staged migration/release plan. Keep the existing beta as rollback until user acceptance.

## Acceptance gates
- No WebView or remote website is used for primary app screens.
- Sign-in, Google sign-in, email verification, username creation and returning-session restoration pass.
- Profile, account details, contacts, call history and conversation data load correctly for a real test account.
- Core navigation and touch interactions feel native; no dead buttons or fake “working” states.
- Permissions are requested contextually; denied permissions fail safely.
- Push, sound/vibration, attachments, location consent and calls are tested on Android hardware where required.
- APK update preserves the package identity and accepts only the verified signing certificate; update/rollback behavior is tested.
- Build artifacts, test results and known limitations are recorded. No claim of completion without evidence.

## Current status
The Kotlin/Jetpack Compose app exists under `native-android/` and its Gradle namespace/applicationId are `com.hangowler.nativebeta`. CI and a manual nativebeta APK workflow now assert this identity; release signing can use the existing Android keystore secrets. A successful native APK build is not yet confirmed because recent GitHub Actions runs fail before providing job steps or build logs. Native Firebase Google sign-in is not implemented in this Compose app, and the Firebase Android registration currently belongs to `com.hangowler.beta`. The native Compose app's in-app APK updater is also not yet ported; the older Capacitor beta/update feed remains a separate rollback path. The `expo-native` directory is a React Native WebView compatibility shell, not the full-native implementation.
