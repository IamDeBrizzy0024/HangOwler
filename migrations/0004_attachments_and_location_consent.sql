-- Cloud chat attachments are stored as bounded data URLs in D1 for the free-tier deployment.
ALTER TABLE messages ADD COLUMN attachment_name TEXT;
ALTER TABLE messages ADD COLUMN attachment_data_url TEXT;

-- A share owner must receive explicit approval from each recipient before their
-- coordinates are visible to that recipient.
CREATE TABLE IF NOT EXISTS location_share_consents (
  conversation_id TEXT NOT NULL REFERENCES conversations(id) ON DELETE CASCADE,
  owner_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  recipient_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  status TEXT NOT NULL CHECK (status IN ('pending', 'approved', 'declined')),
  requested_at TEXT NOT NULL,
  decided_at TEXT,
  PRIMARY KEY (conversation_id, owner_id, recipient_id),
  CHECK (owner_id != recipient_id)
);
CREATE INDEX IF NOT EXISTS idx_location_consents_recipient
ON location_share_consents(recipient_id, status, requested_at);
