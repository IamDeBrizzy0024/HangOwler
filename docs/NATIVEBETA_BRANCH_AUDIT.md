# HangOwler branch and NativeBeta audit

Audit snapshot: 2026-12-10. Scope: every branch visible in this repository. All writes in this audit target `nativebeta-2.0`; `main` was read-only and not changed.

## Branch comparison against `nativebeta-2.0`

- `feature/large-file-transfer-evaluation`: fully behind NativeBeta (0 unique commits; NativeBeta is 12 commits ahead). Its Google Credential Manager/Firebase sign-in changes were merged through PR #3.
- `native-android-migration`: fully behind NativeBeta (0 unique commits; NativeBeta is 335 commits ahead). Its native localization and UI work is in the newer lineage; no wholesale merge needed.
- `test/firebase-auth-verification`: fully behind NativeBeta (0 unique commits; NativeBeta is 254 commits ahead). This is the older web/Capacitor-oriented line; do not substitute its APK for NativeBeta.
- `apk/older-beta`: one unique commit, adding an older-beta APK workflow. Not merged; it does not improve the Kotlin NativeBeta application.
- `fix/signup-schema-and-audit`: nine unique commits across Worker/build/staging workflows. Not merged wholesale: its Worker is an older implementation and its deploy workflow applies only the initial migration directly. Cherry-picking that old Worker/workflow would risk replacing newer auth, calls, attachment, and migration logic. The signup/schema fixes need a targeted port with regression tests.
- `main`: diverged, read-only in this audit; no changes made.

## NativeBeta findings

### Corrected in this audit
- Replaced the generated purple owl launcher vector with the exact owl artwork supplied by the user. Added a compressed WebP launcher asset, adaptive-icon references for Android 8+, legacy bitmap launcher resources, and a matching deep-teal adaptive background.
- Native API requests were pointed at the isolated test Worker while the production deployment workflow publishes `https://hangowler.iamdebrizzy.workers.dev`. Updated `HangOwlerApi.kt` to the production Worker.
- Orion update checks and APK downloads were also pointed at the test Worker. Updated `OrionUpdateEngine.kt` to the production Worker.
- Added a regression test asserting both native endpoints stay on production and do not regress to the isolated test Worker.
- Added a Google-hosted Maven Central mirror before Maven Central to reduce CI failures caused by HTTP 429 rate limits.

### Confirmed gaps requiring more work
- Launcher resources are still the generated vector assets. The supplied owl image has not yet been committed into Android mipmap resources; the icon is not fixed yet.
- Google sign-in UI and Credential Manager exchange now exist, but the checked-in Firebase Android configuration registers `com.hangowler.beta`, while NativeBeta's application ID is `com.hangowler.nativebeta`. A matching Firebase Android app registration and SHA fingerprints are required before Google sign-in can be considered operational.
- Native auth/session restoration still needs a full lifecycle test. The API source documents Firebase refresh-token restoration as separate work.
- Native API and Orion now use production Worker; runtime tests must verify auth, account/profile, contacts, conversations, call history, and updater endpoints against production before claiming the data-loading issue is resolved.
- Cloud attachment client has an explicit 8 GiB limit. This is not unlimited transfer. Actual throughput and server-side R2/quota limits need measurement and review.
- No real-device functional verification has been performed by this audit.

## Build evidence
- Run #13 (ID `48458055001`) succeeded: Gradle project checks, unit-test task, APK assembly, package/version verification, and artifact upload all passed.
- It was a debug build. Release signing was skipped; it is not verified as install-over-existing-app compatible.
- A newer build triggered by the production-endpoint and regression-test commits is running separately.

## Safe integration decisions
- Do not merge old branches wholesale. Port only isolated fixes after comparing them with current Worker/native implementations.
- Keep all work on `nativebeta-2.0`; do not merge or push to `main`.
