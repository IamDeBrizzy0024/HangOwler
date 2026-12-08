-- Durable deletion queue for cloud objects whose chat messages are removed.
CREATE TABLE IF NOT EXISTS attachment_deletion_jobs (
  attachment_id TEXT PRIMARY KEY REFERENCES attachments(id) ON DELETE CASCADE,
  object_key TEXT NOT NULL,
  size_bytes INTEGER NOT NULL CHECK (size_bytes > 0),
  status TEXT NOT NULL CHECK (status IN ('pending','completed')),
  created_at TEXT NOT NULL,
  completed_at TEXT
);
CREATE INDEX IF NOT EXISTS idx_attachment_deletion_jobs_status ON attachment_deletion_jobs(status, created_at);
