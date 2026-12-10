# HangOwler full branch and NativeBeta 2.0 audit

Audit date: 2026-12-10  
Target: `nativebeta-2.0`  
Code commit validated by CI: `b6e210a1453bd8f08d95e5daa553a5b6f6d08373`  
`main` was inspected read-only and was never modified, merged, or pushed.

## 1. Repository-wide branch audit

The comparisons below use `nativebeta-2.0` as the target. “Ahead” means commits unique to the compared branch; “behind” means commits already represented by the target branch.

| Branch | Ahead | Behind | Finding / action |
|---|---:|---:|---|
| `main` | 2 | 1,055 | Two unique workflow-only commits concerning Preview D1 migrations. No app code was missing; kept separate. Untouched. |
| `apk/older-beta` | 1 | 1,094 | Its only unique change is `.github/workflows/android-apk.yml`, an older-beta APK workflow. Not applicable to the Kotlin app. |
| `feature/large-file-transfer-evaluation` | 0 | 38 | No unique commits remain. Its Credential Manager / Firebase Google sign-in implementation was merged into NativeBeta via PR #3. |
| `fix/signup-schema-and-audit` | 9 | 1,078 | Nine unique commits touch the old Worker and signup/staging workflows. Not safe to merge wholesale: its Worker is an older implementation. Relevant password-strength and legacy-login compatibility were ported selectively. |
| `native-android-migration` | 0 | 361 | No unique commits missing from NativeBeta. |
| `test/firebase-auth-verification` | 0 | 280 | No unique commits missing from NativeBeta. This is the older web/Capacitor line, not the NativeBeta APK target. |
| `nativebeta-2.0` | — | — | Retained as the only target for this work. |

No old branch was wholesale-merged over NativeBeta. The older Capacitor APK workflow tied to the test branch and original signing certificate was removed from this branch to avoid accidentally building the wrong app or implying that the lost original key was available.

## 2. Changes made on NativeBeta

### Launcher and startup
- Added the exact owl artwork supplied by the user as an Android launcher asset.
- Updated adaptive and legacy launcher resource definitions to use that image.
- Updated the in-app startup splash to use the same owl artwork.
- Removed the obsolete placeholder vector resource.

### Authentication and account recovery
- Merged the missing Credential Manager + Google ID-token/Firebase exchange implementation from the feature branch.
- Kept the Firebase email/password verification flow.
- Added a legacy sign-in fallback for accounts created before Firebase: users can enter an old username or email identifier; Firebase is attempted first for email accounts, then the legacy Worker route is tried.
- New account creation now requires at least eight characters; existing sign-in still accepts older six-character passwords.
- The native UI now displays the server's specific 403 rejection reason instead of replacing it with a generic permission message.
- Native Worker requests now include the Worker's own Origin header, matching its CSRF check.

### Production API and updater
- Changed the native API client from the isolated test Worker to `https://hangowler.iamdebrizzy.workers.dev`.
- Changed Orion update checks and APK retrieval to the same production Worker.
- Added regression tests preventing accidental reversion to the test Worker.
- This changed the native client configuration only; no production Worker deployment or remote database was performed.

### Notifications
- Declared Android 13+ `POST_NOTIFICATIONS` permission.
- Added a runtime permission request after an authenticated session is ready.
- The selectable owl-hoot sound and complete FCM notification-sound routing are still not implemented.

### Build and regression protection
- Added a Google-hosted Maven Central mirror to reduce CI dependency failures caused by HTTP 429 responses.
- Added a NativeBeta validation workflow for frontend/Worker type-checking, tests, frontend build, Wrangler dry-run, local D1 migrations, and native endpoint checks.
- Added automated checks for launcher asset references, Google auth wiring, legacy login fallback, notification permission, and production Worker endpoints.
- Added APK workflow concurrency so stale builds are cancelled when newer commits arrive.

## 3. Verification results

### Worker and repository validation

Run: [NativeBeta Worker and database validation #9](https://github.com/IamDeBrizzy0024/HangOwler/actions/runs/48460853195)

All steps passed:
- TypeScript type-check for frontend and Worker.
- **116 automated tests passed; 0 failed.**
- Frontend production build.
- Wrangler Worker dry-run; no deployment.
- All D1 migrations applied successfully to a throwaway local database.
- Native API and Orion production-host regression checks.

### Native Android build

Run: [NativeBeta 2.0 Android APK](https://github.com/IamDeBrizzy0024/HangOwler/actions/runs/48460853119)

All debug-build steps passed:
- Native package identity verified as `com.hangowler.nativebeta`.
- Kotlin source compilation passed.
- APK assembly passed.
- APK package and version verification passed.
- APK artifact upload passed.

Artifact:
- Name: `NativeBeta-2.0--44`
- Size: 39,850,848 bytes
- SHA-256: `fc7069f997cfad03a38d06a17047819f1173332c3140650a9b5346b581c67ddf`
- Available from the Actions run above; artifact retention expires 2027-03-10.

**Release signing was skipped.** The workflow did not receive the configured new release keystore/password/alias/certificate secrets. The artifact is a debug APK, not a signed release that can update an existing release installation in place.

## 4. Remaining blockers and limits

These are deliberately not marked complete:

1. **Real-device authentication:** CI verifies implementation and backend tests, but does not sign into the live Firebase project on a physical Android device. Google OAuth provider/client configuration and the NativeBeta package/signing fingerprints still need live-device confirmation.
2. **Account data:** the native API and Worker routes cover account/profile, conversations, contact matching, and account call history, and backend tests pass. Live production account/profile/contact/call-history loading has not been verified on the user's device.
3. **Production deployment:** native requests now target the production Worker host, but this audit did not deploy Worker code or change production D1/R2/KV.
4. **Orion in-app updates:** the client feed and APK endpoints are configured, but a signed release still needs to be published into the update KV/R2 feed. There is no verified signed-release publishing flow yet.
5. **Signing key:** the new release keystore secrets are not configured in the workflow. A debug APK cannot update an app signed with a different key.
6. **File transfers:** the app has an 8 GiB per-file limit and the Worker quota module caps total app storage at 8 GiB. This is not unlimited file size or storage. R2's larger technical object limit does not remove the app's free-tier quota.
7. **Call reliability:** native WebRTC currently configures public STUN servers but no TURN relay. Calls can fail on restrictive NAT/mobile networks; no universal call reliability claim is warranted.
8. **Notification sound:** Android notification permission is now handled, but the user's owl-hoot selector and end-to-end sound routing still need implementation and device testing.
9. **Device acceptance:** no physical-device install, sign-in, call, transfer-speed, background notification, or update-installation test was available in this audit.

## 5. Safety and branch boundary

- All source changes in this audit were committed to `nativebeta-2.0`.
- `main` was not changed.
- No production Worker deployment, remote D1 migration, keystore access, or release signing was performed.
- The successful debug APK is a build artifact for testing, not proof that every live backend feature is operational.
