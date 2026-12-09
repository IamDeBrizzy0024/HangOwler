# HangOwler Large-File Cloud Attachments — Evaluation

Status: investigation started; no storage provider selected for production.

Target branch: `feature/large-file-transfer-evaluation` (based on `test/firebase-auth-verification`).

## Product requirement

Build Telegram-style cloud attachments inside nativebeta and the web app:

- No artificial per-file size tier or Premium gate.
- Send arbitrary file types in private and group conversations.
- Recipient can download after the sender goes offline.
- Preserve the original bytes; do not recompress documents, APKs, archives, or videos.
- Resumable, chunked uploads and downloads with progress, speed, pause, retry, and integrity verification.
- Store message metadata in D1, never Base64 file bodies.
- No paid subscription for HangOwler users.
- No infrastructure charges without explicit owner approval. If a free quota is exhausted, reject new uploads safely rather than silently incur charges.

"Unlimited" here means no application-imposed file-size tier. It cannot honestly promise infinite storage or bandwidth on finite infrastructure.

## Existing HangOwler limitation (confirmed on test branch)

- `worker/index.ts` defines `attachment_data_url` on messages.
- `POST /api/conversations/:id/messages` accepts Base64 data URLs and rejects payloads over approximately 1 MB.
- The native Android conversation picker reads the whole file into a byte array, Base64-encodes it, and applies the same 1 MB limit.
- Message history returns `attachment_data_url` from D1.
- Forwarding and deletion also copy/clear the Base64 field.

This design must be replaced end-to-end. Increasing the 1 MB constant would not be a safe large-file solution.

## Candidate review

### Pentaract — MIT

Repository: https://github.com/Dominux/Pentaract

What is promising:
- Rust server with a REST API and Telegram-channel-backed storage.
- Splits files into chunks and reconstructs them on download, so the overall file can exceed Telegram's single-file Bot API limit.
- Designed to avoid keeping file contents on the application server's local disk.

Reasons not to integrate directly into production yet:
- Its own README says it is early and not recommended for production-ready apps.
- It requires a continuously running service and PostgreSQL; it is not a drop-in Cloudflare Worker library.
- Its README describes Telegram Bot API rate limits and a 20 MB download limitation; multiple workers/bots are suggested to increase throughput. This does not meet a dependable maximum-speed target.
- Telegram controls the underlying platform, can change or restrict Bot Platform availability, and does not guarantee perpetual availability of bot-platform data. Telegram's developer terms require careful data-minimization, security, privacy and retention compliance.
- It would make HangOwler file availability dependent on Telegram accounts, bots, channels and policies.

Decision: keep Pentaract as a research/reference candidate. Do not deploy it as HangOwler's production file store until its code, security, failure recovery, throughput, data-retention model and Telegram terms have been independently reviewed.

### PlikShare — AGPL-3.0

Repository: https://github.com/damian-krychowski/plikshare

What is promising:
- Mature-looking self-hosted file-sharing product with access control and encryption options.
- Supports local disk and object storage such as Cloudflare R2 and S3-compatible systems.
- Its own documentation describes unlimited users/workspaces/files as product limits, not free physical storage.

Reasons it is not a zero-cost turnkey answer:
- Requires a public server and a configured storage backend.
- R2/S3/VPS storage and bandwidth can incur charges beyond free allowances.
- AGPL-3.0 obligations need review before modifying it or incorporating code into a network service. Its name/logo are separately trademarked.

Decision: use it as an architecture/reference candidate only; do not embed its code or assume its storage is free.

## Proposed HangOwler architecture

1. `AttachmentStorageProvider` abstraction so the app is not locked to one vendor.
2. D1 stores only attachment metadata: opaque object key, owner/conversation IDs, original filename, MIME type, byte size, SHA-256, upload state, timestamps, and expiry/deletion state.
3. Upload-init endpoint authenticates the user, verifies conversation membership and block rules, and issues a short-lived upload session.
4. Client streams fixed-size chunks; each chunk is acknowledged and can be retried. Do not load the whole file or Base64-encode it in memory.
5. Finalize endpoint checks the ordered part list and exact declared part lengths, then checks the completed object byte length before creating the chat message. The SHA-256 field is currently client-supplied metadata, not independently verified by the Worker.
6. Download endpoint authorizes current conversation membership and streams the original object bytes; the Worker does not issue public object URLs.
7. Forwarding copies metadata/reference with access checks; it must not duplicate the file bytes.
8. Deletion, disappearing messages, account deletion and retention cleanup must delete the object/chunks as well as D1 metadata.
9. Native Android uses a background transfer worker with persistent progress, retry/resume and notification controls.
10. Add abuse protection: per-user concurrency, upload rate, storage quota, MIME sniffing, filename sanitization, malware-scanning hook, and audit events.

## Free-operation guardrails

