ALTER TABLE messages ADD COLUMN reply_to_message_id TEXT;
ALTER TABLE messages ADD COLUMN reply_to_text TEXT;
ALTER TABLE messages ADD COLUMN reply_to_sender_id TEXT;
CREATE INDEX IF NOT EXISTS idx_messages_reply_target ON messages(reply_to_message_id);
