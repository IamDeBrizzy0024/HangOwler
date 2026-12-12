# NativeBeta 2.0 UI Redesign & Full Audit

Scope: the native Android app under `native-android/`, branch `nativebeta-2.0` only. Do not modify `main`, do not substitute the Expo/web build, and do not treat a debug APK as a release.

## Design direction

- A cohesive HangOwler visual system: deep-purple brand accents, calm light/dark surfaces, clear typography, accessible contrast, consistent iconography, and restrained motion.
- Pill-shaped segmented selectors and filter controls; rounded but not indiscriminately pill-shaped content cards.
- Native Material 3 / Jetpack Compose interaction patterns, touch targets of at least 48dp, clear focus/pressed/disabled/loading/error states, and edge-to-edge layouts that respect system bars and IME.
- Preserve all existing product behavior, account privacy, and navigation semantics while redesigning presentation.

## Required screen-by-screen audit

1. **Authentication and onboarding:** welcome, sign-up step 1, sign-up step 2, sign-in, Google sign-in, email verification, resend verification, forgot/reset password, loading, validation, network/server errors, expired session, and return-to-app behavior.
2. **Chats:** main list, all/private/group filters, search, empty/loading/error states, new-chat entry, unread/muted/pinned states, long-press actions, overflow menus and submenu/back behavior.
3. **Conversation:** header, message timeline, composer, attachments, camera/gallery/file pickers, voice recording/playback, emoji/stickers, reply/edit/delete/copy/forward, delivery/read states, group details, and location-sharing consent/decline/stop states.
4. **Calls:** call list/history, incoming/outgoing/ringing/connecting/active/reconnecting/ended/failed states, audio/video controls, permissions, camera switching, mute/speaker, and foreground-call lifecycle.
5. **Contacts:** HangOwler users vs device contacts/invites, search, contact actions, private/group creation, member selection, group limit feedback, and permission-denied states.
6. **Profile:** identity, username, avatar, editable details, online/busy/idle visibility, privacy, and sign-out confirmation.
7. **Settings:** appearance, language, notification/ringtone, privacy, blocked users, permissions, support/about, update center, and nested menu/back navigation.
8. **Global/system UI:** splash and startup transitions, loading skeletons, dialogs, sheets, snackbars, dropdowns, keyboard/IME, system bars, rotation/process recreation, accessibility, localization/RTL, and small-screen layouts.
9. **Update experience:** in-app update availability, download progress, verification, install permission, install handoff, failure/retry, and version/build compatibility.

## Baseline findings from source inspection

- The app is a single large Compose entry point in `MainActivity.kt`; visual and navigation changes therefore need careful regression control and ideally extraction into reusable components.
- A light/dark palette already exists, but component-level consistency and contrast need auditing across every state.
- The native splash intentionally replaces a second Compose splash; preserve this to avoid a startup flash.
- The current navigation includes Chats, Calls, Contacts, Settings, and Profile.
- Existing source contains user-facing account-sync fallback copy for call history; verify data loading and avoid masking account failures as empty states.
- The manifest targets Android 35 and includes notification, camera, microphone, contacts, location, and package-install permissions; audit permission education and denial/retry UX, not just visual styling.
- The app has separate Orion update-check/update-engine code; the update journey must be tested end-to-end and not considered complete from a UI-only pass.

## Acceptance gates

- No broken sign-up/sign-in/Google/email-verification or password-recovery flow.
- No email exposed as a public username or to other users.
- No regression in chat, attachments, contacts, calls, profile, privacy, notifications, or in-app update.
- Every screen has deliberate loading, empty, error, success, disabled, and permission-denied states where applicable.
- Pill controls have selected/unselected/pressed/disabled states and remain accessible.
- Animation is purposeful, interruptible, reduced-motion-aware where possible, and does not delay essential actions.
- Run unit tests and a clean native release build; inspect workflow logs and artifact/signing/update compatibility before calling the audit complete.

This document records the audit scope and source-level baseline. It is not a claim that the redesign, runtime verification, or release build has already been completed.


## Work log — 2026-12-11

### Source changes committed on `nativebeta-2.0`

