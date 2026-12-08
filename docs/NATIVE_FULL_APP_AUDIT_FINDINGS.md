# HangOwler Native — Initial Full-App Audit Findings

**Branch:** `native-android-migration`  
**Initial audited head:** `0d70eb7c5d5083a07b7f2e98b7586819e2512104`  
**Current implementation head at this update:** `c6991aaa2ca4adec2bf54885a4c75c886eb02bd4`  
**Audit type:** Static source inspection only. No build, automated test, emulator test, physical-device test, APK, deployment, or release was performed in this audit pass.

## Acceptance rule

Every product area must pass both gates independently:
1. **Functionality:** real data, backend contract, persistence, authorization, lifecycle, permissions, failure handling and recovery.
2. **Design:** complete screen and interaction redesign, including hierarchy, spacing, typography, iconography, touch targets, pill controls, motion, accessibility, and loading/empty/error/success/offline states.

A screen that merely renders is not complete. An API method without a user-facing, tested flow is not complete. A visible control without a working action is not complete.

## Initial findings

| Area | Functionality status | Design status | Evidence / blocker |
|---|---|---|---|
| Native app shell / navigation | In progress | In progress | Compose shell has five bottom destinations and fade transitions, but no full navigation graph, back-stack/deep-link coverage, or complete route/state inventory is evident in the inspected activity. |
| Startup / session restoration | Partial; not tested | In progress | `currentUser()` is requested on launch and the session cookie is encrypted in Android Keystore-backed storage. Native transport base URL is hardcoded to the test Firebase auth verification Worker. Firebase refresh-token restoration and lifecycle/network recovery are not demonstrated. |
| Email signup / sign-in | Implemented—not tested | In progress | Email/password and verification/reset flows exist; email/password keyboards and password visibility control are now wired. Exception paths and real Firebase/Worker integration remain untested. |
| Google sign-in | Not implemented in native UI | Not started | No Google sign-in action or credential flow exists in `NativeAuthPanel`. |
| Language / localization | **Fail — English-only native UI** | **Fail — no locale-aware layout** | `MainActivity.kt` contains user-facing English literals; no language selector, locale state, translation catalog/resources, persisted language preference, or RTL layout handling was found. Only English is currently evidenced in this native branch. |
| Mandatory username | Implemented—not tested | In progress | Username setup is gated by the Worker response and validates 3–24 alphanumeric/underscore characters. Uniqueness, retry, and Google account onboarding cannot be accepted until end-to-end tests pass. |
| Chats list / account data | Implemented—not tested | In progress | Account and conversations are loaded, but response contracts and real-account data loading are not tested. |
| Conversation / messaging | Partial; not tested | In progress | Text send, fetch and read receipts exist. The More menu exposes refresh, mark-as-read and clear-read-status actions. The composer supports a quick emoji picker, validated file selection (supported image/video/PDF/text MIME types, capped at 1 MB), and replies. Long-press message actions support reaction, pin/unpin, edit and delete. Attachment preview/open remains incomplete. Disappearing-message choices now match the Worker contract exactly: off, 1 hour, 1 day or 7 days. |
| Calls | Partial; not tested | In progress | WebSocket signaling, WebRTC setup, permission requests, reconnect attempt and ring timeout are present. The engine now publishes remote tracks and the Calls screen renders remote/local video with SurfaceViewRenderer; ICE/TURN reliability, lifecycle, permissions and two-device media still require tests. |
| Global active-call experience | Partial; not tested | In progress | A persistent incoming/active-call banner now remains visible across destinations and opens Calls. Full in-call controls and remote/local video surfaces are still confined to the Calls screen; this is not yet a complete floating call experience. |
| Call history | Partial; not tested | In progress | History is stored locally on one device. It is not a verified cross-device/server-backed call log and cannot be treated as authoritative. |
| Contacts | Partial; not tested | In progress | Username search, start-chat and block-user actions exist. Search results now occupy a bounded scroll area, stale results clear when the query changes, and group creation is disabled until signed in. Device-contact matching/invite flow and full contacts experience remain absent. |
| Groups | Partial; not tested | In progress | Group creation enforces the 250-member cap and continues to username-based invitations. Conversation options now include member listing, owner-only invites and group reporting. Leave-group and broader group settings remain incomplete. |
| Channels | Partial; not tested | In progress | Added a Channels entry from Chats with discovery, create, follow/leave, posts, publishing and username invitation UI wired to existing endpoints. Private-invite, role/authorization and full lifecycle behavior remain untested. |
| Profile | Partial; not tested | In progress | Display name, bio and Online/Busy/Idle editing exist, with 40-character display-name and 160-character bio limits plus live counters. Avatar/photo, complete account details and persistence behavior remain unverified. |
| Settings / privacy | Partial; not tested | In progress | Last-seen visibility, sign-out, blocked-user list/unblock and block-from-search actions exist. Settings now expose loading, retry, save feedback and clearer unavailable-feature states. Notification controls, ringtone/owl-hoots, appearance and full privacy controls remain incomplete. |
| Location sharing | Partial; not tested | In progress | Native UI now requests location permission, handles incoming approve/decline, publishes after permission, lists active shares and supports stopping tracked shares. Runtime permission behavior, expiry, multiple recipients and Worker enforcement still require device/integration tests. |
| Notifications | Not implemented in Compose app | Not started | A FirebaseMessagingService exists under the legacy `android-native` package, but is not integrated into `native-android` Compose. Its `google-services.json` targets `com.hangowler.beta`, while the Compose module applicationId is `com.hangowler.nativebeta`; package/signing configuration must be reconciled before native Google/Firebase/FCM can work. |
| In-app native APK updates | Not implemented in native Compose app | Not started | APK installer and updater exist only as legacy Capacitor plugin/source. They are not integrated with Compose. Update endpoints currently point to the test Worker; native signed update requires package/signing continuity, verified APK metadata and install permission handling. |
| Offline / recovery / accessibility | Not tested | Not started | No systematic offline, process-death, permission-denied, screen-reader, font-scale, or network-recovery tests have been performed. |

