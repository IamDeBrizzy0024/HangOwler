-- Keep queued object-deletion work independent from attachment metadata.
DROP INDEX IF EXISTS idx_attachment_deletion_jobs_status;
-- Attachment rows are intentionally allowed to cascade away with their conversation
-- or sender account; the queue must survive so R2 objects and quota can be reconciled.
ALTER TABLE attachment_deletion_jobs RENAME TO attachment_deletion_jobs_old;
CREATE TABLE attachment_deletion_jobs (
  attachment_id TEXT PRIMARY KEY,
  object_key TEXT NOT NULL,
  size_bytes INTEGER NOT NULL CHECK (size_bytes > 0),
  status TEXT NOT NULL CHECK (status IN ('pending','completed')),
  created_at TEXT NOT NULL,
  completed_at TEXT
);
INSERT INTO attachment_deletion_jobs (attachment_id,object_key,size_bytes,status,created_at,completed_at)
SELECT attachment_id,object_key,size_bytes,status,created_at,completed_at FROM attachment_deletion_jobs_old;
DROP TABLE attachment_deletion_jobs_old;
CREATE INDEX IF NOT EXISTS idx_attachment_deletion_jobs_status ON attachment_deletion_jobs(status, created_at);
