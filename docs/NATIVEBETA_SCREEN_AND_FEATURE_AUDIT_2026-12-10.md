# HangOwler NativeBeta 2.0 — Screen-by-Screen and Feature-by-Feature Audit

**Audit date:** 2026-12-10  
**Target branch:** `nativebeta-2.0` only  
**Audited source head:** `a6cac168e4836374d64be4dfb5121c64f6726b52` (the follow-up test assertion correction is a separate commit)  
**Method:** Static inspection of the complete tracked NativeBeta source tree, Compose screen functions, native API client, Worker routes, migrations, Android manifest/build config, update workflow and existing automated tests.  
**Not performed:** Emulator/physical-device interaction, visual screenshot inspection, live Firebase sign-in, production Worker deployment, real two-device call, FCM delivery, large-file transfer benchmark, or signed update installation. Therefore all runtime-dependent items remain unverified.

## Executive result

NativeBeta has a substantial native Compose implementation. It is not just a splash screen or a handful of headers: source includes five main destinations, channel screens, chat detail, profile, contacts, settings, calls, location consent, message controls, scheduling, polls/quizzes, cloud attachments, and Orion update UI.

However, **the source is not release-ready**. The most important remaining work is integration and end-to-end verification, not simply adding more visible controls.

### Highest-priority blockers

1. **Firebase / Google sign-in HTTP 401 — Blocked.** The Android path exchanges Google credentials for a Firebase ID token and then posts it to the production Worker. The new Worker diagnostics distinguish wrong Firebase project from Identity Toolkit rejection, but the diagnostic Worker code is not yet deployed to production. The actual live 401 cause is therefore not confirmed. Confirm production `FIREBASE_PROJECT_ID` and `FIREBASE_API_KEY`, Firebase provider state, Google OAuth web client and the exact NativeBeta package/signing fingerprints.
2. **FCM native configuration — Blocked.** The Kotlin app includes `FirebaseMessagingService` and checks for an initialized `FirebaseApp`, but the NativeBeta module has no `google-services.json` or Google Services Gradle plugin in its build. The only checked-in Firebase Android config belongs to legacy package `com.hangowler.beta`, not `com.hangowler.nativebeta`. In this state `FirebaseApp.getApps()` can be empty and the native token registration path is skipped. Register the NativeBeta package and signing fingerprints in Firebase, add its own config, and wire initialization before accepting push as functional.
3. **Outgoing-call navigation violates the latest placement requirement — In progress.** Outgoing audio/video actions are still in the conversation detail UI, while the Calls destination only displays incoming/active call controls and history; it has no contact/recipient picker to start a new call. The required correction is to remove call initiation from the chat screen and build the outgoing recipient flow in Calls.
4. **Release and Orion publication — Blocked.** Latest push workflow builds and uploads a debug APK. Release signing and publication are intentionally skipped on push and require manual release dispatch plus the dedicated NativeBeta signing secrets and Cloudflare token. No signed release or Orion feed publication is verified.
5. **No device acceptance — Blocked.** No physical-device test proves authentication, profile/contact/chat data loading, calls, background notifications, attachment resume, permission behavior, or in-place APK update.
6. **The current Worker CI test run failed one assertion.** 121 of 122 tests passed; the only failure was an expected-string regex that omitted the closing parenthesis in the new diagnostic text. The assertion was corrected in a follow-up commit; a fresh validation run is required to verify the correction.

## Screen-by-screen audit

Statuses follow the repository acceptance vocabulary: **Implemented—not tested**, **In progress**, **Blocked**, or **Tested—passed**. “Implemented” means source wiring exists, not that a real user flow passed.

