# HangOwler NativeBeta 2.0 — Screen-by-Screen and Feature-by-Feature Audit

**Audit date:** 2026-12-11  
**Target branch:** `nativebeta-2.0` only  
**Audit baseline:** redesign pass on `17c53220dc2c4025b4c7aa35998d260b13c72c26` (branch `nativebeta-2.0`).  
**Method:** Static inspection of the complete tracked NativeBeta source tree, Compose screen functions, native API client, Worker routes, migrations, Android manifest/build config, update workflow and existing automated tests.  
**Not performed:** Emulator/physical-device interaction, visual screenshot inspection, live Firebase sign-in using a real account, real two-device call, FCM delivery, large-file transfer benchmark, or signed update installation. Production Worker deployment and health checks have passed, but these do not replace device acceptance.

## Executive result

NativeBeta has a substantial native Compose implementation. It is not just a splash screen or a handful of headers: source includes five main destinations, channel screens, chat detail, profile, contacts, settings, calls, location consent, message controls, scheduling, polls/quizzes, cloud attachments, and Orion update UI.

However, **the source is not release-ready**. The most important remaining work is integration and end-to-end verification, not simply adding more visible controls.

### Highest-priority blockers

1. **Firebase username sign-in — Implemented and deployed; device acceptance pending.** The Worker now resolves a public username to its Firebase identity email internally, verifies the password and verified-email status with Firebase, checks the Firebase UID against the linked identity, and issues the normal HttpOnly HangOwler session. A D1-backed per-username/per-IP throttle is in place. The API response contains the public username, not the private email. Existing legacy username login remains as a fallback. The Worker deployment, production D1 migration guard, and health check passed. Test real Firebase email and username sign-in on the installed NativeBeta build; Google sign-in still needs real-device/OAuth fingerprint verification.
2. **FCM delivery — In progress / device-unverified.** The current `native-android` Gradle build applies `com.google.gms.google-services`, and `native-android/app/google-services.json` is present for project `nightowler-15dd5` and Android application ID `com.hangowler.beta`. That package is intentional: `com.hangowler.nativebeta` is the Kotlin namespace, while `applicationId = com.hangowler.beta` preserves the installed app identity. The remaining gates are a valid Worker `FCM_SERVICE_ACCOUNT_JSON`, token registration, and real-device message/call notification delivery and tap-through.
3. **Outgoing-call placement — Source-level check passed.** `CallsPanel` contains the recipient list and audio/video start actions. The latest validation step confirms the outgoing actions are in Calls and rejects the old conversation-level call handler. Real two-device call acceptance is still outstanding.
4. **Release and Orion publication — awaiting the deliberate signed-release trigger.** Ordinary pushes build debug APKs. A deliberate `[nativebeta-release]` commit on `nativebeta-2.0` now triggers the release path, which retrieves and verifies the original EAS signer, builds a release APK, checks package/version/signature, publishes the APK and manifest, then downloads both public updater routes and compares size and SHA-256. The latest successful debug build does not publish the live feed.
5. **No device acceptance — Blocked.** No physical-device test proves authentication, profile/contact/chat data loading, calls, background notifications, attachment resume, permission behavior, or in-place APK update.
6. **Authentication regression tests — Passed in the production deployment workflow.** Type-check, automated Worker/auth tests (including username sign-in, generic invalid-identifier behavior, and rate-limit blocking), frontend build, Worker dry-run, and the production D1 migration guard all passed. The separate full NativeBeta validation workflow is still running through local migration and Android compile/artifact checks.

## Screen-by-screen audit

Statuses follow the repository acceptance vocabulary: **Implemented—not tested**, **In progress**, **Blocked**, or **Tested—passed**. “Implemented” means source wiring exists, not that a real user flow passed.

