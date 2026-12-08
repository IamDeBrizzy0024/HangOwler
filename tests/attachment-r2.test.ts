import assert from "node:assert/strict";
import test from "node:test";
import {
  AttachmentStorageUnavailableError,
  attachmentObjectKey,
  requireAttachmentBucket,
  safeAttachmentFilename,
} from "../worker/attachments/r2.ts";

test("storage binding fails closed when dedicated bucket is absent", () => {
  assert.throws(
    () => requireAttachmentBucket(undefined),
    (error: unknown) => error instanceof AttachmentStorageUnavailableError
      && error.code === "ATTACHMENT_STORAGE_UNAVAILABLE",
  );
});

test("object keys are opaque and reject path-like identifiers", () => {
  assert.equal(attachmentObjectKey("a1b2c3d4-1234-5678"), "chat-attachments/a1b2c3d4-1234-5678");
  assert.throws(() => attachmentObjectKey("../private/file"));
});

test("filename metadata strips header injection and path separators", () => {
  assert.equal(safeAttachmentFilename('report"\r\nsecret.pdf'), "report___secret.pdf");
  assert.equal(safeAttachmentFilename("folder\\secret.pdf"), "folder_secret.pdf");
  assert.equal(safeAttachmentFilename(""), "attachment");
  assert.equal(safeAttachmentFilename("normal filename.pdf"), "normal filename.pdf");
  assert.equal(safeAttachmentFilename("report0-final.pdf"), "report0-final.pdf");
  assert.equal(safeAttachmentFilename("line\0break.txt"), "line_break.txt");
});
