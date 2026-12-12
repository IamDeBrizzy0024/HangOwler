import test from "node:test";
import assert from "node:assert/strict";
import worker, { ChatRoom, DEFAULT_FIREBASE_API_KEY } from "../worker/index.ts";
import { signToken, toBase64Url, verifyToken } from "../worker/auth.ts";

const SECRET = "worker-test-secret";
const PROJECT = "nightowler-15dd5";

test("Worker Firebase fallback API key matches the NativeBeta google-services project", () => {
  assert.equal(DEFAULT_FIREBASE_API_KEY, "AIzaSyBLjRp-lu3hIV7YYppku_adgNWURmSzhRQ");
});
const encoder = new TextEncoder();
const b64 = (value: unknown) => toBase64Url(encoder.encode(JSON.stringify(value)));
const idTokenFor = (project: string) => `${b64({ alg: "RS256" })}.${b64({ aud: project, iss: `https://securetoken.google.com/${project}` })}.sig`;

type Row = Record<string, unknown>;
type Rule = { match: RegExp; first?: (args: unknown[]) => Row | null | never; all?: (args: unknown[]) => Row[]; run?: (args: unknown[]) => void };
const owl: Row = { id: "11111111-1111-4111-8111-111111111111", username: "owl@example.com", public_username: "owl_one", display_name: "Owl", password_hash: "SECRET-HASH", password_salt: "SECRET-SALT", bio: "hi", created_at: "2026-01-01T00:00:00.000Z" };

/** A tiny in-memory stand-in for D1 that routes statements by regular expression and records writes. */
function fakeDb(rules: Rule[] = []) {
  const writes: Array<{ sql: string; args: unknown[] }> = [];
  const find = (sql: string, kind: "first" | "all" | "run") => rules.find((rule) => rule.match.test(sql) && rule[kind]);
  const statement = (sql: string, args: unknown[] = []) => ({
    bind: (...values: unknown[]) => statement(sql, values),
    first: async () => {
      const rule = find(sql, "first");
      if (rule) return rule.first!(args) ?? null;
      if (/SELECT 1 AS ok FROM firebase_identities WHERE user_id = \?/.test(sql)) return { ok: 1 };
      return null;
    },
    all: async () => {
      const rule = find(sql, "all");
      if (rule) return { results: rule.all!(args), success: true };
      if (/sqlite_master/.test(sql)) {
        return { results: [{ name: "firebase_identities" }, { name: "auth_sessions" }], success: true };
      }
      if (/PRAGMA table_info\\(users\\)/i.test(sql)) {
        return { results: ["id", "username", "public_username", "display_name", "password_hash", "password_salt", "bio", "profile_visibility", "status", "created_at"].map(name => ({ name })), success: true };
      }
      return { results: [], success: true };
    },
    run: async () => { writes.push({ sql, args }); find(sql, "run")?.run!(args); return { results: [], success: true, meta: { changes: 1 } }; },
    __sql: sql, __args: args
  });
  return {
    writes,
    prepare: (sql: string) => statement(sql),
    batch: async (items: Array<{ run: () => Promise<unknown> }>) => Promise.all(items.map((item) => item.run()))
  };
}

function makeEnv(db: ReturnType<typeof fakeDb>, overrides: Record<string, unknown> = {}) {
  const calls: Array<{ url: string; body?: string }> = [];
  return {
    calls,
    get broadcasts() { return calls.filter((c) => c.url.endsWith("/broadcast") && c.body).map((c) => c.body as string); },
    env: {
      DB: db, JWT_SECRET: SECRET, VAPID_PRIVATE_KEY: "",
      ASSETS: { fetch: async () => new Response("<html>spa</html>", { headers: { "content-type": "text/html" } }) },
      CHAT_ROOMS: { idFromName: (name: string) => name, get: () => ({ fetch: async (input: unknown, init?: RequestInit) => { calls.push({ url: input instanceof Request ? input.url : String(input), body: init?.body ? String(init.body) : undefined }); return new Response("{}"); } }) },
      ...overrides
    } as never
  };
}

const call = (env: never, path: string, init: RequestInit = {}) => worker.fetch(new Request(`https://hangowler.test${path}`, { ...init, headers: { ...(init.headers ?? {}), ...(init.method && init.method !== "GET" ? { origin: "https://hangowler.test" } : {}) } }), env);
const authed = async (extra: RequestInit = {}) => ({ ...extra, headers: { cookie: `__Host-hangowler_session=${await signToken({ id: owl.id as string, username: owl.username as string }, SECRET)}`, ...(extra.headers ?? {}) } });
const userRule: Rule = { match: /FROM users WHERE id = \?/, first: () => owl };

test("health endpoint works without auth and sets security headers", async () => {
  const { env } = makeEnv(fakeDb());
  const response = await call(env, "/api/health");
  assert.equal(response.status, 200);
  const data = await response.json() as { ok: boolean; service: string };
  assert.equal(data.ok, true);
  assert.equal(data.service, "HangOwler API");
  assert.equal(response.headers.get("x-content-type-options"), "nosniff");
  assert.equal(response.headers.get("cache-control"), "no-store");
});


test("logout clears a stale session cookie without requiring authentication", async () => {
  const { env } = makeEnv(fakeDb());
  const response = await worker.fetch(new Request("https://hangowler.test/api/auth/logout", { method: "POST", headers: { origin: "https://hangowler.test", cookie: "__Host-hangowler_session=expired" } }), env);
  assert.equal(response.status, 200);
  assert.match(response.headers.get("set-cookie") ?? "", /__Host-hangowler_session=;/);
  assert.match(response.headers.get("set-cookie") ?? "", /Max-Age=0/);
});

test("protected routes require an HttpOnly cookie and reject JavaScript bearer tokens", async () => {
  const { env } = makeEnv(fakeDb());
  for (const path of ["/api/auth/me", "/api/conversations", "/api/users/search?q=ab", "/api/not-a-route"]) {
    assert.equal((await call(env, path)).status, 401, path);
  }
  const token = await signToken({ id: owl.id as string, username: owl.username as string }, SECRET);
  assert.equal((await call(env, "/api/auth/me", { headers: { authorization: `Bearer ${token}` } })).status, 401);
});

test("signing out other devices revokes every other active session but preserves this device", async () => {
  const db = fakeDb([
    userRule,
    { match: /INSERT INTO auth_sessions/, run: () => {} },
    { match: /UPDATE auth_sessions SET revoked_at = \? WHERE user_id = \? AND id != \? AND revoked_at IS NULL AND expires_at > \?/, run: () => {} }
  ]);
  const { env } = makeEnv(db);
  const response = await call(env, "/api/auth/sessions/revoke-others", await authed({ method: "POST", body: "{}" }));
  assert.equal(response.status, 200);
  const payload = await response.json() as { signedOut: boolean; revokedCount: number };
  assert.equal(payload.signedOut, true);
  const revoke = db.writes.find((write) => /UPDATE auth_sessions SET revoked_at/.test(write.sql));
  assert.ok(revoke, "other active sessions must be revoked");
  assert.equal(revoke.args[1], owl.id);
  assert.ok(typeof revoke.args[2] === "string" && revoke.args[2].length > 0, "current session id must be excluded");
  assert.match(revoke.sql, /id != \?/);
  assert.match(revoke.sql, /expires_at > \?/);
});

test("conversation list returns per-user unread message counts after read receipts", async () => {
  let selectedArgs: unknown[] = [];
  const db = fakeDb([
    userRule,
    {
      match: /SELECT c\.id,.*FROM conversations c JOIN conversation_members m/,
      all: (args) => {
        selectedArgs = args;
        return [{ id: "11111111-1111-4111-8111-111111111111", title: "Mina", is_group: 0, unread_count: 3 }];
      }
    }
  ]);
  const { env } = makeEnv(db);
  const response = await call(env, "/api/conversations", await authed());
  assert.equal(response.status, 200);
  const data = await response.json() as { conversations: Array<{ unread_count: number }> };
  assert.equal(data.conversations[0]?.unread_count, 3);
  assert.deepEqual(selectedArgs.slice(0, 4), [owl.id, owl.id, owl.id, owl.id]);
  assert.equal(typeof selectedArgs[4], "string", "expired messages are excluded using the current timestamp");
  assert.equal(selectedArgs[5], owl.id, "the membership query is scoped to the signed-in user");
});

test("cross-origin state-changing requests are blocked", async () => {
  const { env } = makeEnv(fakeDb());
  const response = await worker.fetch(new Request("https://hangowler.test/api/auth/logout", { method: "POST", headers: { origin: "https://attacker.example" } }), env);
  assert.equal(response.status, 403);
});

test("JSON API bodies above the size limit are rejected without parsing", async () => {
  const { env } = makeEnv(fakeDb());
  const oversized = JSON.stringify({ idToken: "x".repeat(1024 * 1024) });
  const response = await worker.fetch(new Request("https://hangowler.test/api/auth/firebase", {
    method: "POST",
    headers: { origin: "https://hangowler.test", "content-type": "application/json" },
    body: oversized
  }), env);
  assert.equal(response.status, 401);
  assert.match((await response.json() as { error: string }).error, /valid Firebase sign-in token/i);
});

test("garbage and expired tokens are rejected with 401", async () => {
  const { env } = makeEnv(fakeDb([userRule]));
  assert.equal((await call(env, "/api/auth/me", { headers: { cookie: "__Host-hangowler_session=nope" } })).status, 401);
  const expired = await signToken({ id: owl.id as string, username: "x" }, SECRET, 1000);
  assert.equal((await call(env, "/api/auth/me", { headers: { cookie: `__Host-hangowler_session=${expired}` } })).status, 401);
});


test("call history is account-scoped and returns peer-relative direction", async () => {
  const peerId = "22222222-2222-4222-8222-222222222222";
  const db = fakeDb([
    userRule,
    { match: /FROM call_history h JOIN users u/, all: () => [{
      callId: "0123456789abcdef01234567", conversationId: "33333333-3333-4333-8333-333333333333",
      peerId, peerName: "Friend", media: "video", startedAt: "2026-12-01T10:00:00.000Z",
      connectedAt: "2026-12-01T10:00:03.000Z", endedAt: "2026-12-01T10:02:00.000Z",
      error: null, direction: "incoming"
    }] }
  ]);
  const { env } = makeEnv(db);
  const response = await call(env, "/api/calls/history", await authed());
  assert.equal(response.status, 200);
  const data = await response.json() as { calls: Array<{peerId:string;peerName:string;direction:string;media:string;connectedAt:number|null}> };
  assert.equal(data.calls.length, 1);
  assert.equal(data.calls[0].peerId, peerId);
  assert.equal(data.calls[0].peerName, "Friend");
  assert.equal(data.calls[0].direction, "incoming");
  assert.equal(data.calls[0].media, "video");
  assert.equal(typeof data.calls[0].connectedAt, "number");
});

