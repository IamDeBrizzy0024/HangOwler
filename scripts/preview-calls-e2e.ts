// Two-browser WebRTC call test against the deployed PREVIEW. Run by .github/workflows/preview-deploy.yml.
// Two separate Chromium browser contexts (separate cookies, separate users) sign in with session cookies minted
// from the Preview's own JWT secret, then place real calls through the Preview's signalling.
// Media comes from Chromium's built-in FAKE camera (test pattern) and FAKE microphone (beeps): this verifies the
// full pipeline (permissions, signalling, ICE/DTLS/SRTP, decode, cleanup) but is NOT a test on physical devices.
import { chromium, type Browser, type BrowserContext, type Page } from "playwright";
import WebSocket from "ws";
import { mkdirSync } from "node:fs";
import { signToken } from "../worker/auth.ts";

const base = (process.env.PREVIEW_URL ?? "").replace(/\/$/, "");
const secret = process.env.JWT_SECRET ?? "";
const users = ["A", "B", "C"].map((key) => ({ key, id: process.env[`USER_${key}_ID`] ?? "", username: process.env[`USER_${key}_NAME`] ?? "" }));
if (!base || !secret || users.some((u) => !u.id || !u.username)) { console.error("Missing PREVIEW_URL, JWT_SECRET or USER_* environment variables."); process.exit(2); }
const OUT = process.env.E2E_OUT ?? "e2e-artifacts";
mkdirSync(OUT, { recursive: true });

let browser: Browser;
const contexts: BrowserContext[] = [];
const results: Array<{ name: string; ok: boolean }> = [];
async function check(name: string, fn: () => Promise<void>) {
  try { await fn(); results.push({ name, ok: true }); console.log(`PASS  ${name}`); }
  catch (error) { results.push({ name, ok: false }); console.log(`FAIL  ${name}\n      ${error instanceof Error ? error.message : String(error)}`); }
  // Every check starts from a clean slate: close its browsers so no stale inbox socket stays online.
  finally { while (contexts.length) await contexts.pop()!.close().catch(() => undefined); await sleep(1500); }
}
function expect(condition: unknown, message: string): asserts condition { if (!condition) throw new Error(message); }
const sleep = (ms: number) => new Promise((resolve) => setTimeout(resolve, ms));

const tokens: Record<string, string> = {};
for (const u of users) tokens[u.key] = await signToken({ id: u.id, username: u.username }, secret);
async function api(path: string, token: string, method = "GET", body?: unknown) {
  const response = await fetch(base + path, { method, headers: { origin: base, ...(body ? { "content-type": "application/json" } : {}), cookie: `__Host-hangowler_session=${token}` }, ...(body ? { body: JSON.stringify(body) } : {}) });
  const text = await response.text(); let data: any = {}; try { data = text ? JSON.parse(text) : {}; } catch { /* not JSON */ }
  return { status: response.status, data };
}

// Page-side helpers: record every RTCPeerConnection and every getUserMedia stream so we can inspect real media stats.
const INIT = `
  window.__pcs = []; window.__streams = [];
  const Orig = window.RTCPeerConnection;
  window.RTCPeerConnection = function (...a) { const pc = new Orig(...a); window.__pcs.push(pc); return pc; };
  window.RTCPeerConnection.prototype = Orig.prototype;
  const gum = navigator.mediaDevices.getUserMedia.bind(navigator.mediaDevices);
  navigator.mediaDevices.getUserMedia = async (c) => { const s = await gum(c); window.__streams.push(s); return s; };
`;
const DENY = `navigator.mediaDevices.getUserMedia = async () => { throw new DOMException("denied", "NotAllowedError"); };`;

