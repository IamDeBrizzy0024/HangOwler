# HangOwler Telegram-Inspired Feature Parity Audit

Scope: native Android app only, branch `nativebeta-2.0`. This is an additive product audit: preserve HangOwler branding, current navigation destinations, and existing placement/semantics. Do not copy Telegram branding/assets or move existing HangOwler features. Implement only capabilities that materially improve HangOwler and are technically supportable.

## Rules
- Work only on `nativebeta-2.0`; do not create branches or touch `main`.
- Audit and implement screen-by-screen, end-to-end. Keep existing features and navigation.
- Reuse existing API routes before adding new server behavior. Never create UI controls that do nothing.
- Every feature must include loading, empty, error, permission-denied, offline/retry, and success states where applicable.
- Protect account identity: public username/display name only; never expose email to other users.
- Preserve group capacity at 250 unless product/backend constraints explicitly require otherwise.
- Do not claim a feature is complete until UI, API, persistence, permissions, and lifecycle behavior are all connected.

## Existing native API capabilities found in HangOwlerApi.kt
The native API client already exposes methods for Firebase signup/sign-in/Google, email verification, password reset, username setup, profile, user search, FCM, presence, conversations, messages, scheduled messages, polls/quizzes, attachment upload/download, send/edit/delete/pin/forward, reactions, read state, disappearing messages, groups/members/invites, channels/posts/subscriptions, contact matching, location consent/sharing, blocked users, privacy settings, conversation preferences, and calls/ICE credentials/history.

These are API-client capabilities only. Their presence does **not** prove the backend, native UI, persistence, or runtime behavior is complete. Each must be traced and verified before marking done.

## Screen-by-screen audit and implementation checklist

### 1. Welcome, signup and sign-in
- [ ] Welcome/onboarding explains HangOwler and offers existing signup/sign-in paths.
- [ ] Email/password signup, validation, password visibility, terms/privacy acknowledgement.
- [ ] Google signup/sign-in; require username setup after Google signup.
- [ ] Email verification, resend, change email, pending-verification state.
- [ ] Sign-in, legacy-account compatibility, forgot/reset password.
- [ ] Rate-limit, network, invalid credentials, disabled account and duplicate account states.
- [ ] Remembered session, safe logout, session-expired recovery.
- [ ] Optional phone number as a verified recovery/contact field only if supported; do not replace the current email/Firebase identity model with Telegram's phone-number login.

### 2. Username and first-run profile setup
- [ ] Required unique public username with live availability feedback.
- [ ] Display name, avatar/photo, bio and profile visibility.
- [ ] Contact discovery is opt-in with a clear explanation; never upload address books without consent.
- [ ] Suggested people and invite-not-on-HangOwler flow.
- [ ] Skip optional profile details without bypassing required username.

### 3. Main Chats home
- [ ] Existing Chats destination and current navigation remain unchanged.
- [ ] Search across people, groups, channels and message content.
- [ ] All / unread / personal / groups / channels filters where data supports them.
- [ ] Pinned chats, archive, mute, unread count, draft preview and last-message state.
- [ ] User-created chat folders with include/exclude rules and reorder.
- [ ] Saved Messages / personal notes chat.
- [ ] Multi-select chats: pin, mute, archive, mark read/unread, delete.
- [ ] Empty/loading/offline/error states and accessible context menus.

### 4. Contacts and discovery
- [ ] HangOwler users, device contacts (consent-based), and invite contacts remain distinct.
- [ ] Search by username/name; never search or reveal another user's email.
- [ ] Profile preview, message, audio/video call, block/report.
- [ ] QR/profile link sharing and invite links.
- [ ] New private chat and group creation remain available in their current locations.
- [ ] Duplicate contact handling, revoked permission and no-match states.

### 5. One-to-one conversation
- [ ] Existing conversation header, timeline and composer stay in place.
- [ ] Reply/quote, edit, delete for me/everyone (permission/time policy), forward with attribution.
- [ ] Reactions with multiple emoji and reaction summaries.
- [ ] Pinned messages and pinned-message list.
- [ ] Message search within chat; jump to result.
- [ ] Read receipts/delivery state and typing/presence where privacy permits.
- [ ] Draft persistence, send retry, offline queue and failed-send recovery.
- [ ] Scheduled messages and reminders.
- [ ] Per-chat mute, custom notification, wallpaper/theme and retention controls.
- [ ] Disappearing messages with clear timer and confirmation.
- [ ] Report/block actions and privacy-safe shared media.