test("call history writes require two members of the same conversation and valid timestamps", async () => {
  const peerId = "22222222-2222-4222-8222-222222222222";
  const conversationId = "33333333-3333-4333-8333-333333333333";
  const db = fakeDb([
    userRule,
    { match: /FROM conversation_members WHERE conversation_id=\? AND user_id=\?/, first: () => ({ ok: 1 }) },
    { match: /INSERT OR IGNORE INTO call_history/, run: () => {} }
  ]);
  const { env } = makeEnv(db);
  const start = Date.now() - 60_000;
  const response = await call(env, "/api/calls/history", await authed({
    method: "POST",
    body: JSON.stringify({
      callId: "0123456789abcdef01234567", conversationId, peerId,
      media: "audio", direction: "outgoing", startedAt: start,
      connectedAt: start + 2_000, endedAt: start + 30_000, error: null
    })
  }));
  assert.equal(response.status, 201);
  const write = db.writes.find(item => item.sql.includes("INSERT OR IGNORE INTO call_history"));
  assert.ok(write);
  assert.equal(write.args[2], owl.id);
  assert.equal(write.args[3], peerId);

  const invalid = await call(env, "/api/calls/history", await authed({
    method: "POST",
    body: JSON.stringify({
      callId: "bad", conversationId, peerId, media: "audio",
      direction: "outgoing", startedAt: start, connectedAt: null,
      endedAt: start - 1, error: null
    })
  }));
  assert.equal(invalid.status, 400);
});

test("/api/auth/me returns the public profile and never leaks password material", async () => {
  const { env } = makeEnv(fakeDb([userRule]));
  const response = await call(env, "/api/auth/me", await authed());
  assert.equal(response.status, 200);
  const text = await response.text();
  assert.doesNotMatch(text, /SECRET-HASH|SECRET-SALT|password/i);
  assert.deepEqual(JSON.parse(text).user, { id: owl.id, username: "owl_one", displayName: "Owl", bio: "hi", profileVisibility: "public", status: "Online" });
  assert.doesNotMatch(text, /owl@example\.com/);
});

test("profile visibility is validated and saved on the authenticated account", async () => {
  const db = fakeDb([
    userRule,
    { match: /UPDATE users SET display_name = \?, bio = \?, profile_visibility = \?/, run: () => {} }
  ]);
  const { env } = makeEnv(db);
  const response = await call(env, "/api/auth/me", await authed({ method: "PATCH", body: JSON.stringify({ profileVisibility: "private" }) }));
  assert.equal(response.status, 200);
  assert.equal((await response.json() as {user:{profileVisibility:string}}).user.profileVisibility, "private");
  assert.ok(db.writes.some(write => write.sql.includes("profile_visibility = ?") && write.args[2] === "private"));
});

test("profile visibility rejects unsupported values", async () => {
  const db = fakeDb([userRule]);
  const { env } = makeEnv(db);
  const response = await call(env, "/api/auth/me", await authed({ method: "PATCH", body: JSON.stringify({ profileVisibility: "friends" }) }));
  assert.equal(response.status, 400);
  assert.equal(db.writes.length, 0);
});

test("a database outage is a 500, never a 401 that would sign users out", async () => {
  const db = fakeDb([{ match: /FROM users WHERE id = \?/, first: () => { throw new Error("D1 unavailable"); } }]);
  const { env } = makeEnv(db);
  const originalError = console.error; console.error = () => {};
  try { assert.equal((await call(env, "/api/auth/me", await authed())).status, 500); }
  finally { console.error = originalError; }
});

test("legacy registration is closed in favour of Firebase", async () => {
  const { env } = makeEnv(fakeDb());
  assert.equal((await call(env, "/api/auth/register", { method: "POST", body: "{}" })).status, 410);
});

test("legacy email login proves the old password but cannot access the app until Firebase verifies and links the email", async () => {
  const { passwordHash } = await import("../worker/auth.ts");
  const hash = await passwordHash("right-password", "salt");
  const legacy: Row = { ...owl, username: "Old.Email@Example.com", password_salt: "salt", password_hash: hash };
  const db = fakeDb([
    { match: /FROM users WHERE lower\(username\) = \?/, first: () => legacy },
    { match: /FROM users WHERE id = \?/, first: () => legacy },
    { match: /SELECT 1 AS ok FROM firebase_identities WHERE user_id = \?/, first: () => null }
  ]);
  const response = await call(makeEnv(db).env, "/api/auth/login", {
    method: "POST",
    body: JSON.stringify({ username: "old.email@example.com", password: "right-password" })
  });
  assert.equal(response.status, 200);
  const cookie = response.headers.get("set-cookie") ?? "";
  assert.match(cookie, /HttpOnly/);
  const blocked = await call(makeEnv(db).env, "/api/auth/me", { headers: { cookie: cookie.split(";")[0] } });
  assert.equal(blocked.status, 401);
});

test("legacy login preserves the original password for migrated accounts and rejects wrong passwords", async () => {
  const { passwordHash } = await import("../worker/auth.ts");
  const hash = await passwordHash("right-password", "salt");
  const legacy: Row = { ...owl, username: "legacyowl", password_salt: "salt", password_hash: hash };
  const body = (password: string) => ({ method: "POST", body: JSON.stringify({ username: "legacyowl", password }) });
  // A Firebase identity mapping must not invalidate a previously stored original password.
  const migrated = fakeDb([
    { match: /FROM users WHERE lower\(username\) = \?/, first: () => legacy }
  ]);
  const ok = await call(makeEnv(migrated).env, "/api/auth/login", body("right-password"));
  assert.equal(ok.status, 200);
  assert.match(ok.headers.get("set-cookie") ?? "", /HttpOnly/);
  assert.match(ok.headers.get("set-cookie") ?? "", /Secure/);
  assert.match(ok.headers.get("set-cookie") ?? "", /SameSite=Strict/);
  assert.equal(await verifyToken(ok.headers.get("set-cookie")?.match(/__Host-hangowler_session=([^;]+)/)?.[1] ?? "", SECRET), owl.id);
  const wrong = await call(makeEnv(migrated).env, "/api/auth/login", body("wrong-password"));
  assert.equal(wrong.status, 401);
});

function stubFirebase(user: Record<string, unknown> | null, status = 200) {
  const original = globalThis.fetch;
  const calls: string[] = [];
  globalThis.fetch = (async (input: unknown) => { calls.push(String(input)); return new Response(JSON.stringify({ users: user ? [user] : [] }), { status }); }) as typeof fetch;
  return { calls, restore: () => { globalThis.fetch = original; } };
}
const firebaseCall = (env: never, idToken: string) => call(env, "/api/auth/firebase", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ idToken }) });
const verified = { localId: "fb-uid-1", email: "New.Owl@Example.com", emailVerified: true, displayName: "New Owl", providerUserInfo: [{ providerId: "password" }] };

test("Firebase-linked accounts can sign in with public username without exposing private email", async () => {
  const original = globalThis.fetch;
  const firebaseCalls: Array<{ url: string; body: Record<string, unknown> }> = [];
  globalThis.fetch = (async (input: unknown, init?: RequestInit) => {
    const url = String(input);
    const body = JSON.parse(String(init?.body ?? "{}")) as Record<string, unknown>;
    firebaseCalls.push({ url, body });
    if (url.includes("accounts:signInWithPassword")) {
      assert.equal(body.email, "private.owl@example.com");
      return new Response(JSON.stringify({ localId: "fb-uid-1", idToken: "firebase-id-token", refreshToken: "rotated-refresh-token" }), { status: 200 });
    }
    if (url.includes("accounts:lookup")) {
      return new Response(JSON.stringify({ users: [{ localId: "fb-uid-1", emailVerified: true }] }), { status: 200 });
    }
    throw new Error("Unexpected Firebase endpoint");
  }) as typeof fetch;
  try {
    const identity = { ...owl, public_username: "owl_one", firebase_uid: "fb-uid-1", email: "private.owl@example.com", provider: "password" };
    const db = fakeDb([
      { match: /SELECT blocked_until FROM auth_login_attempts/, first: () => ({ blocked_until: 0 }) },
      { match: /FROM users u JOIN firebase_identities f ON f.user_id = u.id/, first: () => identity }
    ]);
    const response = await call(makeEnv(db).env, "/api/auth/username-login", {
      method: "POST", headers: { "content-type": "application/json", "CF-Connecting-IP": "192.0.2.10" },
      body: JSON.stringify({ username: "@OWL_ONE", password: "correct-password" })
    });
    assert.equal(response.status, 200);
    const data = await response.json() as { user: { username: string }; idToken: string; refreshToken: string };
    assert.equal(data.user.username, "owl_one");
    assert.equal(data.idToken, "firebase-id-token");
    assert.equal(data.refreshToken, "rotated-refresh-token");
    assert.equal(firebaseCalls.length, 2);
    assert.match(response.headers.get("set-cookie") ?? "", /HttpOnly/);
    assert.equal(JSON.stringify(data).includes("private.owl@example.com"), false);
  } finally { globalThis.fetch = original; }
});

test("username login throttling blocks attempts after the limit", async () => {
  const original = globalThis.fetch;
  globalThis.fetch = (async () => { throw new Error("Blocked attempts must not contact Firebase"); }) as typeof fetch;
  try {
    const db = fakeDb([
      { match: /SELECT blocked_until FROM auth_login_attempts/, first: () => ({ blocked_until: Math.floor(Date.now() / 1000) + 60 }) }
    ]);
    const response = await call(makeEnv(db).env, "/api/auth/username-login", {
      method: "POST", headers: { "CF-Connecting-IP": "192.0.2.11" },
      body: JSON.stringify({ username: "owl_one", password: "wrong-password" })
    });
    assert.equal(response.status, 429);
    assert.match((await response.json() as { error: string }).error, /Too many sign-in attempts/);
  } finally { globalThis.fetch = original; }
});

