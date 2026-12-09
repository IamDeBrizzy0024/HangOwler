/**
 * Dedicated private-chat attachment storage adapter.
 *
 * This module deliberately has no fallback provider and never accepts APP_UPDATES.
 * Bind a dedicated Cloudflare R2 bucket as CHAT_ATTACHMENTS only after the owner
 * has explicitly configured it. Routes must authorize conversation membership and
 * consume the D1 operation budget before calling these methods.
 */
export interface AttachmentR2Object {
  body: ReadableStream<Uint8Array>;
  size: number;
  httpEtag: string;
  etag: string;
  httpMetadata?: { contentType?: string; contentDisposition?: string };
}

export interface AttachmentR2Part {
  partNumber: number;
  etag: string;
}

export interface AttachmentR2MultipartUpload {
  uploadId: string;
  key: string;
  uploadPart(partNumber: number, value: ReadableStream<Uint8Array> | ArrayBuffer | ArrayBufferView): Promise<AttachmentR2Part>;
  complete(parts: AttachmentR2Part[]): Promise<{ size: number; etag: string }>;
  abort(): Promise<void>;
}

export interface AttachmentR2Bucket {
  createMultipartUpload(key: string, options?: {
    httpMetadata?: { contentType?: string; contentDisposition?: string };
  }): Promise<AttachmentR2MultipartUpload>;
  resumeMultipartUpload(key: string, uploadId: string): AttachmentR2MultipartUpload;
  get(key: string, options?: { range?: { offset: number; length: number } }): Promise<AttachmentR2Object | null>;
  delete(key: string): Promise<void>;
}

export function requireAttachmentBucket(
  bucket: AttachmentR2Bucket | undefined,
): AttachmentR2Bucket {
  if (!bucket) throw new AttachmentStorageUnavailableError();
  return bucket;
}

export class AttachmentStorageUnavailableError extends Error {
  readonly code = "ATTACHMENT_STORAGE_UNAVAILABLE";
  constructor() {
    super("Cloud attachments are not configured. Existing chat attachments remain available.");
    this.name = "AttachmentStorageUnavailableError";
  }
}

/** Use opaque server-generated keys; never derive object keys from user filenames. */
export function attachmentObjectKey(attachmentId: string): string {
  if (!/^[a-f0-9-]{16,64}$/i.test(attachmentId)) throw new TypeError("Invalid attachment identifier.");
  return "chat-attachments/" + attachmentId;
}

/** Sanitize a user-visible filename before setting Content-Disposition metadata. */
export function safeAttachmentFilename(value: string): string {
  const cleaned = value.normalize("NFKC").replace(/[\r\n\0"]/g, "_").replace(/[\/\\]/g, "_").trim();
  return (cleaned || "attachment").slice(0, 180);
}
