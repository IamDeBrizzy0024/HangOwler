import test from "node:test";
import assert from "node:assert/strict";
import { SESSION_LIFETIME_SECONDS, firebaseTokenIsForProject, fromBase64Url, passwordHash, safeEqual, signToken, toBase64Url, tokenSessionId, validUsername, verifyToken } from "../worker/auth.ts";

const SECRET = "unit-test-secret-not-used-anywhere-else";
const user = { id: "11111111-1111-4111-8111-111111111111", username: "owl_one" };
const encoder = new TextEncoder();
const b64 = (value: unknown) => toBase64Url(encoder.encode(JSON.stringify(value)));

test("base64url round-trips arbitrary bytes", () => {
  const bytes = Uint8Array.from([0, 1, 2, 250, 251, 252, 253, 254, 255]);
  assert.deepEqual([...fromBase64Url(toBase64Url(bytes))], [...bytes]);
});

test("a freshly signed token verifies and returns the user id", async () => {
  const token = await signToken(user, SECRET);
  assert.equal(await verifyToken(token, SECRET), user.id);
});

test("session identifiers are included only when a server session id is supplied", async () => {
  const sessionId = "22222222-2222-4222-8222-222222222222";
  const tracked = await signToken(user, SECRET, 1_000_000, sessionId);
  assert.equal(tokenSessionId(tracked), sessionId);
  assert.equal(await verifyToken(tracked, SECRET, 1_000_000), user.id);
  const legacy = await signToken(user, SECRET, 1_000_000);
  assert.equal(tokenSessionId(legacy), null);
});

test("tokens carry iat and a 30 day expiry", async () => {
  const token = await signToken(user, SECRET, 1_000_000);
  const claims = JSON.parse(new TextDecoder().decode(fromBase64Url(token.split(".")[1])));
  assert.equal(claims.iat, 1_000_000);
  assert.equal(claims.exp, 1_000_000 + SESSION_LIFETIME_SECONDS);
});

test("expired tokens are rejected", async () => {
  const token = await signToken(user, SECRET, 1_000);
  assert.equal(await verifyToken(token, SECRET, 1_000 + SESSION_LIFETIME_SECONDS), null);
  assert.equal(await verifyToken(token, SECRET, 1_000 + SESSION_LIFETIME_SECONDS - 1), user.id);
});

test("a token signed with another secret is rejected", async () => {
  const token = await signToken(user, "some-other-secret");
  assert.equal(await verifyToken(token, SECRET), null);
});

test("a tampered payload is rejected", async () => {
  const [header, , signature] = (await signToken(user, SECRET)).split(".");
  const forged = b64({ sub: "99999999-9999-4999-8999-999999999999", exp: Math.floor(Date.now() / 1000) + 3600 });
  assert.equal(await verifyToken(`${header}.${forged}.${signature}`, SECRET), null);
});

test("alg:none and malformed tokens are rejected", async () => {
  const payload = b64({ sub: user.id, exp: Math.floor(Date.now() / 1000) + 3600 });
  assert.equal(await verifyToken(`${b64({ alg: "none", typ: "JWT" })}.${payload}.`, SECRET), null);
  assert.equal(await verifyToken(`${b64({ alg: "none", typ: "JWT" })}.${payload}.x`, SECRET), null);
  for (const bad of ["", "abc", "a.b", "a.b.c.d", "...", "not base64.at.all"]) {
    assert.equal(await verifyToken(bad, SECRET), null, `should reject ${JSON.stringify(bad)}`);
  }
});

test("oversized session tokens are rejected before verification", async () => {
  assert.equal(await verifyToken("a".repeat(4097), SECRET), null);
});

test("a missing secret never verifies or signs", async () => {
  const token = await signToken(user, SECRET);
  assert.equal(await verifyToken(token, ""), null);
  await assert.rejects(() => signToken(user, ""));
});

test("password hashing is deterministic per salt and differs across salts", async () => {
  const a = await passwordHash("correct horse", "salt-a");
  assert.equal(a, await passwordHash("correct horse", "salt-a"));
  assert.notEqual(a, await passwordHash("correct horse", "salt-b"));
  assert.notEqual(a, await passwordHash("wrong horse", "salt-a"));
  assert.match(a, /^[0-9a-f]{64}$/);
});

test("safeEqual compares correctly", () => {
  assert.equal(safeEqual("abc", "abc"), true);
  assert.equal(safeEqual("abc", "abd"), false);
  assert.equal(safeEqual("abc", "abcd"), false);
  assert.equal(safeEqual("", ""), true);
});

test("validUsername accepts public handles and rejects emails and junk", () => {
  for (const ok of ["owl", "owl_123", "a".repeat(24)]) assert.equal(validUsername(ok), true, ok);
  assert.equal(validUsername("person@example.com"), false);
  for (const bad of ["", "ab", "a".repeat(25), "has space", "no-dash", "@", "a@b", "x@y.", 42, null, undefined]) assert.equal(validUsername(bad), false, String(bad));
});

test("firebaseTokenIsForProject only accepts tokens minted for this project", () => {
  const make = (claims: unknown) => `${b64({ alg: "RS256" })}.${b64(claims)}.sig`;
  const project = "nightowler-15dd5";
  assert.equal(firebaseTokenIsForProject(make({ aud: project, iss: `https://securetoken.google.com/${project}` }), project), true);
  assert.equal(firebaseTokenIsForProject(make({ aud: "other-project", iss: "https://securetoken.google.com/other-project" }), project), false);
  assert.equal(firebaseTokenIsForProject(make({ aud: project, iss: "https://evil.example/" }), project), false);
  assert.equal(firebaseTokenIsForProject(make({}), project), false);
  assert.equal(firebaseTokenIsForProject("garbage", project), false);
  assert.equal(firebaseTokenIsForProject("", project), false);
});