## Changes made after the initial source inspection

The following changes have been committed to this branch since the initial audit. They are **source changes only and remain unbuilt/untested**:

- Added a persistent incoming/active-call banner above all five destinations; tapping it opens the Calls screen.
- Added a shared account/session gate so Calls, Contacts, Settings and Profile do not render as partially authenticated screens.
- Replaced the disabled conversation overflow control with refresh, mark-as-read, clear-read-status and disappearing-message duration choices.
- Added native message actions for reply, reaction, pin/unpin, edit and delete; reply metadata is sent with the message.
- Added a supported-file attachment picker with MIME allowlist and a 1 MB size limit matching the Worker contract, plus an emoji quick picker.
- Added disappearing-message settings with only the durations accepted by the Worker (off, 1 hour, 1 day, 7 days); removed an unsupported 30-day choice.
- Wired WebRTC remote video tracks into Compose `SurfaceViewRenderer` tiles and added a local-camera tile for video calls. This remains untested on devices.
- Declared coarse and fine location permissions in the native manifest; the consent and location-sharing screens still need implementation.
- Added block-user action to contact search results and unblock management in Settings.
- Group creation now continues into a username-based member-invite step, with a finish-later option.
- Added group member listing, owner-only member invitations from conversation options, and group reporting through existing Worker endpoints.
- Added ringtone and repeating vibration for incoming calls received while the app is active; they stop on answer, decline, timeout or teardown. Background delivery/ringing still depends on the unintegrated FCM notification flow.
- WebRTC engine now exposes remote/local video tracks and the Calls screen renders both with native SurfaceViewRenderer tiles; this remains unbuilt and untested.
- Added consent-first location-sharing UI: request permission, approve/decline incoming requests, explicitly publish current location after Android runtime permission, inspect active shares, and stop sharing. The Stop action is now hidden unless this device has a locally tracked, unexpired share; location acquisition also times out instead of waiting indefinitely. Worker-side recipient approval remains the final enforcement.
- Added Channels discovery/create/follow/leave screens, channel posts and publishing, and username-based channel invitations using the existing API; channel creation supports public/private visibility and private invitees see an Accept invite action.
- Made the Calls screen and local call history vertically scrollable as one page so controls are not clipped below the fold; call history uses a regular column inside the scroll container to avoid nested vertical scrolling.
- Persisted this device’s location-share expiry by conversation so Stop sharing is hidden when there is no locally active share, and added a 20-second timeout to location acquisition.
- Masked password input by default with a show/hide control and configured email/password-specific keyboards.
- Added live character counters and input limits for profile display name (40) and bio (160).
- Made sign-in, username setup, Settings and Profile content vertically scrollable on smaller screens.
- Improved email/password entry with email/password keyboard types and a show/hide password control.
- Corrected the API transport comment to reflect the existing Android Keystore-backed encrypted session-cookie persistence; Firebase refresh-token restoration is still outstanding.
- Changed the Android launcher label from “HangOwler Native” to “HangOwler”.
- Improved Settings loading and retry behavior for privacy and blocked users, added clearer save/unblock/sign-out feedback, and replaced the unfinished-settings warning with an explicit preview-state explanation.
- Improved Contacts result-list sizing and scrolling, clears stale results when the search query changes, and disables group creation until the user is signed in.
- Added Profile display-name and bio character limits (40 and 160 characters) with live counters.
- Added a 60-character group-name limit and 24-character invite-username limit, with inline error feedback inside the group dialog so create/invite failures are visible.
- Gated the incoming-call WebSocket on the authenticated session: the app starts it only after `currentUser()` confirms a signed-in account, and stops the socket plus pending reconnect retries when the session is not ready or the app is disposed. This removes premature unauthenticated startup and prevents signed-out reconnect loops. Source-only; not runtime-tested.
- Hardened email sign-up/sign-in, password-reset, and required-username submission so thrown network/API exceptions become visible recoverable errors and loading indicators are cleared in `finally` blocks. Email and username values are trimmed before submission. Source-only; not runtime-tested.
- Corrected email-verification feedback: failed verification-email sends are now shown as errors rather than green success notices, and blank Firebase error messages receive actionable fallbacks. Email is trimmed before Firebase sign-up/sign-in. Source-only; not runtime-tested.
- Improved native API/Firebase error parsing to extract nested Firebase `error.message` values and translate common authentication codes (duplicate email, invalid credentials, weak password, disabled account, throttling, and disabled email/password provider) into actionable UI messages. Source-only; not runtime-tested.
- Hardened conversation call setup: it now checks the conversations API response, reports missing/stale participant data instead of silently leaving call actions disabled, and explicitly disables unsupported group calling. Permission-denial feedback is surfaced to the user. Source-only; not runtime-tested.
- Hardened group-member invitations: username input is capped at 24 characters and validated against the documented username pattern, duplicate submissions are disabled while an invite is in flight, and a failed member-list refresh is surfaced after a successful invitation. Source-only; not runtime-tested.
- Hardened channel and group mutations (follow/leave, channel invite/post, group create/invite) so thrown request exceptions are shown as recoverable errors and shared busy state is always cleared in `finally`; post-refresh failures are reported separately from successful publication. Source-only; not runtime-tested.
- Added subtle slide-and-fade transitions between bottom-tab screens and made the initial app frame show loading while the first account check runs.
- Preserved the encrypted local session after a transient logout network/server failure; it is cleared only after confirmed logout or an unauthorized response.

