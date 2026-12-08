-- Global fail-closed budget ledger for the dedicated CHAT_ATTACHMENTS bucket.
-- Keep application limits below Cloudflare's published free allowances. Never
-- increment these counters unless the corresponding operation is actually attempted.
CREATE TABLE IF NOT EXISTS attachment_storage_budget (
  id INTEGER PRIMARY KEY CHECK (id = 1),
  stored_bytes INTEGER NOT NULL DEFAULT 0 CHECK (stored_bytes >= 0),
  reserved_bytes INTEGER NOT NULL DEFAULT 0 CHECK (reserved_bytes >= 0),
  class_a_operations INTEGER NOT NULL DEFAULT 0 CHECK (class_a_operations >= 0),
  class_b_operations INTEGER NOT NULL DEFAULT 0 CHECK (class_b_operations >= 0),
  period_start TEXT NOT NULL,
  updated_at TEXT NOT NULL
);

INSERT OR IGNORE INTO attachment_storage_budget
  (id, stored_bytes, reserved_bytes, class_a_operations, class_b_operations, period_start, updated_at)
VALUES
  (1, 0, 0, 0, 0, strftime('%Y-%m-01T00:00:00.000Z', 'now'), strftime('%Y-%m-%dT%H:%M:%fZ', 'now'));

-- An explicit audit trail makes reservation release and completed object accounting
-- recoverable. Idempotency is enforced by the unique reference.
CREATE TABLE IF NOT EXISTS attachment_budget_events (
  id TEXT PRIMARY KEY,
  reference_id TEXT NOT NULL UNIQUE,
  event_type TEXT NOT NULL CHECK (event_type IN ('reserve','complete','release','delete','class_a','class_b')),
  byte_delta INTEGER NOT NULL DEFAULT 0,
  operation_delta INTEGER NOT NULL DEFAULT 0,
  created_at TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_attachment_budget_events_created ON attachment_budget_events(created_at);
