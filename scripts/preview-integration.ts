// Integration test against a deployed HangOwler PREVIEW. Run by .github/workflows/preview-deploy.yml.
// Uses throwaway users seeded into the Preview D1 database and session tokens minted with the
// Preview's own random JWT secret. Nothing here talks to production.
import WebSocket from "ws";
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
  // Preview secrets can take a short time to propagate to every edge isolate after deployment.
  // Retry authenticated 401s briefly; persistent failures still fail the test, and anonymous
  // requests are never retried or granted access.
  let response: Response | undefined;
  for (let attempt = 0; attempt < (options.token ? 4 : 1); attempt++) {
    response = await fetch(base + path, {
      method: options.method ?? "GET",
      headers: { origin: base, ...(options.body ? { "content-type": "application/json" } : {}), ...(options.token ? { cookie: `__Host-hangowler_session=${options.token}` } : {}) },
      ...(options.body ? { body: JSON.stringify(options.body) } : {})
    });
    if (response.status !== 401 || attempt === 3) break;
    await new Promise(resolve => setTimeout(resolve, 250 * (attempt + 1)));
  }
  const text = await response!.text();
  let data: any = {}; try { data = text ? JSON.parse(text) : {}; } catch { /* non-JSON body */ }
  return { status: response!.status, data, headers: response!.headers };
}
function openSocket(conversationId: string, token?: string): Promise<WebSocket> {
  return new Promise((resolve, reject) => {
    const url = base.replace(/^http/, "ws") + `/api/conversations/${conversationId}/live`;
    const socket = new WebSocket(url, ["hangowler"], { headers: token ? { Cookie: `__Host-hangowler_session=${token}` } : {} });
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
const groupSocketT0 = Date.now();
const groupSocketLog: string[] = [];

await check("update feed: /api/app-update returns valid metadata and /api/app-update/apk serves the APK with the published SHA-256", async () => {
  // The signed APK is published by the Android workflow that runs for the same push, so allow it time to land.
  let metaResponse: Response | undefined;
  for (let attempt = 0; attempt < 40; attempt++) {
    metaResponse = await fetch(base + "/api/app-update");
    if (metaResponse.status === 200) break;
    await new Promise((resolve) => setTimeout(resolve, 15000));
  }
  expect(metaResponse?.status === 200, `no update metadata was published (last status ${metaResponse?.status})`);
  expect(/json/.test(metaResponse!.headers.get("content-type") ?? ""), "metadata is not JSON");
  const meta = (await metaResponse!.json()) as { versionCode?: number; versionName?: string; sha256?: string };
  expect(Number.isInteger(meta.versionCode) && meta.versionCode! > 0, "metadata versionCode invalid");
  expect(typeof meta.versionName === "string" && meta.versionName.length > 0, "metadata versionName missing");
  expect(typeof meta.sha256 === "string" && /^[0-9a-f]{64}$/.test(meta.sha256), "metadata sha256 invalid");
  const apk = await fetch(base + "/api/app-update/apk");
  expect(apk.status === 200 && /android\.package-archive/.test(apk.headers.get("content-type") ?? ""), `APK endpoint ${apk.status} ${apk.headers.get("content-type")}`);
  const bytes = new Uint8Array(await apk.arrayBuffer());
  expect(bytes.length > 1_000_000 && bytes[0] === 0x50 && bytes[1] === 0x4b, `APK payload is not a zip/APK (${bytes.length} bytes)`);
  const digest = Buffer.from(await crypto.subtle.digest("SHA-256", bytes)).toString("hex");
  expect(digest === meta.sha256, `APK sha256 ${digest} does not match published ${meta.sha256}`);
  console.log(`      update feed: version ${meta.versionName} (code ${meta.versionCode}), ${bytes.length} bytes, sha256 ${digest}`);
});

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
await check("JavaScript-readable bearer tokens are rejected", async () => { const response = await fetch(base + "/api/auth/me", { headers: { authorization: `Bearer ${tokens.A}` } }); expect(response.status === 401, `bearer token accepted: ${response.status}`); });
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
await check("typing hints are relayed to the other member only, never echoed or stored", async () => {
  const a = await openSocket(directId, tokens.A); const b = await openSocket(directId, tokens.B);
  try {
    const onB = nextMessage(b); let echoed = false; a.onmessage = () => { echoed = true; };
    a.send(JSON.stringify({ kind: "typing", senderId: "forged-id" }));
    const hint = await onB;
    expect(hint.kind === "typing" && hint.senderId === users[0].id, `unexpected typing payload ${JSON.stringify(hint)} (sender id must come from the verified session)`);
    await new Promise(resolve => setTimeout(resolve, 500));
    expect(!echoed, "typing hint was echoed back to the sender");
  } finally { a.close(); b.close(); }
});
await check("blocking: either side is refused in private chats, new chats and calls; unblocking restores them", async () => {
  const blocked = await api("/api/blocks", { method: "POST", token: tokens.B, body: { userId: users[0].id } }); expect(blocked.status === 201, `block status ${blocked.status}`);
  try {
    const list = await api("/api/blocks", { token: tokens.B }); expect(list.data.blocks?.some((b: any) => b.userId === users[0].id), "block not listed for the blocker");
    const otherList = await api("/api/blocks", { token: tokens.A }); expect(!otherList.data.blocks?.some((b: any) => b.userId === users[1].id), "the blocked person can see who blocked them");
    const sendA = await api(`/api/conversations/${directId}/messages`, { method: "POST", token: tokens.A, body: { text: "should be refused" } }); expect(sendA.status === 403, `blocked person could send (${sendA.status})`);
    const sendB = await api(`/api/conversations/${directId}/messages`, { method: "POST", token: tokens.B, body: { text: "blocker also cannot send" } }); expect(sendB.status === 403, `blocker could send (${sendB.status})`);
    const call = await api(`/api/conversations/${directId}/call-signal`, { method: "POST", token: tokens.A, body: { targetId: users[1].id, signal: { type: "hangup", callId: "block-test-0001" } } }); expect(call.status === 403, `call signal not refused (${call.status})`);
    const self = await api("/api/blocks", { method: "POST", token: tokens.A, body: { userId: users[0].id } }); expect(self.status === 400, "self-block accepted");
  } finally {
    const undone = await api(`/api/blocks/${users[0].id}`, { method: "DELETE", token: tokens.B }); expect(undone.status === 200, `unblock status ${undone.status}`);
  }
  const again = await api(`/api/conversations/${directId}/messages`, { method: "POST", token: tokens.A, body: { text: `unblocked ${Date.now()}` } }); expect(again.status === 201, `send after unblock ${again.status}`);
});
await check("mute and archive are per-user chat preferences, members only", async () => {
  const until = new Date(Date.now() + 3600_000).toISOString();
  const set = await api(`/api/conversations/${directId}/prefs`, { method: "PUT", token: tokens.A, body: { mutedUntil: until, archived: true } }); expect(set.status === 200 && set.data.archived === true, `set prefs ${set.status}`);
  const mine = await api("/api/conversation-prefs", { token: tokens.A }); expect(mine.data.prefs?.some((p: any) => p.conversationId === directId && p.archived && p.mutedUntil), "prefs not stored for A");
  const theirs = await api("/api/conversation-prefs", { token: tokens.B }); expect(!theirs.data.prefs?.some((p: any) => p.conversationId === directId && p.archived), "A's prefs leaked to B");
  const outsider = await api(`/api/conversations/${directId}/prefs`, { method: "PUT", token: tokens.C, body: { archived: true } }); expect(outsider.status === 404, `non-member could set prefs (${outsider.status})`);
  const bad = await api(`/api/conversations/${directId}/prefs`, { method: "PUT", token: tokens.A, body: { mutedUntil: "not-a-date" } }); expect(bad.status === 400, `bad mute time accepted (${bad.status})`);
  const cleared = await api(`/api/conversations/${directId}/prefs`, { method: "PUT", token: tokens.A, body: { mutedUntil: null, archived: false } }); expect(cleared.status === 200 && cleared.data.mutedUntil === null, "could not clear prefs");
});
await check("last seen: peers see activity unless the person hides it; the setting is private to the owner", async () => {
  await api("/api/conversations", { token: tokens.B }); // B is active
  const visible = await api(`/api/conversations/${directId}/presence`, { token: tokens.A });
  expect(visible.status === 200 && visible.data.visible === true && visible.data.online === true, `presence not visible ${JSON.stringify(visible.data)}`);
  const hide = await api("/api/privacy", { method: "PUT", token: tokens.B, body: { lastSeen: "nobody" } }); expect(hide.status === 200, `hide status ${hide.status}`);
  try {
    const hidden = await api(`/api/conversations/${directId}/presence`, { token: tokens.A }); expect(hidden.data.visible === false && hidden.data.lastSeenAt === undefined, `presence leaked ${JSON.stringify(hidden.data)}`);
    const outsider = await api(`/api/conversations/${directId}/presence`, { token: tokens.C }); expect(outsider.status === 404, `non-member read presence (${outsider.status})`);
  } finally { await api("/api/privacy", { method: "PUT", token: tokens.B, body: { lastSeen: "everyone" } }); }
  const bad = await api("/api/privacy", { method: "PUT", token: tokens.B, body: { lastSeen: "friends" } }); expect(bad.status === 400, "invalid value accepted");
});
await check("disappearing messages: expiry is stamped on new messages, only valid durations by members are accepted", async () => {
  const set = await api(`/api/conversations/${directId}/disappearing`, { method: "PUT", token: tokens.A, body: { seconds: 3600 } }); expect(set.status === 200, `set status ${set.status}`);
  try {
    const text = `vanishing ${Date.now()}`;
    const sent = await api(`/api/conversations/${directId}/messages`, { method: "POST", token: tokens.A, body: { text } }); expect(sent.status === 201 && sent.data.message.expiresAt, `no expiry on new message ${JSON.stringify(sent.data)}`);
    const history = await api(`/api/conversations/${directId}/messages`, { token: tokens.B }); expect(history.data.messages.some((m: any) => m.text === text && m.expires_at), "message missing or without expires_at");
    const invalid = await api(`/api/conversations/${directId}/disappearing`, { method: "PUT", token: tokens.A, body: { seconds: 5 } }); expect(invalid.status === 400, "arbitrary duration accepted");
    const outsider = await api(`/api/conversations/${directId}/disappearing`, { method: "PUT", token: tokens.C, body: { seconds: 0 } }); expect(outsider.status === 404, `non-member changed the timer (${outsider.status})`);
  } finally { await api(`/api/conversations/${directId}/disappearing`, { method: "PUT", token: tokens.A, body: { seconds: 0 } }); }
  const plain = await api(`/api/conversations/${directId}/messages`, { method: "POST", token: tokens.A, body: { text: `permanent ${Date.now()}` } }); expect(plain.status === 201 && !plain.data.message.expiresAt, "message still expires after turning the timer off");
});
await check("WebSocket without a token is refused", async () => { let connected = false; try { (await openSocket(directId)).close(); connected = true; } catch { /* expected */ } expect(!connected, "anonymous socket accepted"); });
await check("message validation", async () => { for (const text of ["", "   "]) expect((await api(`/api/conversations/${directId}/messages`, { method: "POST", token: tokens.A, body: { text } })).status === 400, "blank accepted"); });
await check("group chat: create, invite, list members, owner-only invites", async () => {
  const g = await api("/api/conversations", { method: "POST", token: tokens.A, body: { title: "CI Group", isGroup: true } }); expect(g.status === 201, `status ${g.status}`); groupId = g.data.conversation.id;
  const invitation = await api(`/api/conversations/${groupId}/members`, { method: "POST", token: tokens.A, body: { username: users[1].username } });
  expect(invitation.status === 201 && invitation.data.invited === true, "group invitation was not created");
  const inbox = await api("/api/group-invites", { token: tokens.B });
  expect(inbox.data.invites?.some((invite: any) => invite.conversation_id === groupId), "invitee did not receive the pending invitation");
  expect((await api(`/api/conversations/${groupId}/invites/accept`, { method: "POST", token: tokens.B })).data.accepted === true, "invitee could not accept the invitation");
  expect((await api(`/api/conversations/${groupId}/members`, { token: tokens.B })).data.members.length === 2, "member list wrong after acceptance");
  expect((await api(`/api/conversations/${groupId}/members`, { method: "POST", token: tokens.B, body: { username: users[2].username } })).status === 403, "non-owner could invite");
  groupSocketB = await openSocket(groupId, tokens.B);
  // Record everything this socket reports, so a failure in the leave check can say what actually happened.
  for (const type of ["message", "error", "close"] as const) {
    groupSocketB.addEventListener(type, (event: any) => groupSocketLog.push(`${Date.now() - groupSocketT0}ms ${type}${type === "close" ? ` code=${event.code} reason="${event.reason}" wasClean=${event.wasClean}` : ""}`));
  }
});
await check("location sharing: request approval, share, see, stop", async () => {
  const request = await api(`/api/conversations/${directId}/locations/requests`, { method: "POST", token: tokens.A, body: {} });
  expect(request.status === 200 && request.data.requested === 1, `approval request failed: ${request.status} ${JSON.stringify(request.data)}`);
  const pending = await api(`/api/conversations/${directId}/locations/requests`, { token: tokens.B });
  expect(pending.data.requests?.some((r: any) => r.owner_id === users[0].id), "B did not receive location approval request");
  const approved = await api(`/api/conversations/${directId}/locations/requests/${users[0].id}`, { method: "POST", token: tokens.B, body: { decision: "approve" } });
  expect(approved.data.decision === "approved", "B could not approve location sharing");
  const shared = await api(`/api/conversations/${directId}/locations`, { method: "POST", token: tokens.A, body: { latitude: -6.1659, longitude: 39.2026, accuracy: 10 } });
  expect(shared.data.shared === true, `share failed: ${shared.status} ${JSON.stringify(shared.data)}`);
  expect((await api(`/api/conversations/${directId}/locations`, { token: tokens.B })).data.locations.some((l: any) => l.owner_id === users[0].id), "B cannot see location");
  expect((await api(`/api/conversations/${directId}/locations`, { method: "DELETE", token: tokens.A })).data.stopped === true, "stop failed");
  expect(!(await api(`/api/conversations/${directId}/locations`, { token: tokens.B })).data.locations.some((l: any) => l.owner_id === users[0].id), "location still visible");
  expect((await api(`/api/conversations/${directId}/locations`, { method: "POST", token: tokens.A, body: { latitude: 999, longitude: 0 } })).status === 400, "bad GPS accepted");
});
await check("channels: create, publish, subscribe, read feed, enforce private access and permissions", async () => {
  const suffix = Date.now().toString(36);
  const created = await api("/api/channels", { method: "POST", token: tokens.A, body: { title: "CI Channel", username: `ci_${suffix}`, description: "Preview integration channel", isPublic: true } });
  expect(created.status === 201 && created.data.channel?.id, `channel create failed: ${created.status} ${JSON.stringify(created.data)}`);
  const channelId = created.data.channel.id;
  expect(created.data.channel.subscribed === 1, "owner was not subscribed automatically");
  const ownerFeed = await api(`/api/channels/${channelId}/posts`, { method: "POST", token: tokens.A, body: { text: "Channel post from Preview CI" } });
  expect(ownerFeed.status === 201 && ownerFeed.data.post?.text === "Channel post from Preview CI", `owner publish failed: ${ownerFeed.status}`);
  expect((await api(`/api/channels/${channelId}/posts`, { token: tokens.B })).data.posts?.length === 1, "public feed was not visible to non-subscriber");
  expect((await api(`/api/channels/${channelId}/subscribe`, { method: "POST", token: tokens.B })).data.subscribed === true, "subscribe failed");
  expect((await api("/api/channels", { token: tokens.B })).data.channels?.some((c: any) => c.id === channelId && c.subscribed), "subscriber channel missing from directory");
  expect((await api(`/api/channels/${channelId}/subscribe`, { method: "DELETE", token: tokens.B })).data.subscribed === false, "unsubscribe failed");
  expect((await api(`/api/channels/${channelId}/posts`, { method: "POST", token: tokens.B, body: { text: "Unauthorized post" } })).status === 403, "subscriber was allowed to publish");
  expect((await api(`/api/channels/${channelId}/subscribe`, { method: "DELETE", token: tokens.A })).status === 409, "owner was allowed to leave own channel");
  const privateChannel = await api("/api/channels", { method: "POST", token: tokens.A, body: { title: "CI Private", username: `priv_${suffix}`, isPublic: false } });
  expect(privateChannel.status === 201, `private channel create failed: ${privateChannel.status}`);
  const privateId = privateChannel.data.channel.id;
  expect((await api(`/api/channels/${privateId}`, { token: tokens.C })).status === 404, "private channel leaked to outsider");
  expect((await api(`/api/channels/${privateId}/subscribe`, { method: "POST", token: tokens.C })).status === 403, "outsider subscribed to private channel");
  expect((await api(`/api/channels/${privateId}/posts`, { token: tokens.C })).status === 404, "outsider read private feed");
  expect((await api("/api/channels", { method: "POST", token: tokens.A, body: { title: "X", username: `bad_${suffix}` } })).status === 400, "invalid channel title accepted");
});
await check("push subscription lifecycle", async () => {
  const endpoint = `https://push.example.invalid/${users[0].id}`;
  expect((await api("/api/push/subscribe", { method: "POST", token: tokens.A, body: { endpoint, keys: { p256dh: "k", auth: "a" } } })).data.subscribed === true, "subscribe failed");
  expect((await api("/api/push/unsubscribe", { method: "POST", token: tokens.A, body: { endpoint } })).data.unsubscribed === true, "unsubscribe failed");
});
// Cloudflare tears the TCP connection down ~10.4s after a SERVER-initiated close (measured on Preview with Node 24: identical for
// close codes 4403, 1000 and none; client-initiated closes finish in <40ms). Node's WebSocket never hangs up first, whereas
// browsers do. So the final `close` event gets a window that comfortably covers that platform timer; everything that proves the
// leaver is cut off (server handshake, socket no longer OPEN, no further delivery) is asserted on a much tighter clock below.
const PLATFORM_TEARDOWN_WINDOW_MS = 30000;
const sleep = (ms: number) => new Promise((resolve) => setTimeout(resolve, ms));
await check("leaving a conversation removes only the caller's membership", async () => {
  const socket = groupSocketB!;
  // Register listeners before DELETE: the close handshake can finish before the HTTP response reaches this process.
  const closeEvent = new Promise<{ code: number; clean: boolean } | null>((resolve) => { socket.onclose = (event) => resolve({ code: event.code, clean: event.wasClean }); setTimeout(() => resolve(null), PLATFORM_TEARDOWN_WINDOW_MS); });
  let deliveredAfterLeaving = 0;
  socket.addEventListener("message", () => { deliveredAfterLeaving++; });
  const left = await api(`/api/conversations/${groupId}`, { method: "DELETE", token: tokens.B });
  expect(left.data.left === true, "leave failed");
  expect(left.data.evicted === 1 && left.data.open === 0 && !left.data.closing, `the chat room did not finish closing the leaver's socket (leave response: ${JSON.stringify(left.data)})`);
  const stillOpenDeadline = Date.now() + 3000;
  while (socket.readyState === 1 && Date.now() < stillOpenDeadline) await sleep(50);
  expect(socket.readyState !== 1, `the member who left still has an OPEN live socket 3s later (leave response: ${JSON.stringify(left.data)})`);
  expect((await api(`/api/conversations/${groupId}/messages`, { token: tokens.B })).status === 404, "left member still has access");
  const afterLeave = await api(`/api/conversations/${groupId}/messages`, { method: "POST", token: tokens.A, body: { text: `after B left ${Date.now()}` } });
  expect(afterLeave.status === 201, "owner lost access");
  const closed = await closeEvent;
  expect(closed, `the leaver's socket never reached CLOSED within ${PLATFORM_TEARDOWN_WINDOW_MS / 1000}s (events: ${groupSocketLog.join("; ") || "none"})`);
  expect(closed.code === 4403 && closed.clean, `unexpected close: code ${closed.code}, clean ${closed.clean}`);
  expect(deliveredAfterLeaving === 0, `${deliveredAfterLeaving} live message(s) were delivered to a member who had already left`);
  expect((await api(`/api/conversations/${groupId}/messages`, { token: tokens.A })).status === 200, "owner lost access");
  expect((await api(`/api/conversations/${groupId}/members`, { token: tokens.A })).data.members.every((member: any) => member.user_id !== users[1].id), "left member remains in the group");
});
await check("unknown API route is 404 when signed in", async () => { expect((await api("/api/not-a-route", { token: tokens.A })).status === 404, "expected 404"); });

const failed = results.filter((r) => !r.ok);
console.log(`\n${results.length - failed.length}/${results.length} preview checks passed`);
process.exit(failed.length ? 1 : 0);