| Screen / route | What exists in source | Status | What still needs doing |
|---|---|---|---|
| Android launch / splash | Native Activity + Compose startup, owl artwork, animated splash, initial account loading, encrypted session cookie restore, Orion foreground check and scheduled background checker | In progress | Verify one splash only on real Android versions; check gradient seam/animation, cold/warm launch, process death, offline startup, session expiry and retry. |
| Sign-in | Email/password Firebase sign-in, Google Credential Manager token flow, legacy username/email login fallback, password visibility, loading/error feedback | Blocked | Diagnose live Worker 401; test valid/invalid credentials, throttling, provider disabled, network loss, account linking and returning session on device. |
| Sign-up | Firebase email/password creation, verification email, validation, exception handling | In progress | Verify verification link round-trip, duplicate account, weak password, resend, cancellation, and that email never becomes public username. |
| Username setup | Mandatory username gate, validation and API submission | Implemented—not tested | Test uniqueness races, reserved names, retry, Google sign-up, old account without username, and persistence after app restart. |
| Chats list | Loads account then conversations; search/filter/favorites/folders and list states are present in Compose source | Implemented—not tested | Validate actual profile and conversation payloads on the production account; test unread counts, read state, sorting, empty/error/offline and refresh recovery. |
| Conversation detail | Message list, composer, emoji, reply, edit/delete, pin, reactions, forward/share/copy, read receipts, disappearing-message controls, More menu, schedule, polls/quizzes, attachments, voice recording and location sharing | In progress | Full interaction pass for every menu/action and lifecycle; verify attachment previews/opening, upload cancel/resume, message ordering/duplicate prevention, media playback, accessibility and all empty/error states. |
| Channels discovery | Public/private channel discovery, create, follow/leave, owner/manage, invite acceptance | Implemented—not tested | Exercise owner/admin/member/visitor roles, private invite lifecycle, duplicate actions, pagination/refresh, and authorization failures. |
| Channel detail | Description, posts, publish, invite by username, follow/leave | Implemented—not tested | Verify role-specific UI, post limits, moderation/reporting, private membership enforcement and failure recovery. |
| Calls destination | Incoming call answer/decline, active call state, mute, camera toggle, camera flip, remote/local video, end/dismiss, server call history | In progress | Add compliant outgoing-call entry point here; remove call buttons from conversation screen; test two physical devices, audio route, ringtone/vibration, camera, TURN relay, network handoff, backgrounding and call cleanup. |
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
| Firebase email/password | Identity Toolkit sign-up/sign-in, account lookup, email verification and password reset methods | In progress | Real Firebase project and device verification; prove session restoration and error mapping. |
| Google sign-in | Credential Manager Google ID token → Firebase `signInWithIdp` → Worker Firebase session | Blocked | Resolve live 401 and validate OAuth client + package + signing certificate. |
| Legacy account compatibility | Legacy login endpoint and native fallback retained | Implemented—not tested | Test older username/email accounts and prevent accidental linking to a different Firebase identity. |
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
| Push notifications | FCM Worker sender, token routes, native service, sound/vibration preferences | Blocked | Native Firebase app config and SDK initialization; valid service-account secret; token registration, delivery and tap-through on device. |
| Owl-hoots | Raw sound resources, notification channel IDs derived from sound/vibration settings, call ring URI | Implemented—not tested | Confirm sound selection actually takes effect on Android 8+ where channel settings are user-controlled; test call and message sounds separately. |
| Themes | Light, Dark and System palette selection persisted in preferences | Implemented—not tested | Full screen contrast/visual check, system mode change while app open, dialogs/keyboard/status/navigation bars. |
| Localization | English, Kiswahili, French, Arabic, Portuguese, Spanish, Simplified Chinese (Mainland), Traditional Chinese (Taiwan), Korean, Japanese; automated literal-key coverage tests | In progress | Validate all screens and dynamic server text, plurals/date/time/number formatting, text expansion, font fallback and Arabic RTL. |
| Orion update | Native-specific manifest and APK routes; hash/package/version/signer checks; installer permission | Blocked | Release credentials + signed artifact + Cloudflare publication + in-place install proof. |
| Offline/recovery | API error states and retry controls; WorkManager upload/update workers | In progress | Systematic airplane-mode, flaky network, process kill, app upgrade, storage-full and expired-session tests. |
| Accessibility | Some content descriptions and minimum-height controls exist | Not started | Screen-reader semantics/order, dynamic font scale, focus, contrast, touch target audit and reduced-motion behavior. |

## Concrete source-level defects / mismatches to fix