async function newUser(key: string, opts: { language?: string; denyMedia?: boolean } = {}): Promise<Page> {
  const context = await browser.newContext({ viewport: { width: 390, height: 844 }, permissions: ["camera", "microphone"] });
  contexts.push(context);
  await context.addCookies([{ name: "__Host-hangowler_session", value: tokens[key], url: base, secure: true, httpOnly: true, sameSite: "Strict" }]);
  await context.addInitScript(INIT + (opts.denyMedia ? DENY : ""));
  if (opts.language) await context.addInitScript(`try { localStorage.setItem("hangowler_auth_language", ${JSON.stringify(opts.language)}); } catch {}`);
  const page = await context.newPage();
  page.on("pageerror", (error) => console.log(`      [${key} pageerror] ${error.message}`));
  await page.goto(`${base}/?calls=1`);
  return page;
}
async function openChatWith(page: Page, displayName: string) {
  await page.getByText(displayName, { exact: true }).first().waitFor({ timeout: 20000 });
  await page.getByText(displayName, { exact: true }).first().click();
  await page.locator(".hangowler-chat-room").waitFor({ timeout: 10000 });
  expect((await page.locator(".hangowler-chat-room .chat-call-button").count()) === 0, "the chat page must not offer call buttons");
}
// Calls start only from the Calls tab; the chat page deliberately has no call buttons.
async function callFromTab(page: Page, displayName: string, kind: "Voice call" | "Video call") {
  if (await page.locator(".hangowler-chat-room").count()) await page.getByRole("button", { name: "Back", exact: true }).click();
  await page.locator(".bottom-nav").getByRole("button", { name: /^Calls/ }).click();
  await page.getByRole("button", { name: `${kind}: ${displayName}` }).click();
}
// The artifact host is not reachable from every review environment, so small JPEGs are also echoed to the log.
async function shot(page: Page, name: string) {
  await page.screenshot({ path: `${OUT}/${name}.png` });
  const jpeg = await page.screenshot({ type: "jpeg", quality: 55 });
  console.log(`SHOT ${name} ${jpeg.toString("base64")}`);
}
const phase = (page: Page) => page.locator(".call-overlay").getAttribute("data-call-phase", { timeout: 1000 }).catch(() => null);
async function waitPhase(page: Page, wanted: string, timeout = 30000) {
  const deadline = Date.now() + timeout; let last: string | null = null;
  while (Date.now() < deadline) { last = await phase(page); if (last === wanted) return; await sleep(250); }
  throw new Error(`expected call phase "${wanted}", last saw "${last}"`);
}
async function waitNoOverlay(page: Page, timeout = 15000) { await page.locator(".call-overlay").waitFor({ state: "detached", timeout }); }

type Stats = { audio?: { packets: number; energy: number }; video?: { frames: number; width: number } };
const readStats = (page: Page): Promise<Stats> => page.evaluate(async () => {
  const out: any = {};
  for (const pc of (window as any).__pcs as RTCPeerConnection[]) {
    if (pc.connectionState === "closed") continue;
    (await pc.getStats()).forEach((s: any) => {
      if (s.type !== "inbound-rtp") return;
      if (s.kind === "audio") out.audio = { packets: s.packetsReceived ?? 0, energy: s.totalAudioEnergy ?? 0 };
      if (s.kind === "video") out.video = { frames: s.framesDecoded ?? 0, width: s.frameWidth ?? 0 };
    });
  }
  return out;
});
/** Receiving side must be getting real, advancing media. */
async function expectMedia(page: Page, label: string, video: boolean) {
  const first = await readStats(page); await sleep(4000); const second = await readStats(page);
  expect(second.audio && first.audio && second.audio.packets > first.audio.packets, `${label}: no audio packets arriving (${JSON.stringify({ first, second })})`);
  expect(second.audio!.energy > 0, `${label}: audio arrives but is silent (energy 0)`);
  if (video) {
    expect(second.video && first.video && second.video.frames > first.video.frames, `${label}: no video frames decoding (${JSON.stringify({ first, second })})`);
    expect(second.video!.width > 0, `${label}: video frames have zero width`);
  } else expect(!second.video, `${label}: voice call unexpectedly carries video`);
}
const tracksReleased = (page: Page) => page.evaluate(() => (window as any).__streams.every((s: MediaStream) => s.getTracks().every((t) => t.readyState === "ended")));
const nameOf = (key: string) => `CI Owl ${key}`;

