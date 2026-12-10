-- Keep incoming call offers available when the recipient's app process is asleep or closed.
-- SDP stays server-side; push messages contain only a short invitation reference.
CREATE TABLE IF NOT EXISTS call_invitations (
  call_id TEXT PRIMARY KEY,
  conversation_id TEXT NOT NULL REFERENCES conversations(id) ON DELETE CASCADE,
  caller_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  recipient_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  caller_name TEXT NOT NULL,
  media TEXT NOT NULL CHECK (media IN ('audio','video')),
  offer_json TEXT NOT NULL,
  status TEXT NOT NULL DEFAULT 'pending' CHECK (status IN ('pending','accepted','resolved','expired')),
  created_at TEXT NOT NULL,
  expires_at TEXT NOT NULL,
  updated_at TEXT NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_call_invitations_recipient_pending
  ON call_invitations(recipient_id, status, expires_at);
