ALTER TABLE users ADD COLUMN last_seen_at TEXT;
ALTER TABLE users ADD COLUMN last_seen_visibility TEXT NOT NULL DEFAULT 'everyone' CHECK(last_seen_visibility IN ('everyone','nobody'));
ALTER TABLE conversations ADD COLUMN disappear_after_seconds INTEGER;
ALTER TABLE messages ADD COLUMN expires_at TEXT;
CREATE INDEX IF NOT EXISTS idx_messages_expires ON messages(conversation_id, expires_at);