browser = await chromium.launch({ args: ["--use-fake-ui-for-media-stream", "--use-fake-device-for-media-stream", "--autoplay-policy=no-user-gesture-required"] });

const conv = await api("/api/conversations", tokens.A, "POST", { title: users[1].username, isGroup: false });
expect(conv.status === 201 || conv.status === 200, `could not create the A-B conversation: ${conv.status}`);
const conversationId: string = conv.data.conversation.id;
await api(`/api/conversations/${conversationId}/messages`, tokens.A, "POST", { text: "calls e2e" });

await check("signalling API: non-members and non-member recipients are refused", async () => {
  const offer = { type: "offer", callId: "e2e-check-0001", media: "audio", sdp: "v=0" };
  expect((await api(`/api/conversations/${conversationId}/call-signal`, tokens.C, "POST", { targetId: users[0].id, signal: offer })).status === 404, "outsider could signal into the conversation");
  expect((await api(`/api/conversations/${conversationId}/call-signal`, tokens.A, "POST", { targetId: users[2].id, signal: offer })).status === 403, "signal to a non-member was accepted");
  expect((await api(`/api/conversations/${conversationId}/call-signal`, tokens.A, "POST", { targetId: users[1].id, signal: { type: "offer", callId: "e2e-check-0001", media: "audio" } })).status === 400, "offer without sdp was accepted");
  expect((await api(`/api/conversations/${conversationId}/call-signal`, "", "POST", { targetId: users[1].id, signal: offer })).status === 401, "unauthenticated signal accepted");
});

await check("the call inbox only delivers to the targeted user (tagged with the verified user id)", async () => {
  const open = (token: string) => new Promise<WebSocket>((resolve, reject) => {
    const socket = new WebSocket(base.replace(/^http/, "ws") + "/api/calls/live", ["hangowler"], { headers: { Cookie: `__Host-hangowler_session=${token}` } });
    socket.onopen = () => resolve(socket); socket.onerror = () => reject(new Error("inbox socket refused"));
  });
  const [inboxB, inboxC] = [await open(tokens.B), await open(tokens.C)];
  const got: Record<string, any[]> = { B: [], C: [] };
  inboxB.onmessage = (e) => got.B.push(JSON.parse(String(e.data))); inboxC.onmessage = (e) => got.C.push(JSON.parse(String(e.data)));
  const sent = await api(`/api/conversations/${conversationId}/call-signal`, tokens.A, "POST", { targetId: users[1].id, signal: { type: "busy", callId: "e2e-inbox-0001" } });
  expect(sent.status === 200 && sent.data.delivered >= 1, `signal not delivered: ${JSON.stringify(sent.data)}`);
  await sleep(1500);
  inboxB.close(); inboxC.close();
  expect(got.B.length === 1 && got.B[0].senderId === users[0].id && got.B[0].signal.type === "busy", `B did not receive exactly the signal: ${JSON.stringify(got.B)}`);
  expect(got.C.length === 0, `C received a signal meant for B: ${JSON.stringify(got.C)}`);
  expect((await api(`/api/conversations/${conversationId}/call-signal`, tokens.A, "POST", { targetId: users[1].id, signal: { type: "busy", callId: "e2e-inbox-0002" } })).data.delivered === 0, "delivered count should be 0 when the recipient has no open inbox");
});

