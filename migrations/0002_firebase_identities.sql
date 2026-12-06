-- Firebase identity mapping is introduced separately so existing databases
-- receive the table through migration 0002.
CREATE TABLE IF NOT EXISTS firebase_identities (
  firebase_uid TEXT PRIMARY KEY,
  user_id TEXT NOT NULL UNIQUE REFERENCES users(id) ON DELETE CASCADE,
  email TEXT NOT NULL COLLATE NOCASE,
  provider TEXT NOT NULL,
  created_at TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_firebase_identities_email ON firebase_identities(email);
