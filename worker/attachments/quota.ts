/**
 * Fail-closed quota and multipart planning primitives for HangOwler cloud attachments.
 *
 * These are policy helpers only. They do not provision storage, reserve quota in D1,
 * or make uploads available. Callers must enforce the same limits atomically in D1
 * before creating an R2 multipart upload.
 */
export const R2_STANDARD_FREE_STORAGE_BYTES = 10 * 1024 * 1024 * 1024;
export const APP_STORAGE_CAP_BYTES = 8 * 1024 * 1024 * 1024;
export const APP_CLASS_A_OPERATION_CAP = 800_000;
export const APP_CLASS_B_OPERATION_CAP = 8_000_000;
export const R2_MIN_PART_SIZE_BYTES = 5 * 1024 * 1024;
export const R2_MAX_PART_SIZE_BYTES = 5 * 1024 * 1024 * 1024;
export const R2_MAX_OBJECT_SIZE_BYTES = 5 * 1024 * 1024 * 1024 * 1024;
export const R2_MAX_MULTIPART_PARTS = 10_000;
const MIB = 1024 * 1024;

export interface MultipartPlan {
  chunkSizeBytes: number;
  totalParts: number;
  totalSizeBytes: number;
}

/** Pick a legal part size while keeping the number of parts within R2's limit. */
export function planMultipartUpload(sizeBytes: number): MultipartPlan {
  if (!Number.isSafeInteger(sizeBytes) || sizeBytes <= 0 || sizeBytes > R2_MAX_OBJECT_SIZE_BYTES) {
    throw new RangeError("File size is outside the supported object-storage range.");
  }
  const required = Math.ceil(sizeBytes / R2_MAX_MULTIPART_PARTS);
  const chunkSizeBytes = Math.max(R2_MIN_PART_SIZE_BYTES, Math.ceil(required / MIB) * MIB);
  if (chunkSizeBytes > R2_MAX_PART_SIZE_BYTES) {
    throw new RangeError("File is too large for the configured multipart storage provider.");
  }
  const totalParts = Math.ceil(sizeBytes / chunkSizeBytes);
  if (totalParts < 1 || totalParts > R2_MAX_MULTIPART_PARTS) {
    throw new RangeError("Multipart plan exceeds the provider part-count limit.");
  }
  return { chunkSizeBytes, totalParts, totalSizeBytes: sizeBytes };
}

/** Storage reservations count against the cap before bytes are uploaded. */
export function canReserveStorage(
  storedBytes: number,
  reservedBytes: number,
  requestedBytes: number,
  capBytes = APP_STORAGE_CAP_BYTES,
): boolean {
  return [storedBytes, reservedBytes, requestedBytes, capBytes].every(Number.isSafeInteger)
    && storedBytes >= 0 && reservedBytes >= 0 && requestedBytes > 0 && capBytes > 0
    && storedBytes <= capBytes
    && reservedBytes <= capBytes - storedBytes
    && requestedBytes <= capBytes - storedBytes - reservedBytes;
}

/** Keep operation usage below the account's published free allowance with a safety margin. */
export function isWithinOperationBudget(
  used: number,
  requested: number,
  appCap: number,
): boolean {
  return Number.isSafeInteger(used) && Number.isSafeInteger(requested)
    && Number.isSafeInteger(appCap) && used >= 0 && requested > 0
    && appCap > 0 && used <= appCap && requested <= appCap - used;
}
