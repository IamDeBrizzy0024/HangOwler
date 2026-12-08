import {
  APP_CLASS_A_OPERATION_CAP,
  APP_CLASS_B_OPERATION_CAP,
  APP_STORAGE_CAP_BYTES,
} from "./quota.ts";

interface BudgetStatement {
  bind(...values: unknown[]): BudgetStatement;
  first<T = Record<string, unknown>>(): Promise<T | null>;
  run<T = unknown>(): Promise<{ success: boolean; meta?: { changes?: number } }>;
}
interface BudgetResult {
  success: boolean;
  results?: Array<Record<string, unknown>>;
  meta?: { changes?: number };
}
export interface AttachmentBudgetDatabase {
  prepare(query: string): BudgetStatement;
  /** D1 batch executes statements transactionally, preventing duplicate reservations. */
  batch(statements: BudgetStatement[]): Promise<BudgetResult[]>;
}

const monthStart = (date: Date) => new Date(Date.UTC(date.getUTCFullYear(), date.getUTCMonth(), 1)).toISOString();
const eventId = () => crypto.randomUUID();

/**
 * Atomically reserves bytes and one Class A operation before creating a multipart upload.
 * The conditional audit insert is in the same D1 batch as the ledger update. Failed
 * reservations do not touch the ledger. Provider failures do not refund operation counts.
 */
export async function reserveAttachmentUpload(
  db: AttachmentBudgetDatabase,
  uploadId: string,
  bytes: number,
  now = new Date(),
): Promise<boolean> {
  if (!uploadId || uploadId.length > 128 || !Number.isSafeInteger(bytes) || bytes <= 0 || bytes > APP_STORAGE_CAP_BYTES) return false;
  const period = monthStart(now);
  const results = await db.batch([
    db.prepare(`
      UPDATE attachment_storage_budget
      SET reserved_bytes = reserved_bytes + ?,
          class_a_operations = CASE WHEN period_start < ? THEN 1 ELSE class_a_operations + 1 END,
          class_b_operations = CASE WHEN period_start < ? THEN 0 ELSE class_b_operations END,
          period_start = CASE WHEN period_start < ? THEN ? ELSE period_start END,
          updated_at = ?
      WHERE id = 1
        AND stored_bytes <= ? - reserved_bytes - ?
        AND (CASE WHEN period_start < ? THEN 0 ELSE class_a_operations END) < ?
        AND NOT EXISTS (SELECT 1 FROM attachment_budget_events WHERE reference_id = ?)
      RETURNING id
    `).bind(bytes, period, period, period, period, now.toISOString(),
      APP_STORAGE_CAP_BYTES, bytes, period, APP_CLASS_A_OPERATION_CAP, uploadId + ":reserve"),
    db.prepare(`
      INSERT INTO attachment_budget_events (id, reference_id, event_type, byte_delta, operation_delta, created_at)
      SELECT ?, ?, 'reserve', ?, 1, ? WHERE changes() = 1
    `).bind(eventId(), uploadId + ":reserve", bytes, now.toISOString()),
  ]);
  return Boolean(results[0]?.results?.length);
}

/** Charge a Class A storage operation before issuing it to R2. No automatic refunds. */
export function consumeAttachmentClassAOperation(
  db: AttachmentBudgetDatabase,
  referenceId: string,
  now = new Date(),
): Promise<boolean> {
  return consumeOperation(db, "class_a_operations", APP_CLASS_A_OPERATION_CAP, "class_a", referenceId, now);
}

/** Charge a Class B read before serving an object from R2. No automatic refunds. */
export function consumeAttachmentClassBOperation(
  db: AttachmentBudgetDatabase,
  referenceId: string,
  now = new Date(),
): Promise<boolean> {
  return consumeOperation(db, "class_b_operations", APP_CLASS_B_OPERATION_CAP, "class_b", referenceId, now);
}

async function consumeOperation(
  db: AttachmentBudgetDatabase,
  column: "class_a_operations" | "class_b_operations",
  cap: number,
  eventType: "class_a" | "class_b",
  referenceId: string,
  now: Date,
): Promise<boolean> {
  if (!referenceId || referenceId.length > 128) return false;
  const period = monthStart(now);
  const results = await db.batch([
    db.prepare(`
      UPDATE attachment_storage_budget
      SET ${column} = CASE WHEN period_start < ? THEN 1 ELSE ${column} + 1 END,
          class_a_operations = CASE WHEN period_start < ? AND ? = 'class_b' THEN 0 ELSE class_a_operations END,
          class_b_operations = CASE WHEN period_start < ? AND ? = 'class_a' THEN 0 ELSE class_b_operations END,
          period_start = CASE WHEN period_start < ? THEN ? ELSE period_start END,
          updated_at = ?
      WHERE id = 1
        AND (CASE WHEN period_start < ? THEN 0 ELSE ${column} END) < ?
        AND NOT EXISTS (SELECT 1 FROM attachment_budget_events WHERE reference_id = ?)
      RETURNING id
    `).bind(period, period, eventType, period, eventType, period, period, now.toISOString(), period, cap, referenceId),
    db.prepare(`
      INSERT INTO attachment_budget_events (id, reference_id, event_type, byte_delta, operation_delta, created_at)
      SELECT ?, ?, ?, 0, 1, ? WHERE changes() = 1
    `).bind(eventId(), referenceId, eventType, now.toISOString()),
  ]);
  return Boolean(results[0]?.results?.length);
}

