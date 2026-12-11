# HangOwler — Telegram Feature Expansion Audit

**Target:** `nativebeta-2.0`  
**Working branch:** `nativebeta-2.0-telegram-feature-expansion`  
**Product rule:** add capabilities and improve behavior without changing HangOwler's visual identity, screen order, navigation destinations, or the placement of existing controls and sections.

## Non-negotiable implementation rules

- Keep the owl/purple HangOwler brand, current native Compose styling, and existing page layouts.
- Do not move Chats, Calls, Contacts, Settings, Profile, Conversations, or any existing action, menu, selector, or section.
- Add new controls inside the existing relevant screen or menu. Preserve existing actions and their current behavior.
- Do not replace HangOwler terminology, branding, or its current account model with Telegram's.
- Keep core capabilities free. Do not introduce Telegram Premium-style paywalls.
- A feature is not complete because a button is visible. Require authorization, persistence, error handling, lifecycle handling, localization, tests, and device acceptance.
- Keep authentication, privacy, encryption, attachment integrity, and the existing signed app identity intact.
- Work only on `nativebeta-2.0` through this feature branch and its PR. Do not modify or merge `main`.

## Existing implementation inventory

The current NativeBeta source already contains substantial Telegram-inspired foundations. These are not to be rewritten or copied from the older `test/firebase-auth-verification` branch.

| Area | Current source status | Remaining acceptance |
|---|---|---|
| Email/password signup and sign-in | Implemented | Real-device email verification, recovery and session restoration |
| Google sign-in | Implemented in source | Blocked on live OAuth/client/signing verification |
| Required public username | Implemented | Test uniqueness, retries, Google signup and old accounts |
| Chats, local search and All/Private/Groups filters | Implemented | Search currently filters loaded chat rows; global server search is still missing |
| Favorites, folders, archive, mute and drafts | Implemented | Persistence and edge-case acceptance |
| Replies, edit/delete, pin, reactions, forwarding, read receipts | Implemented | Full authorization, cross-device and lifecycle tests |
| Disappearing messages and scheduled messages | Implemented | Expiry, timezone/DST, retries and race tests |
| Polls and quizzes | Implemented | Vote permissions, races and results tests |
| Voice messages | Basic recording/playback source exists | Recording cancellation, lifecycle, longer files and device acceptance |
| Attachments | Local and cloud upload/download source exists | R2 deployment, quota, resume and large-file device tests |
| Groups | Creation, invitations, member list, report and 250-member limit exist | Admin permissions, invite links, join requests, topics and role management |
| Channels | Create, public/private discovery, follow/leave, invitations and posts exist | Admin management, comments/discussions, scheduled posts, reactions and analytics |
| Audio/video calls | One-to-one WebRTC source exists | TURN, two-device, background, audio routing and camera acceptance |
| Call history | Account-scoped source exists | Cross-device correctness and real-device verification |
| Contacts | Username search, consent-based matching and invitations exist | QR/contact discovery and permission edge cases |
| Profile | Name, bio, visibility and presence exist | Avatar/profile media and account/session management |
| Privacy | Blocking and last-seen visibility exist | Two-step verification, app lock, active sessions and device management |
| Settings | Theme, language, notification/sound and updater settings exist | Data/storage controls and complete device acceptance |
| Location | Consent-first sharing exists | Real-device permission, expiry and recovery acceptance |

## Missing or incomplete capabilities to add

These are the feature-expansion targets. Each is to be integrated in the existing HangOwler screen that owns the capability.

### Account and onboarding
- Account security center: active sessions/devices, revoke session, login alerts.
- Optional app passcode/biometric lock and auto-lock.
- Two-step verification with recovery safeguards.
- Profile avatar and profile media.
- QR code for a public username and QR scanning to add a contact.
- Keep current email/Google authentication and mandatory public username. Never expose private email as a public identity.

### Chats and messages
- Saved Messages / personal cloud space.
- Server-backed global search across conversations and messages.
- More flexible folders and unread/mention filters.
- Per-chat notification and privacy controls.
- Rich media albums and improved media viewer.
- Video messages, voice-message lifecycle controls, and transcription where safely supported.
- Expand reactions and sticker/GIF packs without breaking existing composer behavior.
- Message translation and link previews where supported.
- Keep current reply/edit/delete/forward/pin/schedule/poll behavior and test it end to end.

### Groups
- Admin roles and granular permissions.
- Invite links, revocation, join requests and approval.
- Topics/threads inside large groups.
- Slow mode, moderation queue, anti-spam controls and member restrictions.
- Clear owner/admin/member/removed states, including leaving and transferring ownership where supported.
- Preserve the existing 250-participant limit unless the storage and real-time architecture is explicitly upgraded and tested.

### Channels
- Channel admin management and permissions.
- Scheduled posts, edit/delete and pinning.
- Reactions and comments/discussion links to a group.
- Join requests, invite links and moderation/reporting.
- Basic channel analytics (views and subscriber growth) only when the data is reliable.

### Calls and live communication
- Group voice/video rooms and screen sharing only after signaling, media and device support are implemented.
- Better missed-call, busy, decline, reconnect and notification recovery.
- Keep one-to-one call actions in the existing Calls destination as currently designed.

### Stories and discovery
- Ephemeral stories with expiry, audience/privacy selection, viewers, reactions and replies.
- Text and media story publishing with upload limits and clear retention rules.
- Story mute/hide/report controls.
- Public discovery and search with privacy enforcement.

### Bots and integrations
- A safe, permission-scoped bot/API model and user-visible bot controls.
- Do not run arbitrary third-party code inside the app or expose user data by default.
- Mini-app style integrations only after sandboxing, permissions and abuse controls exist.

## First implementation slice

**Saved Messages** is the first additive feature:
- Create one account-owned personal conversation on demand.
- Reuse the same space on every subsequent open.
- Add a dedicated entry within the existing Chats screen; do not add a new navigation destination.
- Add a message action that saves a message into that personal space.
- Keep it out of the ordinary chat list so it does not appear twice.
- Keep all existing chat rows, filters, controls and navigation in place.

Status: source changes are on the working branch; CI and Android build validation are pending. Cloud attachment-only forwarding still requires separate acceptance before claiming every attachment type can be saved.

## Execution order

1. Validate Saved Messages (Worker, D1 migration, native UI, localization, tests and Android build).
2. Finish the account/security gaps: Google sign-in device acceptance, avatar, app lock and active-session management.
3. Add global search and complete the chat/media gaps.
4. Complete group roles, invite links, join requests, topics and moderation.
5. Complete channel admin, scheduling, reactions, discussions and analytics.
6. Add Stories with privacy, expiry and media integrity.
7. Evaluate group calls, bots and other advanced integrations only after their security and infrastructure gates are defined.
8. Run a full screen/menu/action regression audit without changing the existing visual design or moving anything.

## Completion standard

Every feature must be labelled honestly as one of: Not started, In progress, Implemented—not tested, Tested—passed, Tested—failed, or Blocked. Source checks and CI are not substitutes for real-device acceptance. No release is considered available until the original signing identity, Orion update manifest/APK, and in-app installation are verified.