await check("call signalling falls back to an active conversation socket while the per-user inbox is reconnecting", async () => {
  const inbox = await new Promise<WebSocket>((resolve, reject) => {
    const socket = new WebSocket(base.replace(/^http/, "ws") + `/api/conversations/${conversationId}/live`, ["hangowler"], { headers: { Cookie: `__Host-hangowler_session=${tokens.B}` } });
    socket.onopen = () => resolve(socket); socket.onerror = () => reject(new Error("conversation socket refused"));
  });
  const received = new Promise<any>((resolve, reject) => {
    const timeout = setTimeout(() => reject(new Error("fallback call signal was not received")), 3000);
    inbox.once("message", data => { clearTimeout(timeout); resolve(JSON.parse(String(data))); });
  });
  const sent = await api(`/api/conversations/${conversationId}/call-signal`, tokens.A, "POST", {
    targetId: users[1].id, signal: { type: "busy", callId: "e2e-fallback-0001" }
  });
  expect(sent.status === 200 && sent.data.delivered === 1, `fallback delivery failed: ${JSON.stringify(sent.data)}`);
  const message = await received;
  expect(message.kind === "call-signal" && message.senderId === users[0].id && message.signal.callId === "e2e-fallback-0001", "fallback delivered the wrong signal");
  inbox.close();
});

await check("VIDEO call A→B: ring, accept, audio+video flow both ways, controls, hang up releases devices", async () => {
  const a = await newUser("A"); const b = await newUser("B");
  await b.waitForLoadState("networkidle");
  await openChatWith(a, nameOf("B"));
  await callFromTab(a, nameOf("B"), "Video call");
  await waitPhase(b, "ringing", 20000);
  expect((await b.locator(".call-peer").textContent())?.includes(nameOf("A")), "callee does not see who is calling");
  expect((await b.getByTestId("call-status").textContent()) === "Incoming video call", "incoming label wrong");
  await b.locator(".call-btn.accept").click();
  await Promise.all([waitPhase(a, "connected"), waitPhase(b, "connected")]);
  await expectMedia(a, "A receiving from B", true);
  await expectMedia(b, "B receiving from A", true);
  expect(/^\d\d:\d\d$/.test((await a.getByTestId("call-status").textContent()) ?? ""), "call duration is not shown");
  await a.screenshot({ path: `${OUT}/video-call-caller.png` }); await b.screenshot({ path: `${OUT}/video-call-callee.png` });
  const mute = a.locator(".call-btn", { hasText: "Mute" }); await mute.click();
  expect((await a.locator(".call-btn[aria-pressed=true]").count()) >= 1, "mute did not toggle");
  await a.locator(".call-btn", { hasText: "Turn camera off" }).click();
  await a.locator(".call-btn", { hasText: "Hang up" }).click();
  await Promise.all([waitNoOverlay(a, 20000), waitPhase(b, "ended", 20000)]);
  expect(await tracksReleased(a) && await tracksReleased(b), "microphone/camera tracks still live after hang-up");
  expect(await a.evaluate(() => (window as any).__pcs.every((pc: RTCPeerConnection) => pc.connectionState === "closed")), "caller peer connection not closed");
  expect(await b.evaluate(() => (window as any).__pcs.every((pc: RTCPeerConnection) => pc.connectionState === "closed")), "callee peer connection not closed");
});

await check("VOICE call B→A: audio flows both ways, no video, callee-side hang-up ends both", async () => {
  const a = await newUser("A"); const b = await newUser("B");
  await a.waitForLoadState("networkidle");
  await openChatWith(b, nameOf("A"));
  await callFromTab(b, nameOf("A"), "Voice call");
  await waitPhase(a, "ringing", 20000);
  expect((await a.getByTestId("call-status").textContent()) === "Incoming voice call", "incoming label wrong");
  await a.locator(".call-btn.accept").click();
  await Promise.all([waitPhase(a, "connected"), waitPhase(b, "connected")]);
  await expectMedia(a, "A receiving from B", false);
  await expectMedia(b, "B receiving from A", false);
  await a.locator(".call-btn", { hasText: "Hang up" }).click();
  await Promise.all([waitNoOverlay(a, 20000), waitPhase(b, "ended", 20000)]);
  expect(await tracksReleased(a) && await tracksReleased(b), "tracks still live after hang-up");
});

