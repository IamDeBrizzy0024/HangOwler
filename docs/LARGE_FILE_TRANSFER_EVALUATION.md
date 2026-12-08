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
5. Finalize endpoint verifies all chunks and the final digest before creating the chat message.
6. Download endpoint authorizes conversation membership and streams the original bytes; use short-lived URLs only where the provider supports secure scoped access.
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

The Worker exposes authenticated `GET /api/attachments/storage-status`. It always returns `available: false` until transfer routes are implemented; `configured` reflects whether the dedicated `CHAT_ATTACHMENTS` binding exists. The response labels the 8 GiB application cap as proposed only; it is not an active enforcement mechanism. The endpoint does not create a bucket, perform checkout, or enable billing.

## Schema work started

Migration `0023_cloud_attachments.sql` adds D1 metadata tables for upload sessions, acknowledged multipart parts, and completed attachments. It stores no file bytes. The migration is not yet applied to production or preview databases. Multipart upload/download endpoints, Android streaming UI, web UI, actual quota enforcement, cleanup, and end-to-end tests are not yet implemented. The status endpoint is informational only.

## Quota and multipart policy primitives

Added `worker/attachments/quota.ts` with pure, unit-testable policy helpers:
- A proposed 8 GiB app storage cap, below the 10 GiB R2 Standard free storage allowance.
- Separate conservative monthly operation caps (800,000 Class A and 8,000,000 Class B) to leave headroom below the published free allowances.
- Atomic-reservation decision helper for stored bytes plus in-flight reservations.
- Multipart planner that respects the provider's maximum object size, minimum part size, and 10,000-part ceiling.
- Fail-closed behavior for malformed sizes and exhausted quotas.

Added `tests/attachment-quota.test.ts` for multipart planning, invalid inputs, storage reservations, and operation-budget exhaustion.

Important: these helpers are not yet wired into Worker endpoints or D1 transactions. They do not enforce a live quota, provision R2, or make uploads available. A later implementation must reserve bytes and operation budgets atomically in D1 before any storage operation, and account for all relevant operations before permitting upload/download traffic.

## Persistent budget ledger

Migration `0024_cloud_attachment_quota.sql` adds a singleton budget row and an idempotency-keyed event ledger. `worker/attachments/budget.ts` now provides D1-batch-based atomic reservation helpers:
- Reserve file bytes plus one Class A operation before multipart creation.
- Consume Class A / Class B operation allowances before provider operations.
- Move a reservation into stored bytes after provider completion.
- Release abandoned reservations after the upload is marked aborted.
- Account for completed-object deletion exactly once, decrementing stored bytes only after provider deletion succeeds and charging the corresponding Class A operation.
- Reset monthly operation counters on the first operation in a new UTC month, while storage accounting remains cumulative.

The ledger is deliberately conservative: failed provider operations still consume the app's operation allowance, and every mutation uses a conditional update plus a same-batch audit insert. These helpers are not yet connected to HTTP routes or R2 calls, and no bucket is configured. They are not a claim that live quota enforcement is active.

## Storage adapter and message linkage groundwork

- Added `worker/attachments/r2.ts` as a dedicated-bucket-only adapter contract for multipart operations, object reads and deletes. It fails closed when `CHAT_ATTACHMENTS` is absent and has no fallback to `APP_UPDATES`.
- Added the optional `CHAT_ATTACHMENTS` Worker binding and made the authenticated storage-status endpoint report whether that dedicated binding exists. `available` remains false until the HTTP transfer routes are implemented.
- Added filename sanitization and opaque object-key helpers.
- Migration `0025_cloud_attachment_messages.sql` links completed attachment metadata to a chat message without putting file bytes in D1.
- Added focused tests for missing-bucket failure, opaque object keys and filename sanitization.
- Corrected deletion accounting: consume the Class A operation allowance using a stable `<attachmentId>:delete-op` reference before calling R2 delete, then decrement stored bytes after R2 confirms deletion.

Important: the adapter is not yet bound into the Worker environment and no upload/download HTTP routes call it. The tests have not been executed by CI in this branch. This is integration groundwork, not a working cloud transfer feature.

## Current outcome

The repository is not yet changed to increase attachment limits. The safe next implementation step is to provision a dedicated R2 bucket through Cloudflare's account dashboard, then bind it as `CHAT_ATTACHMENTS` only after checkout is completed without enabling paid usage. I cannot operate the Cloudflare dashboard or complete checkout through the connected GitHub tools in this session. Once the binding exists, implement the storage adapter and native resumable transfer flow. Until then, storage remains unavailable and the existing 1 MB path is unchanged. Pentaract is not approved for production integration at this stage.
