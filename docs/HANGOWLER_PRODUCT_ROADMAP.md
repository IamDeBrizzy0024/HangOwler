# HangOwler Product Improvement Roadmap

Status: living implementation plan
Target branch: `test/firebase-auth-verification`
Release rule: no production deployment or merge to `main` until all required checks pass and the owner explicitly approves.

## Product direction

Make HangOwler a reliable, privacy-conscious social communication platform. Prioritize real end-to-end functionality, performance, accessibility, security, and sustainable operating costs over decorative controls or feature count. Build independently; do not copy proprietary Telegram Premium services or incompatible code.

## Confirmed product decision

- All HangOwler features are free to every user; do not introduce paid tiers, feature paywalls, or a HangOwler Premium subscription.
- Apply reasonable technical safeguards such as fair-use quotas, upload size limits, rate limits, retention controls, and abuse prevention. Explain limits clearly; do not turn them into paid upgrades.
- Preserve HangOwler's own name, owl identity, branding, visual language, navigation personality, and product voice. Recreate useful capabilities independently; do not copy Telegram's branding, interface identity, proprietary services, or code.
- Feature inspiration is not a commitment to ship every Telegram feature regardless of feasibility. Prioritize useful, secure, accessible, maintainable features that can be genuinely supported by HangOwler.

## Release principles

1. Every visible control must work end-to-end or be clearly marked as unavailable; no fake buttons.
2. Every feature needs authorization, validation, error handling, loading/empty/offline states, and automated tests.
3. Prefer free tiers and open standards where practical; set quotas, upload limits, retention policies, and abuse controls before launch.
4. Keep group membership capped at 250.
5. Do not initiate a call from inside an active chat page if that is the product rule already specified.
6. Username creation is mandatory for every signup path, including Google sign-in.
7. Preserve existing account data, migrations, app identity, and working features. Never rebuild over the existing app.
8. Verify Preview and Android beta builds on the exact candidate commit. Device-only behaviours must be labelled as requiring physical-device validation.
9. No production deployment without explicit owner approval.

## P0 — Reliability, identity, and release safety

- Verify email/password signup, email verification, sign-in, password reset, Google sign-in, mandatory username creation, session restoration, sign-out, and account deletion.
- Enforce unique normalized usernames server-side and handle username conflicts.
- Audit every API route for authentication, conversation membership, role permissions, input validation, rate limits, and safe errors.
- Verify D1 migrations from a clean database and an existing database; ensure migrations are repeatable only where designed to be.
- Add regression tests for auth, contacts, groups, channels, messages, calls, push, uploads, and privacy.
- Improve offline handling, retry/backoff, duplicate prevention, stale-session recovery, and WebSocket reconnection.
- Add crash/error telemetry with secrets and message contents excluded.
- Check dependency vulnerabilities, secret leakage, security headers, CORS, CSP, and release artifact provenance.
- Confirm Android permissions, notification channels, deep links, app lifecycle, keyboard resizing, and safe areas.
- Verify app icon and launcher assets across Android densities and adaptive icon states.

Acceptance: clean typecheck, lint if configured, unit tests, migration tests, Worker bundle validation, Preview integration, Android APK build, and manual device smoke tests for native-only paths.

## P1 — Complete core messaging

- Finish edit/delete/pin/reactions with authorization, correct previews, pagination, socket synchronization, and edge-case tests.
- Reply/quote messages, forward messages, copy text, share messages, and message delivery/read states.
- Multi-emoji reactions per user if product design supports it.
- Message search across conversation history with safe pagination.
- Drafts per conversation and reliable restore after app restart.
- Scheduled messages with server-side scheduling, cancellation, timezone correctness, and delivery status.
- Disappearing messages with explicit per-chat policy and server-side expiry.
- Pinned-message panel and shared-media/document links.
- Chat archive, mute, unread filters, folders, and favorites.
- Group polls and quizzes with vote integrity and result visibility.
- Typing indicators, mentions, unread markers, and robust read receipts.

Acceptance: sender/recipient/member permission tests, concurrency tests, refresh/reconnect persistence tests, and UI tests for empty/error/loading states.

## P2 — Media and files

- Photo/video/document/audio uploads using object storage (prefer R2 or another suitable low-cost store); do not store large Data URLs in D1.
- Upload progress, cancellation, retry, resumable uploads where supported, MIME sniffing, size limits, and malware/content validation strategy.
- Image thumbnails, video posters, compression, original-quality option, and full-screen viewer.
- Conversation media gallery with photo/video/files/links tabs.
- Download and share attachments using native Android file APIs where available.
- Voice-message recording, playback, waveform/progress, duration, cancellation, and upload retry.
- Audio playback controls and document previews for safe supported formats.
- Storage quota, usage display, cleanup controls, and retention policy.
- Permission-safe camera, microphone, photo picker, and file access.

Acceptance: upload/download round trips, large-file boundaries, interrupted network tests, invalid-file tests, access-control tests, Android permission tests, and storage-cost safeguards.

## P3 — Calls and live presence