### 6. Composer, attachments and media viewer
- [ ] Photos/videos, camera, files/documents, audio/music, location and contacts.
- [ ] Multiple-photo/video albums with ordering, captions and per-item preview.
- [ ] Image/video compression and original-quality choice; upload progress/cancel/retry.
- [ ] Voice messages with waveform, pause/resume, playback speed and delete-before-send.
- [ ] Video messages/round clips if native recording and playback are reliable.
- [ ] Emoji, animated emoji, stickers, sticker packs, GIF search and recent/favorites.
- [ ] Poll and quiz creation from composer.
- [ ] Link previews with safe external opening.
- [ ] Full-screen media viewer, save/share/forward, file metadata and download progress.
- [ ] Permissions and unsupported-format fallbacks.

### 7. Group creation and group conversation
- [ ] Group name, avatar, description and member picker; enforce 250-member maximum.
- [ ] Invite links with revoke/expiry/join approval where supported.
- [ ] Member list, roles, owner/admin permissions and member removal.
- [ ] Group info, shared media/files/links and pinned messages.
- [ ] Topics/threads to organize busy group discussions.
- [ ] Polls/quizzes, reactions, scheduled messages and slow mode where useful.
- [ ] Join requests, anti-spam controls, report and leave/delete confirmation.
- [ ] Clear permissions and role-specific controls; no dead admin buttons.

### 8. Channels and broadcast
- [ ] Public/private channel creation and username/link.
- [ ] Subscribe/unsubscribe, subscriber count and channel profile.
- [ ] Admin roles and posting permissions.
- [ ] Rich posts: text, media albums, files, links, polls and scheduled publishing.
- [ ] Post reactions, view counts and pinned posts.
- [ ] Comments/discussion group linked to a channel if backend supports it.
- [ ] Invite links, report, mute and leave.
- [ ] Channel discovery/search and clear distinction from group chats.

### 9. Stories and status
- [ ] Stories tray and viewer; photo/video/text stories.
- [ ] Audience controls (everyone/contacts/close friends/selected users), hide/mute.
- [ ] Story expiry, view list and reactions/replies.
- [ ] Story privacy and deletion.
- [ ] Add only if storage, delivery, moderation and privacy controls can be implemented end-to-end; otherwise mark blocked, not simulated.

### 10. Calls and live communication
- [ ] Existing Calls destination and call history remain unchanged.
- [ ] One-to-one audio/video calling, incoming call UI, ringtone/vibration and notification actions.
- [ ] Mute, speaker, camera switch, camera off, Bluetooth/audio route and call duration.
- [ ] Picture-in-picture/background lifecycle and reconnect handling.
- [ ] Group voice/video rooms only if the media infrastructure supports them.
- [ ] Screen sharing only if platform permissions and call infrastructure support it.
- [ ] Call privacy, block/report, missed/declined/failed states.

### 11. Search, saved content and organization
- [ ] Global search for chats, people, groups, channels and messages.
- [ ] Search filters for media, links, files, dates and senders.
- [ ] Saved Messages with notes, forwards and bookmarks.
- [ ] Chat folders, archive, pinned items and recent searches.
- [ ] Search result navigation returns to the correct message/context.

### 12. Profile and identity
- [ ] Avatar, display name, unique username, bio and profile link/QR.
- [ ] Online/Busy/Idle controls stay in Profile, as currently specified.
- [ ] Privacy preview and profile visibility.
- [ ] Edit profile, change username, account recovery and logout.
- [ ] Never expose email as public identity.

### 13. Settings, privacy and security
- [ ] Appearance, theme, chat background, font/text size and language.
- [ ] Notification controls, per-chat mute, sound/ringtone and owl-ho ot option.
- [ ] Last seen/online, profile photo, phone/contact visibility and read-receipt controls where supported.
- [ ] Blocked users and report flow.
- [ ] Active sessions/devices and revoke-session controls if backend supports them.
- [ ] Two-step verification/passcode lock only with secure backend/storage design.
- [ ] Data/storage usage, cache management and media auto-download controls.
- [ ] Export/delete account and privacy policy/help.
- [ ] Permissions center with clear explanations and recovery paths.

### 14. Bots, integrations and automation
- [ ] Bot discovery and verified bot identity.
- [ ] Bot chat, commands, inline results and safe link handling.
- [ ] Mini-app/web-app surfaces only with strict origin, permission and account boundaries.
- [ ] HangOwler AI entry point remains separate and clearly named Owler AI; it must not impersonate a bot or expose private chats without explicit user action.
- [ ] Do not add nonfunctional bot/mini-app placeholders.

### 15. Notifications and app-wide states
- [ ] Message, mention, reply, reaction, call, group invite and channel notifications.
- [ ] Notification privacy controls and deep-link to exact chat/message.
- [ ] Background delivery, duplicate suppression and token refresh.
- [ ] Consistent skeleton/loading, empty, error, retry, offline and success states.
- [ ] Accessibility labels, touch targets, keyboard/IME, small screens and localization.

