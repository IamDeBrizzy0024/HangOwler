# HangOwler Native — Full Functional Audit + Full UI/UX Redesign

This checklist is a standing acceptance requirement for every full audit. Every section must receive both a functionality audit and a screen-level redesign. A visual redesign does not count as functional completion; a functional implementation does not count as design completion.

## Product-wide acceptance
- Preserve HangOwler's owl/purple identity and native Android experience. Do not use a WebView as the primary UI.
- Audit every route, screen, tab, dialog, menu, selector, button, form, permission flow and navigation transition.
- Redesign every screen: information hierarchy, layout, spacing, typography, iconography, color, touch targets, pill controls, empty/loading/error/success/offline states, accessibility and motion.
- Verify persistence, session restoration, authorization, privacy, error handling, lifecycle/background behavior and network recovery.
- Never mark a feature passed based only on a visible button or a successful API response.
- Keep unfinished controls clearly unavailable; do not present placeholders as working features.
- No release, deployment, merge to main, or production update without explicit user approval.

## Screen-by-screen audit
| Area | Functionality to verify | Full redesign scope |
|---|---|---|
| Splash / startup | single launch path, session restore, no double splash, offline recovery | owl brand reveal, gradient continuity, smooth native transition |
| Signup / sign-in | email/password, verification, Google, validation, recovery, session handling | polished auth cards, accessible fields, progress and error states |
| Username setup | mandatory for every signup, uniqueness, validation, retry | clear onboarding and availability states |
| Chats | account data, list, unread/read state, refresh, create/open chat | chat rows, avatars, previews, empty/loading/error states |
| Conversation | text, attachments, reply, edit/delete, pin, reactions, disappearing messages, receipts | bubbles, composer, menus, media preview, contextual actions |
| Audio/video calls | incoming/outgoing, permissions, ringing, signaling, media, reconnect, hangup | call screen, controls, remote/local video, permission and failure states |
| Call history | incoming/outgoing/missed records, timestamps, actions, persistence | call log rows, filters, empty states |
| Contacts | discoverable users, consent-based device matching, invite flow | search, result rows, group/private selectors, permission explanations |
| Groups | create, invite, member list, leave/report, 250-member cap | group setup, member management, menus and confirmation dialogs |
| Channels | create, discover, subscribe/unsubscribe, invite | channel cards, tabs, member and owner states |
| Profile | profile fetch/edit, username, presence Online/Busy/Idle | profile header, edit forms, presence pills and saved states |
| Settings / privacy | last-seen, blocks, notification preferences, sound, account actions | categorized settings, toggles, confirmation and feedback states |
| Location sharing | request, explicit approval/decline, publish only after approval, stop | consent dialogs, live sharing status, permission states |
| Notifications | FCM registration, delivery, channels, ringtone/notification sound | notification settings and owl-hoots selection |
| Updates | version check, signed update, safe install, rollback/error path | update status and progress states |

## Call acceptance details
- Existing beta call behavior is the compatibility reference; do not regress audio/video.
- Native implementation must include authenticated incoming-call inbox and Worker signaling.
- Audio calls require RECORD_AUDIO. Video calls require RECORD_AUDIO and CAMERA at runtime.
- Verify remote audio routing, speaker/earpiece, mute, call state transitions, hangup cleanup and background interruption.
- Verify front and rear camera switching on real devices, including device enumeration/fallback; a successful API call alone is insufficient.
- Render remote video and local preview in the call UI.
- Implement ring timeout, reject/busy/hangup handling, reconnect/ICE restart and clear failure states.
- Add persistent call history only with a defined reliable source of call events; never fabricate call records.
- Test two signed-in devices and real network conditions before calling the feature passed.

## Audit status discipline
Use only: Not started, In progress, Implemented—not tested, Tested—passed, Tested—failed, Blocked.
A build, test, device check or release may only be reported when actually performed.