- Open-source software is not the same as free hosting.
- No genuinely unlimited cloud storage/bandwidth provider has been established in this review.
- Do not promise infinite storage, 1 Gbps, or guaranteed availability.
- Do not enable a paid backend or billing path without explicit approval.
- If a free-tier object store is considered, enforce a hard free-tier budget/quota and fail closed at the limit. This means capacity is finite, but avoids surprise charges.
- A Telegram-backed provider must remain optional and must not be described as unlimited/guaranteed until policy, reliability and throughput are verified.

## Acceptance tests before release

- Upload/download files substantially larger than the current 1 MB limit, including APK, ZIP, PDF, audio and video.
- Verify byte-for-byte SHA-256 equality.
- Interrupt network during upload and download; resume without restarting.
- Sender goes offline after upload; recipient can still download.
- Group members can access only files belonging to conversations they joined.
- Non-members, blocked users and expired/deleted messages cannot retrieve file data.
- Forward, delete and disappearing-message flows correctly preserve or remove storage references.
- Low disk/storage/quota, expired upload session, duplicate chunk and corrupt chunk cases fail safely.
- Test large transfers on constrained mobile memory and slow/unreliable networks.
- Confirm no file body is written into D1 and no paid service is activated by default.

## Cloudflare R2 free-tier check (December 9, 2026)

Official Cloudflare documentation currently lists R2 Standard free monthly allowances of 10 GB-month storage, 1 million Class A operations, 10 million Class B operations, and free egress. The free tier does not cover usage beyond those allowances. R2 setup also requires completing the R2 subscription checkout flow; it is usage-billed, so it is not safe to enable automatically for an owner who requires zero charges.

Sources:
- https://developers.cloudflare.com/r2/pricing/
- https://developers.cloudflare.com/r2/get-started/

Decision: R2 is a possible low-cost/free-quota backend only if the owner explicitly activates it and a hard quota/monitoring policy is in place. This branch does not create a bucket, bind R2, activate billing, or enable any paid service.

## Storage status endpoint

The Worker exposes authenticated `GET /api/attachments/storage-status`. It always returns `available: false` until the dedicated bucket, migrations, native/web transfer lifecycle, cleanup and end-to-end release checks are ready. `configured` reflects whether the dedicated `CHAT_ATTACHMENTS` binding exists; `migrationReady` checks the five required D1 tables. The 8 GiB application cap is enforced by the D1 reservation helper when the upload-init route runs, but remains an app-level cap rather than a guarantee about other workloads in the Cloudflare account. The endpoint does not create a bucket, perform checkout, or enable billing.

## Schema and Worker route progress

Migrations `0023_cloud_attachments.sql` through `0025_cloud_attachment_messages.sql` add D1 metadata for upload sessions, acknowledged multipart parts, completed attachments, quota events and message linkage. They store no file bytes. They are not yet applied to preview or production D1. The Worker now has authenticated routes for upload initialization, raw streaming part uploads, upload-state lookup, abort, finalization and authorized streaming downloads. The routes check conversation membership and block rules, reserve quota before multipart creation, and charge the app operation ledger before R2 operations. Upload initialization is rejected in disappearing-message conversations because completed-object retention cleanup is not implemented. The scheduled Worker handler now aborts expired multipart sessions and releases their reservations when the Class A budget allows it. The native composer now uses the document picker and a streaming uploader that hashes the selected URI, sends bounded 5 MiB chunks, reports acknowledged-byte progress, and can download cloud objects to app cache for opening. The native UI renders cloud attachment cards. However, this first native pass does not yet persist upload sessions across process death, resume missing parts automatically, pause background transfers, or provide a durable download destination. The web client is not integrated. These routes are not enabled for users: no `CHAT_ATTACHMENTS` bucket is provisioned/bound, migrations are unapplied, scheduled cleanup for expired multipart sessions and a queued completed-object deletion/accounting path are implemented, but account-deletion cleanup and end-to-end tests remain outstanding.

## Quota and multipart policy primitives

Added `worker/attachments/quota.ts` with pure, unit-testable policy helpers:
- A proposed 8 GiB app storage cap, below the 10 GiB R2 Standard free storage allowance.
- Separate conservative monthly operation caps (800,000 Class A and 8,000,000 Class B) to leave headroom below the published free allowances.
- Atomic-reservation decision helper for stored bytes plus in-flight reservations.
- Multipart planner that respects the provider's maximum object size, minimum part size, and 10,000-part ceiling.
- Fail-closed behavior for malformed sizes and exhausted quotas.

Added `tests/attachment-quota.test.ts` for multipart planning, invalid inputs, storage reservations, and operation-budget exhaustion.

The reservation and operation helpers are now called by the Worker upload, part, complete, abort and download routes. They still require execution against the actual D1 migrations and R2 binding before live quota enforcement can be considered verified.

## Persistent budget ledger