test("username login rejects invalid identifiers before contacting Firebase", async () => {
  const original = globalThis.fetch;
  globalThis.fetch = (async () => { throw new Error("Firebase must not be called"); }) as typeof fetch;
  try {
    const response = await call(makeEnv(fakeDb()).env, "/api/auth/username-login", {
      method: "POST", body: JSON.stringify({ username: "x", password: "password" })
    });
    assert.equal(response.status, 401);
    assert.equal((await response.json() as { error: string }).error, "Incorrect username or password.");
  } finally { globalThis.fetch = original; }
});

test("firebase sign-in requires a token", async () => {
  const { env } = makeEnv(fakeDb());
  assert.equal((await call(env, "/api/auth/firebase", { method: "POST", body: "{}" })).status, 401);
  assert.equal((await call(env, "/api/auth/firebase", { method: "POST", body: "not json" })).status, 401);
});

test("firebase tokens minted for a different project explain the expected project", async () => {
  const stub = stubFirebase(verified);
  try {
    const { env } = makeEnv(fakeDb());
    const response = await firebaseCall(env, idTokenFor("someone-elses-project"));
    assert.equal(response.status, 401);
    assert.match((await response.json() as { error: string }).error, /project mismatch.*nightowler-15dd5/i);
    assert.equal(stub.calls.length, 0);
  } finally { stub.restore(); }
});

test("firebase accounts with unverified email are refused", async () => {
  const stub = stubFirebase({ ...verified, emailVerified: false });
  try { assert.equal((await firebaseCall(makeEnv(fakeDb()).env, idTokenFor(PROJECT))).status, 403); }
  finally { stub.restore(); }
});

test("Firebase Identity Toolkit rejection detail is returned for diagnosis", async () => {
  const original = globalThis.fetch;
  globalThis.fetch = (async () => new Response(JSON.stringify({ error: { message: "INVALID_ID_TOKEN" } }), { status: 400 })) as typeof fetch;
  try {
    const response = await firebaseCall(makeEnv(fakeDb()).env, idTokenFor(PROJECT));
    assert.equal(response.status, 401);
    assert.match((await response.json() as { error: string }).error, /\(HTTP 400\): INVALID_ID_TOKEN/);
  } finally { globalThis.fetch = original; }
});

test("a verified firebase user gets a private email identity, no public username, and a session", async () => {
  const stub = stubFirebase(verified);
  try {
    const created: Row = { ...owl, id: "created-id", username: "new.owl@example.com", public_username: null, display_name: "New Owl" };
    const db = fakeDb([
      { match: /JOIN firebase_identities f ON f.user_id = u.id WHERE f.firebase_uid/, first: () => null },
      { match: /SELECT id FROM users WHERE username/, first: () => null },
      { match: /FROM users u WHERE u.id = \?/, first: () => created }
    ]);
    const response = await firebaseCall(makeEnv(db).env, idTokenFor(PROJECT));
    assert.equal(response.status, 200);
    const data = await response.json() as { user: { username: string }; usernameRequired?: boolean };
    assert.equal(data.user.username, "");
    assert.equal(data.usernameRequired, true);
    assert.ok(db.writes.some((w) => /INSERT INTO users/.test(w.sql) && w.args.includes("new.owl@example.com")));
    assert.ok(db.writes.some((w) => /INSERT INTO firebase_identities/.test(w.sql) && w.args.includes("fb-uid-1")));
    assert.equal(await verifyToken(response.headers.get("set-cookie")?.match(/__Host-hangowler_session=([^;]+)/)?.[1] ?? "", SECRET), "created-id");
  } finally { stub.restore(); }
});

test("a legacy email account links only with its original password session and a verified Firebase email", async () => {
  const original = globalThis.fetch;
  globalThis.fetch = (async () => new Response(JSON.stringify({ users: [{
    localId: "fb-legacy-uid", email: "owl@example.com", emailVerified: true,
    displayName: "Owl", providerUserInfo: [{ providerId: "password" }]
  }] }), { status: 200 })) as typeof fetch;
  try {
    const legacy = { ...owl, username: "owl@example.com", public_username: null };
    const db = fakeDb([
      { match: /JOIN firebase_identities f ON f.user_id = u.id WHERE f.firebase_uid/, first: () => null },
      { match: /SELECT id FROM users WHERE lower\(username\) = \?/, first: () => ({ id: legacy.id }) },
      { match: /FROM users u WHERE u.id = \?/, first: () => legacy },
      { match: /INSERT INTO firebase_identities/, run: () => {} }
    ]);
    const session = await signToken({ id: legacy.id as string, username: legacy.username as string }, SECRET);
    const response = await worker.fetch(new Request("https://hangowler.test/api/auth/firebase", {
      method: "POST", headers: { origin: "https://hangowler.test", cookie: `__Host-hangowler_session=${session}`, "content-type": "application/json" },
      body: JSON.stringify({ idToken: idTokenFor(PROJECT) })
    }), makeEnv(db).env);
    assert.equal(response.status, 200);
    assert.ok(db.writes.some(write => write.sql.includes("INSERT INTO firebase_identities") && write.args[0] === "fb-legacy-uid" && write.args[1] === legacy.id));
    const data = await response.json() as { user: { id: string }; usernameRequired: boolean };
    assert.equal(data.user.id, legacy.id);
    assert.equal(data.usernameRequired, true);
  } finally { globalThis.fetch = original; }
});

test("verified Google sign-in upgrades the matching legacy email account without a legacy session", async () => {
  const original = globalThis.fetch;
  globalThis.fetch = (async () => new Response(JSON.stringify({ users: [{
    localId: "fb-google-legacy-uid", email: "owl@example.com", emailVerified: true,
    displayName: "Owl", providerUserInfo: [{ providerId: "google.com" }]
  }] }), { status: 200 })) as typeof fetch;
  try {
    const legacy = { ...owl, username: "owl@example.com", public_username: "owl_one" };
    const db = fakeDb([
      { match: /JOIN firebase_identities f ON f.user_id = u.id WHERE f.firebase_uid/, first: () => null },
      { match: /SELECT id FROM users WHERE lower\(username\) = \?/, first: () => ({ id: legacy.id }) },
      { match: /FROM users u WHERE u.id = \?/, first: () => legacy },
      { match: /INSERT INTO firebase_identities/, run: () => {} }
    ]);
    const response = await firebaseCall(makeEnv(db).env, idTokenFor(PROJECT));
    assert.equal(response.status, 200);
    assert.ok(db.writes.some(write => write.sql.includes("INSERT INTO firebase_identities") && write.args[0] === "fb-google-legacy-uid" && write.args[1] === legacy.id));
    const data = await response.json() as { user: { id: string; username: string }; usernameRequired: boolean };
    assert.equal(data.user.id, legacy.id);
    assert.equal(data.user.username, "owl_one");
    assert.equal(data.usernameRequired, false);
  } finally { globalThis.fetch = original; }
});

test("a verified Firebase email cannot claim a legacy account without its password session", async () => {
  const original = globalThis.fetch;
  globalThis.fetch = (async () => new Response(JSON.stringify({ users: [{
    localId: "fb-legacy-uid", email: "owl@example.com", emailVerified: true,
    providerUserInfo: [{ providerId: "password" }]
  }] }), { status: 200 })) as typeof fetch;
  try {
    const legacy = { ...owl, username: "owl@example.com", public_username: null };
    const db = fakeDb([
      { match: /JOIN firebase_identities f ON f.user_id = u.id WHERE f.firebase_uid/, first: () => null },
      { match: /SELECT id FROM users WHERE lower\(username\) = \?/, first: () => ({ id: legacy.id }) }
    ]);
    const response = await firebaseCall(makeEnv(db).env, idTokenFor(PROJECT));
    assert.equal(response.status, 409);
    assert.equal(db.writes.length, 0);
  } finally { globalThis.fetch = original; }
});

test("an unverified legacy account with the same email is never auto-linked", async () => {
  const stub = stubFirebase(verified);
  try {
    const db = fakeDb([
      { match: /JOIN firebase_identities f ON f.user_id = u.id WHERE f.firebase_uid/, first: () => null },
      { match: /SELECT id FROM users WHERE lower\(username\) = \?/, first: () => ({ id: "legacy" }) }
    ]);
    assert.equal((await firebaseCall(makeEnv(db).env, idTokenFor(PROJECT))).status, 409);
    assert.equal(db.writes.length, 0);
  } finally { stub.restore(); }
});

test("a returning firebase user is matched by uid", async () => {
  const stub = stubFirebase(verified);
  try {
    const db = fakeDb([{ match: /JOIN firebase_identities f ON f.user_id = u.id WHERE f.firebase_uid/, first: () => owl }]);
    const response = await firebaseCall(makeEnv(db).env, idTokenFor(PROJECT));
    assert.equal(response.status, 200);
    assert.equal(db.writes.length, 1);
    assert.match(db.writes[0].sql, /INSERT INTO auth_sessions/);
  } finally { stub.restore(); }
});

test("Google being unreachable is a 503, not a crash", async () => {
  const original = globalThis.fetch;
  globalThis.fetch = (async () => { throw new Error("network down"); }) as typeof fetch;
  try { assert.equal((await firebaseCall(makeEnv(fakeDb()).env, idTokenFor(PROJECT))).status, 503); }
  finally { globalThis.fetch = original; }
});

test("non-members cannot read or write messages", async () => {
  const db = fakeDb([userRule]);
  const { env } = makeEnv(db);
  const id = "22222222-2222-4222-8222-222222222222";
  assert.equal((await call(env, `/api/conversations/${id}/messages`, await authed())).status, 404);
  assert.equal((await call(env, `/api/conversations/${id}/messages`, await authed({ method: "POST", body: JSON.stringify({ text: "hi" }) }))).status, 404);
  assert.equal(db.writes.length, 0);
});

test("members can send messages, which are stored and broadcast", async () => {
  const db = fakeDb([userRule, { match: /FROM conversation_members WHERE conversation_id = \? AND user_id = \?/, first: () => ({ ok: 1 }) }]);
  const harness = makeEnv(db); const { env } = harness;
  const id = "22222222-2222-4222-8222-222222222222";
  const response = await call(env, `/api/conversations/${id}/messages`, await authed({ method: "POST", body: JSON.stringify({ text: "  hello  " }) }));
  assert.equal(response.status, 201);
  assert.equal(((await response.json()) as { message: { text: string } }).message.text, "hello");
  assert.ok(db.writes.some((w) => /INSERT INTO messages/.test(w.sql) && w.args.includes("hello")), "message must be persisted");
  assert.ok(db.writes.some((w) => /UPDATE conversations SET last_message/.test(w.sql)), "conversation preview must be updated");
  assert.equal(harness.broadcasts.length, 1);
  assert.equal(JSON.parse(harness.broadcasts[0]).text, "hello");
});

