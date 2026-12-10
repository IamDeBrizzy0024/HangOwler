-- Persist call history on the account so it follows the user across devices.
-- One row represents one call; caller/recipient determine each participant's direction.
CREATE TABLE IF NOT EXISTS call_history (
  call_id TEXT PRIMARY KEY,
  conversation_id TEXT NOT NULL,
  caller_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  recipient_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  media TEXT NOT NULL CHECK (media IN ('audio','video')),
  started_at TEXT NOT NULL,
  connected_at TEXT,
  ended_at TEXT NOT NULL,
  error_code TEXT,
  created_at TEXT NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_call_history_caller_ended
  ON call_history(caller_id, ended_at DESC);
CREATE INDEX IF NOT EXISTS idx_call_history_recipient_ended
  ON call_history(recipient_id, ended_at DESC);
