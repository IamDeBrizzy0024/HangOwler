// Integration test against a deployed HangOwler PREVIEW. Run by .github/workflows/preview-deploy.yml.
// Uses throwaway users seeded into the Preview D1 database and session tokens minted with the
// Preview's own random JWT secret. Nothing here talks to production.
import { signToken } from "../worker/auth.ts";

const base = (process.env.PREVIEW_URL ?? "").replace(/\/$/, "");
const secret = process.env.JWT_SECRET ?? "";
const users = ["A", "B", "C"].map((key) => ({ key, id: process.env[`USER_${key}_ID`] ?? "", username: process.env[`USER_${key}_NAME`] ?? "" }));
if (!base || !secret || users.some((u) => !u.id || !u.username)) { console.error("Missing PREVIEW_URL, JWT_SECRET or USER_* environment variables."); process.exit(2); }

const results: Array<{ name: string; ok: boolean; detail?: string }> = [];
async function check(name: string, fn: () => Promise<void>) {
  try { await fn(); results.push({ name, ok: true }); console.log(`PASS  ${name}`); }
  catch (error) { const detail = error instanceof Error ? error.message : String(error); results.push({ name, ok: false, detail }); console.log(`FAIL  ${name}\n      ${detail}`); }
}
function expect(condition: unknown, message: string): asserts condition { if (!condition) throw new Error(message); }

const tokens: Record<string, string> = {};
for (const u of users) tokens[u.key] = await signToken({ id: u.id, username: u.username }, secret);

async function api(path: string, options: { method?: string; token?: string; body?: unknown } = {}) {
  const response = await fetch(base + path, {
    method: options.method ?? "GET",
    headers: { ...(options.body ? { "content-type": "application/json" } : {}), ...(options.token ? { authorization: `Bearer ${options.token}` } : {}) },
    ...(options.body ? { body: JSON.stringify(options.body) } : {})
  });
  const text = await response.text();
  let data: any = {}; try { data = text ? JSON.parse(text) : {}; } catch { /* non-JSON body */ }
  return { status: response.status, data, headers: response.headers };
}
function openSocket(conversationId: string, token?: string): Promise<WebSocket> {
  return new Promise((resolve, reject) => {
    const url = base.replace(/^http/, "ws") + `/api/conversations/${conversationId}/live`;
    const socket = new WebSocket(url, token ? ["hangowler", `bearer.${token}`] : ["hangowler"]);
    const timer = setTimeout(() => { try { socket.close(); } catch {} reject(new Error("WebSocket did not open within 15s")); }, 15000);
    socket.onopen = () => { clearTimeout(timer); resolve(socket); };
    socket.onerror = () => { clearTimeout(timer); reject(new Error("WebSocket connection refused")); };
  });
}
const nextMessage = (socket: WebSocket) => new Promise<any>((resolve, reject) => {
  const timer = setTimeout(() => reject(new Error("No live message within 15s")), 15000);
  socket.onmessage = (event) => { clearTimeout(timer); resolve(JSON.parse(String(event.data))); };
});

let directId = "", groupId = "";
let groupSocketB: WebSocket | undefined;
let groupSocketT0 = Date.now();
const groupSocketLog: string[] = [];