test("empty and oversized messages are rejected", async () => {
  const db = fakeDb([userRule, { match: /FROM conversation_members WHERE conversation_id = \? AND user_id = \?/, first: () => ({ ok: 1 }) }]);
  const { env } = makeEnv(db);
  const id = "22222222-2222-4222-8222-222222222222";
  for (const text of ["", "   ", "x".repeat(10001)]) {
    assert.equal((await call(env, `/api/conversations/${id}/messages`, await authed({ method: "POST", body: JSON.stringify({ text }) }))).status, 400);
  }
});

test("call signalling requires conversation membership and an authorized conversation recipient", async () => {
  const memberDb = fakeDb([userRule,
    { match: /SELECT 1 AS ok FROM conversation_members WHERE conversation_id = \? AND user_id = \?/, first: () => ({ ok: 1 }) },
    { match: /SELECT 1 AS ok FROM conversation_members WHERE conversation_id = \? AND user_id = \?/, first: () => ({ ok: 1 }) },
    { match: /SELECT is_group FROM conversations/, first: () => ({ is_group: 0 }) },
    { match: /INSERT OR IGNORE INTO call_invitations/, run: () => ({ changes: 1 }) }
  ]);
  const { env } = makeEnv(memberDb);
  const response = await call(env, "/api/conversations/11111111-1111-4111-8111-111111111111/call-signal", await authed({
    method: "POST", headers: { "content-type": "application/json" },
    body: JSON.stringify({ targetId: "22222222-2222-4222-8222-222222222222", signal: { type: "offer", callId: "call-abc12345", media: "video", sdp: "v=0", injected: "dropped" } })
  }));
  assert.equal(response.status, 200);
  assert.deepEqual(await response.json(), { sent: true, delivered: 0, pushAttempted: true });
});

test("call offers fail closed when invitation persistence fails", async () => {
  const db = fakeDb([userRule,
    { match: /SELECT 1 AS ok FROM conversation_members WHERE/, first: () => ({ ok: 1 }) },
    { match: /SELECT 1 AS ok FROM conversation_members WHERE/, first: () => ({ ok: 1 }) },
    { match: /SELECT is_group FROM conversations/, first: () => ({ is_group: 0 }) },
    { match: /INSERT OR IGNORE INTO call_invitations/, run: () => { throw new Error("D1 unavailable"); } }
  ]);
  const { env } = makeEnv(db);
  const response = await call(env, "/api/conversations/11111111-1111-4111-8111-111111111111/call-signal", await authed({
    method: "POST", headers: { "content-type": "application/json" },
    body: JSON.stringify({ targetId: "22222222-2222-4222-8222-222222222222", signal: { type: "offer", callId: "call-abc12345", media: "audio", sdp: "v=0" } })
  }));
  assert.equal(response.status, 503);
  assert.equal((await response.json() as { error: string }).error, "Call setup is temporarily unavailable. Please try again.");
});
test("call signals go only to the recipient's own inbox, sanitised, with the verified sender", async () => {
  const db = fakeDb([userRule, { match: /FROM conversation_members WHERE/, first: () => ({ ok: 1 }) }, { match: /SELECT caller_id,recipient_id,status,expires_at FROM call_invitations/, first: () => ({ caller_id: owl.id, recipient_id: "22222222-2222-4222-8222-222222222222", status: "pending", expires_at: new Date(Date.now() + 60000).toISOString() }) }]);
  const seen: Array<{ room: string; body: string }> = [];
  const { env } = makeEnv(db, { CHAT_ROOMS: { idFromName: (n: string) => n, get: (room: string) => ({ fetch: async (_u: unknown, init?: RequestInit) => { seen.push({ room, body: String(init?.body) }); return new Response(JSON.stringify({ sockets: 2 })); } }) } });
  const target = "22222222-2222-4222-8222-222222222222";
  const response = await call(env, "/api/conversations/11111111-1111-4111-8111-111111111111/call-signal", await authed({
    method: "POST", headers: { "content-type": "application/json" },
    body: JSON.stringify({ targetId: target, senderId: "spoofed", signal: { type: "ice-candidate", callId: "call-abc12345", candidate: { candidate: "candidate:1 1 udp 1 1.2.3.4 5 typ host", sdpMid: "0", sdpMLineIndex: 0, evil: 1 }, evil: 1 } })
  }));
  assert.deepEqual(await response.json(), { sent: true, delivered: 2, pushAttempted: false });
  assert.equal(seen.length, 1);
  assert.equal(seen[0].room, `inbox:${target}`);
  const sent = JSON.parse(seen[0].body);
  assert.equal(sent.senderId, owl.id);
  assert.equal(sent.targetId, target);
  assert.deepEqual(sent.signal, { type: "ice-candidate", callId: "call-abc12345", candidate: { candidate: "candidate:1 1 udp 1 1.2.3.4 5 typ host", sdpMid: "0", sdpMLineIndex: 0 } });
});

test("call signals with malformed content are rejected", async () => {
  const db = fakeDb([userRule, { match: /FROM conversation_members WHERE/, first: () => ({ ok: 1 }) }]);
  const { env } = makeEnv(db);
  const bad: unknown[] = [
    { type: "offer", callId: "call-abc12345", media: "video" },
    { type: "offer", callId: "call-abc12345", sdp: "v=0" },
    { type: "offer", callId: "x", media: "audio", sdp: "v=0" },
    { type: "offer", callId: "call-abc12345", media: "audio", sdp: "v".repeat(12001) },
    { type: "answer", callId: "call-abc12345" },
    { type: "ice-candidate", callId: "call-abc12345", candidate: "string" },
    { type: "ice-candidate", callId: "call-abc12345", candidate: { candidate: "c", sdpMLineIndex: -1 } },
    { type: "ring", callId: "call-abc12345" },
    "offer", null
  ];
  for (const signal of bad) {
    const response = await call(env, "/api/conversations/11111111-1111-4111-8111-111111111111/call-signal", await authed({
      method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ targetId: "22222222-2222-4222-8222-222222222222", signal })
    }));
    assert.equal(response.status, 400, JSON.stringify(signal));
  }
  for (const type of ["reject", "hangup", "busy"]) {
    const ok = await call(env, "/api/conversations/11111111-1111-4111-8111-111111111111/call-signal", await authed({ method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ targetId: "22222222-2222-4222-8222-222222222222", signal: { type, callId: "call-abc12345" } }) }));
    assert.equal(ok.status, 403, type, "signals without a stored invitation must not be relayed");
  }
});

test("pending call inbox restores only unexpired offers for the authenticated recipient", async () => {
  const offer = { type: "offer", callId: "call-abc12345", media: "audio", sdp: "v=0" };
  const conversationId = "11111111-1111-4111-8111-111111111111";
  const callerId = "22222222-2222-4222-8222-222222222222";
  const db = fakeDb([
    userRule,
    { match: /UPDATE call_invitations SET status=.expired./, run: () => ({ changes: 1 }) },
    {
      match: /FROM call_invitations WHERE recipient_id=\? AND status=.pending./,
      all: () => [{ callId: offer.callId, conversationId, callerId, callerName: "Owl", offerJson: JSON.stringify(offer) }]
    }
  ]);
  const { env } = makeEnv(db);
  const response = await call(env, "/api/calls/pending", await authed());
  assert.equal(response.status, 200);
  const result = await response.json() as { pendingAvailable: boolean; calls: Array<Record<string, unknown>> };
  assert.equal(result.pendingAvailable, true);
  assert.deepEqual(result.calls, [{
    kind: "call-signal", conversationId, senderId: callerId, senderName: "Owl", signal: offer
  }]);
  assert.ok(db.writes.some((write) => /UPDATE call_invitations SET status=.expired./.test(write.sql)));
});
test("call inbox socket requires authentication and is tagged with the verified user", async () => {
  const { env } = makeEnv(fakeDb([userRule]));
  assert.equal((await call(env, "/api/calls/live", { headers: { upgrade: "websocket" } })).status, 401);
  const seen: Array<{ room: string; user: string | null }> = [];
  const { env: env2 } = makeEnv(fakeDb([userRule]), { CHAT_ROOMS: { idFromName: (n: string) => n, get: (room: string) => ({ fetch: async (req: Request) => { seen.push({ room, user: req.headers.get("x-hangowler-user") }); return new Response("{}"); } }) } });
  await call(env2, "/api/calls/live", await authed({ headers: { upgrade: "websocket", "x-hangowler-user": "spoofed" } }));
  assert.deepEqual(seen, [{ room: `inbox:${owl.id}`, user: owl.id }]);
});

test("call signalling rejects recipients outside the conversation", async () => {
  let membershipChecks = 0;
  const db = fakeDb([userRule,
    { match: /FROM conversation_members WHERE/, first: () => (++membershipChecks === 1 ? ({ ok: 1 }) : null) }
  ]);
  const { env } = makeEnv(db);
  const response = await call(env, "/api/conversations/11111111-1111-4111-8111-111111111111/call-signal", await authed({
    method: "POST", headers: { "content-type": "application/json" },
    body: JSON.stringify({ targetId: "33333333-3333-4333-8333-333333333333", signal: { type: "offer", callId: "call-abc12345", media: "audio", sdp: "v=0" } })
  }));
  assert.equal(response.status, 403);
});

test("contact matching returns only exact registered email matches and public profiles", async () => {
  const contact = { id: "22222222-2222-4222-8222-222222222222", username: "friend@example.com", public_username: "friend_owl", display_name: "Friend", password_hash: "SECRET", password_salt: "SECRET", bio: "", created_at: "2026-01-01T00:00:00.000Z" };
  const db = fakeDb([userRule, { match: /firebase_identities f JOIN users u/, all: (args) => {
    assert.deepEqual(args, [owl.id, "friend@example.com", owl.id, owl.id]);
    return [contact];
  } }]);
  const { env } = makeEnv(db);
  const response = await call(env, "/api/contacts/match", await authed({ method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ emails: ["FRIEND@example.com", "invalid", "friend@example.com"] }) }));
  assert.equal(response.status, 200);
  const text = await response.text();
  assert.doesNotMatch(text, /SECRET|password_hash|password_salt/i);
  assert.deepEqual(JSON.parse(text).users, [{ id: contact.id, username: "friend_owl", displayName: "Friend", bio: "", profileVisibility: "public", status: "Online" }]);
  assert.doesNotMatch(text, /friend@example\.com/);
});