| Screen / route | What exists in source | Status | What still needs doing |
|---|---|---|---|
| Android launch / splash | Native Activity + Compose startup, owl artwork, animated splash, initial account loading, encrypted session cookie restore, Orion foreground check and scheduled background checker | In progress | Verify one splash only on real Android versions; check gradient seam/animation, cold/warm launch, process death, offline startup, session expiry and retry. |
| Sign-in | Email/password Firebase sign-in, Google Credential Manager token flow, Firebase public-username sign-in through Worker, D1 username/IP throttling, legacy account fallback, password visibility, loading/error feedback | In progress | Real-device test valid/invalid email and username credentials, rate-limit UX, provider-disabled/network failures, Google OAuth, and returning session. |
| Sign-up | Firebase email/password creation, verification email, validation, exception handling | In progress | Verify verification link round-trip, duplicate account, weak password, resend, cancellation, and that email never becomes public username. |
| Username setup | Mandatory username gate, validation and API submission | Implemented—not tested | Test uniqueness races, reserved names, retry, Google sign-up, old account without username, and persistence after app restart. |
| Chats list | Loads account then conversations; search/filter/favorites/folders and list states are present in Compose source | Implemented—not tested | Validate actual profile and conversation payloads on the production account; test unread counts, read state, sorting, empty/error/offline and refresh recovery. |
| Conversation detail | Message list, composer, emoji, reply, edit/delete, pin, reactions, forward/share/copy, read receipts, disappearing-message controls, More menu, schedule, polls/quizzes, attachments, voice recording and location sharing | In progress | Full interaction pass for every menu/action and lifecycle; verify attachment previews/opening, upload cancel/resume, message ordering/duplicate prevention, media playback, accessibility and all empty/error states. |
| Channels discovery | Public/private channel discovery, create, follow/leave, owner/manage, invite acceptance | Implemented—not tested | Exercise owner/admin/member/visitor roles, private invite lifecycle, duplicate actions, pagination/refresh, and authorization failures. |
| Channel detail | Description, posts, publish, invite by username, follow/leave | Implemented—not tested | Verify role-specific UI, post limits, moderation/reporting, private membership enforcement and failure recovery. |
| Calls destination | Incoming call answer/decline, active call state, recipient discovery, outgoing audio/video start, mute, camera toggle, camera flip, remote/local video, end/dismiss, server call history | In progress | Source-level placement check passes; test two physical devices, audio route, ringtone/vibration, camera, TURN relay, network handoff, backgrounding and call cleanup. |
| Contacts | Username search, consent-first device email matching, invite friends, open private chat, block user, create group | In progress | Verify permission denied/permanently denied, large address book, duplicates, no-match and server errors; ensure contacts are not uploaded before explicit permission. |
| Group creation / management | Create group, invite by username, pending invitations, member listing, 250-participant display/cap, report group | In progress | Add/verify leave-group and broader group controls; test owner/member roles, invite acceptance/expiry, full-capacity race and 250th/251st member. |
| Profile | Display name, bio, public/private visibility, Online/Busy/Idle presence, save/refresh | In progress | Avatar/photo, username/account details and account lifecycle are absent or not evidenced; verify data load/save and visibility enforcement across accounts. |
| Settings | Update Center, notifications, owl/system sound choice, vibration, message/group/call toggles, previews, Wi-Fi-only, remind later, Light/Dark/System, 10 languages, last-seen privacy, blocked users, account sign-out | In progress | Verify every toggle changes actual Android behavior; validate channel changes after preference updates; add missing privacy/account controls only where required; test sign-out/re-auth and persistence. |
| Location consent / sharing (inside conversation) | Request, approve/decline, share only after approval, list shared locations, stop, expiry tracking | Implemented—not tested | Verify Worker enforcement against direct API misuse, permission denial, timeout, expiry, multiple recipients, app restart and stale local share state. |
| Update Center / Orion prompt | Check feed, metadata validation, SHA-256 download check, package/version/signer match, install-permission flow, progress, Wi-Fi preference, reminder preference, periodic WorkManager scheduling | In progress | Publish a signed NativeBeta APK and matching manifest; verify installed-app update with same certificate; test no-feed, malformed metadata, interrupted download, wrong hash/package/signer, permission denial and rollback/recovery. |
| Notification tap / deep link | FCM service constructs intent with conversation/message IDs; Activity handles new intent by recreation | In progress | Test cold and warm notification taps, correct conversation and message targeting, group/private previews, duplicate notifications and Android notification settings. |
| System / accessibility states | Compose loading, empty and error panels exist; light/dark/system palette; localization catalogue | In progress | Visual audit at small/large font scale, screen reader, contrast, touch target, keyboard navigation, landscape, small screens, RTL Arabic and Android edge-to-edge/insets. |

## Feature-by-feature functional audit

