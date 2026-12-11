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

- Expanded the chat-row overflow action and the audio/video call row actions to 48dp touch targets.
- Removed 330 redundant nested localization lookups in `MainActivity.kt`. Each affected label now resolves through the localization table once; this is a behavior-preserving cleanup, not a substitute for translation coverage testing.
- No changes were made to `main`.

### Verification state

- The NativeBeta final-workflow YAML/shell verification passed for commit `a614554f8ee22857e6d3d749b1e56c49eb20e3fa`.
- The Worker/auth/messaging/attachment/API validation completed its listed checks successfully for that commit, but its run was cancelled during a newer push before the job could be treated as a final gate.
- Android test/build for that commit was still running at the time of the next push.
- Fresh validation, Android build, and final-workflow runs were triggered for commit `a0a0c06121e86ded8dbe053ceb9551b27b6c5044`; their results must be checked before marking any gate passed.

### Still open

This work log does not mark the nine audit areas complete. Runtime inspection, visual review on real device sizes, auth/account-data regression checks, call lifecycle checks, update install/rollback checks, accessibility/contrast, localization/RTL, and a clean release build remain open until evidence is recorded.