No build, automated test, emulator/device run, APK, deployment, merge or release has been performed. The latest source commits remain unverified at runtime.

## Language UI audit — 8 December 2026

**Result: FAIL — language selection and app-wide localization are not implemented in the native Compose branch.** This is a source inspection, not a runtime language-switch test.

### Required product languages
- English
- Kiswahili
- French
- Arabic (including right-to-left layout)
- Portuguese
- Spanish

### Findings
| Check | Result | Evidence / impact |
|---|---|---|
| Language selector in Settings | Missing | No language selector or locale-setting control was found in the native Settings UI. |
| Language selector during signup/login | Missing | `NativeAuthPanel` contains fixed English copy; no language choice is present. |
| Saved language preference | Missing | No app language preference or locale persistence was found. A restart would not restore a user-selected app language because no such setting exists. |
| Shared translation system | Missing | No translation catalog, Android string resources, `stringResource` usage, or equivalent locale-key lookup was found in the inspected native module. |
| Navigation and tab labels | English-only | Visible labels are authored directly in Compose rather than resolved from a selected locale. |
| Chats and conversations | English-only | Screen labels, actions, menus, message-state copy and empty/error feedback are hardcoded in the Compose UI. |
| Calls and call history | English-only | Call controls, phases, permission/error copy and history labels use English literals. |
| Contacts and groups | English-only | Search, invitations, group creation, validation and empty/error messages use English literals. |
| Channels | English-only | Discovery, follow/leave, invite and publishing flows use English literals. |
| Profile and Settings | English-only | Profile fields, privacy controls, blocked-user actions and settings explanations use English literals. |
| Errors and verification flows | English-only | Firebase/API error mapping in `HangOwlerApi.kt` returns English messages; signup/login/verification/reset copy is also fixed English. |
| Arabic RTL | Missing | No locale-driven `LayoutDirection.Rtl` or RTL-aware layout behavior was found. Arabic text support alone would not correctly mirror the interface. |
| Dates, numbers and pluralization | Not localized | Call history date formatting uses device-default formatting, but there is no app-locale formatting policy, localized plural handling or language-aware number/date strategy. |
| Accessibility / font expansion | Not verified | No six-language text expansion, Arabic shaping, dynamic font-scale or screen-reader pass has been run. |