| Feature | Source evidence | Status | Remaining acceptance work |
|---|---|---|---|
| Firebase email/password | Identity Toolkit sign-up/sign-in, account lookup, email verification and password reset methods; Worker username-login verifies Firebase password and UID without exposing email | In progress | Real Firebase account/device verification; prove session restoration, username sign-in, rate-limit UX and error mapping. |
| Google sign-in | Credential Manager Google ID token → Firebase `signInWithIdp` → Worker Firebase session | Blocked | Resolve live 401 and validate OAuth client + package + signing certificate. |
| Legacy account compatibility | Legacy login endpoint remains as fallback after Firebase username lookup returns a generic 401 | Implemented—not tested | Test older username/email accounts and prevent accidental linking to a different Firebase identity. |
| Private email / public username | Worker returns public profile separately; Firebase identity table stores email privately; mandatory username gate | Implemented—not tested | Verify no API response, search result, profile or notification leaks email. |
| Encrypted session | Android Keystore-backed encrypted cookie storage; Worker HttpOnly cookie/session validation | Implemented—not tested | Test process death, expiry, server 401 vs 500, logout failure and secure storage migration. |
| Real-time chat | Durable Object chat rooms, authenticated WebSocket, Worker membership checks | Implemented—not tested | Test reconnect, duplicate events, background/resume, two-device consistency and offline recovery. |
| Read receipts | Worker read/unread routes and conversation UI actions | Implemented—not tested | Cross-device read/unread consistency and privacy expectations. |
| Message controls | Reply, edit, delete, pin/unpin, reactions, forward/share/copy | Implemented—not tested | Permission/ownership edge cases and visual interaction tests. |
| Disappearing messages | Supported durations off / 1 hour / 1 day / 7 days | Implemented—not tested | Expiry enforcement, offline devices and quoted-reply redaction. |
| Scheduled messages | Schedule, list and cancel API/UI; Worker cron processing | Implemented—not tested | Test timezone/DST, worker claim races, cancellation at send boundary and retry behavior. |
| Polls and quizzes | Create poll/quiz, options, correct answer/explanation, vote and results | Implemented—not tested | Test owner/participant permissions, duplicate votes, race conditions and result accuracy. |
| Cloud file attachments | Multipart upload, server quota/budget, R2, progress, resumable upload worker and download SHA verification | In progress | Test large files, interrupted process, expired URI grants, resume after reinstall/restart, download corruption and concurrent transfers. Current design has finite app quota/limits; it is not unlimited storage or unlimited file size. |
| Voice messages | Microphone recording control in conversation composer | In progress | Verify recording permissions, codec/container, playback, cancel, upload, duration limits and interrupted recording. |
| Groups | Backend-enforced 250 participant limit, pending invitations, member listing, report route | Implemented—not tested | Full UI lifecycle and cap/concurrency tests on real accounts. |
| Channels | Public/private creation, follow/leave, private invitation, posts | Implemented—not tested | Full role/security and real-account acceptance tests. |
| Audio/video calling | WebSocket inbox, Worker signaling, WebRTC, STUN plus optional TURN credentials, ringtone, timeout, reconnect state, camera/mute controls, history | In progress | Outgoing flow relocation; configure/verify Cloudflare TURN secrets; test two devices on different networks, call interruption, Bluetooth/earpiece/speaker and camera fallback. |
| Call history | Account-scoped Worker API and local fallback records | Implemented—not tested | Confirm server records are authoritative, deduplication, correct timezone/direction/outcome and cross-device sync. |
| Contacts matching | Runtime READ_CONTACTS consent, local email extraction, exact-match Worker API, invitation share sheet | In progress | Privacy review, permission edge cases, large contact lists and no-email-exposure tests. |
| Location sharing | Per-recipient approval in Worker, runtime location permission, expiry, stop | Implemented—not tested | Device/location provider tests and security test that direct publish without approval is rejected. |
| Push notifications | FCM Worker sender, token routes, Google Services Gradle plugin/config, native service, sound/vibration preferences | In progress | Verify the Worker service-account secret, token registration, delivery and tap-through on a physical device. |
| Owl-hoots | Raw sound resources, notification channel IDs derived from sound/vibration settings, call ring URI | Implemented—not tested | Confirm sound selection actually takes effect on Android 8+ where channel settings are user-controlled; test call and message sounds separately. |
| Themes | Light, Dark and System palette selection persisted in preferences | Implemented—not tested | Full screen contrast/visual check, system mode change while app open, dialogs/keyboard/status/navigation bars. |
| Localization | English, Kiswahili, French, Arabic, Portuguese, Spanish, Simplified Chinese (Mainland), Traditional Chinese (Taiwan), Korean, Japanese; automated literal-key coverage tests | In progress | Validate all screens and dynamic server text, plurals/date/time/number formatting, text expansion, font fallback and Arabic RTL. |
| Orion update | Native-specific manifest and APK routes; hash/package/version/signer checks; installer permission | Blocked | Release credentials + signed artifact + Cloudflare publication + in-place install proof. |
| Offline/recovery | API error states and retry controls; WorkManager upload/update workers | In progress | Systematic airplane-mode, flaky network, process kill, app upgrade, storage-full and expired-session tests. |
| Accessibility | Some content descriptions and minimum-height controls exist | Not started | Screen-reader semantics/order, dynamic font scale, focus, contrast, touch target audit and reduced-motion behavior. |

## Concrete source-level defects / mismatches to fix

1. **Live Firebase/Google sign-in 401 remains unresolved.** The code path and static configuration are present, but the production Worker environment and real Google sign-in exchange have not been verified on a device. Confirm the deployed `FIREBASE_PROJECT_ID`, `FIREBASE_API_KEY`, enabled providers and OAuth client configuration; do not infer the cause from the generic 401.
2. **Firebase config audit correction:** the current branch does include the Google Services Gradle plugin and `native-android/app/google-services.json`. Its `com.hangowler.beta` package is correct because that is the Gradle `applicationId`; `com.hangowler.nativebeta` is only the Kotlin namespace.
3. **Call placement audit correction:** outgoing call recipient selection and audio/video actions are already in `CallsPanel`; the latest source-contract CI step passes. The outstanding call work is runtime/network acceptance, not moving the buttons again.
4. **Legacy Capacitor APK updater:** `src/nativeApkUpdater.ts` was found using the isolated test Worker. It has now been changed to the production Worker and a regression test has been added; the post-fix CI run must verify it.
5. **Update release is not live:** the current Android push workflow selects debug build; signing and Cloudflare KV publish steps are skipped unless manually dispatched as release with all required `NATIVEBETA_KEYSTORE_*` and `CLOUDFLARE_API_TOKEN` secrets. Debug APK cannot update an installed release with a different signer.
6. **No verified native UI test suite:** repository tests are primarily Node Worker/source-contract tests. The Android workflow runs Kotlin unit-test task and assembles APK, but there is no tracked Compose UI/instrumentation test suite in the inspected tree. Build success is not screen-level interaction proof.
7. **Finite transfer budget:** current product code uses quota/budget controls. The earlier audit records an 8 GiB per-file ceiling and 8 GiB total account storage budget. This does not meet an unlimited-size/unlimited-storage promise; keep this explicit and benchmark the real free-tier path.
8. **TURN deployment dependency:** NativeCallEngine requests ephemeral TURN credentials and falls back to public STUN if unavailable. Production must have `TURN_KEY_ID` and `TURN_KEY_API_TOKEN`; without them some carrier/NAT networks will fail.
9. **UI redesign is not yet accepted:** Compose source uses cards, rounded controls, colors and transitions, but there has been no device screenshot pass. The whole-screen redesign acceptance remains open until each screen, dialog, menu and state is visually inspected on device.
10. **Notification deep-link acceptance:** Activity recreates on new intent, but the actual warm/cold app tap path has not been device-tested. Verify both conversation and message targeting.

