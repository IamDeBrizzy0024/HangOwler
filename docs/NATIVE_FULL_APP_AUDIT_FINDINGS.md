# HangOwler Native — Initial Full-App Audit Findings

**Branch:** `native-android-migration`  
**Initial audited head:** `0d70eb7c5d5083a07b7f2e98b7586819e2512104`  
**Current implementation head at this update:** `6be4da232a4a736e2131cc79d99dd01a96e50e0e`  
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

**Initial result: FAIL — native Compose UI was English-only.** The following partial implementation was subsequently committed. This remains an incomplete, source-only localization effort and has not been built or runtime-tested.

### Required product languages
- English
- Kiswahili
- French
- Arabic (including right-to-left layout)
- Portuguese
- Spanish
- Simplified Chinese (Mainland China / zh-CN)
- Traditional Chinese (Taiwan / zh-TW)
- Korean (ko)
- Japanese (ja)

### Implementation now present
- Expanded the language model and Settings picker from six to ten options, with each language displayed in its native name.
- Added a Settings language picker.
- Persists the selected language in app-private SharedPreferences and restores it on app startup.
- Applies an Arabic right-to-left layout direction to the NativePage content.
- Added selected translations for the five bottom-navigation labels, language selector copy, primary screen headings/subheadings, and selected Settings labels/copy in all ten languages. Coverage remains limited to those keys; most screens and interactions remain English.
- The language choice is app-specific; it does not alter the device-wide Android language.

### Additional languages added — 8 December 2026

The Settings language picker now includes four additional options:
- Simplified Chinese for Mainland China (zh-CN).
- Traditional Chinese for Taiwan (zh-TW), kept separate from Mainland Simplified Chinese.
- Korean (ko).
- Japanese (ja).

The current translation helper now includes a 241-key shared ten-language catalog covering core navigation, channels, authentication, profile, privacy, call controls, messaging, group management, username setup and location-sharing feedback. Channel follow/leave/invitation/post fallbacks, blocked-user loading/unblock failures and group creation/invitation fallbacks now use shared translations. Source checks report 0 malformed translation rows, 0 duplicate keys, and no stray standalone comma entries in the shared catalog. The latest source pass adds 24 ten-language entries and translates core account/chat/channel/call/profile loading, empty and fallback-error states, including the duplicated Chats account/session gate; call-history dates now use the selected app locale. The latest pass also corrected a malformed blocked-user translation key and localized Contacts sign-in, search, and empty-result states. Coverage remains incomplete; backend-provided errors and user-generated content are not automatically translated. Coverage remains incomplete; backend-provided errors and user-generated content are not automatically translated. Coverage remains incomplete; backend-provided errors and user-generated content are not automatically translated. Coverage is still incomplete and must not be treated as full localization. The four additional locales have broader static UI coverage, including selected dynamic labels, call actions, group flows and accessibility descriptions. The latest source update (source commit 25159ca791a8aa743f783eac2cdcd0aa24d8c2a3) expands the shared catalog to 228 entries, localizes conversation call-permission and participant lookup errors, and adds localized attachment file-type, size, open and fallback errors in all ten languages. The next source update (source commit b6b4789be6e8b8c082dff5ab225f0ea1a705405e) expands the shared catalog to 232 entries, localizes disappearing-message success feedback, and adds localized fallback messages for message actions and read-status operations across all ten languages. The latest API-error pass (source commits 54e2b52b7fa4d5c0a64649d4331806e8d698c166 and dd886f3ae1a3fdbcd3b34916c8fdb6583bdcd520) expands the shared catalog to 238 entries and maps common network, expired-session, permission, missing-item and server-unavailable statuses into the selected app language at native UI call sites. Specific HTTP 400/422 and Firebase validation messages are preserved rather than replaced with a generic message. Follow-up source commit 0e98bf7e115e1cb00b0385747613e6cf4c74c4ec corrects the helper fallback, routes the remaining group-member API error through the localized status mapper, and localizes group-report and missing-conversation-ID feedback. The shared ten-language catalog now has 241 entries. The preceding source update (a31b6e09a42780c845de658aae4ca5b8653c4eb2) expanded the shared catalog to 219 entries, localizes core account/chat/channel/call/profile loading, empty and fallback-error states, and formats call-history dates using the selected app locale. The preceding source pass fixed six stray standalone comma entries, corrected the malformed blocked-user translation key, removed its duplicate, and localized Contacts sign-in/search/empty-result states. The latest source update moves the language and Arabic RTL composition providers to wrap the full app shell (including bottom navigation and the global call banner), localizes bottom-navigation accessibility descriptions, and adds shared translations for incoming-call states and generic recovery messaging in all ten languages. This remains partial localization: many screen-specific strings, backend/API errors, validation and plural/date/number formatting still require a complete pass; Arabic layout behavior must be verified visually.

