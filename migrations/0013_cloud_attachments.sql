-- Cloud attachment metadata and resumable upload sessions.
-- File bytes live in object storage; never store Base64 payloads in D1.
CREATE TABLE IF NOT EXISTS attachment_uploads (
  id TEXT PRIMARY KEY,
  conversation_id TEXT NOT NULL REFERENCES conversations(id) ON DELETE CASCADE,
  sender_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  original_name TEXT NOT NULL,
  mime_type TEXT NOT NULL,
  size_bytes INTEGER NOT NULL CHECK (size_bytes > 0),
  sha256 TEXT NOT NULL CHECK (length(sha256) = 64),
  object_key TEXT NOT NULL UNIQUE,
  provider_upload_id TEXT,
  chunk_size INTEGER NOT NULL,
  total_parts INTEGER NOT NULL,
  status TEXT NOT NULL CHECK (status IN ('uploading','finalizing','completed','aborted')),
  created_at TEXT NOT NULL,
  expires_at TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_attachment_uploads_owner ON attachment_uploads(sender_id, status, created_at);
CREATE INDEX IF NOT EXISTS idx_attachment_uploads_expiry ON attachment_uploads(status, expires_at);

CREATE TABLE IF NOT EXISTS attachment_upload_parts (
  upload_id TEXT NOT NULL REFERENCES attachment_uploads(id) ON DELETE CASCADE,
  part_number INTEGER NOT NULL CHECK (part_number > 0),
  etag TEXT NOT NULL,
  size_bytes INTEGER NOT NULL CHECK (size_bytes > 0),
  created_at TEXT NOT NULL,
  PRIMARY KEY (upload_id, part_number)
);

CREATE TABLE IF NOT EXISTS attachments (
  id TEXT PRIMARY KEY,
  conversation_id TEXT NOT NULL REFERENCES conversations(id) ON DELETE CASCADE,
  sender_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  original_name TEXT NOT NULL,
  mime_type TEXT NOT NULL,
  size_bytes INTEGER NOT NULL CHECK (size_bytes > 0),
  sha256 TEXT NOT NULL CHECK (length(sha256) = 64),
  object_key TEXT NOT NULL UNIQUE,
  created_at TEXT NOT NULL,
  deleted_at TEXT
);
CREATE INDEX IF NOT EXISTS idx_attachments_conversation ON attachments(conversation_id, created_at);
CREATE INDEX IF NOT EXISTS idx_attachments_sender ON attachments(sender_id, created_at);