## CI evidence — current follow-up

- Validation run **48537485432** on `nativebeta-2.0` passed frontend/Worker type-check, Worker/auth/messaging/attachment/API tests, frontend build, Wrangler dry-run, local D1 migration checks, call-placement checks, and production-host checks for the Kotlin API and Orion updater.
- Android `:app:testDebugUnitTest` and `:app:assembleDebug` were still running at the time of this audit update; package verification and artifact upload had not yet run.
- The legacy Capacitor updater production-host regression test was added after run **48537485432** started, so a newer run must verify that fix.
- No production Worker deploy, remote D1 change, signed release APK, or Orion publish was performed.

## Recommended execution order

1. Re-run Worker validation after the assertion correction; resolve any real failures.
2. Root-cause the live Firebase 401 and verify Google sign-in on a physical device using the preserved app identity and original signing certificate.
3. Verify FCM token registration, service-account configuration, delivery and notification tap-through on a physical device.
4. Test outgoing and incoming audio/video calls on two devices and different networks, including TURN relay, permissions, audio routing and lifecycle cleanup.
5. Complete screen-by-screen UX review and redesign, including Arabic RTL, accessibility, empty/loading/error/offline states.
6. Complete feature E2E for messaging, groups (250), channels, contacts, location, call history, polls, scheduled messages and resumable file transfer.
7. Configure and verify the permanent NativeBeta signing identity, manually build release, publish Orion metadata/APK, and test in-place update over the installed signed app.

**Audit conclusion:** The source inventory and implementation gaps are now mapped. NativeBeta is a substantial implementation, but it is still **not release-ready**. Do not label the full audit passed, the app fully functional, or the Orion update published until the remaining device, integration, visual and release gates have evidence.


## Reconciliation note — 2026-12-10

This pass corrected stale findings from the earlier audit snapshot. In particular, the native Firebase Gradle/config files are present, the Firebase JSON package matches the actual Android `applicationId`, and outgoing call initiation is already located in the Calls destination. These are not current source defects. The current source and CI checks still do not substitute for live Firebase, FCM, call, visual, or signed-update testing.


## Branch comparison — 2026-12-10

Compared the active branches without changing or merging any branch:

- `feature/large-file-transfer-evaluation`, `native-android-migration`, and `test/firebase-auth-verification` have no commits ahead of the current NativeBeta line in the branch comparisons; their relevant work is already represented in `nativebeta-2.0`.
- `fix/signup-schema-and-audit` has older signup/staging-only commits not present as identical commit objects on this branch. The important production-safe outcomes were checked in the current source: Worker PBKDF2 uses 100,000 iterations, and the Worker error handler does not return staging stack traces. Its isolated staging workflow is not required for the NativeBeta app path.
- `apk/older-beta` contains a separate legacy Capacitor APK workflow that uses a different Android application ID and a remote Worker wrapper. It is not a safe source for NativeBeta in-place update changes and was not copied.
- `main` has two commits unique to its preview-D1 workflow history. Main was not modified, merged, or retargeted.

## Latest validation after audit fixes

- Run **48538578084** is validating the current source after the legacy updater endpoint fix, Firebase refresh single-flight guard, and added native Firebase configuration/session regression tests.
- Earlier run **48537485432** passed its web/Worker tests, frontend build, Worker dry-run, local D1 migrations and source-contract checks; it was cancelled during Android compilation when later fixes were pushed. The newer run must complete before the updated Kotlin code is considered build-verified.


## Localization defect found and corrected — current source

A second static pass found that 23 base native UI strings in `val t = mapOf(...)` had only six translations, so the four newer language indices (Simplified Chinese, Traditional Chinese/Taiwan, Korean and Japanese) fell back to English for those entries. All affected base strings now have ten entries. The language test was repaired and strengthened to assert that every list in both native translation catalogues has exactly ten values. The new test is awaiting the current CI run.


## External service gates found in current deployment config

These are not Kotlin defects and cannot be truthfully marked fixed by source edits alone:

- **Large cloud attachments are not active in the current Wrangler binding.** `wrangler.jsonc` binds `APP_UPDATES_KV` but does not bind the dedicated `CHAT_ATTACHMENTS` R2 bucket. The native upload client falls back to the legacy 1 MB path when cloud storage is not configured. The native client also enforces an 8 GiB per-file ceiling and the Worker enforces an 8 GiB account storage cap; this is not unlimited storage. A real R2 bucket must be created/bound and quota/operation budget tested before large-file sending can be accepted.
- **TURN relay is optional at runtime.** The Worker requires `TURN_KEY_ID` and `TURN_KEY_API_TOKEN` to mint Cloudflare Realtime TURN credentials. If unavailable, the Android call engine falls back to STUN-only ICE, which cannot guarantee calls through restrictive NATs. Real-device calls need the TURN secrets configured and verified.
- **FCM delivery requires a Worker service-account secret.** `FCM_SERVICE_ACCOUNT_JSON` is optional in the Worker type and must be configured for server-side Firebase Cloud Messaging delivery. The checked-in Firebase Android config and messaging service do not prove that production push delivery is working.
- **In-place release remains gated by the original signing certificate.** Debug validation artifacts are not suitable updates over an app signed with the original production key. No replacement signing identity may be used as a workaround.


## Background incoming-call recovery added — current source

The call path has now been extended beyond a live WebSocket:

- Migration `0030_call_invitations.sql` stores short-lived, private incoming offers with a 45-second expiry.
- The Worker persists validated offers, exposes authenticated `GET /api/calls/pending`, resolves invitations on answer/reject/busy/hangup, and sends high-priority FCM data pushes for incoming calls.
- The native API fetches pending invitations when its call inbox starts/reconnects. The call engine restores the incoming offer and routes the UI to Calls.
- The FCM service now creates an incoming-call notification using the configured owl/system ringtone and vibration preferences. Tapping it opens the Calls destination; handled calls dismiss the notification.
- The call notification path still depends on production `FCM_SERVICE_ACCOUNT_JSON`, the D1 migration being applied, Android notification permission, and real-device validation. It is not marked production-verified until those checks pass.

## Follow-up verification — 2026-12-10 (NativeBeta 2.0)

### Latest full CI result

- Commit: a24b859626f556d87cd67f131bbcd7f5c515354a on nativebeta-2.0.
- Workflow run 48568497742 completed with conclusion success.
- Worker/frontend type-checks, Worker/auth/messaging/attachment/API tests, frontend build, Worker dry-run validation and local D1 migrations passed.
- NativeBeta Android compilation and unit tests passed.
- Debug APK package/version identity verification passed.
- Artifact NativeBeta-2.0-debug-validation-135 uploaded (40,334,304 bytes; expires 2026-12-24). This is a debug validation artifact, not an OG-key signed update.

### Auth/session source review

- Native sign-in paths were re-read: Firebase email/password, Google Credential Manager token exchange, email verification lookup, Firebase-to-Worker session exchange, legacy username fallback, encrypted refresh-token persistence and /api/auth/me profile loading.
- Worker /api/auth/firebase, /api/auth/login, /api/auth/me and username-required gate were re-read. The source contracts are internally consistent: the Worker returns a public user object and an HttpOnly session cookie; the native client persists the cookie and uses Firebase refresh-token recovery after a Worker 401.
- This source review does not reproduce the reported live sign-in failure. No live account credentials or physical-device login test were available, so sign-in is not marked device-verified. Capture the exact HTTP status/error from a real affected login before changing the auth contract or weakening email verification.
- Google sign-in remains dependent on the OAuth client configuration matching the installed APK signer; the original release signing identity is still the required identity for the installed app.

### Pipeline and repository state

- The NativeBeta Android preview workflow is configured for debug APKs on pushes and requires explicit manual dispatch for a signed release. Release signing is pinned to the original SHA-256 certificate and also checks the Firebase Android OAuth SHA-1.
- The separate Android preview workflow run 48568495502 for this commit is reported failed with no job details returned by the available run-jobs endpoint. It is not counted as a successful APK build; the successful NativeBeta validation workflow above is the verified debug artifact.
- GitHub currently reports repository visibility as public. This conflicts with the previously stated intention to keep the repository private. No visibility change was made in this audit; the available repository tools did not expose an authorized visibility mutation.

### Release blockers remain

- FCM service-account secret FCM_SERVICE_ACCOUNT_JSON missing: background push delivery cannot be verified.
- TURN credentials TURN_KEY_ID and TURN_KEY_API_TOKEN missing: reliable relay calls cannot be verified.
- R2 bucket access/binding unavailable: large cloud attachment flow is not active; 8 GiB application/account caps remain and must not be removed without a working storage backend.
- Orion production update feed currently returns 404/no published update.
- Original signing key has not been restored/verified in EAS; no signed APK or in-place upgrade over the existing OG-key installation has been tested.

Status: Latest source/CI validation is green. The full product audit is still open: live authentication, physical-device call/push testing, storage integration, visual/accessibility review, repository privacy and signed in-place update remain unverified or blocked. No production release was published and main was not changed.

### Preview workflow trigger diagnosis

- The Android preview workflow file exists on nativebeta-2.0 and is registered as an active workflow, but GitHub reports its push run 48568495502 failed immediately with zero jobs.
- The repository default branch is main, and fetching .github/workflows/native-android-preview.yml from main returns 404. GitHub requires a workflow file to exist on the default branch for normal push-triggered workflow execution. This explains why the branch-only workflow is not starting jobs; it is not an Android compilation failure.
- Fixing that specific push trigger would require adding/enabling the workflow on main, which is explicitly outside the authorized scope. No main changes were made. The successful NativeBeta validation workflow remains the available green build-and-artifact path on this branch.

## Additional static finding — Firebase username sign-in gap (2026-12-10)

**Status: Blocked — implementation required; not device-tested.**

The NativeBeta sign-in field is labelled “Email or username”. The current client routes a non-email identifier only to the legacy `/api/auth/login` endpoint. The Worker deliberately rejects that endpoint for accounts linked to Firebase, while Firebase `accounts:signInWithPassword` requires an email address. Therefore a Firebase-linked user cannot currently sign in with their public HangOwler username, despite the UI implying that this is supported. Email/password sign-in and legacy username/password sign-in are separate paths; this is not evidence that either path works on a real device.

**Required safe fix:** implement a server-mediated username + password sign-in flow that verifies credentials with Firebase without returning or exposing the account email to the unauthenticated client. Add rate limiting and tests for valid/invalid username credentials, Firebase-linked accounts, legacy accounts, duplicate/ambiguous usernames, and privacy (no email in response). Do not add a public username-to-email lookup endpoint.

