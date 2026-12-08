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
export interface AttachmentBudgetDatabase {
  prepare(query: string): BudgetStatement;
}

const monthStart = (date: Date) => new Date(Date.UTC(date.getUTCFullYear(), date.getUTCMonth(), 1)).toISOString();

/**
 * Atomically reserves bytes and one Class A operation before creating a multipart upload.
 * Failed reservations do not touch the ledger. The operation count is intentionally
 * conservative: if the provider call later fails, that operation budget is not refunded.
 */
export async function reserveAttachmentUpload(
  db: AttachmentBudgetDatabase,
  uploadId: string,
  bytes: number,
  now = new Date(),
): Promise<boolean> {
  if (!uploadId || uploadId.length > 128 || !Number.isSafeInteger(bytes) || bytes <= 0 || bytes > APP_STORAGE_CAP_BYTES) return false;
  const period = monthStart(now);
  const row = await db.prepare(`
    UPDATE attachment_storage_budget
    SET reserved_bytes = reserved_bytes + ?,
        class_a_operations = CASE WHEN period_start < ? THEN 1 ELSE class_a_operations + 1 END,
        class_b_operations = CASE WHEN period_start < ? THEN 0 ELSE class_b_operations END,
        period_start = CASE WHEN period_start < ? THEN ? ELSE period_start END,
        updated_at = ?
    WHERE id = 1
      AND stored_bytes <= ? - reserved_bytes - ?
      AND (CASE WHEN period_start < ? THEN 0 ELSE class_a_operations END) < ?
    RETURNING id
  `).bind(bytes, period, period, period, period, now.toISOString(),
    APP_STORAGE_CAP_BYTES, bytes, period, APP_CLASS_A_OPERATION_CAP)
    .first<{ id: number }>();
  if (!row) return false;
  await db.prepare(`
    INSERT INTO attachment_budget_events (id, reference_id, event_type, byte_delta, operation_delta, created_at)
    VALUES (?, ?, 'reserve', ?, 1, ?)
  `).bind(crypto.randomUUID(), uploadId, bytes, now.toISOString()).run();
  return true;
}

/** Charge a Class A storage operation before issuing it to R2. No automatic refunds. */
export async function consumeAttachmentClassAOperation(
  db: AttachmentBudgetDatabase,
  referenceId: string,
  now = new Date(),
): Promise<boolean> {
  return consumeOperation(db, "class_a_operations", APP_CLASS_A_OPERATION_CAP, "class_a", referenceId, now);
}

/** Charge a Class B read before serving an object from R2. No automatic refunds. */
export async function consumeAttachmentClassBOperation(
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
  const row = await db.prepare(`
    UPDATE attachment_storage_budget
    SET ${column} = CASE WHEN period_start < ? THEN 1 ELSE ${column} + 1 END,
        class_a_operations = CASE WHEN period_start < ? AND ? = 'class_b' THEN 0 ELSE class_a_operations END,
        class_b_operations = CASE WHEN period_start < ? AND ? = 'class_a' THEN 0 ELSE class_b_operations END,
        period_start = CASE WHEN period_start < ? THEN ? ELSE period_start END,
        updated_at = ?
    WHERE id = 1
      AND (CASE WHEN period_start < ? THEN 0 ELSE ${column} END) < ?
    RETURNING id
  `).bind(period, period, eventType, period, eventType, period, period, now.toISOString(), period, cap).first<{ id: number }>();
  if (!row) return false;
  await db.prepare(`
    INSERT INTO attachment_budget_events (id, reference_id, event_type, byte_delta, operation_delta, created_at)
    VALUES (?, ?, ?, 0, 1, ?)
  `).bind(crypto.randomUUID(), referenceId, eventType, now.toISOString()).run();
  return true;
}

/**
 * Moves an upload reservation into stored bytes after R2 confirms completion.
 * Call only once after checking the upload row is still finalizing.
 */
export async function commitAttachmentReservation(
  db: AttachmentBudgetDatabase,
  uploadId: string,
  bytes: number,
  now = new Date(),
): Promise<boolean> {
  if (!uploadId || !Number.isSafeInteger(bytes) || bytes <= 0) return false;
  const result = await db.prepare(`
    UPDATE attachment_storage_budget
    SET reserved_bytes = reserved_bytes - ?,
        stored_bytes = stored_bytes + ?,
        updated_at = ?
    WHERE id = 1 AND reserved_bytes >= ?
  `).bind(bytes, bytes, now.toISOString(), bytes).run();
  if (!result.success || (result.meta?.changes ?? 0) !== 1) return false;
  await db.prepare(`
    INSERT INTO attachment_budget_events (id, reference_id, event_type, byte_delta, operation_delta, created_at)
    VALUES (?, ?, 'complete', ?, 0, ?)
  `).bind(crypto.randomUUID(), uploadId, bytes, now.toISOString()).run();
  return true;
}

/** Release an abandoned reservation. The caller must first atomically mark its upload aborted. */
export async function releaseAttachmentReservation(
  db: AttachmentBudgetDatabase,
  uploadId: string,
  bytes: number,
  now = new Date(),
): Promise<boolean> {
  if (!uploadId || !Number.isSafeInteger(bytes) || bytes <= 0) return false;
  const result = await db.prepare(`
    UPDATE attachment_storage_budget
    SET reserved_bytes = reserved_bytes - ?, updated_at = ?
    WHERE id = 1 AND reserved_bytes >= ?
  `).bind(bytes, now.toISOString(), bytes).run();
  if (!result.success || (result.meta?.changes ?? 0) !== 1) return false;
  await db.prepare(`
    INSERT INTO attachment_budget_events (id, reference_id, event_type, byte_delta, operation_delta, created_at)
    VALUES (?, ?, 'release', ?, 0, ?)
  `).bind(crypto.randomUUID(), uploadId, -bytes, now.toISOString()).run();
  return true;
}