/** Moves an upload reservation into stored bytes after R2 confirms completion. */
export async function commitAttachmentReservation(
  db: AttachmentBudgetDatabase,
  uploadId: string,
  bytes: number,
  now = new Date(),
): Promise<boolean> {
  if (!uploadId || !Number.isSafeInteger(bytes) || bytes <= 0) return false;
  const reference = uploadId + ":complete";
  const results = await db.batch([
    db.prepare(`
      UPDATE attachment_storage_budget
      SET reserved_bytes = reserved_bytes - ?,
          stored_bytes = stored_bytes + ?,
          updated_at = ?
      WHERE id = 1 AND reserved_bytes >= ?
        AND NOT EXISTS (SELECT 1 FROM attachment_budget_events WHERE reference_id = ?)
      RETURNING id
    `).bind(bytes, bytes, now.toISOString(), bytes, reference),
    db.prepare(`
      INSERT INTO attachment_budget_events (id, reference_id, event_type, byte_delta, operation_delta, created_at)
      SELECT ?, ?, 'complete', ?, 0, ? WHERE changes() = 1
    `).bind(eventId(), reference, bytes, now.toISOString()),
  ]);
  return Boolean(results[0]?.results?.length);
}

/** Release an abandoned reservation after its upload row is atomically marked aborted. */
export async function releaseAttachmentReservation(
  db: AttachmentBudgetDatabase,
  uploadId: string,
  bytes: number,
  now = new Date(),
): Promise<boolean> {
  if (!uploadId || !Number.isSafeInteger(bytes) || bytes <= 0) return false;
  const reference = uploadId + ":release";
  const results = await db.batch([
    db.prepare(`
      UPDATE attachment_storage_budget
      SET reserved_bytes = reserved_bytes - ?, updated_at = ?
      WHERE id = 1 AND reserved_bytes >= ?
        AND NOT EXISTS (SELECT 1 FROM attachment_budget_events WHERE reference_id = ?)
      RETURNING id
    `).bind(bytes, now.toISOString(), bytes, reference),
    db.prepare(`
      INSERT INTO attachment_budget_events (id, reference_id, event_type, byte_delta, operation_delta, created_at)
      SELECT ?, ?, 'release', ?, 0, ? WHERE changes() = 1
    `).bind(eventId(), reference, -bytes, now.toISOString()),
  ]);
  return Boolean(results[0]?.results?.length);
}

/** Removes completed-object bytes from the global ledger exactly once after R2 deletion succeeds. */
export async function accountDeletedAttachment(
  db: AttachmentBudgetDatabase,
  attachmentId: string,
  bytes: number,
  now = new Date(),
): Promise<boolean> {
  if (!attachmentId || attachmentId.length > 128 || !Number.isSafeInteger(bytes) || bytes <= 0) return false;
  const period = monthStart(now);
  const reference = attachmentId + ":delete";
  const results = await db.batch([
    db.prepare(`
      UPDATE attachment_storage_budget
      SET stored_bytes = stored_bytes - ?,
          class_a_operations = CASE WHEN period_start < ? THEN 1 ELSE class_a_operations + 1 END,
          class_b_operations = CASE WHEN period_start < ? THEN 0 ELSE class_b_operations END,
          period_start = CASE WHEN period_start < ? THEN ? ELSE period_start END,
          updated_at = ?
      WHERE id = 1
        AND stored_bytes >= ?
        AND (CASE WHEN period_start < ? THEN 0 ELSE class_a_operations END) < ?
        AND NOT EXISTS (SELECT 1 FROM attachment_budget_events WHERE reference_id = ?)
      RETURNING id
    `).bind(bytes, period, period, period, period, now.toISOString(),
      bytes, period, APP_CLASS_A_OPERATION_CAP, reference),
    db.prepare(`
      INSERT INTO attachment_budget_events (id, reference_id, event_type, byte_delta, operation_delta, created_at)
      SELECT ?, ?, 'delete', ?, 1, ? WHERE changes() = 1
    `).bind(eventId(), reference, -bytes, now.toISOString()),
  ]);
  return Boolean(results[0]?.results?.length);
}