**Validation update:** GitHub Actions run `48570987177` on commit `96b1f517b702184df1c1962b28fdaa81ff176b89` completed successfully. Android compilation/unit tests, debug APK identity verification, and artifact upload all passed. Artifact: `NativeBeta-2.0-debug-validation-136` (40,334,301 bytes; expires 2026-12-24). This validates the debug build only; it does not verify live Firebase sign-in, username sign-in, device behavior, release signing, or in-place updates.


## Latest continuation — authentication and production evidence

- Added `POST /api/auth/username-login` for Firebase-linked accounts. The Worker looks up the public username and private Firebase identity in D1, authenticates against Firebase Identity Toolkit, verifies the returned UID and email-verification state, and issues the same HttpOnly session cookie used by email sign-in.
- Added `auth_login_attempts` D1 table storing only keyed hashes, with per-username and per-IP throttling. Raw email and IP values are not persisted in this table.
- Updated NativeBeta `HangOwlerApi.legacySignIn` to try Firebase username sign-in first and fall back to legacy password login only on 401. The client does not try to restore an old Firebase session during a username-login attempt.
- Added regression coverage for valid Firebase username sign-in, no private-email exposure, invalid identifiers, and throttled attempts. The corrected assertion checks that the response exposes the public username.
- Production deployment workflow run `48585574277` passed type-check and tests, frontend/Worker build, D1 migration guard, Worker deployment, and production health check. Production D1 now includes the username-throttling migration (32 migrations verified).
- Full validation run `48586503799` has passed type-check, Worker/auth tests, frontend build and Worker dry-run; local migration validation and Android compile/artifact checks are still in progress at the time of this update.
- This is not a full audit sign-off. Real-device authentication, profile/contact/call-history loading, call/FCM behavior, transfer benchmarks, and signed in-place update remain unverified.


## Full audit + redesign continuation — 2026-12-10

**Current scope:** `nativebeta-2.0` only. This continuation supersedes older status notes above where they conflict. It does not claim device acceptance or a completed visual redesign.

### Latest verified CI evidence

- Commit `d90e8c470515a5af22c16a4f2e2c53cd17f7de5f`: NativeBeta Android unit tests and debug APK build passed; package/version identity check passed. Artifact `NativeBeta-2.0-debug-343` was uploaded (40,344,172 bytes). This artifact is debug-signed and is **not** an in-place update for the installed release.
- Release run `48638971477`: the EAS signing credential was downloaded; its certificate matched the pinned NativeBeta certificate and the known signed baseline APK. Release APK package/version and signature checks passed. Artifact `NativeBeta-2.0-release-339` was uploaded (33,690,621 bytes). The workflow's bridge-deploy and Orion-publication steps were skipped on that run. This proves a compatible signed artifact was built, **not** that it was published or installed.
- Production API health and read-only update endpoint smoke checks passed. A 404 from the update endpoint is treated as “no release published”, not as an app update success.
- The latest validation workflow also passed type-check, Worker/auth/messaging/attachment tests, frontend build, Wrangler dry-run, read-only production smoke checks, local D1 migrations, and outgoing-call placement checks. Native Android compile/unit tests passed; artifact upload was still running at the last poll.
- A separate storage configuration audit failed at Cloudflare R2 bucket listing with API authentication error code 10000. The token is present but does not have effective R2 access for that operation. No secret value was read or changed.

### New source improvements in this continuation

- Google sign-in now resolves the foreground Activity at button-tap time instead of retaining a possibly stale Activity across recreation. Closing the Google credential sheet now produces a clear retry message rather than silently doing nothing. Real account-picker and Firebase acceptance still require a physical device.
- Contacts username and phone-book lookups now use a request-generation guard. If the query changes or a newer lookup starts, a late response cannot overwrite the latest result. Failure paths clear the loading state and show an error. The validation workflow now checks these guards and the Google lifecycle feedback to prevent regressions.

### Full redesign audit — findings and required direction

The native Compose implementation is already the primary UI; this is not a WebView conversion task. The existing palette preserves HangOwler's purple/owl identity and light/dark modes. However, the redesign is **not complete**. The current source still repeats a branded top header plus a second large title card on primary destinations, uses many large rounded cards for unrelated content, and relies heavily on manually assigned text sizes and nested localization wrappers. These patterns consume vertical space and make screens feel like stacked panels rather than a cohesive native product.

