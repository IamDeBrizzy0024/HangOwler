-- Persist the intended chat record before completing the R2 multipart upload.
-- This allows scheduled recovery if the provider completes but the request process dies
-- before D1 records the attachment and message.
ALTER TABLE attachment_uploads ADD COLUMN final_attachment_id TEXT;
ALTER TABLE attachment_uploads ADD COLUMN final_message_id TEXT;
ALTER TABLE attachment_uploads ADD COLUMN final_message_text TEXT NOT NULL DEFAULT '';
ALTER TABLE attachment_uploads ADD COLUMN final_created_at TEXT;