await check("declining a call tells the caller", async () => {
  const a = await newUser("A"); const b = await newUser("B");
  await b.waitForLoadState("networkidle");
  await openChatWith(a, nameOf("B"));
  await callFromTab(a, nameOf("B"), "Voice call");
  await waitPhase(b, "ringing", 20000);
  await b.locator(".call-btn.decline").click();
  await waitPhase(a, "ended", 15000);
  expect((await a.locator(".call-error").textContent()) === "The call was declined.", "caller was not told the call was declined");
  expect(await tracksReleased(a), "caller mic still live after decline");
});

await check("calling someone who is offline reports it honestly", async () => {
  const a = await newUser("A");
  await openChatWith(a, nameOf("B"));
  await callFromTab(a, nameOf("B"), "Voice call");
  await waitPhase(a, "ended", 15000);
  expect((await a.locator(".call-error").textContent())?.startsWith("They are offline"), "no offline message");
  expect(await tracksReleased(a), "mic still live");
});

await check("a denied microphone/camera permission shows a clear message and sends no call", async () => {
  const a = await newUser("A");
  await openChatWith(a, nameOf("B"));
  // Install the denial after the app has loaded so browser permission grants and
  // page-init ordering cannot accidentally bypass the simulated device failure.
  await a.evaluate(() => {
    (window as any).__deniedMediaCalls = 0;
    Object.defineProperty(navigator.mediaDevices, "getUserMedia", {
      configurable: true,
      value: async () => {
        (window as any).__deniedMediaCalls += 1;
        throw new DOMException("Permission denied by test", "NotAllowedError");
      }
    });
  });
  await callFromTab(a, nameOf("B"), "Video call");
  await waitPhase(a, "ended", 10000);
  expect(await a.evaluate(() => (window as any).__deniedMediaCalls === 1), "the denied-media simulation was not invoked");
  await a.locator(".call-error").waitFor({ state: "visible", timeout: 5000 });
  expect((await a.locator(".call-error").textContent())?.startsWith("Microphone or camera permission was denied"), "no permission message");
  expect((await a.locator(".call-status").textContent()) === "Call ended", "call did not end after permission denial");
});

await check("incoming-call UI follows the selected language (Arabic, right-to-left)", async () => {
  const a = await newUser("A"); const b = await newUser("B", { language: "ar" });
  await b.waitForLoadState("networkidle");
  await openChatWith(a, nameOf("B"));
  await callFromTab(a, nameOf("B"), "Voice call");
  await waitPhase(b, "ringing", 20000);
  expect((await b.getByTestId("call-status").textContent()) === "مكالمة صوتية واردة", "incoming label not in Arabic");
  expect((await b.locator(".call-btn.accept").textContent())?.includes("قبول"), "accept button not in Arabic");
  expect(await b.evaluate(() => document.documentElement.dir === "rtl" && document.documentElement.lang === "ar"), "document is not RTL/ar");
  await b.screenshot({ path: `${OUT}/incoming-call-arabic.png` });
  await b.locator(".call-btn.decline").click();
  await waitPhase(a, "ended", 15000);
});

await check("every screen renders at 390x844 in English and Arabic (screenshots saved for review against Figma)", async () => {
  const tabs = ["chats", "calls", "contacts", "settings", "profile"];
  for (const language of ["en", "ar"]) {
    const page = await newUser("A", { language });
    await page.locator(".bottom-nav").waitFor({ timeout: 20000 });
    await page.waitForLoadState("networkidle");
    for (let i = 0; i < tabs.length; i++) {
      await page.locator(".bottom-nav .nav-tab").nth(i).click();
      await sleep(400);
      expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth + 1), `${tabs[i]} (${language}) scrolls horizontally`);
      await shot(page, `screen-${language}-${i + 1}-${tabs[i]}`);
    }
    await page.locator(".bottom-nav .nav-tab").nth(3).click();
    await page.locator(".settings-menu-row").first().click();
    await sleep(300);
    await shot(page, `screen-${language}-settings-detail`);
    expect(await page.evaluate((lang) => document.documentElement.dir === (lang === "ar" ? "rtl" : "ltr"), language), `document direction wrong for ${language}`);
    await contexts.pop()!.close();
  }
  const context = await browser.newContext({ viewport: { width: 390, height: 844 } });
  contexts.push(context);
  const page = await context.newPage();
  await page.goto(base + "/");
  await page.locator(".auth-figma").waitFor({ timeout: 20000 });
  await shot(page, "screen-signin");
  await page.locator(".auth-figma-switch").click();
  await sleep(300);
  await shot(page, "screen-signup");
});