| Screen / surface | Current design finding | Required redesign and acceptance |
|---|---|---|
| Startup / splash | Native system splash is used; the duplicate Compose splash is disabled. | Verify no flash or gradient seam on device; keep one owl reveal and transition directly into the real loading/auth state. |
| Sign-in / sign-up | Large card with email/username, password and Google actions. | Establish one clear primary action, distinct sign-in/sign-up mode, visible password recovery, inline field validation, loading/cancel/error feedback and keyboard-safe scrolling. |
| Username setup | Separate mandatory setup gate. | Show live format/availability feedback, reserved-name explanation, retry and clear success transition; never expose private email as username. |
| Chats | Shared brand header and large title panel precede the list; controls are pill-shaped. | Replace the two-tier header with a compact native app bar; make search, filters, unread state and new-chat action prominent; refine row density, avatars, preview hierarchy and empty/offline states. |
| Conversation | Many message actions and feature dialogs are implemented in one large screen function. | Redesign bubble hierarchy, date/unread dividers, composer/attachment tray, voice recording, contextual menus and dialogs; verify every action and avoid overwhelming the More menu. |
| Contacts | Search, device-contact matching, invite chooser and group creation are presented as stacked cards. | Reorganize into clear HangOwler-user discovery and phone-contact matching sections with consent explanation, actionable matched/unmatched states, private/group choice and a visually distinct create-group flow. Do not upload or expose raw address-book data beyond the explicit matching request. |
| Groups | Creation and username invitation use a multi-step dialog. | Use a dedicated group setup flow with name, member preview, invite status, 250-member cap, role-aware member management, leave/report and confirmation states. |
| Calls / history | Calls and history are combined in the Calls destination. | Separate active/incoming call focus from recent history; refine ringing, connecting, reconnecting, failed and ended states; make mute, speaker, camera and end-call controls unmistakable. |
| Profile | Avatar is currently only an initial; editable display name, bio, visibility and Online/Busy/Idle are present. | Add a real profile-image/avatar flow and clear account details (public username only); strengthen section hierarchy and save/error feedback. Never display email publicly. |
| Settings | Many controls and preferences share one scrolling panel. | Group into Account, Privacy, Notifications, Appearance, Language, Storage and Updates sections; show real persisted state and Android permission status; use confirmation for destructive actions. |
| Channels | Discovery and channel detail are separate Compose surfaces. | Distinguish discovery cards from channel feed; make owner/member/visitor states and private invitation state clear. |
| Update Center | Metadata, progress and install permission are implemented in source. | Show current vs available version, verified download progress, signer/integrity status, install-permission guidance, retry and “up to date” state. Never imply the update is installed before Android's package installer completes. |
| Accessibility / localization | Compose text uses scalable sp units and the app has a ten-language catalogue. | Complete screenshot/device checks at font scales 1.0–2.0, TalkBack, contrast, 48dp targets, RTL Arabic, long translated labels, landscape and small-screen layouts. |

### Remaining hard blockers / external acceptance

1. **Live Orion update:** A same-certificate signed release artifact exists, but the successful release run skipped publication. The current branch workflow supports deliberate `[nativebeta-release]` publication after all signer/build checks. The current production update endpoint has not been proven to serve the new artifact, and no physical phone has installed it in place.
2. **R2 attachments:** `wrangler.jsonc` does not bind `CHAT_ATTACHMENTS`; Worker upload/download routes return 503 when it is absent. The Cloudflare token failed the R2 bucket-list permission check (code 10000). Large-file transfer is therefore not accepted; do not describe the 8 GiB code limit as available storage.
3. **Calls:** TURN credentials and real two-device ICE/audio/video acceptance remain unverified. STUN-only fallback cannot guarantee connectivity through restrictive NATs.
4. **Push notifications:** FCM token registration is implemented, but service-account configuration, delivery, notification permission and cold/warm tap-through still need real-device verification.
5. **Profile/contact/call history:** API/source paths exist, but real-account data loading and cross-device call-history behavior have not been accepted on a device.
6. **Visual acceptance:** This is a source-level redesign audit only. No emulator/physical screenshots or TalkBack session were available, so no screen is marked visually tested.
7. **Repository visibility:** The repository was observed as public during the prior audit, conflicting with the stated private-repository preference. No visibility change was made.

**Current overall status:** Automated source/build checks are green on the verified run above; the Google and Contacts improvements are now committed and their new CI guards are running. Full functional acceptance and full redesign remain open until device tests, visual review, service configuration and a verified live update installation pass.


### Follow-up redesign and localization improvements

- Primary destination headers were consolidated into one compact owl-branded app bar. The previous two-level brand header plus oversized title card is removed, reducing repeated chrome and returning vertical space to chat, calls, contacts, profile and settings content.
- The Google cancellation message is now translated in all ten native languages. The first test run correctly caught the missing translation; the catalogue was completed rather than weakening or bypassing the localization test.
- The ten-language test remains a hard gate: every literal native `appText` key must exist in the shared catalogue or the selected language catalogue, and every translation list must provide all ten values.


### Final verification snapshot before the next signed release

- Latest source commit in the audit sequence: `16b97e82a67e5e22780a4e5fd0c8e6cd30b343ed`.
- NativeBeta preview run `48644908365` completed successfully. Kotlin unit tests and Android debug build passed; package/version identity passed. Artifact: `NativeBeta-2.0-debug-350` (40,341,944 bytes). This is a debug validation build, not the release artifact to install over the existing app.
- Validation run `48644869377`: type-check, Worker/auth/messaging/attachment/API tests, frontend build, Wrangler dry-run, production updater smoke check, local D1 migrations, outgoing-call placement and updater/signing static checks all passed. Its duplicate Android compile/test step was still running at the last status poll; the separate preview build above had already completed successfully on the same source tree.
- The read-only production updater smoke check returned HTTP 200 for both the NativeBeta manifest and APK endpoint. This confirms a feed is currently served, but it does not identify the currently published version or prove that the new debug build is installable. The next release run must publish the new **release-signed** APK and verify public download hashes.
- Cloudflare storage audit remains blocked: the configured API token is present but R2 bucket listing fails with authentication code 10000. The Worker configuration still lacks the `CHAT_ATTACHMENTS` R2 binding, so large cloud attachments remain unavailable.


---

## 2026-12-11 — full native redesign and animation continuation

**Source commit:** `17c53220dc2c4025b4c7aa35998d260b13c72c26`  
**Branch:** `nativebeta-2.0` only. No main-branch changes.

### Design-system and interaction changes implemented