test("contact matching is unavailable without a signed-in session", async () => {
  const { env } = makeEnv(fakeDb());
  assert.equal((await call(env, "/api/contacts/match", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ emails: ["friend@example.com"] }) })).status, 401);
});

test("user search excludes people blocked in either direction", async () => {
  const db = fakeDb([userRule, { match: /FROM users WHERE id != .*user_blocks/, all: (args) => {
    assert.deepEqual(args.slice(0, 3), [owl.id, owl.id, owl.id]);
    return [];
  } }]);
  const { env } = makeEnv(db);
  const response = await call(env, "/api/users/search?q=friend", await authed());
  assert.equal(response.status, 200);
  assert.deepEqual(await response.json(), { users: [] });
});
test("user search ignores one-character queries and rejects absurdly long ones", async () => {
  const { env } = makeEnv(fakeDb([userRule]));
  const short = await call(env, "/api/users/search?q=a", await authed());
  assert.deepEqual(await short.json(), { users: [] });
  assert.equal((await call(env, `/api/users/search?q=${"a".repeat(41)}`, await authed())).status, 400);
});

test("blocked private chats cannot request or share live locations", async () => {
  const db = fakeDb([userRule,
    { match: /FROM conversation_members WHERE conversation_id = \? AND user_id = \?/, first: () => ({ ok: 1 }) },
    { match: /FROM conversations c JOIN conversation_members m.*user_blocks/, first: () => ({ ok: 1 }) }
  ]);
  const { env } = makeEnv(db);
  const id = "11111111-1111-4111-8111-111111111111";
  const response = await call(env, `/api/conversations/${id}/locations`, await authed({ method: "POST", body: JSON.stringify({ latitude: -6.1, longitude: 39.2 }) }));
  assert.equal(response.status, 403);
  assert.equal((await response.json() as { error: string }).error, "Location sharing is unavailable because one of you has blocked the other.");
});
test("location sharing requires explicit per-recipient approval and can be stopped", async () => {
  const recipient = "22222222-2222-4222-8222-222222222222";
  const db = fakeDb([
    userRule,
    { match: /FROM conversation_members WHERE conversation_id = \? AND user_id = \?/, first: () => ({ ok: 1 }) },
    { match: /SELECT user_id FROM conversation_members WHERE conversation_id = \? AND user_id != \?/, all: () => [{ user_id: recipient }] },
    { match: /SELECT COUNT\(\*\) AS total FROM location_share_consents/, first: () => ({ total: 1 }) },
    { match: /SELECT s.owner_id, u.display_name/, all: () => [{ owner_id: owl.id, display_name: "Owl", latitude: -6.1, longitude: 39.2, accuracy: 10, expires_at: "2099-01-01T00:00:00.000Z", updated_at: "2026-01-01T00:00:00.000Z" }] }
  ]);
  const { env } = makeEnv(db);
  const id = "33333333-3333-4333-8333-333333333333";
  const request = await call(env, `/api/conversations/${id}/locations/requests`, await authed({ method: "POST", body: "{}" }));
  assert.equal(request.status, 200);
  assert.deepEqual(await request.json(), { requested: 1 });
  const share = await call(env, `/api/conversations/${id}/locations`, await authed({ method: "POST", body: JSON.stringify({ latitude: -6.1, longitude: 39.2, accuracy: 10, durationMinutes: 60 }) }));
  assert.equal(share.status, 200);
  assert.equal((await share.json() as { shared: boolean }).shared, true);
  const stop = await call(env, `/api/conversations/${id}/locations`, await authed({ method: "DELETE" }));
  assert.deepEqual(await stop.json(), { stopped: true });
});

test("reading a conversation records a read receipt for the authenticated member", async () => {
  const conversationId = "66666666-6666-4666-8666-666666666666";
  const db = fakeDb([
    userRule,
    { match: /SELECT 1 AS ok FROM conversation_members WHERE conversation_id = \? AND user_id = \?/, first: () => ({ ok: 1 }) }
  ]);
  const { env } = makeEnv(db);
  const response = await call(env, `/api/conversations/${conversationId}/read`, await authed({ method: "POST", body: "{}" }));
  assert.equal(response.status, 200);
  assert.equal((await response.json() as {read:boolean}).read, true);
  assert.ok(db.writes.some(write => write.sql.includes("conversation_read_receipts") && write.args[1] === owl.id));
});

test("a member can revoke their own conversation read receipt", async () => {
  const conversationId = "66666666-6666-4666-8666-666666666666";
  const db = fakeDb([
    userRule,
    { match: /SELECT 1 AS ok FROM conversation_members WHERE conversation_id = \? AND user_id = \?/, first: () => ({ ok: 1 }) }
  ]);
  const { env } = makeEnv(db);
  const response = await call(env, `/api/conversations/${conversationId}/read`, await authed({ method: "DELETE" }));
  assert.equal(response.status, 200);
  assert.deepEqual(await response.json(), { read: false });
  assert.ok(db.writes.some(write => write.sql.includes("DELETE FROM conversation_read_receipts") && write.args[1] === owl.id));
});

test("reading a conversation is denied to non-members", async () => {
  const db = fakeDb([userRule, { match: /SELECT 1 AS ok FROM conversation_members WHERE conversation_id = \? AND user_id = \?/, first: () => null }]);
  const { env } = makeEnv(db);
  const response = await call(env, "/api/conversations/66666666-6666-4666-8666-666666666666/read", await authed({ method: "POST", body: "{}" }));
  assert.equal(response.status, 404);
  assert.equal(db.writes.length, 0);
});

test("group reports are stored server-side only for authenticated group members", async () => {
  const conversationId = "55555555-5555-4555-8555-555555555555";
  const db = fakeDb([
    userRule,
    { match: /SELECT role FROM conversation_members WHERE conversation_id = \? AND user_id = \?/, first: () => ({ role: "member" }) },
    { match: /SELECT is_group FROM conversations WHERE id = \?/, first: () => ({ is_group: 1 }) }
  ]);
  const { env } = makeEnv(db);
  const response = await call(env, `/api/conversations/${conversationId}/report`, await authed({ method: "POST", body: JSON.stringify({ reason: "This group is sending spam." }) }));
  assert.equal(response.status, 201);
  assert.deepEqual(await response.json(), { reported: true });
  assert.ok(db.writes.some(write => write.sql.includes("INSERT INTO group_reports") && write.args[2] === owl.id));
});

test("group reports reject non-members and short reasons", async () => {
  const conversationId = "55555555-5555-4555-8555-555555555555";
  const denied = makeEnv(fakeDb([userRule, { match: /SELECT role FROM conversation_members/, first: () => null }]));
  assert.equal((await call(denied.env, `/api/conversations/${conversationId}/report`, await authed({ method: "POST", body: JSON.stringify({ reason: "spam" }) }))).status, 404);
  const invalid = makeEnv(fakeDb([userRule, { match: /SELECT role FROM conversation_members/, first: () => ({ role: "member" }) }, { match: /SELECT is_group FROM conversations/, first: () => ({ is_group: 1 }) }]));
  assert.equal((await call(invalid.env, `/api/conversations/${conversationId}/report`, await authed({ method: "POST", body: JSON.stringify({ reason: "bad" }) }))).status, 400);
});

test("group owners create pending invitations instead of adding members immediately", async () => {
  const conversationId = "77777777-7777-4777-8777-777777777777";
  const invited = { id: "88888888-8888-4888-8888-888888888888" };
  const db = fakeDb([
    userRule,
    { match: /SELECT role FROM conversation_members WHERE conversation_id = \? AND user_id = \?/, first: () => ({ role: "owner" }) },
    { match: /SELECT is_group,participant_limit,title FROM conversations WHERE id = \?/, first: () => ({ is_group: 1, participant_limit: 50, title: "Friends" }) },
    { match: /SELECT id, username, public_username, display_name, password_hash, password_salt, bio, created_at FROM users WHERE public_username = \?/, first: () => invited },
    { match: /SELECT 1 AS ok FROM conversation_members WHERE conversation_id = \? AND user_id = \?/, first: () => null }
  ]);
  const { env } = makeEnv(db);
  const response = await call(env, `/api/conversations/${conversationId}/members`, await authed({ method: "POST", body: JSON.stringify({ username: "friend_1" }) }));
  assert.equal(response.status, 201);
  assert.deepEqual(await response.json(), { invited: true });
  assert.ok(db.writes.some(write => write.sql.includes("INSERT INTO group_invites")));
  assert.equal(db.writes.some(write => write.sql.includes("INSERT OR IGNORE INTO conversation_members")), false);
});

test("group creation validates and stores the participant limit", async () => {
  const invalidDb = fakeDb([userRule]);
  const invalid = makeEnv(invalidDb);
  assert.equal((await call(invalid.env, "/api/conversations", await authed({ method: "POST", body: JSON.stringify({ title: "Too small", isGroup: true, maxParticipants: 1 }) }))).status, 400);
  assert.equal((await call(invalid.env, "/api/conversations", await authed({ method: "POST", body: JSON.stringify({ title: "Too large", isGroup: true, maxParticipants: 251 }) }))).status, 400);
  assert.equal(invalidDb.writes.length, 0);
  const validDb = fakeDb([userRule]);
  const valid = makeEnv(validDb);
  const response = await call(valid.env, "/api/conversations", await authed({ method: "POST", body: JSON.stringify({ title: "Limited group", isGroup: true, maxParticipants: 250 }) }));
  assert.equal(response.status, 201);
  assert.ok(validDb.writes.some(write => write.sql.includes("participant_limit") && write.args[5] === 250));
});