- Verify one-to-one audio/video call setup, signaling, ICE recovery, camera switching, mute, speaker, and hangup.
- Reliable incoming-call delivery when app is backgrounded or suspended, subject to Android/FCM platform constraints.
- Native incoming-call UI/notification, ringtone/vibration settings, and correct lifecycle cleanup.
- Group calls with participant controls and sensible capacity limits.
- Call history, missed-call state, reconnect behavior, and diagnostics.
- Network-quality indicators and low-bandwidth mode.
- Screen sharing only on platforms that support it safely.
- Enforce product navigation rules so call initiation is unavailable from the active chat page if that remains required.

Acceptance: two-device and multi-device tests across foreground/background, denied permissions, poor networks, and interrupted sessions. Do not mark background calling complete based on browser tests alone.

## P4 — Groups, channels, and social layer

- Groups up to 250 participants, with server-enforced limits and race-safe join handling.
- Owner/admin/moderator/member roles and granular permissions.
- Invite links, expiry/revocation, join approval, member removal, and audit history.
- Group description, avatar, pinned announcements, and member search.
- Public/private channels, channel posting roles, subscriptions, notification controls, and moderation.
- Profile photos, bios, status, profile visibility, and username discovery.
- Contact discovery and invitations with explicit permission and privacy safeguards.
- Stories/status updates with audience controls and expiry.
- Block, report, mute, spam controls, and admin review workflow.
- Community discovery only after moderation and abuse protections exist.

Acceptance: role matrix tests, 250-member boundary/concurrency tests, invite abuse tests, privacy tests, and moderation workflows.

## P5 — Personalization and accessibility

- Light/dark/system theme and accessible contrast.
- Per-chat wallpaper/theme and message appearance.
- Notification and call ringtone choices with preview, persistence, and native Android integration.
- Per-chat mute, custom notification preferences, quiet hours, and vibration settings.
- Emoji/reaction preferences, sticker packs, and animated stickers from safe sources.
- Font size, compact mode, reduced motion, screen-reader labels, keyboard navigation, and touch target sizing.
- Language support that translates all app surfaces, errors, settings, notifications, and onboarding—not only the signup screen.
- Profile customization and privacy defaults.

Acceptance: settings persist across restarts/devices where intended; native sound changes work on actual Android devices; localization coverage checks every visible string.

## P6 — Search, discovery, and helpful tools

- Global search for people, chats, messages, files, groups, and channels.
- Search filters, recent searches, and safe result previews.
- Nearby/community discovery only with explicit location consent and clear controls.
- Share location once or live with expiry, stop-sharing control, and strict access checks.
- Link previews with safe URL handling.
- Optional calendar/event planning for groups, with RSVP and reminders.
- Optional message translation and accessibility helpers, clearly labelled and privacy-conscious.

Acceptance: permission and consent tests, search pagination, abuse prevention, and data-minimization checks.

## P7 — Performance, polish, and operations

- Professional navigation and consistent design system; preserve recognizable HangOwler identity.
- Compact, polished Contacts and Groups screens without sacrificing their functionality.
- Smooth transitions, skeletons, empty states, useful errors, and responsive layouts.
- Virtualized/paginated long chat histories and optimized image loading.
- Reduce startup bundle, avoid unnecessary renders, cache safe static assets, and monitor API latency.
- Health checks, structured logs, alerting, and privacy-preserving analytics.
- Database backup/restore plan, retention rules, and documented incident response.
- Feature flags for staged enablement and rollback.
- Release notes, version checks, Android beta artifact verification, and accessibility regression checks.

Acceptance: measured startup/render performance, large-history tests, offline tests, accessibility review, and successful rollback rehearsal.

## Suggested implementation order

1. P0 reliability/security and verify current message-controls commit.
2. P1 messaging completion.
3. P2 media pipeline and voice messages.
4. P3 call reliability and background incoming-call support.
5. P4 group/channel administration and social safeguards.
6. P5 personalization, sounds, stickers, and full localization.
7. P6 search/discovery and optional collaboration tools.
8. P7 performance, monitoring, accessibility, and release hardening.

## Current known implementation baseline

Existing repository contains Firebase authentication integration, Cloudflare Worker/D1 backend, realtime conversation infrastructure, contacts, groups, username discovery, channels, push infrastructure, call signaling/UI, Android Capacitor integration, and migrations through `0014_message_controls.sql`. The message-controls change includes edit/delete/pin/reactions, but should not be considered release-ready until its exact-commit Preview and Android workflows and relevant integration tests pass.

Known gaps to verify/finish: media storage is not yet a complete scalable upload pipeline; voice notes and scheduled messages/folders/polls are not implemented; per-chat personalization and a true in-app ringtone picker are incomplete; background incoming-call behavior needs physical-device verification; full localization coverage needs an audit.

## Definition of done for every feature

- Real frontend interaction connected to backend/native capability.
- Server-side authorization and input validation.
- Persistent data model and safe migration when needed.
- Tests for success, denial, malformed input, boundaries, concurrency, and reconnect.
- Loading, empty, error, offline, and retry states.
- Accessible and localized UI.
- Preview integration pass on candidate SHA.
- Android beta build pass on candidate SHA.
- Physical-device check for camera, microphone, notifications, files, ringtone, and background behavior.
- Release only after owner approval.