- **Primary navigation:** replaced the full-width flat bottom bar with a floating, rounded pill surface; added a subtle selected-icon scale animation; kept all five destinations; preserved Android navigation-bar insets; constrained long translated labels to one line with ellipsis.
- **Selection controls:** standardized notification sound, call ringtone, appearance, chat filter, folder, profile visibility, pinned-message and quiz selectors to circular pill shapes. Language and disappearing-message choices are pill-shaped as well.
- **Menus and submenus:** all five native dropdown surfaces (language, conversation actions, message actions, emoji picker and contact actions) now share the same rounded surface and palette. Their existing actions and dismissal callbacks are retained.
- **Motion:** page navigation retains the existing slide/fade `AnimatedContent`; selected navigation icons scale with `animateFloatAsState`; navigation, destination content and the branded app bar use `animateContentSize`. Existing startup pulse code remains in source but the second Compose splash is deliberately disabled to avoid a double-splash flash.
- **Shared destination header:** the previous two-tier brand header and oversized title card are consolidated into one compact owl-branded app bar, returning vertical space to destination content.
- **Brand and theme:** the purple HangOwler palette, owl identity, light/dark palettes and rounded Material shapes are retained. No generic rebrand or web-style controls were introduced.

### Surface-by-surface redesign audit

| Surface | Source-level result | Remaining acceptance |
|---|---|---|
| Chats list and filters | Shared compact header; pill filters/folders; animated page/content changes | Screenshot review, small-width and long-translation fit, real chat list data |
| Conversation detail | Rounded action menu surfaces for conversation and message actions; pill pinned/all-message selector; existing message tools retained | Walk every More-menu action and nested dialog, check menu scrolling, message long-press, attachment and composer states |
| Calls | Shared header/navigation and existing native call controls retained | Two-device call UX, incoming-call overlay, all call controls, device rotation/background/foreground |
| Contacts | Contact action menu shares the rounded dropdown style; consent-first matching remains | Permission denied/permanently denied, empty/search/loading/error states, group creation and invitation flows |
| Profile | Public/private visibility selector is pill-shaped; compact shared header | Verify all profile data loads and saves; avatar/account details; visual and cross-account privacy checks |
| Settings | Owl/system ringtone and notification sound, appearance and language selectors use pills; language menu rounded | Toggle persistence, all notification channel behaviors, dark mode, all ten languages and long labels |
| Channels | Compact shared header and existing rounded cards/actions | Discovery, create, follow, manage, invite, private membership and role-specific error/empty states |
| Dialogs and action sheets | Existing AlertDialogs inherit the shared rounded Material shape; dropdown menus now use a consistent 20dp surface | Inspect every dialog at small screen height, keyboard open, large font and RTL |
| Update Center | Existing progress, check, install, Wi-Fi and reminder controls retained | Release feed publication, actual in-place install, permission denied/retry and corrupted download cases |
| Splash/loading/error/empty | Existing native splash and loading/empty/error panels retained; duplicate Compose startup splash remains disabled | Cold/warm launch, no network, session expiry, retry, TalkBack and screenshot review |

### Animation audit

- Destination-to-destination navigation: slide + fade.
- Selected bottom-navigation icon: subtle scale animation.
- Navigation container, app bar and destination content: content-size animation.
- Startup: native system splash remains the sole active splash; Compose pulse implementation is retained but not shown.
- Material controls and dropdowns retain native ripple/open-close motion.
- **Still required:** physical-device frame/jank check, reduced-motion/accessibility review, animation behavior under large font scale and low-end Android performance.

### Verification for this source snapshot

- Android preview run `48648164957`: **success**.
- Kotlin unit tests and debug APK assembly: **passed**.
- Package/version identity check: **passed**.
- Artifact: `NativeBeta-2.0-debug-356`, 40,346,437 bytes. This is a debug validation artifact, not an update APK to install over the current signed release.
- Full validation run `48648164935`: Worker/auth/messaging/attachment tests, frontend type-check/build, production updater smoke test, D1 migration checks, outgoing-call placement and native API/updater/signing static checks passed; its duplicate Android validation build was still in progress at the last poll.
- Final workflow/YAML/shell verification run `48648164906`: **success**.
- A signed release has not yet been published from this redesigned snapshot. The next commit uses the explicit `[nativebeta-release]` trigger and must pass the original EAS certificate check plus public APK size/SHA round-trip checks.

### Remaining blockers — do not mark complete

1. **Real-device visual acceptance:** no current screenshots or emulator/physical-device session are available to inspect the actual rendering. All screen-level visual statuses remain source-reviewed, not visually accepted.
2. **Live update acceptance:** a release-signed APK and manifest must publish successfully, and the installed app must discover and install it without uninstalling. Server-side publication cannot prove the user's Android package installer completed.
3. **Authentication:** Firebase email/username and Google sign-in still need real-account/device acceptance, including the installed signing fingerprint and OAuth configuration.
4. **Calls and notifications:** two-device WebRTC, TURN relay, audio route, incoming ringtone/vibration, FCM token delivery and cold/warm notification taps remain device tests.
5. **Cloud attachments:** R2 token/binding issue noted in the previous audit remains open; verify actual bucket permissions and `CHAT_ATTACHMENTS` binding before claiming large cloud transfers are complete.
6. **Accessibility/responsive:** TalkBack, touch target, landscape, RTL Arabic, large text, reduced motion and smaller screens remain unverified.
7. **Repository privacy:** GitHub API currently reports the repository as public. No visibility change was made during this audit; confirm repository visibility separately if it is intended to remain private.

**Current status:** the source-level redesign pass and debug build are complete. The overall redesign/full audit is **not complete** until the signed live update, device functionality, screenshots, accessibility and external-service checks above pass.