await check("health endpoint returns ok", async () => {
  const r = await api("/api/health"); expect(r.status === 200 && r.data.ok === true, `status ${r.status} ${JSON.stringify(r.data)}`);
  expect(r.headers.get("x-content-type-options") === "nosniff", "security header missing");
});
await check("browser-style navigation to /api/health still reaches the Worker (not the SPA page)", async () => {
  const response = await fetch(base + "/api/health", { headers: { "sec-fetch-mode": "navigate", accept: "text/html" } });
  expect((response.headers.get("content-type") ?? "").includes("json"), `got ${response.headers.get("content-type")}`);
});
await check("the SPA shell is served at /", async () => { const response = await fetch(base + "/"); expect(response.status === 200 && (await response.text()).includes('id="root"'), "index.html not served"); });
await check("API requires authentication", async () => { expect((await api("/api/auth/me")).status === 401, "expected 401"); expect((await api("/api/conversations")).status === 401, "expected 401"); });
await check("forged and garbage tokens are rejected", async () => { expect((await api("/api/auth/me", { token: "garbage" })).status === 401, "garbage accepted"); expect((await api("/api/auth/me", { token: await signToken({ id: users[0].id, username: "x" }, "wrong-secret") })).status === 401, "wrong-secret token accepted"); });
await check("legacy registration is closed", async () => { expect((await api("/api/auth/register", { method: "POST", body: { username: "x", password: "y" } })).status === 410, "expected 410"); });
await check("Firebase endpoint rejects missing, garbage and wrong-project tokens", async () => {
  expect((await api("/api/auth/firebase", { method: "POST", body: {} })).status === 401, "empty token accepted");
  expect((await api("/api/auth/firebase", { method: "POST", body: { idToken: "garbage" } })).status === 401, "garbage token accepted");
  const b64 = (v: unknown) => Buffer.from(JSON.stringify(v)).toString("base64url");
  const foreign = `${b64({ alg: "RS256" })}.${b64({ aud: "other-project", iss: "https://securetoken.google.com/other-project" })}.sig`;
  expect((await api("/api/auth/firebase", { method: "POST", body: { idToken: foreign } })).status === 401, "foreign-project token accepted");
});
await check("Firebase endpoint asks Google to verify a correctly-shaped but forged token and refuses it", async () => {
  const b64 = (v: unknown) => Buffer.from(JSON.stringify(v)).toString("base64url");
  const project = "nightowler-15dd5";
  const forged = `${b64({ alg: "RS256", kid: "x" })}.${b64({ aud: project, iss: `https://securetoken.google.com/${project}`, sub: "forged", exp: 4102444800 })}.c2ln`;
  const r = await api("/api/auth/firebase", { method: "POST", body: { idToken: forged } }); expect(r.status === 401, `expected 401 got ${r.status}`);
});
await check("seeded users can read their profile without leaking secrets", async () => {
  const r = await api("/api/auth/me", { token: tokens.A }); expect(r.status === 200 && r.data.user?.id === users[0].id, `status ${r.status}`);
  expect(!JSON.stringify(r.data).match(/password|hash|salt/i), "password material leaked");
});
await check("profile update persists", async () => {
  const r = await api("/api/auth/me", { method: "PATCH", token: tokens.A, body: { displayName: "CI Owl A", bio: "integration test" } }); expect(r.status === 200 && r.data.user.displayName === "CI Owl A", `status ${r.status}`);
  expect((await api("/api/auth/me", { token: tokens.A })).data.user.bio === "integration test", "bio not persisted");
});
await check("user search finds handle-style users", async () => { const r = await api(`/api/users/search?q=${encodeURIComponent(users[1].username.slice(0, 12))}`, { token: tokens.A }); expect(r.data.users?.some((u: any) => u.username === users[1].username), "B not found"); });
await check("direct conversation is created once and shows the OTHER person's name to each side", async () => {
  const r = await api("/api/conversations", { method: "POST", token: tokens.A, body: { title: users[1].username, isGroup: false } }); expect(r.status === 201 && r.data.conversation?.id, `status ${r.status} ${JSON.stringify(r.data)}`); directId = r.data.conversation.id;
  const again = await api("/api/conversations", { method: "POST", token: tokens.A, body: { title: users[1].username, isGroup: false } }); expect(again.data.conversation?.id === directId, "duplicate conversation created");
  const listA = (await api("/api/conversations", { token: tokens.A })).data.conversations.find((c: any) => c.id === directId);
  const listB = (await api("/api/conversations", { token: tokens.B })).data.conversations.find((c: any) => c.id === directId);
  expect(listA && listB, "conversation missing for a participant"); expect(listA.title === "CI Owl B", `A sees "${listA.title}"`); expect(listB.title === "CI Owl A", `B sees "${listB.title}"`);
});
await check("non-members cannot read, write or connect to a conversation", async () => {
  expect((await api(`/api/conversations/${directId}/messages`, { token: tokens.C })).status === 404, "outsider read");
  expect((await api(`/api/conversations/${directId}/messages`, { method: "POST", token: tokens.C, body: { text: "hi" } })).status === 404, "outsider write");
  let connected = false; try { (await openSocket(directId, tokens.C)).close(); connected = true; } catch { /* expected */ }
  expect(!connected, "outsider opened a live socket");
});
await check("live chat: message sent by A arrives on B's WebSocket and is stored", async () => {
  const socket = await openSocket(directId, tokens.B);
  try {
    const pending = nextMessage(socket); const text = `hello from CI ${Date.now()}`;
    const sent = await api(`/api/conversations/${directId}/messages`, { method: "POST", token: tokens.A, body: { text } }); expect(sent.status === 201, `send status ${sent.status}`);
    const live = await pending; expect(live.text === text && live.senderId === users[0].id, `unexpected live payload ${JSON.stringify(live)}`);
    const history = await api(`/api/conversations/${directId}/messages`, { token: tokens.B }); expect(history.data.messages.some((m: any) => m.text === text), "message not in history");
  } finally { socket.close(); }
});
await check("WebSocket without a token is refused", async () => { let connected = false; try { (await openSocket(directId)).close(); connected = true; } catch { /* expected */ } expect(!connected, "anonymous socket accepted"); });
await check("message validation", async () => { for (const text of ["", "   "]) expect((await api(`/api/conversations/${directId}/messages`, { method: "POST", token: tokens.A, body: { text } })).status === 400, "blank accepted"); });
await check("group chat: create, invite, list members, owner-only invites", async () => {
  const g = await api("/api/conversations", { method: "POST", token: tokens.A, body: { title: "CI Group", isGroup: true } }); expect(g.status === 201, `status ${g.status}`); groupId = g.data.conversation.id;
  expect((await api(`/api/conversations/${groupId}/members`, { method: "POST", token: tokens.A, body: { username: users[1].username } })).status === 201, "invite failed");
  expect((await api(`/api/conversations/${groupId}/members`, { token: tokens.B })).data.members.length === 2, "member list wrong");
  expect((await api(`/api/conversations/${groupId}/members`, { method: "POST", token: tokens.B, body: { username: users[2].username } })).status === 403, "non-owner could invite");
  groupSocketB = await openSocket(groupId, tokens.B);
  // Record everything this socket reports, so a failure in the leave check can say what actually happened.
  for (const type of ["message", "error", "close"] as const) {
    groupSocketB.addEventListener(type, (event: any) => groupSocketLog.push(`${Date.now() - groupSocketT0}ms ${type}${type === "close" ? ` code=${event.code} reason="${event.reason}" wasClean=${event.wasClean}` : ""}`));
  }
});
await check("location sharing: share, see, stop", async () => {
  expect((await api(`/api/conversations/${directId}/locations`, { method: "POST", token: tokens.A, body: { latitude: -6.1659, longitude: 39.2026, accuracy: 10 } })).data.shared === true, "share failed");
  expect((await api(`/api/conversations/${directId}/locations`, { token: tokens.B })).data.locations.some((l: any) => l.owner_id === users[0].id), "B cannot see location");
  expect((await api(`/api/conversations/${directId}/locations`, { method: "POST", token: tokens.A, body: { action: "stop" } })).data.stopped === true, "stop failed");
  expect(!(await api(`/api/conversations/${directId}/locations`, { token: tokens.B })).data.locations.some((l: any) => l.owner_id === users[0].id), "location still visible");
  expect((await api(`/api/conversations/${directId}/locations`, { method: "POST", token: tokens.A, body: { latitude: 999, longitude: 0 } })).status === 400, "bad GPS accepted");
});
await check("push subscription lifecycle", async () => {
  const endpoint = `https://push.example.invalid/${users[0].id}`;
  expect((await api("/api/push/subscribe", { method: "POST", token: tokens.A, body: { endpoint, keys: { p256dh: "k", auth: "a" } } })).data.subscribed === true, "subscribe failed");
  expect((await api("/api/push/unsubscribe", { method: "POST", token: tokens.A, body: { endpoint } })).data.unsubscribed === true, "unsubscribe failed");
});
// Diagnostic only (never recorded as a pass or a fail): how long this Node client takes to see a close that IT started.
try {
  const probe = await openSocket(directId, tokens.A);
  const started = Date.now();
  const elapsed = await new Promise<string>((resolve) => { probe.onclose = () => resolve(`${Date.now() - started}ms`); setTimeout(() => resolve(">10000ms"), 10000); probe.close(1000, "probe"); });
  console.log(`INFO  client-initiated close event took ${elapsed}`);
} catch (cause) { console.log(`INFO  client-initiated close probe could not run: ${cause instanceof Error ? cause.message : cause}`); }
await check("leaving a conversation removes only the caller's membership", async () => {
  // Register before DELETE: the server can complete the close handshake before
  // the HTTP response reaches this test process.
  const socketClosed = new Promise<boolean>((resolve) => { groupSocketB!.onclose = () => resolve(true); setTimeout(() => resolve(false), 10000); });
  groupSocketT0 = Date.now(); // diagnostic timestamps below are relative to the leave request
  const leftOpenAt: number[] = [];
  const watcher = setInterval(() => { if (groupSocketB!.readyState !== 1 && !leftOpenAt.length) leftOpenAt.push(Date.now() - groupSocketT0); }, 50);
  const left = await api(`/api/conversations/${groupId}`, { method: "DELETE", token: tokens.B });
  expect(left.data.left === true, "leave failed");
  const closed = await socketClosed;
  clearInterval(watcher);
  let diagnostics = ` | client stopped being OPEN after ${leftOpenAt[0] ?? "never"}ms`;
  diagnostics = closed ? "" : diagnostics;
  if (!closed) {
    // Evidence only: the check still fails below. Keep watching the socket to learn whether the close is
    // late or never arrives, and what the client's own socket state is.
    const stateAtTimeout = groupSocketB!.readyState;
    await new Promise((resolve) => setTimeout(resolve, 20000));
    diagnostics += ` | client readyState at 10s=${stateAtTimeout}, at 30s=${groupSocketB!.readyState} | socket events (ms after the leave request): ${groupSocketLog.join("; ") || "none"}`;
  }
  expect(closed, `the member who left still has an open live socket (leave response: ${JSON.stringify(left.data)})${diagnostics}`);
  expect((await api(`/api/conversations/${groupId}/messages`, { token: tokens.B })).status === 404, "left member still has access");
  expect((await api(`/api/conversations/${groupId}/messages`, { token: tokens.A })).status === 200, "owner lost access");
});
await check("unknown API route is 404 when signed in", async () => { expect((await api("/api/not-a-route", { token: tokens.A })).status === 404, "expected 404"); });

const failed = results.filter((r) => !r.ok);
console.log(`\n${results.length - failed.length}/${results.length} preview checks passed`);
process.exit(failed.length ? 1 : 0);