1. **Outbound call placement:** Conversation detail still exposes voice/video call controls (current `MainActivity.kt` around lines 3582–3706). CallsPanel has no new-recipient selection flow. Move the complete start-call flow into Calls and remove the conversation-level controls, in line with the latest requirement.
2. **Native Firebase app configuration:** `native-android/app/build.gradle.kts` includes Firebase Messaging but no Google Services plugin; there is no `native-android/app/google-services.json`. `HangOwlerNativeApp` only requests FCM token when `FirebaseApp.getApps(appContext)` is non-empty. Thus push token registration is conditional and currently has no native module config to initialize it.
3. **Google OAuth identity mismatch:** existing `android-native/google-services.json` is for `com.hangowler.beta`; NativeBeta package is `com.hangowler.nativebeta`. A dedicated Firebase Android app registration and release SHA fingerprints are required.
4. **Live 401 not root-caused:** diagnostics have been added to Worker source, but until deployed they cannot reveal the live production environment. Confirm the exact Firebase project/key/provider configuration rather than guessing.
5. **Update release is not live:** the current Android push workflow selects debug build; signing and Cloudflare KV publish steps are skipped unless manually dispatched as release with all required `NATIVEBETA_KEYSTORE_*` and `CLOUDFLARE_API_TOKEN` secrets. Debug APK cannot update an installed release with a different signer.
6. **No verified native UI test suite:** repository tests are primarily Node Worker/source-contract tests. The Android workflow runs Kotlin unit-test task and assembles APK, but there is no tracked Compose UI/instrumentation test suite in the inspected tree. Build success is not screen-level interaction proof.
7. **Finite transfer budget:** current product code uses quota/budget controls. The earlier audit records an 8 GiB per-file ceiling and 8 GiB total account storage budget. This does not meet an unlimited-size/unlimited-storage promise; keep this explicit and benchmark the real free-tier path.
8. **TURN deployment dependency:** NativeCallEngine requests ephemeral TURN credentials and falls back to public STUN if unavailable. Production must have `TURN_KEY_ID` and `TURN_KEY_API_TOKEN`; without them some carrier/NAT networks will fail.
9. **UI redesign is not yet accepted:** Compose source uses cards, rounded controls, colors and transitions, but there has been no device screenshot pass. The whole-screen redesign acceptance remains open until each screen, dialog, menu and state is visually inspected on device.
10. **Notification deep-link acceptance:** Activity recreates on new intent, but the actual warm/cold app tap path has not been device-tested. Verify both conversation and message targeting.

## CI evidence at audit time

- NativeBeta Android workflow run **48520964019** completed successfully as a **debug** build. Package/version checks and artifact upload passed. Release signing and Orion publish were skipped.
- Worker validation run **48520964006** failed in tests: **121 passed, 1 failed**. The sole failure was `tests/worker.test.ts` expecting `HTTP 400: INVALID_ID_TOKEN`, while the implementation correctly returned `(HTTP 400): INVALID_ID_TOKEN`. The test assertion was corrected in commit `706b623d4069aee19d35249406180f782da255fa`; its fresh CI run must pass before validation is accepted.
- No production Worker deploy, remote D1 change, signed APK, or Orion publish was performed.

## Recommended execution order

1. Re-run Worker validation after the assertion correction; resolve any real failures.
2. Root-cause the live Firebase 401 and verify Google sign-in on a NativeBeta-signed physical device.
3. Register NativeBeta in Firebase and wire native Firebase initialization + FCM token registration; test message/call notifications.
4. Move outbound calling from Conversation to Calls; add a recipient picker and test two devices/networks with TURN.
5. Complete screen-by-screen UX review and redesign, including Arabic RTL, accessibility, empty/loading/error/offline states.
6. Complete feature E2E for messaging, groups (250), channels, contacts, location, call history, polls, scheduled messages and resumable file transfer.
7. Configure and verify the permanent NativeBeta signing identity, manually build release, publish Orion metadata/APK, and test in-place update over the installed signed app.

**Audit conclusion:** The source inventory and implementation gaps are now mapped. NativeBeta is a substantial implementation, but it is still **not release-ready**. Do not label the full audit passed, the app fully functional, or the Orion update published until the remaining device, integration, visual and release gates have evidence.