- Expanded auth mode selectors, Contacts mode selectors, poll vote rows, Profile presence selectors, chat overflow actions, and audio/video call actions to accessible minimum touch heights.
- Removed 332 redundant nested localization lookups in `MainActivity.kt`; affected labels resolve through the localization table once.
- Simplified the Chats app-bar actions: one clear primary New chat action, a secondary Channels action, and a compact refresh control with a progress indicator while syncing.
- Fixed Calls contact discovery failure handling: a failed conversations request now displays a dedicated error state with a retry action instead of appearing as an empty call list.
- Added the new Calls error-state label to all ten native language catalogues after the language-coverage test caught the missing key.
- No changes were made to `main`.

### Verification state

- Final-workflow verification passed for the earlier commits `79f6881b6413d525f643d7d7566f5268e76f4af0` and `2489c47baf793ed5000dcdb8c5a08b59d8c7330c`.
- Android APK build and Worker/API validation passed for `79f6881b6413d525f643d7d7566f5268e76f4af0`.
- Validation for `f094ef7020bb3bf3c71752f907e820be9ea312d8` exposed one missing translation key; the key has since been added for all ten languages.
- Fresh Worker validation, Android build, and final-workflow verification are running for the current localization-fix commit `7fea43c8fd39a6328fac867099742d64913174b5`.

### Still open

This work log does not mark the nine audit areas complete. The complete visual redesign is still in progress. Real-device visual review, auth/account-data regression checks, call lifecycle checks, update install/rollback checks, accessibility/contrast, localization/RTL review, and a clean release build remain open until evidence is recorded.


## Release build request — 2026-12-11

- Rebuild the current `nativebeta-2.0` app as a signed release using the existing EAS signing credential.
- Publish the release to the Orion in-app update feed only if the workflow verifies the original signing certificate and both updater routes.
- This entry triggers the protected release workflow; it does not claim a release has been built or published.


## Product direction — HangOwler evolution (Option A) — 2026-12-12

Decision: evolve the existing HangOwler product; do not replace its identity, accounts, messaging model, or working native capabilities.

### Visual system
- Light-first iOS-inspired presentation for the Android Compose app: white/near-white surfaces, crisp typography, consistent spacing, restrained elevation, and violet brand accent `#6D4AFF`.
- Preserve the existing optional dark appearance mode; the light palette is the primary showcase direction.
- Retain the owl mascot and HangOwler name. Do not copy third-party branding or assets.
- Use reusable Compose components and shared design tokens rather than one-off styling.

### Product evolution
- Target primary social destinations: Chats, Discover, Events, Groups, and Profile.
- Keep Calls and Contacts fully accessible during the transition; they may be surfaced as clear secondary actions within the relevant destinations, but must not be removed or hidden behind inaccessible menus.
- Keep Settings, privacy, security, device sessions, App Lock, notification controls, and Orion updates reachable from Profile.
- Discover and Events must use real, permission-aware data. Do not ship fabricated venues, attendee counts, distance values, online users, or meetup cards.
- Preserve the current backend/API contract until each new Discover or Events capability has a verified implementation path. Add backend support only after tracing existing routes, authorization, privacy, and persistence.
- Preserve email privacy, mandatory public usernames, opt-in location/contact discovery, group capacity, calls lifecycle, and signed in-app update compatibility.

### Delivery sequence
1. Stabilize existing account/session, profile, contacts, call history, messaging, and App Lock behavior.
2. Establish the shared light-first violet design system and polish authentication/onboarding.
3. Redesign Chats and conversation states without changing messaging semantics.
4. Build Groups using the existing verified group/conversation capabilities.
5. Trace and implement real Discover and Events data/API flows before exposing those destinations.
6. Rework Profile and Settings access while retaining every security and update control.
7. Run localization, accessibility, regression, Android build, signing-identity, and Orion update verification.

### Current implementation note
- The light palette has been updated to the HangOwler violet accent `#6D4AFF` with white/near-white surfaces on `nativebeta-2.0`.
- The native authentication welcome header now uses a centered owl mark, the `Welcome to HangOwler` headline, and the `Connect. Discover. Hang Out.` brand promise. Existing Firebase, Google, legacy-account, verification, and password-reset flows remain in place.
- This is the first visual-system step, not a claim that the full navigation redesign, new destinations, or release is complete.
- Work remains restricted to `nativebeta-2.0`; `main` remains untouched.


## NativeBeta 2.0 signed release retry — 2026-12-12

- Retry the signed Android release from the current `nativebeta-2.0` head after the translation-catalogue test correction.
- Publish through Orion only after the original EAS signer, package/version, APK signature, chunk read-back, manifest, and both installed-app update routes are verified.
- A cancelled workflow attempt is not a published app update.