## Initial native screen inventory observed
Current native MainActivity contains composables for NativeAuthPanel, UsernameSetupPanel, ContactsPanel, ConversationList/ConversationRow, ConversationDetail, ChannelsPanel, CallsPanel, ProfilePanel and SettingsPanel, plus shared state panels. There is no separately named native Stories, Bots/Mini Apps, or Saved Messages screen in this file. This is a discovery result, not proof that no related backend or nested UI exists.

## Implementation order
1. Trace each existing API capability through Worker route, authorization, persistence and native UI. Fix broken/incomplete existing features first.
2. Finish signup/profile setup and first-run states.
3. Complete Chats, Contacts and one-to-one conversation features.
4. Complete attachments/media, groups and channels.
5. Add search, folders and Saved Messages.
6. Add Stories only after backend/media/privacy support is verified.
7. Complete calls, settings/privacy/security, notifications and supported bot integrations.
8. Run a screen-by-screen acceptance pass and mark every checklist item DONE, PARTIAL, BLOCKED or NOT APPLICABLE with evidence.

## Status vocabulary
- DONE: UI + server + persistence + permissions + lifecycle verified.
- PARTIAL: some layer exists, but end-to-end behavior is incomplete.
- BLOCKED: requires infrastructure, security or product decision not currently present.
- NOT APPLICABLE: not a good fit for HangOwler.
- UNVERIFIED: code evidence is insufficient; do not claim completion.


## Code-level findings from the first native pass (2026-12-11)

These are source-presence findings, not runtime pass results.

### Confirmed native UI wiring found in MainActivity.kt
- Signup/sign-in and username setup composables exist.
- Chats list includes archive, favorites and folder filtering controls.
- Conversation UI contains scheduled-message flow, poll/quiz create-and-vote flow, message forwarding, disappearing-message controls, emoji reactions, emoji/sticker-emoji sheet, attachment menu, and audio/video call entry points.
- ChannelsPanel exists with channel listing, subscription/invitation and post-related UI.
- ContactsPanel, CallsPanel, ProfilePanel and SettingsPanel exist.
- Native WebSocket layer supports typing hints at the Worker Durable Object level, but the native MainActivity scan did not find typing-indicator presentation/wiring.

### Confirmed API/Worker support that needs UI and end-to-end verification
- Firebase auth, verification, password reset, Google sign-in and username setup.
- Conversations/messages, read state, edit/delete/pin/forward/reactions.
- Scheduled messages, polls/quizzes and disappearing-message settings.
- Channels, subscriptions, invites and posts.
- Groups, member listing/invites and reporting.
- Contact matching, user search, presence, location consent/sharing, blocked users and privacy settings.
- Calls, TURN credentials, call invitations/history and live signaling.
- Chat folders/archive preferences.

### Clear gaps or unverified capabilities from the first pass
- No distinct native Stories screen/API-client surface was identified. The word "story" appeared only as part of unrelated text in MainActivity.
- No group topics/threads UI or Worker route was identified.
- No Saved Messages/personal cloud-notes conversation was identified.
- No native video-message recording/playback or media-album composer was identified.
- Sticker UI currently appears to be a fixed set of emoji-style stickers, not a downloadable/searchable sticker-pack system.
- GIF file-type support is not the same as GIF search/selection.
- No bot directory/chat surface or mini-app container was identified; incidental "bot" matches are unrelated text.
- QR profile/contact sharing and session/device management were not identified in the native API surface.
- Typing hint relay exists server-side, but native presentation remains unverified.

### Required next pass
Trace each item against the exact Worker route, D1 schema/migration, Android API method, Compose control and state handling. Mark each item DONE/PARTIAL/BLOCKED/UNVERIFIED. Prioritize finishing existing partial features (especially message composer/media, group administration, channels, search and privacy) before introducing new systems such as Stories, topics or Saved Messages.


## Incremental implementation log (2026-12-11)

### Message reaction removal — UI action added
- Added a **Remove my reaction** action to the native message overflow menu in `MainActivity.kt`.
- Wired it to the existing authenticated `DELETE /api/conversations/{conversationId}/messages/{messageId}/reactions` client method and refreshes the timeline after success.
- This reuses the existing Worker route and `message_reactions` persistence; no schema or server change was needed.
- Status: **PARTIAL** — source wiring is present; Android build and live two-account reaction-removal behavior still require runtime verification. Do not mark this feature DONE until those checks pass.

### Next parity gaps remain
Saved Messages, Stories, group topics/threads, searchable sticker packs/GIF selection, and video-message/media-album creation still require implementation. Continue with the next existing capability that can be completed end-to-end before introducing new backend systems.

- Follow-up: the disappearing-message setting now reads the persisted timer when the chat menu is opened and displays the current value; successful changes update the displayed state. This reuses the existing GET/PUT Worker routes and D1 field. Status remains **PARTIAL** pending Android build and live multi-member permission/persistence checks.
