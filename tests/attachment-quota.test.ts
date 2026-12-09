import assert from "node:assert/strict";
import test from "node:test";
import {
  APP_STORAGE_CAP_BYTES,
  R2_MAX_MULTIPART_PARTS,
  R2_MAX_OBJECT_SIZE_BYTES,
  R2_MIN_PART_SIZE_BYTES,
  canReserveStorage,
  isWithinOperationBudget,
  planMultipartUpload,
} from "../worker/attachments/quota.ts";

test("plans a small upload with provider minimum-sized parts", () => {
  const plan = planMultipartUpload(12 * 1024 * 1024);
  assert.equal(plan.chunkSizeBytes, R2_MIN_PART_SIZE_BYTES);
  assert.equal(plan.totalParts, 3);
});

test("keeps multipart part count within the provider maximum for very large objects", () => {
  const plan = planMultipartUpload(R2_MAX_OBJECT_SIZE_BYTES);
  assert.ok(plan.totalParts <= R2_MAX_MULTIPART_PARTS);
  assert.ok(plan.chunkSizeBytes >= R2_MIN_PART_SIZE_BYTES);
  assert.equal(plan.totalSizeBytes, R2_MAX_OBJECT_SIZE_BYTES);
});

test("rejects zero, unsafe, negative, and over-provider-limit sizes", () => {
  for (const size of [0, -1, Number.MAX_SAFE_INTEGER + 1, R2_MAX_OBJECT_SIZE_BYTES + 1]) {
    assert.throws(() => planMultipartUpload(size), RangeError);
  }
});

test("reserves stored and in-flight bytes against the app cap", () => {
  assert.equal(canReserveStorage(2, 3, 4, 10), true);
  assert.equal(canReserveStorage(2, 3, 6, 10), false);
  assert.equal(canReserveStorage(APP_STORAGE_CAP_BYTES, 0, 1), false);
  assert.equal(canReserveStorage(-1, 0, 1), false);
});

test("fails closed when an operation budget is exhausted or malformed", () => {
  assert.equal(isWithinOperationBudget(90, 10, 100), true);
  assert.equal(isWithinOperationBudget(90, 11, 100), false);
  assert.equal(isWithinOperationBudget(100, 1, 100), false);
  assert.equal(isWithinOperationBudget(-1, 1, 100), false);
});

test("enforces the published 8 GiB app attachment cap at its exact boundary", () => {
  assert.equal(APP_STORAGE_CAP_BYTES, 8 * 1024 * 1024 * 1024);
  assert.equal(canReserveStorage(0, 0, APP_STORAGE_CAP_BYTES), true);
  assert.equal(canReserveStorage(0, 0, APP_STORAGE_CAP_BYTES + 1), false);
  assert.equal(canReserveStorage(1, 0, APP_STORAGE_CAP_BYTES), false);

  const plan = planMultipartUpload(APP_STORAGE_CAP_BYTES);
  assert.ok(plan.totalParts <= R2_MAX_MULTIPART_PARTS);
  assert.equal(plan.totalSizeBytes, APP_STORAGE_CAP_BYTES);
});