await check("in-app updates: version.json is served uncached, the service worker is versioned, and Settings can check for updates", async () => {
  const version = await fetch(base + "/version.json", { headers: { accept: "application/json" } });
  expect(version.ok && /json/.test(version.headers.get("content-type") ?? ""), `version.json not served as JSON (${version.status} ${version.headers.get("content-type")})`);
  expect(/no-store/.test(version.headers.get("cache-control") ?? ""), "version.json must be no-store");
  const { id } = (await version.json()) as { id?: string };
  expect(typeof id === "string" && id.length > 6, "version.json has no build id");
  const sw = await (await fetch(base + "/sw.js")).text();
  expect(!/BUILD_ID__"?;?\s*$/m.test(sw) && sw.includes(id!), "sw.js does not carry this build's id");
  const page = await newUser("A");
  await page.locator(".bottom-nav").waitFor({ timeout: 20000 });
  await page.locator(".bottom-nav .nav-tab").nth(3).click();
  await page.locator(".settings-menu-row").last().click();
  await page.locator(".settings-update-check").click();
  await page.getByText("You have the latest version.").waitFor({ timeout: 15000 });
  await shot(page, "screen-en-settings-updates");
});

await check("back button steps back inside the app (chat -> list, settings sub-view -> menu, other tab -> Chats) instead of leaving it", async () => {
  const page = await newUser("A");
  await page.locator(".bottom-nav").waitFor({ timeout: 20000 });
  const startUrl = page.url();
  const tab = (i: number) => page.locator(".bottom-nav .nav-tab").nth(i);
  // Settings sub-view -> menu -> Chats
  await tab(3).click();
  await page.locator(".settings-menu-row").first().click();
  await page.locator(".settings-back").waitFor();
  await page.goBack();
  await page.locator(".settings-menu-list").waitFor({ timeout: 5000 });
  await page.goBack();
  await page.locator(".thread-list-redesign, .chats-screen-redesign").first().waitFor({ timeout: 5000 });
  expect(page.url() === startUrl && (await tab(0).getAttribute("class"))?.includes("active"), "back from Settings did not return to the Chats tab inside the app");
  // Chat -> list
  const thread = page.locator(".thread-item-redesign").first();
  if (await thread.count()) {
    await thread.click();
    await page.locator(".chat-room-header").first().waitFor({ timeout: 5000 });
    await page.goBack();
    await page.locator(".bottom-nav").waitFor({ timeout: 5000 });
    expect(page.url() === startUrl, "back from a chat left the app view");
  }
  // Contacts -> Chats via back, then still in the app
  await tab(2).click();
  await page.goBack();
  expect((await tab(0).getAttribute("class"))?.includes("active"), "back from Contacts did not return to Chats");
});

await check("Permissions-Policy allows microphone and camera for the app origin", async () => {
  const response = await fetch(base + "/");
  expect(response.headers.get("permissions-policy")?.includes("microphone=(self)") && response.headers.get("permissions-policy")?.includes("camera=(self)"), `got ${response.headers.get("permissions-policy")}`);
});

for (const context of contexts) await context.close().catch(() => undefined);
await browser.close();
const failed = results.filter((r) => !r.ok);
console.log(`\n${results.length - failed.length}/${results.length} call checks passed`);
process.exit(failed.length ? 1 : 0);