### Required implementation before this area can pass
1. Introduce one centralized localization system with stable translation keys; remove user-facing hardcoded strings from all Compose screens and API error presentation.
2. Add the six required complete translation catalogs, including validation, permissions, dialogs, menus, empty/loading/error/success/offline states and call states. Do not silently fall back to English for missing required strings in a release build.
3. Add a language picker to onboarding and Settings. It must immediately update the entire UI, not only the selector label.
4. Persist the selected app language independently of the Android system language, restore it at startup, and apply it consistently after process death/relaunch.
5. Apply true RTL layout direction for Arabic, including navigation order, alignment, icons that imply direction, message layout and dialogs; verify mixed Arabic/Latin usernames, email addresses and numbers.
6. Localize dates, numbers, plurals, accessibility labels and validation/error messages. Keep usernames, emails, user-generated messages and other user content unchanged.
7. Add coverage for every screen and state in all six languages, including long translated text, small screens, font scaling, keyboard behavior and screen readers.

### Current language acceptance status
- English: UI text exists, but not through a localization system.
- Kiswahili: not implemented.
- French: not implemented.
- Arabic: not implemented; RTL not implemented.
- Portuguese: not implemented.
- Spanish: not implemented.

No localization source changes were made in this audit commit. The next implementation should establish the translation architecture before translating individual screens, so language switching cannot become a partial or label-only feature.

## Priority defects to address

### P0 — Native app cannot be accepted
1. Implement Google sign-in in the native authentication flow, preserving Firebase UID and mandatory username completion.
2. Build/device-test the newly wired remote/local video rendering, including two-device negotiation, camera fallback, renderer lifecycle and network recovery.
3. Keep active-call controls visible across the app, not only while the Calls tab is selected.
4. Implement and verify reliable Firebase session restoration and authenticated API continuity.
5. Replace placeholder/incomplete feature surfaces with real native flows or clearly disabled states until implemented. A persistent cross-tab call banner and basic conversation overflow actions have now been added, but neither has been built or device-tested.

### P1 — Core product completeness
1. Complete conversation composer and message actions: attachments, emoji, replies, edit/delete, pin, reactions, disappearing messages and contextual menu.
2. Complete Contacts and Groups: device contacts with explicit consent, invite flow, group member management and 250-person enforcement.
3. Build and test Channels discovery, private invitations, subscriptions, roles, posts and authorization on real accounts.
4. Complete Profile and Settings, including blocks, notification preferences, owl-hoots, ringtone, privacy and account controls.
5. Build and test the new consent-first location sharing flow, including multiple recipients, declined requests, no approval, permission denial, expired shares and stop-sharing.
6. Implement native notification registration, delivery, sound/vibration and permission states.
7. Implement a signed native APK update flow with certificate/package/version verification and failure handling.

### P2 — Quality and polish
1. Redesign every route, screen, dialog, menu, selector and state using one consistent HangOwler Material 3 design system.
2. Add complete loading, empty, error, success, offline, permission-denied and retry states.
3. Verify accessibility, touch targets, dynamic font scaling, keyboard/IME behavior, back navigation and lifecycle transitions.
4. Test on at least two signed-in Android devices for calls, messaging, notifications and real network recovery.

## Design system acceptance

Preserve HangOwler's purple palette and owl identity. Apply a consistent native component system to:
- App bars, bottom navigation, page headers and content surfaces.
- Cards, list rows, avatars, badges and empty-state illustrations.
- Filled/tonal/outlined/text buttons and icon buttons.
- Pill selectors for presence, tabs, filters and segmented choices.
- Text fields, validation, helper text, dialogs, sheets, menus and confirmations.
- Message bubbles, composer, media previews and call controls.
- Loading skeletons/progress, empty, error, success and offline states.
- Motion and transitions that respect Android reduced-motion/accessibility preferences.

Do not limit the redesign to headers or shared card styling. Each feature screen must receive a complete layout and interaction review.

## Execution guardrails

- Work only on `native-android-migration`.
- Do not modify or merge to `main`.
- Do not change Worker APIs, D1 schema, Firebase project, production data or account identifiers just to simplify the native client.
- Do not generate a replacement release signing key.
- Do not claim a test passed unless it was actually run and its result recorded.
- No build, APK, test run, deployment, merge or release until explicitly authorized by the user.
- Keep the existing beta as rollback until native acceptance and user approval.