Migration `0024_cloud_attachment_quota.sql` adds a singleton budget row and an idempotency-keyed event ledger. `worker/attachments/budget.ts` now provides D1-batch-based atomic reservation helpers:
- Reserve file bytes plus one Class A operation before multipart creation.
- Consume Class A / Class B operation allowances before provider operations.
- Move a reservation into stored bytes after provider completion.
- Release abandoned reservations after the upload is marked aborted.
- Account for completed-object deletion exactly once, decrementing stored bytes only after provider deletion succeeds and charging the corresponding Class A operation.
- Reset monthly operation counters on the first operation in a new UTC month, while storage accounting remains cumulative.

The ledger is deliberately conservative: failed provider operations still consume the app's operation allowance, and every mutation uses a conditional update plus a same-batch audit insert. Monthly Class A and Class B rollover uses independent counter expressions so resetting one counter cannot overwrite the other. The helpers are connected to upload, download, expiry cleanup, finalization recovery and queued object deletion paths in source. They are not live-enforced until the migrations are applied and a dedicated bucket is configured; no bucket is configured.

## Storage adapter and message linkage groundwork

- Added `worker/attachments/r2.ts` as a dedicated-bucket-only adapter contract for multipart operations, object reads and deletes. It fails closed when `CHAT_ATTACHMENTS` is absent and has no fallback to `APP_UPDATES`.
- Added the optional `CHAT_ATTACHMENTS` Worker binding and made the authenticated storage-status endpoint report whether that dedicated binding exists. `available` remains false until the HTTP transfer routes are implemented.
- Added filename sanitization and opaque object-key helpers.
- Migration `0025_cloud_attachment_messages.sql` links completed attachment metadata to a chat message without putting file bytes in D1.
- Added focused tests for missing-bucket failure, opaque object keys and filename sanitization.
- Corrected deletion accounting: consume the Class A operation allowance using a stable `<attachmentId>:delete-op` reference before calling R2 delete, then decrement stored bytes after R2 confirms deletion.

The adapter is called by the Worker upload, download, finalization-recovery and deletion-cleanup paths but is not yet bound to a provisioned bucket. Migration `0027_cloud_attachment_deletion_jobs.sql` adds a durable deletion queue. Sender message deletion enqueues cloud-object deletion; scheduled cleanup charges the Class A allowance, deletes the R2 object, then decrements stored bytes through the idempotent ledger. A retry can safely repeat the provider delete and accounting step after an interrupted run. Last-member conversation deletion now snapshots each live cloud attachment into the durable deletion queue before the conversation and attachment metadata cascade. Migration `0028_detach_cloud_deletion_queue.sql` rebuilds the queue without an attachment foreign key so queued object keys and byte counts survive those cascades. There is no account-deletion API in this Worker at present, so account-deletion cleanup cannot yet be wired or claimed; if account deletion is introduced, it must enqueue a user's attachment objects before deleting the user row. The CI jobs have not produced a usable run for the latest commits, so TypeScript compilation and tests remain unverified. This is source implementation progress, not a released or usable cloud transfer feature.

## Current outcome

The repository does not increase the legacy 1 MB attachment limit; the old Base64 path remains unchanged. Worker-side resumable multipart endpoints and quota reservations have been added on this feature branch, but they are not available in the app. The migrations are unapplied, `CHAT_ATTACHMENTS` is not provisioned or bound, and web transfer UI, native durable pause/resume/background work, download resume, account-deletion cleanup and end-to-end integrity verification remain outstanding. The SHA-256 value is currently client-supplied and must not be described as verified. No R2 bucket was created and no checkout or paid service was activated. Pentaract is not approved for production integration at this stage.


## Verification update — December 10, 2026

The feature branch's latest CI run is now verified successful:

- Workflow run: https://github.com/IamDeBrizzy0024/HangOwler/actions/runs/48432626461
- Commit: `18c78d96d44f1e05984dfed17390b71d89c86f63` (`Fix native appearance settings state`).
- Frontend/Worker job passed: frontend and Worker type checks, unit tests, frontend production build, Worker bundle validation, clean-tree Worker build, all D1 migrations against a throwaway local database, and preview-versus-production D1 configuration check.
- Native Android job passed: package identity verification, debug APK compilation, and artifact upload.
- Artifact: `hangowler-native-debug-apk` (38,929,503 bytes; artifact ID `16346544644`; expires March 9, 2027).

This verifies that the current feature-branch source builds. It does not mean cloud attachments are enabled or end-to-end tested: the dedicated R2 bucket remains unbound, live D1 migrations remain unapplied, web transfer integration is unfinished, and the stored SHA-256 is client-supplied metadata rather than a server-verified digest. The debug APK is not a signed release build and does not establish that in-app update delivery works.

The earlier statements above that CI was unverified describe the state at the time those notes were written; this dated verification record supersedes those statements for commit `18c78d96d44f1e05984dfed17390b71d89c86f63` only. No production deployment, live database migration, R2 bucket creation, billing activation, or change to `main` occurred as part of this verification.