test("group owners cannot invite beyond the configured participant limit", async () => {
  const conversationId = "99999999-9999-4999-8999-999999999999";
  const invited = { id: "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa" };
  const db = fakeDb([
    userRule,
    { match: /SELECT role FROM conversation_members WHERE conversation_id = \? AND user_id = \?/, first: () => ({ role: "owner" }) },
    { match: /SELECT is_group,participant_limit,title FROM conversations WHERE id = \?/, first: () => ({ is_group: 1, participant_limit: 2, title: "Friends" }) },
    { match: /SELECT id, username, public_username, display_name, password_hash, password_salt, bio, created_at FROM users WHERE public_username = \?/, first: () => invited },
    { match: /SELECT 1 AS ok FROM conversation_members WHERE conversation_id = \? AND user_id = \?/, first: () => null },
    { match: /SELECT 1 AS ok FROM group_invites WHERE conversation_id=\? AND invitee_id=\? AND status='pending'/, first: () => null },
    { match: /SELECT \(SELECT COUNT\(\*\) FROM conversation_members/, first: () => ({ members: 249, pending: 1 }) }
  ]);
  const { env } = makeEnv(db);
  const response = await call(env, `/api/conversations/${conversationId}/members`, await authed({ method: "POST", body: JSON.stringify({ username: "friend_1" }) }));
  assert.equal(response.status, 409);
  assert.equal(db.writes.some(write => write.sql.includes("INSERT INTO group_invites")), false);
});

test("invitees can accept a pending group invitation", async () => {
  const conversationId = "77777777-7777-4777-8777-777777777777";
  const db = fakeDb([userRule, { match: /SELECT id FROM group_invites WHERE conversation_id=\? AND invitee_id=\? AND status='pending'/, first: () => ({ id: "invite-id" }) }]);
  const { env } = makeEnv(db);
  const response = await call(env, `/api/conversations/${conversationId}/invites/accept`, await authed({ method: "POST", body: "{}" }));
  assert.equal(response.status, 200);
  assert.deepEqual(await response.json(), { accepted: true });
  assert.ok(db.writes.some(write => write.sql.includes("INSERT OR IGNORE INTO conversation_members")));
  assert.ok(db.writes.some(write => write.sql.includes("UPDATE group_invites SET status='accepted'")));
});

test("invitees can list only their own pending group invitations", async () => {
  const db = fakeDb([userRule, { match: /FROM group_invites gi JOIN conversations/, all: () => [{ id: "invite-id", conversation_id: "77777777-7777-4777-8777-777777777777", title: "Friends", inviter_name: "Owl" }] }]);
  const { env } = makeEnv(db);
  const response = await call(env, "/api/group-invites", await authed());
  assert.equal(response.status, 200);
  assert.equal((await response.json() as {invites:Array<{title:string}>}).invites[0].title, "Friends");
});

test("private channel invitations are restricted to channel owners and target valid public usernames", async () => {
  const channelId = "33333333-3333-4333-8333-333333333333";
  const invited = { id: "44444444-4444-4444-8444-444444444444" };
  const db = fakeDb([
    userRule,
    { match: /SELECT id, owner_id, title, username, description, is_public FROM channels/, first: () => ({ id: channelId, owner_id: owl.id, title: "Private", username: "private_room", description: "", is_public: 0 }) },
    { match: /SELECT role FROM channel_subscribers/, first: () => ({ role: "owner" }) },
    { match: /SELECT id FROM users WHERE public_username/, first: () => invited },
    { match: /SELECT 1 AS ok FROM channel_subscribers/, first: () => null }
  ]);
  const { env } = makeEnv(db);
  const response = await call(env, `/api/channels/${channelId}/invites`, await authed({ method: "POST", body: JSON.stringify({ username: "friend_1" }) }));
  assert.equal(response.status, 201);
  assert.deepEqual(await response.json(), { invited: true });
  assert.ok(db.writes.some(write => write.sql.includes("INSERT INTO channel_invites")));
});

test("private channel subscriptions require and consume an invitation", async () => {
  const channelId = "33333333-3333-4333-8333-333333333333";
  const db = fakeDb([
    userRule,
    { match: /SELECT id, owner_id, title, username, description, is_public FROM channels/, first: () => ({ id: channelId, owner_id: "owner", title: "Private", username: "private_room", description: "", is_public: 0 }) },
    { match: /SELECT role FROM channel_subscribers/, first: () => null },
    { match: /SELECT 1 AS ok FROM channel_invites/, first: () => ({ ok: 1 }) }
  ]);
  const { env } = makeEnv(db);
  const response = await call(env, `/api/channels/${channelId}/subscribe`, await authed({ method: "POST", body: "{}" }));
  assert.equal(response.status, 200);
  assert.deepEqual(await response.json(), { subscribed: true });
  assert.ok(db.writes.some(write => write.sql.includes("INSERT OR IGNORE INTO channel_subscribers")));
  assert.ok(db.writes.some(write => write.sql.includes("DELETE FROM channel_invites")));
});

test("private channel subscription is denied without an invitation", async () => {
  const channelId = "33333333-3333-4333-8333-333333333333";
  const db = fakeDb([
    userRule,
    { match: /SELECT id, owner_id, title, username, description, is_public FROM channels/, first: () => ({ id: channelId, owner_id: "owner", title: "Private", username: "private_room", description: "", is_public: 0 }) },
    { match: /SELECT role FROM channel_subscribers/, first: () => null },
    { match: /SELECT 1 AS ok FROM channel_invites/, first: () => null }
  ]);
  const { env } = makeEnv(db);
  const response = await call(env, `/api/channels/${channelId}/subscribe`, await authed({ method: "POST", body: "{}" }));
  assert.equal(response.status, 403);
});

test("cloud messages accept bounded supported attachments and reject invalid data URLs", async () => {
  const db = fakeDb([userRule, { match: /FROM conversation_members WHERE conversation_id = \? AND user_id = \?/, first: () => ({ ok: 1 }) }]);
  const { env } = makeEnv(db);
  const id = "33333333-3333-4333-8333-333333333333";
  const good = await call(env, `/api/conversations/${id}/messages`, await authed({ method: "POST", body: JSON.stringify({ text: "Here", attachmentName: "note.txt", attachmentDataUrl: "data:text/plain;base64,SGVsbG8=" }) }));
  assert.equal(good.status, 201);
  const bad = await call(env, `/api/conversations/${id}/messages`, await authed({ method: "POST", body: JSON.stringify({ text: "", attachmentName: "bad.exe", attachmentDataUrl: "data:application/x-msdownload;base64,SGVsbG8=" }) }));
  assert.equal(bad.status, 400);
});

test("authenticated unknown API routes are 404 and other paths fall through to the static assets", async () => {
  const { env } = makeEnv(fakeDb([userRule]));
  assert.equal((await call(env, "/api/not-a-route", await authed())).status, 404);
  const page = await call(env, "/some/spa/route");
  assert.equal(page.status, 200);
  assert.match(await page.text(), /spa/);
});

test("leaving a conversation evicts the leaver's live sockets and keeps the others", async () => {
  const db = fakeDb([userRule, { match: /SELECT role FROM conversation_members/, first: () => ({ role: "member" }) }, { match: /SELECT user_id FROM conversation_members/, first: () => ({ user_id: "someone-else" }) }]);
  const harness = makeEnv(db);
  const id = "22222222-2222-4222-8222-222222222222";
  const response = await call(harness.env, `/api/conversations/${id}`, await authed({ method: "DELETE" }));
  assert.equal(response.status, 200);
  const evict = harness.calls.find((c) => c.url === "https://chat-room/evict");
  assert.ok(evict, "the chat room must be told to evict the leaver");
  assert.deepEqual(JSON.parse(evict.body as string), { userId: owl.id });
});

test("a failure to evict never turns a successful leave into an error", async () => {
  const db = fakeDb([userRule, { match: /SELECT role FROM conversation_members/, first: () => ({ role: "member" }) }, { match: /SELECT user_id FROM conversation_members/, first: () => ({ user_id: "x" }) }]);
  const { env } = makeEnv(db, { CHAT_ROOMS: { idFromName: (n: string) => n, get: () => ({ fetch: async () => { throw new Error("room unavailable"); } }) } });
  const originalWarn = console.warn; console.warn = () => {};
  try { assert.equal((await call(env, "/api/conversations/22222222-2222-4222-8222-222222222222", await authed({ method: "DELETE" }))).status, 200); }
  finally { console.warn = originalWarn; }
});

test("ChatRoom closes only the named user's sockets on /evict and still broadcasts to everyone", async () => {
  const sockets = [{ tag: "u1", log: [] as string[] }, { tag: "u2", log: [] as string[] }, { tag: "u1", log: [] as string[] }].map((s) => ({ ...s, send(m: string) { s.log.push("send:" + m); }, close(code: number) { s.log.push("close:" + code); } }));
  const room = new ChatRoom({ acceptWebSocket() {}, getWebSockets: (tag?: string) => sockets.filter((s) => !tag || s.tag === tag) as never });
  const evicted = await room.fetch(new Request("https://chat-room/evict", { method: "POST", body: JSON.stringify({ userId: "u1" }) }));
  assert.deepEqual(await evicted.json(), { evicted: 2, open: 3 });
  assert.deepEqual(sockets.map((s) => s.log), [["close:4403"], [], ["close:4403"]]);
  const chatPayload = JSON.stringify({ id: "message-1", senderId: "u2", text: "hi" });
  await room.fetch(new Request("https://chat-room/broadcast", { method: "POST", body: chatPayload }));
  assert.ok(sockets.every((s) => s.log.includes("send:" + chatPayload)), "broadcast reaches every open socket");
  assert.equal((await room.fetch(new Request("https://chat-room/evict", { method: "POST", body: "{}" }))).status, 400);
});

test("a live-socket request that did not come through the authenticated Worker route is refused", async () => {
  const room = new ChatRoom({ acceptWebSocket() {}, getWebSockets: () => [] });
  const response = await room.fetch(new Request("https://chat-room/api/conversations/x/live", { headers: { upgrade: "websocket" } }));
  assert.equal(response.status, 401);
});

test("Permissions-Policy lets this origin (and only this origin) use the microphone and camera for calls", async () => {
  const response = await call(makeEnv(fakeDb()).env, "/api/health");
  assert.equal(response.headers.get("permissions-policy"), "camera=(self), microphone=(self), payment=()");
  const headersFile = (await import("node:fs")).readFileSync(new URL("../public/_headers", import.meta.url), "utf8");
  assert.match(headersFile, /Permissions-Policy: camera=\(self\), microphone=\(self\), payment=\(\)/);
});


test("message edit is restricted to the sender and broadcasts the update", async () => {
  const message = { id:"22222222-2222-4222-8222-222222222222", sender_id:owl.id, text:"old text", deleted_at:null };
  const db = fakeDb([
    userRule,
    { match:/FROM conversation_members WHERE conversation_id=\? AND user_id=\?/, first:()=>({ok:1}) },
    { match:/SELECT id,sender_id,text,deleted_at(?:,NULL AS attachment_id)? FROM messages/, first:()=>message },
    { match:/UPDATE messages SET text=\?,edited_at=\?/, run:()=>{} },
    { match:/UPDATE conversations SET last_message=\?,updated_at=\?/, run:()=>{} }
  ]);
  const {env,broadcasts}=makeEnv(db) as ReturnType<typeof makeEnv>;
  const response=await call(env,"/api/conversations/33333333-3333-4333-8333-333333333333/messages/22222222-2222-4222-8222-222222222222",{...(await authed()),method:"PATCH",body:JSON.stringify({text:"new text"})});
  assert.equal(response.status,200);
  assert.equal((await response.json() as {message:{text:string}}).message.text,"new text");
  assert.ok(db.writes.some(w=>w.sql.includes("UPDATE messages SET text=")));
});

test("message reactions accept only supported emoji and are scoped to membership", async () => {
  const message = { id:"22222222-2222-4222-8222-222222222222", sender_id:"another-user", text:"hello", deleted_at:null };
  const db=fakeDb([
    userRule,
    {match:/FROM conversation_members WHERE conversation_id=\? AND user_id=\?/,first:()=>({ok:1})},
    {match:/SELECT id,sender_id,text,deleted_at(?:,NULL AS attachment_id)? FROM messages/,first:()=>message},
    {match:/SELECT emoji,COUNT\(\*\) AS count FROM message_reactions/,all:()=>[{emoji:"👍",count:1}]},
    {match:/INSERT INTO message_reactions/,run:()=>{}}
  ]);
  const {env}=makeEnv(db);
  const url="/api/conversations/33333333-3333-4333-8333-333333333333/messages/22222222-2222-4222-8222-222222222222/reactions";
  const ok=await call(env,url,{...(await authed()),method:"POST",body:JSON.stringify({emoji:"👍"})});
  assert.equal(ok.status,200);
  assert.deepEqual((await ok.json() as {reactions:Array<{emoji:string;count:number}>}).reactions,[{emoji:"👍",count:1}]);
  const invalid=await call(env,url,{...(await authed()),method:"POST",body:JSON.stringify({emoji:"not-an-emoji"})});
  assert.equal(invalid.status,400);
});

test("message pinning requires conversation membership", async () => {
  const db=fakeDb([
    userRule,
    {match:/FROM conversation_members WHERE conversation_id=\? AND user_id=\?/,first:()=>null}
  ]);
  const {env}=makeEnv(db);
  const response=await call(env,"/api/conversations/33333333-3333-4333-8333-333333333333/messages/22222222-2222-4222-8222-222222222222/pin",{...(await authed()),method:"POST",body:"{}"});
  assert.equal(response.status,404);
  assert.equal(db.writes.length,0);
});


test("message replies are saved with a same-conversation quoted snapshot", async () => {
  const conversationId = "22222222-2222-4222-8222-222222222222";
  const targetId = "33333333-3333-4333-8333-333333333333";
  const db = fakeDb([
    userRule,
    { match: /SELECT 1 AS ok FROM conversation_members WHERE conversation_id = \? AND user_id = \?/, first: () => ({ ok: 1 }) },
    { match: /SELECT id, .*sender_id AS senderId FROM messages/, first: () => ({ id: targetId, text: "Original message", senderId: "other-user" }) },
    { match: /INSERT INTO messages .*reply_to_message_id/, run: () => {} },
    { match: /UPDATE conversations SET last_message = \?/, run: () => {} }
  ]);
  const { env } = makeEnv(db);
  const response = await call(env, `/api/conversations/${conversationId}/messages`, await authed({ method: "POST", body: JSON.stringify({ text: "My reply", replyToMessageId: targetId }) }));
  assert.equal(response.status, 201);
  const data = await response.json() as { message: { replyToMessageId: string; replyToText: string; replyToSenderId: string } };
  assert.equal(data.message.replyToMessageId, targetId);
  assert.equal(data.message.replyToText, "Original message");
  assert.equal(data.message.replyToSenderId, "other-user");
  const insert = db.writes.find(write => /INSERT INTO messages/.test(write.sql));
  assert.ok(insert);
  assert.equal(insert.args[7], targetId);
  assert.equal(insert.args[8], "Original message");
});

test("message replies reject targets outside the conversation or already deleted", async () => {
  const conversationId = "22222222-2222-4222-8222-222222222222";
  const db = fakeDb([
    userRule,
    { match: /SELECT 1 AS ok FROM conversation_members WHERE conversation_id = \? AND user_id = \?/, first: () => ({ ok: 1 }) },
    { match: /SELECT id, .*sender_id AS senderId FROM messages/, first: () => null }
  ]);
  const { env } = makeEnv(db);
  const response = await call(env, `/api/conversations/${conversationId}/messages`, await authed({ method: "POST", body: JSON.stringify({ text: "My reply", replyToMessageId: "33333333-3333-4333-8333-333333333333" }) }));
  assert.equal(response.status, 404);
  assert.equal(db.writes.length, 0);
});


test("deleting a message redacts quoted reply snapshots", async () => {
  const messageId = "22222222-2222-4222-8222-222222222222";
  const conversationId = "33333333-3333-4333-8333-333333333333";
  const db = fakeDb([
    userRule,
    { match: /FROM conversation_members WHERE conversation_id=\? AND user_id=\?/, first: () => ({ ok: 1 }) },
    { match: /SELECT id,sender_id,text,deleted_at(?:,NULL AS attachment_id)? FROM messages/, first: () => ({ id: messageId, sender_id: owl.id, text: "secret quoted text", deleted_at: null }) }
  ]);
  const { env } = makeEnv(db);
  const response = await call(env, "/api/conversations/" + conversationId + "/messages/" + messageId, await authed({ method: "DELETE" }));
  assert.equal(response.status, 200);
  assert.ok(db.writes.some(write => /UPDATE messages SET reply_to_text=/.test(write.sql) && write.args[0] === messageId));
});


test("nativebeta Orion streams APKs split across Workers KV values", async () => {
  const first = "chunk-one";
  const second = "chunk-two";
  const nativeManifest = JSON.stringify({
    versionCode: 130,
    versionName: "2.0.130",
    sha256: "b".repeat(64),
    apkStorage: "kv-chunks",
    apkKeyPrefix: "nativebeta-release-130",
    chunkCount: 2,
    chunkSizeBytes: first.length,
    sizeBytes: first.length + second.length
  });
  const kv = {
    get: async (key: string, type: "stream" | "text") => {
      if (type === "text") return key === "nativebeta-latest.json" ? nativeManifest : null;
      if (key === "nativebeta-release-130-part-0000") return new Response(first).body;
      if (key === "nativebeta-release-130-part-0001") return new Response(second).body;
      return null;
    }
  };
  const { env } = makeEnv(fakeDb(), { APP_UPDATES_KV: kv });
  const manifest = await call(env, "/api/nativebeta/app-update");
  assert.equal(manifest.status, 200);
  assert.deepEqual(await manifest.json(), JSON.parse(nativeManifest));
  const apk = await call(env, "/api/nativebeta/app-update/apk");
  assert.equal(apk.status, 200);
  assert.equal(apk.headers.get("content-length"), String(first.length + second.length));
  assert.equal(await apk.text(), first + second);
});

test("nativebeta Orion rejects invalid chunk manifests", async () => {
  const nativeManifest = JSON.stringify({
    versionCode: 131,
    versionName: "2.0.131",
    sha256: "c".repeat(64),
    apkStorage: "kv-chunks",
    apkKeyPrefix: "../unsafe",
    chunkCount: 2,
    chunkSizeBytes: 20 * 1024 * 1024,
    sizeBytes: 20 * 1024 * 1024
  });
  const kv = { get: async (key: string, type: "stream" | "text") =>
    type === "text" && (key === "nativebeta-latest.json" || key === "latest.json") ? nativeManifest : null };
  const { env } = makeEnv(fakeDb(), { APP_UPDATES_KV: kv });
  assert.equal((await call(env, "/api/nativebeta/app-update")).status, 503);
  assert.equal((await call(env, "/api/app-update")).status, 503);
});

test("nativebeta Orion rejects missing or unsafe APK sizes", async () => {
  for (const size of [undefined, 0, -1, 1024 * 1024 * 1024 + 1, Number.MAX_SAFE_INTEGER + 1]) {
    const manifestValue: Record<string, unknown> = {
      versionCode: 132,
      versionName: "2.0.132",
      sha256: "d".repeat(64)
    };
    if (size !== undefined) manifestValue.sizeBytes = size;
    const nativeManifest = JSON.stringify(manifestValue);
    const kv = {
      get: async (key: string, type: "stream" | "text") =>
        type === "text" && key === "nativebeta-latest.json" ? nativeManifest : null
    };
    const { env } = makeEnv(fakeDb(), { APP_UPDATES_KV: kv });
    assert.equal((await call(env, "/api/nativebeta/app-update")).status, 503);
  }
});

test("NativeBeta release is bridged to the legacy Capacitor updater for the first in-app migration", async () => {
  const apkPayload = "nativebeta-apk";
  const manifestText = JSON.stringify({
    versionCode: 1316,
    versionName: "2.0.316",
    sha256: "a".repeat(64),
    sizeBytes: apkPayload.length,
    apkStorage: "kv-chunks",
    apkKeyPrefix: "nativebeta-release-1316",
    chunkCount: 1,
    chunkSizeBytes: apkPayload.length,
    releaseNotes: "NativeBeta 2.0 migration"
  });
  const kv = {
    get: async (key: string, type: "stream" | "text") => {
      if (type === "text") return key === "nativebeta-latest.json" || key === "latest.json" ? manifestText : null;
      return key === "nativebeta-release-1316-part-0000" ? new Response(apkPayload).body : null;
    }
  };
  const { env } = makeEnv(fakeDb(), { APP_UPDATES_KV: kv });

  const nativeManifest = await call(env, "/api/nativebeta/app-update");
  const legacyManifest = await call(env, "/api/app-update");
  assert.equal(nativeManifest.status, 200);
  assert.equal(legacyManifest.status, 200);
  assert.deepEqual(await nativeManifest.json(), JSON.parse(manifestText));
  assert.deepEqual(await legacyManifest.json(), JSON.parse(manifestText));

  const nativeApk = await call(env, "/api/nativebeta/app-update/apk");
  const legacyApk = await call(env, "/api/app-update/apk");
  assert.equal(nativeApk.status, 200);
  assert.equal(legacyApk.status, 200);
  assert.equal(nativeApk.headers.get("content-length"), String(apkPayload.length));
  assert.equal(legacyApk.headers.get("content-length"), String(apkPayload.length));
  assert.equal(await nativeApk.text(), apkPayload);
  assert.equal(await legacyApk.text(), apkPayload);
});

test("NativeBeta Orion APK HEAD reports the exact manifest size without streaming the APK body", async () => {
  const payload = "nativebeta-head-check";
  const manifest = JSON.stringify({
    versionCode: 140,
    versionName: "2.0.140",
    sha256: "e".repeat(64),
    sizeBytes: payload.length,
    apkStorage: "kv-chunks",
    apkKeyPrefix: "nativebeta-release-140",
    chunkCount: 1,
    chunkSizeBytes: payload.length
  });
  let chunkReads = 0;
  const kv = {
    get: async (key: string, type: "stream" | "text") => {
      if (type === "text") return key === "nativebeta-latest.json" ? manifest : null;
      if (key === "nativebeta-release-140-part-0000") {
        chunkReads += 1;
        return new Response(payload).body;
      }
      return null;
    }
  };
  const { env } = makeEnv(fakeDb(), { APP_UPDATES_KV: kv });
  const response = await call(env, "/api/nativebeta/app-update/apk", { method: "HEAD" });
  assert.equal(response.status, 200);
  assert.equal(response.headers.get("content-length"), String(payload.length));
  assert.equal(response.body, null);
  assert.equal(chunkReads, 0);
});

test("NativeBeta Orion fails a streamed APK download when a published KV chunk is missing", async () => {
  const first = "first-chunk";
  const manifest = JSON.stringify({
    versionCode: 141,
    versionName: "2.0.141",
    sha256: "f".repeat(64),
    sizeBytes: first.length + 5,
    apkStorage: "kv-chunks",
    apkKeyPrefix: "nativebeta-release-141",
    chunkCount: 2,
    chunkSizeBytes: first.length
  });
  const kv = {
    get: async (key: string, type: "stream" | "text") => {
      if (type === "text") return key === "nativebeta-latest.json" ? manifest : null;
      if (key === "nativebeta-release-141-part-0000") return new Response(first).body;
      return null;
    }
  };
  const { env } = makeEnv(fakeDb(), { APP_UPDATES_KV: kv });
  const response = await call(env, "/api/nativebeta/app-update/apk");
  assert.equal(response.status, 200);
  await assert.rejects(async () => await response.arrayBuffer(), /chunk is missing/i);
});


test("foreground presence heartbeat refreshes only the authenticated user's last-seen timestamp", async () => {
  const db = fakeDb([
    userRule,
    { match: /UPDATE users SET last_seen_at = \? WHERE id = \?/, run: () => {} }
  ]);
  const { env } = makeEnv(db);
  const response = await call(env, "/api/presence/heartbeat", await authed({ method: "POST", body: "{}" }));
  assert.equal(response.status, 200);
  const data = await response.json() as { ok: boolean; lastSeenAt: string };
  assert.equal(data.ok, true);
  assert.ok(Date.parse(data.lastSeenAt));
  const write = db.writes.find(item => item.sql.includes("UPDATE users SET last_seen_at"));
  assert.ok(write);
  assert.equal(write.args[1], owl.id);
});

test("private conversation presence returns the peer's selected status only to a member", async () => {
  const conversationId = "33333333-3333-4333-8333-333333333333";
  const lastSeenAt = new Date().toISOString();
  const db = fakeDb([
    userRule,
    { match: /SELECT 1 AS ok FROM conversation_members WHERE conversation_id = \? AND user_id = \?/, first: () => ({ ok: 1 }) },
    { match: /SELECT u\.last_seen_at AS lastSeenAt, u\.last_seen_visibility AS visibility, u\.status AS status/, first: () => ({ lastSeenAt, visibility: "everyone", status: "Busy" }) }
  ]);
  const { env } = makeEnv(db);
  const response = await call(env, "/api/conversations/" + conversationId + "/presence", await authed());
  assert.equal(response.status, 200);
  const data = await response.json() as { visible: boolean; online: boolean; status: string; lastSeenAt: string };
  assert.equal(data.visible, true);
  assert.equal(data.online, true);
  assert.equal(data.status, "Busy");
  assert.equal(data.lastSeenAt, lastSeenAt);
});

test("private conversation presence does not reveal another conversation's peer to a non-member", async () => {
  const conversationId = "44444444-4444-4444-8444-444444444444";
  let peerLookupCalled = false;
  const db = fakeDb([
    userRule,
    { match: /SELECT 1 AS ok FROM conversation_members WHERE conversation_id = \? AND user_id = \?/, first: () => null },
    { match: /SELECT u\.last_seen_at AS lastSeenAt/, first: () => { peerLookupCalled = true; return null; } }
  ]);
  const { env } = makeEnv(db);
  const response = await call(env, "/api/conversations/" + conversationId + "/presence", await authed());
  assert.equal(response.status, 404);
  assert.equal(peerLookupCalled, false);
});


test("legacy Orion APK HEAD reports manifest size without opening KV chunks", async () => {
  const payload = "legacy-head-check";
  const manifest = JSON.stringify({
    versionCode: 141,
    versionName: "2.0.141",
    sha256: "d".repeat(64),
    sizeBytes: payload.length,
    apkStorage: "kv-chunks",
    apkKeyPrefix: "nativebeta-release-141",
    chunkCount: 1,
    chunkSizeBytes: payload.length
  });
  let chunkReads = 0;
  const kv = {
    get: async (key: string, type: "stream" | "text") => {
      if (type === "text") return key === "latest.json" ? manifest : null;
      if (key === "nativebeta-release-141-part-0000") {
        chunkReads += 1;
        return new Response(payload).body;
      }
      return null;
    }
  };
  const { env } = makeEnv(fakeDb(), { APP_UPDATES_KV: kv });
  const response = await call(env, "/api/app-update/apk", { method: "HEAD" });
  assert.equal(response.status, 200);
  assert.equal(response.headers.get("content-length"), String(payload.length));
  assert.equal(response.body, null);
  assert.equal(chunkReads, 0);
});


test("NativeBeta Orion APK HEAD uses R2 metadata without opening the APK body", async () => {
  let bodyRead = false;
  const bucket = {
    head: async (key: string) => key === "nativebeta-latest.apk" ? { size: 1234 } : null,
    get: async (_key: string) => {
      bodyRead = true;
      return { body: new Response("apk").body!, text: async () => "apk" };
    }
  };
  const { env } = makeEnv(fakeDb(), { APP_UPDATES: bucket });
  const response = await call(env, "/api/nativebeta/app-update/apk", { method: "HEAD" });
  assert.equal(response.status, 200);
  assert.equal(response.headers.get("content-length"), "1234");
  assert.equal(response.body, null);
  assert.equal(bodyRead, false);
});

function chunkedFixture(chunks: Record<string, string | undefined>, overrides: Record<string, unknown> = {}) {
  const manifest = JSON.stringify({
    versionCode: 140, versionName: "2.0.140", sha256: "d".repeat(64),
    apkStorage: "kv-chunks", apkKeyPrefix: "nativebeta-release-140",
    chunkCount: 2, chunkSizeBytes: 5, sizeBytes: 8, ...overrides
  });
  const kv = {
    get: async (key: string, type: "stream" | "text") => {
      if (type === "text") return key === "nativebeta-latest.json" ? manifest : null;
      const value = chunks[key];
      return value === undefined ? null : new Response(value).body;
    }
  };
  return makeEnv(fakeDb(), { APP_UPDATES_KV: kv }).env;
}

test("nativebeta Orion errors instead of serving an APK shorter than the manifest size", async () => {
  const env = chunkedFixture({ "nativebeta-release-140-part-0000": "12345", "nativebeta-release-140-part-0001": "67" });
  const apk = await call(env, "/api/nativebeta/app-update/apk");
  await assert.rejects(() => apk.arrayBuffer());
});

test("nativebeta Orion errors instead of serving an APK longer than the manifest size", async () => {
  const env = chunkedFixture({ "nativebeta-release-140-part-0000": "12345", "nativebeta-release-140-part-0001": "678901" });
  const apk = await call(env, "/api/nativebeta/app-update/apk");
  await assert.rejects(() => apk.arrayBuffer());
});

test("nativebeta Orion errors when a published chunk is missing", async () => {
  const env = chunkedFixture({ "nativebeta-release-140-part-0000": "12345" });
  const apk = await call(env, "/api/nativebeta/app-update/apk");
  await assert.rejects(() => apk.arrayBuffer());
});

test("nativebeta Orion serves exact bytes and answers HEAD without a body", async () => {
  const env = chunkedFixture({ "nativebeta-release-140-part-0000": "12345", "nativebeta-release-140-part-0001": "678" });
  const get = await call(env, "/api/nativebeta/app-update/apk");
  assert.equal(await get.text(), "12345678");
  const head = await call(env, "/api/nativebeta/app-update/apk", { method: "HEAD" });
  assert.equal(head.status, 200);
  assert.equal(head.headers.get("content-length"), "8");
  assert.equal(head.headers.get("cache-control"), "no-store");
  assert.equal((await call(env, "/api/nativebeta/app-update", { method: "HEAD" })).status, 200);
});

test("nativebeta Orion rejects a chunkCount that disagrees with the size", async () => {
  const env = chunkedFixture({}, { chunkCount: 3 });
  assert.equal((await call(env, "/api/nativebeta/app-update")).status, 503);
});

test("legacy bridge feed strips a UTF-8 byte-order mark from latest.json", async () => {
  const manifest = "﻿" + JSON.stringify({ versionCode: 150, versionName: "2.0.150", sha256: "e".repeat(64) });
  const kv = { get: async (key: string, type: "stream" | "text") => type === "text" && key === "latest.json" ? manifest : null };
  const env = makeEnv(fakeDb(), { APP_UPDATES_KV: kv }).env;
  const response = await call(env, "/api/app-update");
  assert.equal(response.status, 200);
  assert.equal((await response.json() as { versionCode: number }).versionCode, 150);
});