### Remaining failures

The latest source update also translates incoming audio/video call labels, key screen-reader content descriptions (navigation, calling, attachment, emoji, send and contact actions), group participant counts and invite-username guidance in the four additional languages. It removes 14 accidentally nested translation-helper calls and safely localizes the sign-out busy label. This improves coverage but does not establish complete localization. Many dynamic/API messages and remaining user-facing literals still need translation; the app has not been built or runtime-tested.
| Check | Status | Remaining work |
|---|---|---|
| Complete English catalog | Partial | Centralize all user-facing strings and remove literals across every screen and state. |
| Kiswahili | Partial | Only selected navigation, headings and Settings copy translated. |
| French | Partial | Only selected navigation, headings and Settings copy translated. |
| Arabic | Partial | Selected strings translated and NativePage RTL direction applied; bottom navigation, dialogs, nested flows and mixed-direction text need review. |
| Portuguese | Partial | Only selected navigation, headings and Settings copy translated. |
| Spanish | Partial | Only selected navigation, headings and Settings copy translated. |
| Simplified Chinese (Mainland China) | Partial | Selected navigation, headings, settings, channel, call, profile, group, conversation and location-sharing labels translated; dynamic states and remaining copy incomplete. |
| Traditional Chinese (Taiwan) | Partial | Selected navigation, headings, settings, channel, call, profile, group, conversation and location-sharing labels translated; dynamic states and remaining copy incomplete. |
| Korean | Partial | Selected navigation, headings, settings, channel, call, profile, group, conversation and location-sharing labels translated; dynamic states and remaining copy incomplete. |
| Japanese | Partial | Selected navigation, headings, settings, channel, call, profile, group, conversation and location-sharing labels translated; dynamic states and remaining copy incomplete. |
| Signup / login / username setup | Partial | Authentication panels have selected translated labels; explanatory copy, validation and dynamic error strings remain incomplete. |
| Conversation / message actions | Partial | Message content is user-generated; selected menu/actions and composer labels are translated, while statuses, dynamic errors and remaining UI labels still need translation. |
| Calls / call history | Partial | Selected call controls and history headings are translated; call phases, permission feedback and dynamic call states remain incomplete. |
| Contacts / groups | Partial | Selected search/group labels and actions are translated; invitation copy, validation, empty/error states and remaining controls need translation. |
| Channels | Partial | Discovery, creation, follow/leave and post labels have selected translations; dynamic counts, statuses and errors remain incomplete. |
| Profile | Partial | Selected profile labels are translated; presence options, validation and save states need translation. |
| Settings | Partial | Language, Privacy, Blocked users and Account headings plus selected descriptions/actions are translated; remaining settings and feedback strings need coverage. |
| Errors / loading / empty / success / offline states | Not localized | Dynamic API/Firebase errors and most state messages remain English. |
| Dates, numbers and pluralization | Not localized | Locale-aware formatting and plural rules are not implemented. |
| Accessibility / font expansion | Not verified | No translated UI accessibility or text-expansion pass has been performed. |

### Required implementation before language acceptance
1. Move translations into a maintainable resource/catalog system with stable keys and completeness checks for all ten languages.
2. Translate every screen and interaction, including signup, verification, password reset, conversations, message actions, calls, contacts, groups, channels, profile and all Settings states.
3. Translate every validation, permission, network, server, loading, empty, success, retry and confirmation message.
4. Apply Arabic RTL consistently to navigation, all pages, dialogs, menus, message layout and directional icons; verify mixed Arabic/Latin usernames and email addresses.
5. Localize date/number/plural formatting and accessibility labels.
6. Verify language persistence after process death and app relaunch for all ten language options.
7. Build and test all ten languages on small screens, with font scaling, keyboard behavior and screen readers.

**Acceptance status: FAIL / PARTIAL IMPLEMENTATION.** A language picker and partial translations now exist, but changing language does not yet translate the entire app. Do not present this feature as complete or passed.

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
