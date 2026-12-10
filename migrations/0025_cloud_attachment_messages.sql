-- Link completed cloud objects to their chat message without embedding file bytes.
ALTER TABLE messages ADD COLUMN attachment_id TEXT REFERENCES attachments(id) ON DELETE SET NULL;
CREATE INDEX IF NOT EXISTS idx_messages_attachment_id ON messages(attachment_id);
ALTER TABLE attachments ADD COLUMN message_id TEXT REFERENCES messages(id) ON DELETE SET NULL;
CREATE INDEX IF NOT EXISTS idx_attachments_message_id ON attachments(message_id);
