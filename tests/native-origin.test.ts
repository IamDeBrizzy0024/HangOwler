import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";

const api = readFileSync(
  new URL("../native-android/app/src/main/java/com/hangowler/nativebeta/HangOwlerApi.kt", import.meta.url),
  "utf8",
);
const worker = readFileSync(new URL("../worker/index.ts", import.meta.url), "utf8");

test("worker still rejects state-changing /api requests without its own Origin", () => {
  assert.match(worker, /origin !== url\.origin\) return error\("Cross-origin request blocked\.", 403\)/);
});

test("native client sends the worker's own Origin on every state-changing worker request", () => {
  assert.match(api, /private val workerOrigin: String/);
  // shared JSON helper (sign-in link, profile, messages...) and both OkHttp part uploads
  assert.equal((api.match(/setRequestProperty\("Origin", workerOrigin\)/g) ?? []).length, 1);
  assert.equal((api.match(/\.header\("Origin", workerOrigin\)/g) ?? []).length, 2);
});

test("native client never sends the worker Origin to Google's Identity Toolkit", () => {
  const start = api.indexOf("private suspend fun firebaseAuthRequest");
  const end = api.indexOf("suspend fun currentUser");
  assert.ok(start > 0 && end > start);
  assert.doesNotMatch(api.slice(start, end), /Origin/);
});

test("native API and Orion updater target the production Worker, not the isolated test Worker", () => {
  assert.doesNotMatch(api, /test-firebase-auth-verification-hangowler/);
  const updater = readFileSync(
    new URL("../native-android/app/src/main/java/com/hangowler/nativebeta/OrionUpdateEngine.kt", import.meta.url),
    "utf8",
  );
  assert.match(api, /https:\\/\\/hangowler\\.iamdebrizzy\\.workers\\.dev/);
  assert.match(updater, /https:\\/\\/hangowler\\.iamdebrizzy\\.workers\\.dev/);
  assert.doesNotMatch(updater, /test-firebase-auth-verification-hangowler/);
});
