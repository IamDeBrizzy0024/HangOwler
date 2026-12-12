import type { PushSubscription, VapidKeys } from "@block65/webcrypto-web-push";
import type { AttachmentR2Bucket, AttachmentR2MultipartUpload } from "./attachments/r2.ts";
import { reserveAttachmentUpload, releaseAttachmentReservation, commitAttachmentReservation, accountDeletedAttachment, consumeAttachmentClassAOperation, consumeAttachmentClassBOperation, type AttachmentBudgetDatabase } from "./attachments/budget.ts";
import { APP_STORAGE_CAP_BYTES, planMultipartUpload } from "./attachments/quota.ts";
import { attachmentObjectKey, requireAttachmentBucket, safeAttachmentFilename } from "./attachments/r2.ts";
import { SECURITY_HEADERS, firebaseTokenIsForProject, passwordHash, safeEqual, signToken, tokenSessionId, validUsername, verifyToken } from "./auth.ts";
interface Env {
  DB: D1Database;
  AI: {
    run(
      model: string,
      input: {
        messages: Array<{ role: "system" | "user" | "assistant"; content: string }>;
        max_tokens: number;
        temperature: number;
      }
    ): Promise<{ response?: string }>;
  };
  ASSETS: Fetcher;
  JWT_SECRET: string;
  VAPID_PRIVATE_KEY: string;
  /** Google service-account JSON for Firebase Cloud Messaging HTTP v1. */
  FCM_SERVICE_ACCOUNT_JSON?: string;
  /** Public Firebase web API key; defaults to the project key below. Not a secret. */
  FIREBASE_API_KEY?: string;
  FIREBASE_PROJECT_ID?: string;
  /** Cloudflare Realtime TURN key credentials; secrets stay in the Worker. */
  TURN_KEY_ID?: string;
  TURN_KEY_API_TOKEN?: string;
  CHAT_ROOMS: DurableObjectNamespaceLike;
  /** Beta update feed storage: Workers KV (free tier). R2 is optional and used only if bound. */
  APP_UPDATES_KV?: KVNamespaceLike;
  APP_UPDATES?: R2BucketLike;
  /** Dedicated private chat attachment bucket; never reuse APP_UPDATES. */
  CHAT_ATTACHMENTS?: AttachmentR2Bucket;
}
interface R2ObjectLike { body: ReadableStream<Uint8Array>; text(): Promise<string>; }
interface R2ObjectHeadLike { size: number; }
interface KVNamespaceLike {
  get(key: string, type: "stream"): Promise<ReadableStream<Uint8Array> | null>;
  get(key: string, type: "text"): Promise<string | null>;
}
interface R2BucketLike { get(key: string): Promise<R2ObjectLike | null>; head(key: string): Promise<R2ObjectHeadLike | null>; }
interface DurableObjectNamespaceLike { idFromName(name: string): unknown; get(id: unknown): { fetch(input: Request | string, init?: RequestInit): Promise<Response> }; }
interface DurableObjectStateLike { acceptWebSocket(socket: WebSocket, tags?: string[]): void; getWebSockets(tag?: string): WebSocket[]; getTags?(socket: WebSocket): string[]; }

interface D1Database {
  prepare(query: string): D1PreparedStatement;
  batch<T = unknown>(statements: D1PreparedStatement[]): Promise<D1Result<T>[]>;
}
interface D1PreparedStatement {
  bind(...values: unknown[]): D1PreparedStatement;
  first<T = Record<string, unknown>>(): Promise<T | null>;
  all<T = Record<string, unknown>>(): Promise<D1Result<T>>;
  run<T = unknown>(): Promise<D1Result<T>>;
}
interface D1Result<T> { results: T[]; success: boolean; meta?: { changes?: number }; }

type UserRow = { id: string; username: string; public_username?: string | null; display_name: string; password_hash: string; password_salt: string; bio: string | null; profile_visibility?: "public" | "private"; status?: "Online" | "Busy" | "Idle"; created_at: string };
type ConversationRow = { id: string; peer_id?: string | null; title: string; is_group: number; created_at: string; updated_at: string; last_message: string | null; unread_count: number };
type MessageRow = { id: string; conversation_id: string; sender_id: string; text: string; created_at: string; attachment_name?: string | null; attachment_data_url?: string | null; attachment_id?: string | null; edited_at?: string | null; deleted_at?: string | null; pinned_at?: string | null; reactions?: string | null; reply_to_message_id?: string | null; reply_to_text?: string | null; reply_to_sender_id?: string | null };

export const DEFAULT_FIREBASE_API_KEY = "AIzaSyBLjRp-lu3hIV7YYppku_adgNWURmSzhRQ";
const DEFAULT_FIREBASE_PROJECT_ID = "nightowler-15dd5";
// __Host- requires Secure, Path=/, and no Domain attribute; prevents sibling-subdomain cookie injection.
const SESSION_COOKIE = "__Host-hangowler_session";
const sessionCookie = (token: string, clear = false) => `${SESSION_COOKIE}=${clear ? "" : token}; Path=/; HttpOnly; Secure; SameSite=Strict; Max-Age=${clear ? 0 : 60 * 60 * 24 * 30}`;
function cookieValue(request: Request, name: string): string {
  return (request.headers.get("cookie") ?? "").split(";").map(part => part.trim()).find(part => part.startsWith(`${name}=`))?.slice(name.length + 1) ?? "";
}
const json = (data: unknown, status = 200, headers: Record<string,string> = {}) => new Response(JSON.stringify(data), {
  status, headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store", ...SECURITY_HEADERS, ...headers }
});
const error = (message: string, status = 400) => json({ error: message }, status);
const id = () => crypto.randomUUID();
const now = () => new Date().toISOString();

function describeLoginDevice(userAgent: string): { deviceName: string; platform: string } {
  const ua = userAgent.slice(0, 500);
  const platform = /Android/i.test(ua) ? "Android" : /iPhone|iPad|iPod/i.test(ua) ? "iOS" : /Windows/i.test(ua) ? "Windows" : /Macintosh|Mac OS/i.test(ua) ? "macOS" : /Linux/i.test(ua) ? "Linux" : "Web";
  const browser = /Edg/i.test(ua) && ua.includes("Edg/") ? "Edge" : ua.includes("Firefox/") ? "Firefox" : ua.includes("Chrome/") ? "Chrome" : ua.includes("Safari/") ? "Safari" : "App";
  return { deviceName: platform === "Android" || platform === "iOS" ? platform + " device" : browser + " on " + platform, platform };
}

async function createSessionToken(user: UserRow, request: Request, env: Env): Promise<string> {
  const sessionId = id();
  const createdAt = now();
  const expiresAt = new Date(Date.now() + 30 * 24 * 60 * 60 * 1000).toISOString();
  const userAgent = (request.headers.get("user-agent") || "Unknown device").slice(0, 500);
  const device = describeLoginDevice(userAgent);
  await env.DB.prepare("INSERT INTO auth_sessions (id,user_id,device_name,platform,user_agent,created_at,last_seen_at,expires_at) VALUES (?,?,?,?,?,?,?,?)")
    .bind(sessionId, user.id, device.deviceName, device.platform, userAgent, createdAt, createdAt, expiresAt).run();
  return signToken(user, env.JWT_SECRET, Math.floor(Date.now() / 1000), sessionId);
}

const CALL_SIGNAL_TYPES = ["offer", "answer", "ice-candidate", "reject", "hangup", "busy"];
/** Whitelist-validate a call signal. Returns a sanitized copy, or null when anything is malformed. */
export function cleanCallSignal(value: unknown): Record<string, unknown> | null {
  if (!value || typeof value !== "object") return null;
  const raw = value as Record<string, unknown>;
  const type = typeof raw.type === "string" ? raw.type : "";
  if (!CALL_SIGNAL_TYPES.includes(type)) return null;
  const callId = typeof raw.callId === "string" ? raw.callId : "";
  if (!/^[A-Za-z0-9_-]{8,64}$/.test(callId)) return null;
  const out: Record<string, unknown> = { type, callId };
  if (type === "offer" || type === "answer") {
    if (typeof raw.sdp !== "string" || !raw.sdp || raw.sdp.length > 12000) return null;
    out.sdp = raw.sdp;
    if (type === "offer") {
      if (raw.media !== "audio" && raw.media !== "video") return null;
      out.media = raw.media;
    }
  }
  if (type === "ice-candidate") {
    const c = raw.candidate as Record<string, unknown> | null;
    if (!c || typeof c !== "object" || typeof c.candidate !== "string" || c.candidate.length > 2000) return null;
    const mid = c.sdpMid ?? null; const index = c.sdpMLineIndex ?? null;
    if ((mid !== null && (typeof mid !== "string" || mid.length > 64)) || (index !== null && (!Number.isInteger(index) || (index as number) < 0 || (index as number) > 16))) return null;
    out.candidate = { candidate: c.candidate, sdpMid: mid, sdpMLineIndex: index };
  }
  return out;
}

async function cloudAttachmentSchemaReady(db: D1Database): Promise<boolean> {
  try {
    const tables = await db.prepare("SELECT name FROM sqlite_master WHERE type='table' AND name IN ('attachment_uploads','attachment_upload_parts','attachments','attachment_storage_budget','attachment_budget_events','attachment_deletion_jobs')").all<{name:string}>();
    const present = new Set((tables.results ?? []).map(row=>row.name));
    if (!["attachment_uploads","attachment_upload_parts","attachments","attachment_storage_budget","attachment_budget_events","attachment_deletion_jobs"].every(name=>present.has(name))) return false;
    const messageColumns = await db.prepare("PRAGMA table_info(messages)").all<{name:string}>();
    const attachmentColumns = await db.prepare("PRAGMA table_info(attachments)").all<{name:string}>();
    const uploadColumns = await db.prepare("PRAGMA table_info(attachment_uploads)").all<{name:string}>();
    const uploadColumnNames = new Set((uploadColumns.results ?? []).map(column=>column.name));
    return (messageColumns.results ?? []).some(column=>column.name==="attachment_id")
      && (attachmentColumns.results ?? []).some(column=>column.name==="message_id")
      && ["final_attachment_id","final_message_id","final_message_text","final_created_at"].every(name=>uploadColumnNames.has(name));
  } catch {
    return false;
  }
}

async function authUser(request: Request, env: Env): Promise<UserRow | null> {
  const token = cookieValue(request, SESSION_COOKIE);
  if (!token) return null;
  const userId = await verifyToken(token, env.JWT_SECRET);
  if (!userId) return null;
  const sessionId = tokenSessionId(token);
  if (sessionId) {
    const activeSession = await env.DB.prepare("SELECT id FROM auth_sessions WHERE id = ? AND user_id = ? AND revoked_at IS NULL AND expires_at > ?").bind(sessionId, userId, now()).first<{ id: string }>();
    if (!activeSession) return null;
    await env.DB.prepare("UPDATE auth_sessions SET last_seen_at = ? WHERE id = ?").bind(now(), sessionId).run();
  }
  // A database failure must surface as a 500 (handled by the top-level catch), not as a 401:
  // clients treat 401 as "signed out" and would drop a perfectly valid session.
  const user = await env.DB.prepare("SELECT id, username, public_username, display_name, password_hash, password_salt, bio, profile_visibility, status, created_at FROM users WHERE id = ?").bind(userId).first<UserRow>();
  if (!user) return null;
  // Email-identifier legacy sessions are proof-only until Firebase confirms the same
  // email address. This also revokes access for old full-session cookies created
  // before the migration gate was introduced.
  if (user.username.includes("@")) {
    const linkedIdentity = await env.DB.prepare("SELECT 1 AS ok FROM firebase_identities WHERE user_id = ?").bind(userId).first<{ ok: number }>();
    if (!linkedIdentity) return null;
  }
  return user;
}
const MAX_JSON_BODY_BYTES = 1024 * 1024;

async function body(request: Request): Promise<Record<string, unknown> | null> {
  const declaredLength = Number(request.headers.get("content-length") ?? 0);
  if (Number.isFinite(declaredLength) && declaredLength > MAX_JSON_BODY_BYTES) return null;
  if (!request.body) return null;
  const reader = request.body.getReader();
  const chunks: Uint8Array[] = [];
  let total = 0;
  try {
    while (true) {
      const { done, value } = await reader.read();
      if (done) break;
      total += value.byteLength;
      if (total > MAX_JSON_BODY_BYTES) {
        await reader.cancel();
        return null;
      }
      chunks.push(value);
    }
  } catch {
    return null;
  }
  try {
    const bytes = new Uint8Array(total);
    let offset = 0;
    for (const chunk of chunks) { bytes.set(chunk, offset); offset += chunk.byteLength; }
    const value: unknown = JSON.parse(new TextDecoder().decode(bytes));
    return value && typeof value === "object" && !Array.isArray(value)
      ? value as Record<string, unknown>
      : null;
  } catch {
    return null;
  }
}
function publicUser(user: UserRow) {
  return { id: user.id, username: user.public_username?.trim() ?? "", displayName: user.display_name?.trim() || user.public_username?.trim() || "HangOwler member", bio: user.bio ?? "", profileVisibility: user.profile_visibility ?? "public", status: user.status ?? "Online" };
}


function base64Url(bytes: Uint8Array): string {
  let binary = ""; for (const byte of bytes) binary += String.fromCharCode(byte);
  return btoa(binary).replace(/=/g, "").replace(/\+/g, "-").replace(/\//g, "_");
}
function pemBytes(pem: string): ArrayBuffer {
  const body = pem.replace(/-----BEGIN PRIVATE KEY-----|-----END PRIVATE KEY-----|\s/g, "");
  const binary = atob(body); const bytes = new Uint8Array(binary.length);
  for (let i=0;i<binary.length;i++) bytes[i]=binary.charCodeAt(i);
  return bytes.buffer;
}
let fcmAccessToken: { token: string; expiresAt: number } | null = null;
async function getFcmAccessToken(env: Env): Promise<string> {
  if (!env.FCM_SERVICE_ACCOUNT_JSON) throw new Error("FCM_SERVICE_ACCOUNT_JSON is not configured.");
  if (fcmAccessToken && fcmAccessToken.expiresAt > Date.now()+60000) return fcmAccessToken.token;
  const account = JSON.parse(env.FCM_SERVICE_ACCOUNT_JSON) as {client_email?:string;private_key?:string;token_uri?:string;project_id?:string};
  if (!account.client_email || !account.private_key || !account.project_id) throw new Error("Firebase service-account JSON is incomplete.");
  const issued = Math.floor(Date.now()/1000);
  const header = base64Url(new TextEncoder().encode(JSON.stringify({alg:"RS256",typ:"JWT"})));
  const claim = base64Url(new TextEncoder().encode(JSON.stringify({iss:account.client_email,scope:"https://www.googleapis.com/auth/firebase.messaging",aud:account.token_uri || "https://oauth2.googleapis.com/token",iat:issued,exp:issued+3600})));
  const unsigned = header+"."+claim;
  const key = await crypto.subtle.importKey("pkcs8",pemBytes(account.private_key),{name:"RSASSA-PKCS1-v1_5",hash:"SHA-256"},false,["sign"]);
  const signature = await crypto.subtle.sign("RSASSA-PKCS1-v1_5",key,new TextEncoder().encode(unsigned));
  const assertion = unsigned+"."+base64Url(new Uint8Array(signature));
  const response = await fetch(account.token_uri || "https://oauth2.googleapis.com/token",{method:"POST",headers:{"content-type":"application/x-www-form-urlencoded"},body:new URLSearchParams({grant_type:"urn:ietf:params:oauth:grant-type:jwt-bearer",assertion})});
  const data = await response.json() as {access_token?:string;expires_in?:number;error?:string};
  if (!response.ok || !data.access_token) throw new Error("Firebase OAuth token request failed: "+(data.error || response.status));
  fcmAccessToken={token:data.access_token,expiresAt:Date.now()+(data.expires_in || 3600)*1000};
  return data.access_token;
}
async function sendFcmConversationPushes(env: Env, conversationId: string, senderId: string, messageText: string): Promise<void> {
  const devices = await env.DB.prepare("SELECT d.id, d.token FROM fcm_device_tokens d JOIN conversation_members m ON m.user_id=d.user_id WHERE m.conversation_id=? AND m.user_id!=? AND NOT EXISTS (SELECT 1 FROM conversation_prefs cp WHERE cp.conversation_id=m.conversation_id AND cp.user_id=m.user_id AND cp.muted_until > ?) AND NOT EXISTS (SELECT 1 FROM user_blocks ub WHERE (ub.blocker_id=m.user_id AND ub.blocked_id=?) OR (ub.blocker_id=? AND ub.blocked_id=m.user_id))").bind(conversationId,senderId,now(),senderId,senderId).all<{id:string;token:string}>();
  if (!devices.results?.length) return;
  const account = env.FCM_SERVICE_ACCOUNT_JSON ? JSON.parse(env.FCM_SERVICE_ACCOUNT_JSON) as {project_id?:string} : null;
  if (!account?.project_id) { console.warn("FCM service account is not configured; Android push delivery is pending."); return; }
  const conversationKind = await env.DB.prepare("SELECT is_group FROM conversations WHERE id=?").bind(conversationId).first<{is_group:number}>();
  const isGroup = conversationKind?.is_group ? "true" : "false";
  const accessToken = await getFcmAccessToken(env);
  await Promise.all(devices.results.map(async device => {
    const response = await fetch("https://fcm.googleapis.com/v1/projects/"+account.project_id+"/messages:send",{method:"POST",headers:{authorization:"Bearer "+accessToken,"content-type":"application/json"},body:JSON.stringify({message:{token:device.token,android:{priority:"HIGH"},data:{title:"New HangOwler message",body:messageText.slice(0,180),conversationId,isGroup,url:"/#chat-"+conversationId}}})});
    if (response.status===404 || response.status===400) {
      const result = await response.clone().json().catch(()=>({})) as {error?:{details?:Array<{errorCode?:string}>}};
      if (response.status===404 || JSON.stringify(result).includes("UNREGISTERED")) await env.DB.prepare("DELETE FROM fcm_device_tokens WHERE id=?").bind(device.id).run();
      else console.warn("FCM rejected a device notification:",response.status);
    } else if (!response.ok) console.warn("FCM delivery failed:",response.status,await response.text());
  }));
}


async function sendFcmIncomingCallPush(
  env: Env,
  recipientId: string,
  conversationId: string,
  callId: string,
  callerId: string,
  callerName: string,
  media: "audio" | "video",
): Promise<void> {
  const devices = await env.DB.prepare("SELECT id,token FROM fcm_device_tokens WHERE user_id=?")
    .bind(recipientId).all<{id:string;token:string}>();
  if (!devices.results?.length) return;
  if (!env.FCM_SERVICE_ACCOUNT_JSON) {
    console.warn("FCM service account is not configured; incoming-call push delivery is pending.");
    return;
  }
  const account = JSON.parse(env.FCM_SERVICE_ACCOUNT_JSON) as {project_id?:string};
  if (!account.project_id) return;
  const accessToken = await getFcmAccessToken(env);
  const title = media === "video" ? "Incoming video call" : "Incoming audio call";
  const body = callerName + " is calling you";
  await Promise.all(devices.results.map(async device => {
    const response = await fetch("https://fcm.googleapis.com/v1/projects/" + account.project_id + "/messages:send", {
      method: "POST",
      headers: { authorization: "Bearer " + accessToken, "content-type": "application/json" },
      body: JSON.stringify({
        message: {
          token: device.token,
          android: { priority: "HIGH", ttl: "45s" },
          data: { kind: "call-incoming", title, body, conversationId, callId, callerId, callerName, media },
        },
      }),
    });
    if (response.status === 404 || response.status === 400) {
      const result = await response.clone().json().catch(() => ({})) as {error?:{details?:Array<{errorCode?:string}>}};
      if (response.status === 404 || JSON.stringify(result).includes("UNREGISTERED")) {
        await env.DB.prepare("DELETE FROM fcm_device_tokens WHERE id=?").bind(device.id).run();
      } else {
        console.warn("FCM rejected an incoming-call notification:", response.status);
      }
    } else if (!response.ok) {
      console.warn("FCM incoming-call delivery failed:", response.status, await response.text());
    }
  }));
}

async function sendUserPush(env: Env, userId: string, title: string, messageText: string, url: string, tag: string): Promise<void> {
  const fcmDelivery = (async () => {
    const devices = await env.DB.prepare("SELECT id,token FROM fcm_device_tokens WHERE user_id=?").bind(userId).all<{id:string;token:string}>();
    if (!devices.results?.length || !env.FCM_SERVICE_ACCOUNT_JSON) return;
    const account = JSON.parse(env.FCM_SERVICE_ACCOUNT_JSON) as {project_id?:string};
    if (!account.project_id) return;
    const accessToken = await getFcmAccessToken(env);
    await Promise.all(devices.results.map(async device => {
      const response = await fetch("https://fcm.googleapis.com/v1/projects/"+account.project_id+"/messages:send",{method:"POST",headers:{authorization:"Bearer "+accessToken,"content-type":"application/json"},body:JSON.stringify({message:{token:device.token,android:{priority:"HIGH"},data:{title,body:messageText.slice(0,180),url,tag}}})});
      if (response.status===404 || response.status===400) {
        const result = await response.clone().json().catch(()=>({})) as {error?:{details?:Array<{errorCode?:string}>}};
        if (response.status===404 || JSON.stringify(result).includes("UNREGISTERED")) await env.DB.prepare("DELETE FROM fcm_device_tokens WHERE id=?").bind(device.id).run();
        else console.warn("FCM rejected an invitation notification:",response.status);
      } else if (!response.ok) console.warn("FCM invitation notification failed:",response.status,await response.text());
    }));
  })().catch(cause => console.warn("FCM invitation notification failed",cause));
  const webPushDelivery = (async () => {
    const [keyRow, recipients] = await Promise.all([
      env.DB.prepare("SELECT value FROM app_settings WHERE key=?").bind("vapid_public_key").first<{value:string}>(),
      env.DB.prepare("SELECT id,endpoint,p256dh,auth FROM push_subscriptions WHERE user_id=?").bind(userId).all<{id:string;endpoint:string;p256dh:string;auth:string}>()
    ]);
    if (!keyRow?.value || !env.VAPID_PRIVATE_KEY || !recipients.results?.length) return;
    const { buildPushPayload } = await import("@block65/webcrypto-web-push");
    const vapid: VapidKeys = { subject: "mailto:support@hangowler.app", publicKey: keyRow.value, privateKey: env.VAPID_PRIVATE_KEY };
    await Promise.all(recipients.results.map(async row => {
      const subscription: PushSubscription = { endpoint:row.endpoint, expirationTime:null, keys:{p256dh:row.p256dh,auth:row.auth} };
      try {
        const payload = await buildPushPayload({data:JSON.stringify({title,body:messageText.slice(0,180),url,tag})},subscription,vapid);
        const response = await fetch(row.endpoint,payload);
        if (response.status===404 || response.status===410) await env.DB.prepare("DELETE FROM push_subscriptions WHERE id=?").bind(row.id).run();
        else if (!response.ok) console.warn("Web push invitation notification failed:",response.status);
      } catch (cause) { console.warn("Web push invitation notification failed",cause); }
    }));
  })().catch(cause => console.warn("Web push invitation notification failed",cause));
  await Promise.all([fcmDelivery,webPushDelivery]);
}

// True when, in a private chat, either person has blocked the other.
async function privateChatBlocked(env: Env, conversationId: string, userId: string): Promise<boolean> {
  const row = await env.DB.prepare("SELECT 1 AS ok FROM conversations c JOIN conversation_members m ON m.conversation_id = c.id AND m.user_id != ? JOIN user_blocks b ON (b.blocker_id = ? AND b.blocked_id = m.user_id) OR (b.blocked_id = ? AND b.blocker_id = m.user_id) WHERE c.id = ? AND c.is_group = 0").bind(userId, userId, userId, conversationId).first();
  return Boolean(row);
}
// Records that the user was just active; at most one write per minute.
async function touchLastSeen(env: Env, userId: string): Promise<void> {
  try { await env.DB.prepare("UPDATE users SET last_seen_at = ? WHERE id = ? AND (last_seen_at IS NULL OR last_seen_at < ?)").bind(now(), userId, new Date(Date.now() - 60_000).toISOString()).run(); } catch { /* presence is best effort */ }
}
async function sendConversationPushes(env: Env, conversationId: string, senderId: string, messageText: string): Promise<void> {
  const fcmDelivery = sendFcmConversationPushes(env, conversationId, senderId, messageText).catch(cause => console.warn('FCM push delivery failed', cause));
  const [keyRow, recipients] = await Promise.all([
    env.DB.prepare("SELECT value FROM app_settings WHERE key = 'vapid_public_key'").first<{value:string}>(),
    env.DB.prepare("SELECT p.id, p.endpoint, p.p256dh, p.auth FROM push_subscriptions p JOIN conversation_members m ON m.user_id = p.user_id WHERE m.conversation_id = ? AND p.user_id != ? AND NOT EXISTS (SELECT 1 FROM conversation_prefs cp WHERE cp.conversation_id = m.conversation_id AND cp.user_id = m.user_id AND cp.muted_until > ?) AND NOT EXISTS (SELECT 1 FROM user_blocks ub WHERE (ub.blocker_id = m.user_id AND ub.blocked_id = ?) OR (ub.blocker_id = ? AND ub.blocked_id = m.user_id))").bind(conversationId, senderId, now(), senderId, senderId).all<{id:string;endpoint:string;p256dh:string;auth:string}>()
  ]);
  if (!keyRow?.value || !env.VAPID_PRIVATE_KEY || !recipients.results?.length) { await fcmDelivery; return; }
  const { buildPushPayload } = await import("@block65/webcrypto-web-push");
  const vapid: VapidKeys = { subject: "mailto:support@hangowler.app", publicKey: keyRow.value, privateKey: env.VAPID_PRIVATE_KEY };
  await Promise.all((recipients.results ?? []).map(async (row) => {
    const subscription: PushSubscription = { endpoint: row.endpoint, expirationTime: null, keys: { p256dh: row.p256dh, auth: row.auth } };
    try {
      const payload = await buildPushPayload({ data: JSON.stringify({ title: "New HangOwler message", body: messageText.slice(0, 180), url: "/#chat-" + conversationId, tag: "hangowler-" + conversationId }) }, subscription, vapid);
      const response = await fetch(row.endpoint, payload);
      if (response.status === 404 || response.status === 410) await env.DB.prepare("DELETE FROM push_subscriptions WHERE id = ?").bind(row.id).run();
      else if (!response.ok) console.warn("Push provider returned", response.status);
    } catch (cause) { console.warn("Push delivery failed", cause); }
  }));
  await fcmDelivery;
}

async function readUpdateObject(env: Env, key: string): Promise<ReadableStream<Uint8Array> | null> {
  const fromKv = env.APP_UPDATES_KV ? await env.APP_UPDATES_KV.get(key, "stream") : null;
  if (fromKv) return fromKv;
  const fromR2 = env.APP_UPDATES ? await env.APP_UPDATES.get(key) : null;
  return fromR2?.body ?? null;
}

const NATIVE_APK_KV_CHUNK_BYTES = 20 * 1024 * 1024;
const NATIVE_APK_KV_MAX_CHUNKS = 64;

function isNativeApkChunkManifest(value: any): boolean {
  if (!value || value.apkStorage !== "kv-chunks") return false;
  const prefix = value.apkKeyPrefix;
  const count = value.chunkCount;
  const chunkSize = value.chunkSizeBytes;
  const size = value.sizeBytes;
  return typeof prefix === "string" &&
    /^nativebeta-release-[A-Za-z0-9._-]+$/.test(prefix) &&
    Number.isInteger(count) && count >= 1 && count <= NATIVE_APK_KV_MAX_CHUNKS &&
    Number.isInteger(chunkSize) && chunkSize > 0 && chunkSize <= NATIVE_APK_KV_CHUNK_BYTES &&
    Number.isSafeInteger(size) && size > 0 &&
    count === Math.ceil(size / chunkSize);
}

/** Streams bounded KV values in order, keeping APK downloads below the 25 MiB/value limit. */
function nativeApkChunksStream(env: Env, prefix: string, count: number, expectedBytes: number): ReadableStream<Uint8Array> | null {
  if (!env.APP_UPDATES_KV) return null;
  let nextChunk = 0;
  let sent = 0;
  let reader: ReadableStreamDefaultReader<Uint8Array> | null = null;
  return new ReadableStream<Uint8Array>({
    async pull(controller) {
      try {
        while (true) {
          if (!reader) {
            if (nextChunk >= count) {
              // Fail loudly instead of delivering a truncated or padded APK as if it were complete.
              if (sent !== expectedBytes) throw new Error("NativeBeta APK chunks do not add up to the published size.");
              controller.close();
              return;
            }
            const key = prefix + "-part-" + String(nextChunk).padStart(4, "0");
            const stream = await env.APP_UPDATES_KV!.get(key, "stream");
            if (!stream) throw new Error("A NativeBeta APK chunk is missing.");
            reader = stream.getReader();
            nextChunk += 1;
          }
          const part = await reader.read();
          if (part.done) {
            reader.releaseLock();
            reader = null;
            continue;
          }
          sent += part.value.byteLength;
          if (sent > expectedBytes) throw new Error("NativeBeta APK chunks exceed the published size.");
          controller.enqueue(part.value);
          return;
        }
      } catch (cause) {
        controller.error(cause);
      }
    },
    async cancel(reason) {
      if (reader) await reader.cancel(reason);
    }
  });
}

async function authRateLimitHash(secret: string, scope: string, value: string): Promise<string> {
  const bytes = new TextEncoder().encode(`${secret}:${scope}:${value}`);
  const digest = await crypto.subtle.digest("SHA-256", bytes);
  return Array.from(new Uint8Array(digest), byte => byte.toString(16).padStart(2, "0")).join("");
}

/** D1-backed per-username and per-IP throttling for password authentication. */
async function consumeUsernameLoginLimit(env: Env, username: string, ip: string): Promise<boolean> {
  const timestamp = Math.floor(Date.now() / 1000);
  const windowSeconds = 15 * 60;
  const blockedUntil = timestamp + windowSeconds;
  const keys = [
    await authRateLimitHash(env.JWT_SECRET, "username", username),
    await authRateLimitHash(env.JWT_SECRET, "ip", ip)
  ];
  for (const key of keys) {
    await env.DB.prepare(`
      INSERT INTO auth_login_attempts (key_hash, window_started_at, attempts, blocked_until)
      VALUES (?, ?, 1, 0)
      ON CONFLICT(key_hash) DO UPDATE SET
        attempts = CASE WHEN auth_login_attempts.window_started_at <= ? THEN 1 ELSE auth_login_attempts.attempts + 1 END,
        blocked_until = CASE WHEN auth_login_attempts.window_started_at <= ? THEN 0
          WHEN auth_login_attempts.attempts + 1 >= 8 THEN ? ELSE auth_login_attempts.blocked_until END,
        window_started_at = CASE WHEN auth_login_attempts.window_started_at <= ? THEN ? ELSE auth_login_attempts.window_started_at END
    `).bind(key, timestamp, timestamp - windowSeconds, timestamp - windowSeconds, blockedUntil, timestamp - windowSeconds, timestamp).run();
    const row = await env.DB.prepare("SELECT blocked_until FROM auth_login_attempts WHERE key_hash = ?").bind(key).first<{ blocked_until: number }>();
    if (Number(row?.blocked_until ?? 0) > timestamp) return false;
  }
  return true;
}

async function route(request: Request, env: Env): Promise<Response> {
  const url = new URL(request.url);
  const path = url.pathname;
  if (path.startsWith("/api/") && !["GET", "HEAD", "OPTIONS"].includes(request.method)) {
    const origin = request.headers.get("origin");
    if (!origin || origin !== url.origin) return error("Cross-origin request blocked.", 403);
  }
  if (request.method === "GET" && path === "/api/app-update") {
    // Metadata is small text. Read it as text rather than forwarding a KV/R2 stream,
    // then validate and re-serialize it so the public endpoint always returns one
    // well-formed JSON document (never stream framing or trailing bytes).
    const updateText = env.APP_UPDATES_KV
      ? await env.APP_UPDATES_KV.get("latest.json", "text")
      : await env.APP_UPDATES?.get("latest.json").then((object) => object?.text() ?? null);
    if (!updateText) return error("No beta update has been published.", 404);
    let metadata: unknown;
    try { metadata = JSON.parse(updateText.replace(/^\uFEFF/, "").trim()); }
    catch { return error("Published beta update metadata is invalid.", 503); }
    if (!metadata || typeof metadata !== "object" || !Number.isInteger((metadata as any).versionCode) ||
        typeof (metadata as any).versionName !== "string" || !/^[0-9a-f]{64}$/.test((metadata as any).sha256 ?? "")) {
      return error("Published beta update metadata is incomplete.", 503);
    }
    if ((metadata as any).apkStorage === "kv-chunks" && !isNativeApkChunkManifest(metadata)) {
      return error("Published beta APK chunk metadata is invalid.", 503);
    }
    return json(metadata, 200, { "cache-control": "no-store" });
  }
  if ((request.method === "GET" || request.method === "HEAD") && path === "/api/app-update/apk") {
    // The currently distributed EAS/Capacitor APK still calls the legacy route.
    // During the NativeBeta migration, latest.json points at the same bounded KV
    // chunks as nativebeta-latest.json so the installed app can receive its first
    // Kotlin APK without requiring a manual reinstall.
    if (env.APP_UPDATES_KV) {
      const updateText = await env.APP_UPDATES_KV.get("latest.json", "text");
      if (updateText) {
        let metadata: Record<string, unknown>;
        try { metadata = JSON.parse(updateText.replace(/^\uFEFF/, "").trim()) as Record<string, unknown>; }
        catch { return error("Published beta update metadata is invalid.", 503); }
        if (metadata.apkStorage === "kv-chunks") {
          if (!isNativeApkChunkManifest(metadata)) return error("Published beta APK chunk metadata is invalid.", 503);
          const headers = {
            "content-type": "application/vnd.android.package-archive",
            "content-disposition": 'attachment; filename="HangOwler-beta.apk"',
            "content-length": String(metadata.sizeBytes),
            "cache-control": "no-store",
            ...SECURITY_HEADERS
          };
          if (request.method === "HEAD") return new Response(null, { headers });
          const stream = nativeApkChunksStream(env, metadata.apkKeyPrefix as string, metadata.chunkCount as number, metadata.sizeBytes as number);
          if (!stream) return error("Beta APK storage is unavailable.", 503);
          return new Response(stream, { headers });
        }
      }
    }
    const legacyHeaders = { "content-type": "application/vnd.android.package-archive", "content-disposition": 'attachment; filename="HangOwler-beta.apk"', "cache-control": "no-store", ...SECURITY_HEADERS };
    if (request.method === "HEAD") {
      const head = env.APP_UPDATES ? await env.APP_UPDATES.head("latest.apk") : null;
      if (!head) return error("No beta APK has been published.", 404);
      return new Response(null, { headers: { ...legacyHeaders, "content-length": String(head.size) } });
    }
    const apk = await readUpdateObject(env, "latest.apk");
    if (!apk) return error("No beta APK has been published.", 404);
    return new Response(apk, { headers: legacyHeaders });
  }
  // NativeBeta has its own manifest, while the legacy Capacitor endpoints above
  // intentionally bridge the currently installed EAS APK to this same signed release.
  if ((request.method === "GET" || request.method === "HEAD") && path === "/api/nativebeta/app-update") {
    const updateText = env.APP_UPDATES_KV
      ? await env.APP_UPDATES_KV.get("nativebeta-latest.json", "text")
      : await env.APP_UPDATES?.get("nativebeta-latest.json").then((object) => object?.text() ?? null);
    if (!updateText) return error("No nativebeta update has been published.", 404);
    let metadata: unknown;
    try { metadata = JSON.parse(updateText.replace(/^\uFEFF/, "").trim()); }
    catch { return error("Published nativebeta update metadata is invalid.", 503); }
    if (!metadata || typeof metadata !== "object" || !Number.isInteger((metadata as any).versionCode) ||
        typeof (metadata as any).versionName !== "string" || !/^[0-9a-f]{64}$/.test((metadata as any).sha256 ?? "") ||
        !Number.isSafeInteger((metadata as any).sizeBytes) || (metadata as any).sizeBytes <= 0 ||
        (metadata as any).sizeBytes > 1024 * 1024 * 1024) {
      return error("Published nativebeta update metadata is incomplete.", 503);
    }
    if ((metadata as any).apkStorage === "kv-chunks" && !isNativeApkChunkManifest(metadata)) {
      return error("Published nativebeta APK chunk metadata is invalid.", 503);
    }
    return json(metadata, 200, { "cache-control": "no-store" });
  }
  if ((request.method === "GET" || request.method === "HEAD") && path === "/api/nativebeta/app-update/apk") {
    if (env.APP_UPDATES_KV) {
      const updateText = await env.APP_UPDATES_KV.get("nativebeta-latest.json", "text");
      if (updateText) {
        let metadata: Record<string, unknown>;
        try { metadata = JSON.parse(updateText.replace(/^\uFEFF/, "").trim()) as Record<string, unknown>; }
        catch { return error("Published nativebeta update metadata is invalid.", 503); }
        if (metadata.apkStorage === "kv-chunks") {
          if (!isNativeApkChunkManifest(metadata)) return error("Published nativebeta APK chunk metadata is invalid.", 503);
          const headers = {
            "content-type": "application/vnd.android.package-archive",
            "content-disposition": 'attachment; filename="HangOwler-nativebeta.apk"',
            "content-length": String(metadata.sizeBytes),
            "cache-control": "no-store",
            ...SECURITY_HEADERS
          };
          if (request.method === "HEAD") return new Response(null, { headers });
          const stream = nativeApkChunksStream(env, metadata.apkKeyPrefix as string, metadata.chunkCount as number, metadata.sizeBytes as number);
          if (!stream) return error("Nativebeta APK storage is unavailable.", 503);
          return new Response(stream, { headers });
        }
      }
    }
    const nativebetaHeaders = { "content-type": "application/vnd.android.package-archive", "content-disposition": 'attachment; filename="HangOwler-nativebeta.apk"', "cache-control": "no-store", ...SECURITY_HEADERS };
    if (request.method === "HEAD") {
      const head = env.APP_UPDATES ? await env.APP_UPDATES.head("nativebeta-latest.apk") : null;
      if (!head) return error("No nativebeta APK has been published.", 404);
      return new Response(null, { headers: { ...nativebetaHeaders, "content-length": String(head.size) } });
    }
    const apk = await readUpdateObject(env, "nativebeta-latest.apk");
    if (!apk) return error("No nativebeta APK has been published.", 404);
    return new Response(apk, { headers: nativebetaHeaders });
  }
  if (request.method === "POST" && path === "/api/ai/chat") {
    const user = await authUser(request, env);
    if (!user) return error("Sign in to use Owler Ai.", 401);
    if (!env.AI) return error("Owler Ai is not configured on this Worker yet.", 503);
    const input = await body(request);
    const rawMessages = Array.isArray(input?.messages) ? input.messages : [];
    if (!rawMessages.length || rawMessages.length > 12) return error("Send between 1 and 12 recent messages.", 400);
    const messages: Array<{role:"user"|"assistant";content:string}> = [];
    let totalChars = 0;
    for (const raw of rawMessages) {
      if (!raw || typeof raw !== "object") return error("A message is invalid.", 400);
      const item = raw as Record<string, unknown>;
      if ((item.role !== "user" && item.role !== "assistant") || typeof item.content !== "string") return error("A message is invalid.", 400);
      const messageContent = item.content.trim();
      if (!messageContent || messageContent.length > 6000) return error("Each message must contain 1–6000 characters.", 400);
      totalChars += messageContent.length;
      messages.push({ role: item.role, content: messageContent });
    }
    if (totalChars > 24000 || messages[messages.length - 1]?.role !== "user") {
      return error("The conversation is too large or does not end with a user message.", 400);
    }
    try {
      const result = await env.AI.run("@cf/meta/llama-3.1-8b-instruct", {
        messages: [
          { role: "system", content: "You are Owler Ai, the helpful AI assistant inside HangOwler. Be clear, useful, respectful, and concise. Do not claim to access a user's HangOwler chats, contacts, calls, files, or private account data unless that information is explicitly included in the messages they submit." },
          ...messages
        ],
        max_tokens: 1024,
        temperature: 0.6
      });
      const answer = typeof result?.response === "string" ? result.response.trim() : "";
      if (!answer) return error("Owler Ai did not return a response. Please try again.", 502);
      return json({ answer, model: "@cf/meta/llama-3.1-8b-instruct", provider: "cloudflare-workers-ai" });
    } catch (cause) {
      console.error("Owler Ai inference failed", cause);
      return error("Owler Ai is temporarily unavailable. Please try again shortly.", 503);
    }
  }
  if (request.method === "GET" && path === "/api/health") return json({ ok: true, service: "HangOwler API", timestamp: now() });
  if (request.method === "GET" && path === "/api/push/public-key") {
    const setting = await env.DB.prepare("SELECT value FROM app_settings WHERE key = 'vapid_public_key'").first<{value:string}>();
    return setting?.value ? json({ publicKey: setting.value }) : error("Push notifications are not configured.", 503);
  }

  if (request.method === "POST" && path === "/api/auth/firebase") {
    // Fail closed with a useful server-readiness response before touching account
    // mappings. This prevents a missing production migration from surfacing as a
    // generic HTTP 500 after Firebase has already authenticated the person.
    try {
      const readiness = await env.DB.prepare(
        "SELECT name FROM sqlite_master WHERE type='table' AND name IN ('firebase_identities','auth_sessions')"
      ).all<{ name: string }>();
      const readyTables = new Set((readiness.results ?? []).map(row => row.name));
      const missingTables = ["firebase_identities", "auth_sessions"].filter(name => !readyTables.has(name));
      const userColumns = await env.DB.prepare("PRAGMA table_info(users)").all<{ name: string }>();
      const readyUserColumns = new Set((userColumns.results ?? []).map(column => column.name));
      const requiredUserColumns = [
        "id", "username", "public_username", "display_name", "password_hash",
        "password_salt", "bio", "profile_visibility", "status", "created_at"
      ];
      const missingUserColumns = requiredUserColumns.filter(name => !readyUserColumns.has(name));
      if (missingTables.length || missingUserColumns.length) {
        console.error("Firebase sign-in blocked: D1 account schema is incomplete", {
          missingTables,
          missingUserColumns
        });
        return error("Sign-in is temporarily unavailable because the account database update is incomplete. Your account has not been changed. Please try again after the server update.", 503);
      }
    } catch (cause) {
      console.error("Firebase sign-in could not verify D1 schema readiness", cause);
      return error("Sign-in is temporarily unavailable while the account database is checked. Your account has not been changed.", 503);
    }
    const input = await body(request);
    const idToken = typeof input?.idToken === "string" ? input.idToken : "";
    if (!idToken || idToken.length > 10000) return error("A valid Firebase sign-in token is required.", 401);
    const firebaseKey = env.FIREBASE_API_KEY || DEFAULT_FIREBASE_API_KEY;
    const firebaseProject = env.FIREBASE_PROJECT_ID || DEFAULT_FIREBASE_PROJECT_ID;
    if (!firebaseTokenIsForProject(idToken, firebaseProject)) {
      return error(`Firebase token project mismatch. The Worker expects project "${firebaseProject}". Check FIREBASE_PROJECT_ID and the Firebase project that issued this token.`, 401);
    }
    let lookup: Response;
    try {
      lookup = await fetch(`https://identitytoolkit.googleapis.com/v1/accounts:lookup?key=${firebaseKey}`, {
        method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ idToken })
      });
    } catch {
      return error("Firebase verification is temporarily unavailable. Please try again.", 503);
    }
    if (!lookup.ok) {
      const failure = await lookup.json().catch(() => null) as { error?: { message?: string } } | null;
      const reason = typeof failure?.error?.message === "string"
        ? failure.error.message.replace(/[^A-Za-z0-9_ .:-]/g, "").slice(0, 120)
        : "";
      return error(`Firebase Identity Toolkit rejected the ID token (HTTP ${lookup.status})${reason ? `: ${reason}` : ""}.`, 401);
    }
    const verified = await lookup.json().catch(() => null) as { users?: Array<{ localId?: string; email?: string; emailVerified?: boolean; displayName?: string; providerUserInfo?: Array<{ providerId?: string }> }> } | null;
    const identity = verified?.users?.[0];
    const providers = identity?.providerUserInfo?.map(item => item.providerId) ?? [];
    const provider = providers.includes("google.com") ? "google.com" : providers.includes("password") ? "password" : "";
    const firebaseUid = identity?.localId ?? "";
    const email = identity?.email?.trim().toLowerCase() ?? "";
    if (!firebaseUid || !email) {
      return error("Firebase did not return a verified account identity. Sign in again.", 403);
    }
    if (identity?.emailVerified !== true) {
      return error("Your email address is not verified yet. Verify it, then sign in again.", 403);
    }
    if (!["password", "google.com"].includes(provider)) {
      return error("This sign-in provider is not supported. Use email and password or Google sign-in.", 403);
    }
    const userSelect = "SELECT u.id, u.username, u.public_username, u.display_name, u.password_hash, u.password_salt, u.bio, u.profile_visibility, u.status, u.created_at FROM users u";
    const linked = await env.DB.prepare(`${userSelect} JOIN firebase_identities f ON f.user_id = u.id WHERE f.firebase_uid = ?`).bind(firebaseUid).first<UserRow>();
    let user = linked;
    if (!user) {
      // A verified Google sign-in proves control of the exact Google email address.
      // Allow that proof to upgrade a matching legacy email account directly, so a
      // returning Google user does not need a separate legacy-password session.
      // Email/password Firebase sign-ins still require the original HangOwler session.
      const existing = await env.DB.prepare("SELECT id FROM users WHERE lower(username) = ?").bind(email).first<{ id: string }>();
      if (existing) {
        if (provider !== "google.com") {
          const legacySessionToken = cookieValue(request, SESSION_COOKIE);
          const legacySessionUserId = legacySessionToken ? await verifyToken(legacySessionToken, env.JWT_SECRET) : null;
          if (!legacySessionUserId || legacySessionUserId !== existing.id) {
            return error("Sign in to your original HangOwler account first, then verify its email to finish upgrading it.", 409);
          }
        }
        try {
          await env.DB.prepare("INSERT INTO firebase_identities (firebase_uid, user_id, email, provider, created_at) VALUES (?, ?, ?, ?, ?)")
            .bind(firebaseUid, existing.id, email, provider, now()).run();
        } catch {
          return error("This email or Firebase account is already linked. Sign in to the account that was linked first.", 409);
        }
        user = await env.DB.prepare(`${userSelect} WHERE u.id = ?`).bind(existing.id).first<UserRow>();
        if (!user) return error("Could not finish upgrading your existing account. Please try again.", 500);
      } else {
      const salt = id();
      const hash = await passwordHash(id() + id(), salt);
      const displayName = (identity.displayName || email.split("@")[0]).trim().slice(0, 40) || "HangOwler User";
      const newUserId = id();
      const created = now();
      try {
        await env.DB.batch([
          env.DB.prepare("INSERT INTO users (id, username, display_name, password_hash, password_salt, created_at) VALUES (?, ?, ?, ?, ?, ?)")
            .bind(newUserId, email, displayName, hash, salt, created),
          env.DB.prepare("INSERT INTO firebase_identities (firebase_uid, user_id, email, provider, created_at) VALUES (?, ?, ?, ?, ?)")
            .bind(firebaseUid, newUserId, email, provider, created)
        ]);
      } catch {
        // Lost a race (same uid or same email created concurrently): fall back to the verified mapping only.
        const raced = await env.DB.prepare(`${userSelect} JOIN firebase_identities f ON f.user_id = u.id WHERE f.firebase_uid = ?`).bind(firebaseUid).first<UserRow>();
        if (!raced) return error("Could not create your HangOwler account. Please try again.", 409);
        user = raced;
      }
      if (!user) {
        user = await env.DB.prepare(`${userSelect} WHERE u.id = ?`).bind(newUserId).first<UserRow>();
        if (!user) return error("Could not create your HangOwler account.", 500);
      }
      }
    }
    // The Firebase identity may already be linked at this point. Keep session
    // creation failures explicit so clients do not mistake a schema/deployment
    // problem for a failed identity link and repeatedly create or relink accounts.
    let sessionToken: string;
    try {
      sessionToken = await createSessionToken(user, request, env);
    } catch (cause) {
      console.error("Firebase identity verified but secure session creation failed", cause);
      const detail = cause instanceof Error ? cause.message : String(cause);
      if (/no such table:\s*auth_sessions/i.test(detail)) {
        return error("Your Firebase account is linked, but secure device sessions are not ready on the server. Please try again after the server update.", 503);
      }
      return error("Your Firebase account is linked, but HangOwler could not start a secure session. Please try signing in again.", 503);
    }
    return json({ user: publicUser(user), usernameRequired: !validUsername(user.public_username) }, 200, { "set-cookie": sessionCookie(sessionToken) });
  }

  if (request.method === "POST" && path === "/api/auth/username-login") {
    const input = await body(request);
    const username = typeof input?.username === "string" ? input.username.trim().replace(/^@/, "").toLowerCase() : "";
    const password = typeof input?.password === "string" ? input.password : "";
    if (!/^[a-z0-9_]{3,24}$/.test(username) || !password || password.length > 1024) {
      return error("Incorrect username or password.", 401);
    }
    const ip = request.headers.get("CF-Connecting-IP") || "unknown";
    if (!await consumeUsernameLoginLimit(env, username, ip)) {
      return error("Too many sign-in attempts. Please wait 15 minutes and try again.", 429);
    }
    const identity = await env.DB.prepare(`
      SELECT u.id, u.username, u.public_username, u.display_name, u.password_hash,
             u.password_salt, u.bio, u.profile_visibility, u.status, u.created_at,
             f.firebase_uid, f.email, f.provider
      FROM users u JOIN firebase_identities f ON f.user_id = u.id
      WHERE lower(u.public_username) = ?
    `).bind(username).first<UserRow & { firebase_uid: string; email: string; provider: string }>();
    if (!identity?.firebase_uid || !identity.email) return error("Incorrect username or password.", 401);

    const firebaseKey = env.FIREBASE_API_KEY || DEFAULT_FIREBASE_API_KEY;
    let passwordResponse: Response;
    try {
      passwordResponse = await fetch(`https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=${firebaseKey}`, {
        method: "POST", headers: { "content-type": "application/json" },
        body: JSON.stringify({ email: identity.email, password, returnSecureToken: true })
      });
    } catch {
      return error("Sign-in is temporarily unavailable. Please try again.", 503);
    }
    if (!passwordResponse.ok) return error("Incorrect username or password.", 401);
    const credentials = await passwordResponse.json().catch(() => null) as { localId?: string; idToken?: string; refreshToken?: string } | null;
    if (!credentials?.idToken || !credentials.refreshToken || credentials.localId !== identity.firebase_uid) {
      return error("Incorrect username or password.", 401);
    }

    let lookup: Response;
    try {
      lookup = await fetch(`https://identitytoolkit.googleapis.com/v1/accounts:lookup?key=${firebaseKey}`, {
        method: "POST", headers: { "content-type": "application/json" },
        body: JSON.stringify({ idToken: credentials.idToken })
      });
    } catch {
      return error("Sign-in is temporarily unavailable. Please try again.", 503);
    }
    const verified = lookup.ok ? await lookup.json().catch(() => null) as { users?: Array<{ localId?: string; emailVerified?: boolean }> } | null : null;
    const firebaseUser = verified?.users?.[0];
    if (!firebaseUser || firebaseUser.localId !== identity.firebase_uid || firebaseUser.emailVerified !== true) {
      return error("Incorrect username or password.", 401);
    }
    const { firebase_uid: _firebaseUid, email: _email, provider: _provider, ...user } = identity;
    return json({ user: publicUser(user), usernameRequired: !validUsername(user.public_username),
      idToken: credentials.idToken, refreshToken: credentials.refreshToken }, 200,
      { "set-cookie": sessionCookie(await createSessionToken(user, request, env)) });
  }

  if (request.method === "POST" && path === "/api/auth/register") {
    return error("New accounts must be created with Firebase sign-up and email verification.", 410);
  }

  if (request.method === "POST" && path === "/api/auth/login") {
    const input = await body(request);
    const username = typeof input?.username === "string" ? input.username.trim().toLowerCase() : "";
    const password = typeof input?.password === "string" ? input.password : "";
    // Bound password work and apply the same hashed username/IP throttle used by
    // Firebase username sign-in, so legacy accounts are not a brute-force bypass.
    if (!username || username.length > 128 || !password || password.length > 1024) {
      return error("Incorrect username or password.", 401);
    }
    const ip = request.headers.get("CF-Connecting-IP") || "unknown";
    if (!await consumeUsernameLoginLimit(env, username, ip)) {
      return error("Too many sign-in attempts. Please wait 15 minutes and try again.", 429);
    }
    const user = await env.DB.prepare("SELECT id, username, public_username, display_name, password_hash, password_salt, bio, profile_visibility, status, created_at FROM users WHERE lower(username) = ?").bind(username).first<UserRow>();
    if (!user || !password || !safeEqual(await passwordHash(password, user.password_salt), user.password_hash)) return error("Incorrect username or password.", 401);
    // Keep the original HangOwler password as a recovery path for accounts created
    // before Firebase migration. Firebase-only accounts receive a random, unusable
    // legacy password hash, so this only succeeds when the user proves the original
    // password already stored for this account. Never expose the private email.
    return json({ user: publicUser(user) }, 200, { "set-cookie": sessionCookie(await createSessionToken(user, request, env)) });
  }

  // Logout must always clear a stale/expired cookie; it must not require a valid session.
  if (request.method === "POST" && path === "/api/auth/logout") {
    const token = cookieValue(request, SESSION_COOKIE);
    const userId = await verifyToken(token, env.JWT_SECRET);
    const sessionId = tokenSessionId(token);
    if (userId && sessionId) {
      await env.DB.prepare("UPDATE auth_sessions SET revoked_at = ? WHERE id = ? AND user_id = ? AND revoked_at IS NULL").bind(now(), sessionId, userId).run();
    }
    return json({ signedOut: true }, 200, { "set-cookie": sessionCookie("", true) });
  }

  const user = await authUser(request, env);
  if (path.startsWith("/api/") && !user) return error("Please sign in to continue.", 401);
  if (request.method === "GET" && path === "/api/auth/sessions") {
    const token = cookieValue(request, SESSION_COOKIE);
    let currentSessionId = tokenSessionId(token);
    const responseHeaders: Record<string, string> = {};
    if (!currentSessionId) {
      const upgradedToken = await createSessionToken(user!, request, env);
      currentSessionId = tokenSessionId(upgradedToken);
      responseHeaders["set-cookie"] = sessionCookie(upgradedToken);
    }
    const result = await env.DB.prepare("SELECT id,device_name AS deviceName,platform,created_at AS createdAt,last_seen_at AS lastSeenAt,expires_at AS expiresAt FROM auth_sessions WHERE user_id = ? AND revoked_at IS NULL AND expires_at > ? ORDER BY last_seen_at DESC")
      .bind(user!.id, now()).all<{ id: string; deviceName: string; platform: string; createdAt: string; lastSeenAt: string; expiresAt: string }>();
    return json({ sessions: result.results ?? [], currentSessionId }, 200, responseHeaders);
  }
  if (request.method === "POST" && path === "/api/auth/sessions/revoke-others") {
    // Preserve the session represented by this request; revoke only other unexpired sessions.
    const token = cookieValue(request, SESSION_COOKIE);
    let currentSessionId = tokenSessionId(token);
    const responseHeaders: Record<string, string> = {};
    if (!currentSessionId) {
      const upgradedToken = await createSessionToken(user!, request, env);
      currentSessionId = tokenSessionId(upgradedToken);
      responseHeaders["set-cookie"] = sessionCookie(upgradedToken);
    }
    if (!currentSessionId) return error("Could not identify this device session. Sign in again.", 409);
    const revoked = await env.DB.prepare("UPDATE auth_sessions SET revoked_at = ? WHERE user_id = ? AND id != ? AND revoked_at IS NULL AND expires_at > ?")
      .bind(now(), user!.id, currentSessionId, now()).run();
    return json({ signedOut: true, revokedCount: revoked.meta?.changes ?? 0 }, 200, responseHeaders);
  }

  if (request.method === "DELETE" && path.startsWith("/api/auth/sessions/")) {
    const sessionId = decodeURIComponent(path.slice("/api/auth/sessions/".length));
    if (!/^[0-9a-f-]{36}$/i.test(sessionId)) return error("Invalid device session.", 400);
    const result = await env.DB.prepare("UPDATE auth_sessions SET revoked_at = ? WHERE id = ? AND user_id = ? AND revoked_at IS NULL")
      .bind(now(), sessionId, user!.id).run();
    if (!result.meta?.changes) return error("This device session is already signed out or could not be found.", 404);
    const currentSessionId = tokenSessionId(cookieValue(request, SESSION_COOKIE));
    return json({ signedOut: true, current: currentSessionId === sessionId });
  }

  if (user && !validUsername(user.public_username) && !(request.method === "GET" && path === "/api/auth/me") && !(request.method === "PATCH" && path === "/api/profile/username")) {
    return error("Create your HangOwler username before using the app.", 428);
  }

  // Stream one bounded multipart part directly to R2; never buffer a whole file in Worker memory.
  const uploadPartMatch = path.match(/^\/api\/attachments\/uploads\/([a-f0-9-]{36})\/parts\/(\d+)$/i);
  if (request.method === "PUT" && uploadPartMatch) {
    if (!env.CHAT_ATTACHMENTS) return error("Cloud file storage is not configured.",503);
    const uploadId = uploadPartMatch[1];
    const partNumber = Number(uploadPartMatch[2]);
    const upload = await env.DB.prepare("SELECT id,conversation_id,sender_id,object_key,provider_upload_id,size_bytes,chunk_size,total_parts,status,expires_at FROM attachment_uploads WHERE id=? AND sender_id=?").bind(uploadId,user!.id).first<{id:string;conversation_id:string;sender_id:string;object_key:string;provider_upload_id:string|null;size_bytes:number;chunk_size:number;total_parts:number;status:string;expires_at:string}>();
    if (!upload) return error("Upload not found.",404);
    if (upload.status !== "uploading" || !upload.provider_upload_id || Date.parse(upload.expires_at) <= Date.now()) return error("This upload session is no longer active.",409);
    const member = await env.DB.prepare("SELECT 1 AS ok FROM conversation_members WHERE conversation_id=? AND user_id=?").bind(upload.conversation_id,user!.id).first();
    if (!member) return error("Conversation not found.",404);
    if (await privateChatBlocked(env,upload.conversation_id,user!.id)) return error("File uploads are blocked in this chat.",403);
    if (!Number.isInteger(partNumber) || partNumber < 1 || partNumber > upload.total_parts) return error("Invalid upload part number.");
    const expectedBytes = Math.min(upload.chunk_size,upload.size_bytes-(partNumber-1)*upload.chunk_size);
    const contentLength = Number(request.headers.get("content-length"));
    if (!request.body || !Number.isSafeInteger(contentLength) || contentLength !== expectedBytes) return error("Upload part size does not match the expected chunk size.",413);
    const budgetDb = env.DB as unknown as AttachmentBudgetDatabase;
    if (!await consumeAttachmentClassAOperation(budgetDb,uploadId+":part:"+partNumber+":"+id())) return error("The free cloud operation allowance is full. Upload paused safely.",507);
    try {
      const multipart = requireAttachmentBucket(env.CHAT_ATTACHMENTS).resumeMultipartUpload(upload.object_key,upload.provider_upload_id);
      const saved = await multipart.uploadPart(partNumber,request.body);
      await env.DB.prepare("INSERT INTO attachment_upload_parts (upload_id,part_number,etag,size_bytes,created_at) VALUES (?,?,?,?,?) ON CONFLICT(upload_id,part_number) DO UPDATE SET etag=excluded.etag,size_bytes=excluded.size_bytes,created_at=excluded.created_at")
        .bind(uploadId,partNumber,saved.etag,expectedBytes,now()).run();
      return json({uploadId,partNumber,receivedBytes:expectedBytes,etag:saved.etag});
    } catch (cause) {
      console.warn("Attachment part upload failed",cause);
      return error("This part could not be uploaded. Retry this part.",502);
    }
  }

  // Download only for current conversation members; stream the original object bytes without transformation.
  const attachmentDownloadMatch = path.match(/^\/api\/attachments\/([a-f0-9-]{36})\/download$/i);
  if (request.method === "GET" && attachmentDownloadMatch) {
    if (!env.CHAT_ATTACHMENTS) return error("Cloud file storage is not configured.",503);
    const attachmentId = attachmentDownloadMatch[1];
    const attachment = await env.DB.prepare("SELECT id,conversation_id,sender_id,original_name,mime_type,size_bytes,sha256,object_key,deleted_at FROM attachments WHERE id=?").bind(attachmentId).first<{id:string;conversation_id:string;sender_id:string;original_name:string;mime_type:string;size_bytes:number;sha256:string;object_key:string;deleted_at:string|null}>();
    if (!attachment || attachment.deleted_at) return error("Attachment not found.",404);
    const member = await env.DB.prepare("SELECT 1 AS ok FROM conversation_members WHERE conversation_id=? AND user_id=?").bind(attachment.conversation_id,user!.id).first();
    if (!member) return error("Attachment not found.",404);
    if (await privateChatBlocked(env,attachment.conversation_id,user!.id)) return error("This attachment is unavailable in this chat.",403);
    const budgetDb = env.DB as unknown as AttachmentBudgetDatabase;
    if (!await consumeAttachmentClassBOperation(budgetDb,attachmentId+":download:"+id())) return error("The free cloud download allowance is full. Try again next month.",507);
    try {
      const requestedRange = request.headers.get("range");
      let range: { offset: number; length: number } | undefined;
      let rangeStart = 0;
      let rangeEnd = attachment.size_bytes - 1;
      if (requestedRange) {
        const match = requestedRange.match(/^bytes=(\d*)-(\d*)$/);
        if (!match || (!match[1] && !match[2])) {
          return new Response(null,{status:416,headers:{"content-range":"bytes */"+attachment.size_bytes,"cache-control":"private, no-store","x-attachment-sha256":attachment.sha256}});
        }
        if (!match[1]) {
          const suffixLength = Number(match[2]);
          if (!Number.isSafeInteger(suffixLength) || suffixLength <= 0) {
            return new Response(null,{status:416,headers:{"content-range":"bytes */"+attachment.size_bytes,"x-attachment-sha256":attachment.sha256}});
          }
          rangeStart = Math.max(0,attachment.size_bytes-suffixLength);
        } else {
          rangeStart = Number(match[1]);
          if (match[2]) rangeEnd = Number(match[2]);
        }
        if (!Number.isSafeInteger(rangeStart) || !Number.isSafeInteger(rangeEnd) ||
            rangeStart < 0 || rangeStart >= attachment.size_bytes || rangeEnd < rangeStart) {
          return new Response(null,{status:416,headers:{"content-range":"bytes */"+attachment.size_bytes,"cache-control":"private, no-store","x-attachment-sha256":attachment.sha256}});
        }
        rangeEnd = Math.min(rangeEnd,attachment.size_bytes-1);
        range = {offset:rangeStart,length:rangeEnd-rangeStart+1};
      }
      const object = await requireAttachmentBucket(env.CHAT_ATTACHMENTS).get(attachment.object_key,range ? {range} : undefined);
      if (!object) return error("Attachment content is no longer available.",404);
      const filename = safeAttachmentFilename(attachment.original_name);
      const fallback = filename.replace(/[^\x20-\x7E]/g,"_").replace(/["\\]/g,"_");
      const headers = new Headers({
        "content-type": attachment.mime_type || "application/octet-stream",
        "content-length": String(range ? range.length : attachment.size_bytes),
        "content-disposition": "attachment; filename=\""+fallback+"\"; filename*=UTF-8''"+encodeURIComponent(filename),
        "accept-ranges": "bytes",
        "x-attachment-sha256": attachment.sha256,
        "cache-control": "private, no-store",
        "x-content-type-options": "nosniff"
      });
      if (range) headers.set("content-range","bytes "+rangeStart+"-"+rangeEnd+"/"+attachment.size_bytes);
      return new Response(object.body,{status:range ? 206 : 200,headers});
    } catch (cause) {
      console.warn("Attachment download failed",cause);
      return error("The attachment could not be downloaded right now.",502);
    }
  }

  // Abort an abandoned upload and release its reserved storage exactly once.
  const abortUploadMatch = path.match(/^\/api\/attachments\/uploads\/([a-f0-9-]{36})\/abort$/i);
  if (request.method === "POST" && abortUploadMatch) {
    if (!env.CHAT_ATTACHMENTS) return error("Cloud file storage is not configured.",503);
    const uploadId = abortUploadMatch[1];
    const upload = await env.DB.prepare("SELECT id,object_key,provider_upload_id,size_bytes,status FROM attachment_uploads WHERE id=? AND sender_id=?").bind(uploadId,user!.id).first<{id:string;object_key:string;provider_upload_id:string|null;size_bytes:number;status:string}>();
    if (!upload) return error("Upload not found.",404);
    if (upload.status === "aborted") return json({aborted:true});
    if (upload.status !== "uploading" || !upload.provider_upload_id) return error("This upload can no longer be aborted.",409);
    const budgetDb = env.DB as unknown as AttachmentBudgetDatabase;
    if (!await consumeAttachmentClassAOperation(budgetDb,uploadId+":abort-op")) return error("The free cloud operation allowance is full. Upload reservation remains protected.",507);
    try {
      await requireAttachmentBucket(env.CHAT_ATTACHMENTS).resumeMultipartUpload(upload.object_key,upload.provider_upload_id).abort();
      const marked = await env.DB.prepare("UPDATE attachment_uploads SET status='aborted' WHERE id=? AND sender_id=? AND status='uploading'").bind(uploadId,user!.id).run();
      if (marked.meta?.changes && !await releaseAttachmentReservation(budgetDb,uploadId,upload.size_bytes)) {
        console.error("Upload aborted at R2 but reservation release needs recovery",uploadId);
        return error("Upload was aborted, but its reserved quota needs recovery.",503);
      }
      return json({aborted:true});
    } catch (cause) {
      console.warn("Attachment abort failed",cause);
      return error("Could not abort this upload. Its reservation remains protected.",502);
    }
  }

  // Return only the caller's own upload state so clients can resume missing parts after reconnecting.
  const uploadStatusMatch = path.match(/^\/api\/attachments\/uploads\/([a-f0-9-]{36})$/i);
  if (request.method === "GET" && uploadStatusMatch) {
    const uploadId = uploadStatusMatch[1];
    const upload = await env.DB.prepare("SELECT id,conversation_id,original_name,mime_type,size_bytes,sha256,chunk_size,total_parts,status,expires_at FROM attachment_uploads WHERE id=? AND sender_id=?").bind(uploadId,user!.id).first<{id:string;conversation_id:string;original_name:string;mime_type:string;size_bytes:number;sha256:string;chunk_size:number;total_parts:number;status:string;expires_at:string}>();
    if (!upload) return error("Upload not found.",404);
    const member = await env.DB.prepare("SELECT 1 AS ok FROM conversation_members WHERE conversation_id=? AND user_id=?").bind(upload.conversation_id,user!.id).first();
    if (!member) return error("Conversation not found.",404);
    const parts = await env.DB.prepare("SELECT part_number,size_bytes FROM attachment_upload_parts WHERE upload_id=? ORDER BY part_number ASC").bind(uploadId).all<{part_number:number;size_bytes:number}>();
    const sessionStatus = upload.status === "uploading" && Date.parse(upload.expires_at) <= Date.now() ? "expired" : upload.status;
    return json({uploadId:upload.id,conversationId:upload.conversation_id,filename:upload.original_name,mimeType:upload.mime_type,sizeBytes:upload.size_bytes,sha256:upload.sha256,chunkSizeBytes:upload.chunk_size,totalParts:upload.total_parts,status:sessionStatus,expiresAt:upload.expires_at,receivedParts:parts.results ?? []});
  }

  // Finalize a completed multipart upload and create a normal chat message referencing its cloud object.
  const completeUploadMatch = path.match(/^\/api\/attachments\/uploads\/([a-f0-9-]{36})\/complete$/i);
  if (request.method === "POST" && completeUploadMatch) {
    if (!env.CHAT_ATTACHMENTS) return error("Cloud file storage is not configured.",503);
    const uploadId = completeUploadMatch[1];
    const upload = await env.DB.prepare("SELECT id,conversation_id,sender_id,original_name,mime_type,size_bytes,sha256,object_key,provider_upload_id,chunk_size,total_parts,status,expires_at FROM attachment_uploads WHERE id=? AND sender_id=?").bind(uploadId,user!.id).first<{id:string;conversation_id:string;sender_id:string;original_name:string;mime_type:string;size_bytes:number;sha256:string;object_key:string;provider_upload_id:string|null;chunk_size:number;total_parts:number;status:string;expires_at:string}>();
    if (!upload) return error("Upload not found.",404);
    if (upload.status !== "uploading" || !upload.provider_upload_id || Date.parse(upload.expires_at) <= Date.now()) return error("This upload session is no longer active.",409);
    const member = await env.DB.prepare("SELECT 1 AS ok FROM conversation_members WHERE conversation_id=? AND user_id=?").bind(upload.conversation_id,user!.id).first();
    if (!member) return error("Conversation not found.",404);
    if (await privateChatBlocked(env,upload.conversation_id,user!.id)) return error("File uploads are blocked in this chat.",403);
    const parts = await env.DB.prepare("SELECT part_number,etag,size_bytes FROM attachment_upload_parts WHERE upload_id=? ORDER BY part_number ASC").bind(uploadId).all<{part_number:number;etag:string;size_bytes:number}>();
    const listed = parts.results ?? [];
    if (listed.length !== upload.total_parts || listed.some((part,index)=>part.part_number!==index+1 || !part.etag || part.size_bytes!==Math.min(upload.chunk_size,upload.size_bytes-index*upload.chunk_size))) return error("Some file parts are still missing. Resume the upload before finishing it.",409);
    const input = await body(request);
    const messageText = typeof input?.text === "string" ? input.text.trim() : "";
    if (messageText.length > 10000) return error("Message must be no more than 10,000 characters.");
    const budgetDb = env.DB as unknown as AttachmentBudgetDatabase;
    if (!await consumeAttachmentClassAOperation(budgetDb,uploadId+":complete-op")) return error("The free cloud operation allowance is full. Upload cannot be finalized yet.",507);
    const changed = await env.DB.prepare("UPDATE attachment_uploads SET status='finalizing' WHERE id=? AND sender_id=? AND status='uploading'").bind(uploadId,user!.id).run();
    if (!changed.meta?.changes) return error("Upload is already being finalized.",409);
    const finalization = await env.DB.prepare(
      "UPDATE attachment_uploads SET status='finalizing',final_attachment_id=COALESCE(final_attachment_id,?),final_message_id=COALESCE(final_message_id,?),final_message_text=?,final_created_at=COALESCE(final_created_at,?) WHERE id=? AND sender_id=? AND status='finalizing' RETURNING final_attachment_id,final_message_id,final_message_text,final_created_at"
    ).bind(id(),id(),messageText,now(),uploadId,user!.id).first<{final_attachment_id:string;final_message_id:string;final_message_text:string;final_created_at:string}>();
    if (!finalization) return error("Upload is already being finalized.",409);
    const attachmentId = finalization.final_attachment_id;
    const messageId = finalization.final_message_id;
    const createdAt = finalization.final_created_at;
    const persistedText = finalization.final_message_text;
    const previewText = persistedText || "Attachment: "+upload.original_name;
    let providerCompleted = false;
    try {
      const multipart = requireAttachmentBucket(env.CHAT_ATTACHMENTS).resumeMultipartUpload(upload.object_key,upload.provider_upload_id);
      const completedObject = await multipart.complete(listed.map(part=>({partNumber:part.part_number,etag:part.etag})));
      providerCompleted = true;
      if (completedObject.size !== upload.size_bytes) throw new Error("Completed cloud object size does not match the declared upload size.");
      const committed = await env.DB.prepare("SELECT 1 AS ok FROM attachment_budget_events WHERE reference_id=?").bind(uploadId+":complete").first();
      if (!committed && !await commitAttachmentReservation(budgetDb,uploadId,upload.size_bytes)) {
        console.error("R2 object completed but quota reservation could not be committed",uploadId);
        return error("The file was uploaded but storage accounting needs recovery.",503);
      }
      await env.DB.batch([
        env.DB.prepare("INSERT OR IGNORE INTO attachments (id,conversation_id,sender_id,original_name,mime_type,size_bytes,sha256,object_key,created_at,message_id) VALUES (?,?,?,?,?,?,?,?,?,?)").bind(attachmentId,upload.conversation_id,user!.id,upload.original_name,upload.mime_type,upload.size_bytes,upload.sha256,upload.object_key,createdAt,messageId),
        env.DB.prepare("INSERT OR IGNORE INTO messages (id,conversation_id,sender_id,text,created_at,attachment_name,attachment_data_url,attachment_id) VALUES (?,?,?,?,?,?,NULL,?)").bind(messageId,upload.conversation_id,user!.id,persistedText,createdAt,upload.original_name,attachmentId),
        env.DB.prepare("UPDATE conversations SET last_message=?,updated_at=? WHERE id=?").bind(previewText.slice(0,240),createdAt,upload.conversation_id),
        env.DB.prepare("UPDATE attachment_uploads SET status='completed' WHERE id=? AND status='finalizing'").bind(uploadId)
      ]);
      const message = {id:messageId,conversationId:upload.conversation_id,senderId:user!.id,text:persistedText,createdAt,attachmentName:upload.original_name,attachmentId,attachmentSize:upload.size_bytes,attachmentMimeType:upload.mime_type,attachmentSha256:upload.sha256};
      await env.CHAT_ROOMS.get(env.CHAT_ROOMS.idFromName(upload.conversation_id)).fetch("https://chat-room/broadcast",{method:"POST",headers:{"content-type":"application/json"},body:JSON.stringify(message)});
      try { await sendConversationPushes(env,upload.conversation_id,user!.id,previewText); } catch (cause) { console.warn("Cloud attachment push notification failed",cause); }
      return json({message},201);
    } catch (cause) {
      console.warn("Attachment finalization failed",cause);
      if (!providerCompleted) await env.DB.prepare("UPDATE attachment_uploads SET status='uploading' WHERE id=? AND status='finalizing'").bind(uploadId).run().catch(()=>undefined);
      else console.error("Provider upload completed; scheduled metadata recovery will retry",uploadId);
      return error("The upload could not be finalized. Retry when the connection is stable.",502);
    }
  }

  // Start a resumable cloud upload. Quota is reserved before R2 allocates multipart state.
  if (request.method === "POST" && path === "/api/attachments/uploads") {
    if (!env.CHAT_ATTACHMENTS) return error("Cloud file storage is not configured. Existing attachments remain available.",503);
    const input = await body(request);
    const conversationId = typeof input?.conversationId === "string" ? input.conversationId : "";
    const filename = safeAttachmentFilename(typeof input?.filename === "string" ? input.filename : "");
    const mimeType = typeof input?.mimeType === "string" ? input.mimeType.trim().toLowerCase() : "application/octet-stream";
    const sizeBytes = typeof input?.sizeBytes === "number" ? input.sizeBytes : NaN;
    const sha256 = typeof input?.sha256 === "string" ? input.sha256.toLowerCase() : "";
    if (!/^[a-f0-9-]{36}$/i.test(conversationId)) return error("A valid conversation is required.");
    if (!Number.isSafeInteger(sizeBytes) || sizeBytes <= 0) return error("File size is invalid.");
    if (sizeBytes > APP_STORAGE_CAP_BYTES) return error("This file exceeds HangOwler’s current 8 GiB cloud-storage limit.",413);
    if (!/^[a-f0-9]{64}$/.test(sha256)) return error("A valid SHA-256 checksum is required.");
    if (!filename || filename.length > 180) return error("A valid filename is required.");
    if (!/^[a-z0-9!#$&^_.+-]+\/[a-z0-9!#$&^_.+-]+$/.test(mimeType) || mimeType.length > 127) return error("Invalid file content type.");
    const member = await env.DB.prepare("SELECT 1 AS ok FROM conversation_members WHERE conversation_id=? AND user_id=?").bind(conversationId,user!.id).first();
    if (!member) return error("Conversation not found.",404);
    if (await privateChatBlocked(env,conversationId,user!.id)) return error("You cannot send files in this chat because one of you has blocked the other.",403);
    const retention = await env.DB.prepare("SELECT disappear_after_seconds AS seconds FROM conversations WHERE id=?").bind(conversationId).first<{seconds:number|null}>();
    if (retention?.seconds && retention.seconds > 0) return error("Cloud attachments are not enabled in disappearing-message chats until automatic file cleanup is available.",409);
    if (!await cloudAttachmentSchemaReady(env.DB)) return error("Cloud attachment database migrations are incomplete.",503);
    let plan;
    try { plan = planMultipartUpload(sizeBytes); } catch { return error("File exceeds the supported cloud upload size.",413); }
    const uploadId = id();
    const objectKey = attachmentObjectKey(uploadId);
    const budgetDb = env.DB as unknown as AttachmentBudgetDatabase;
    if (!await reserveAttachmentUpload(budgetDb,uploadId,sizeBytes)) return error("HangOwler's free cloud storage or operation allowance is full. Try again after capacity is available.",507);
    let multipart: AttachmentR2MultipartUpload | null = null;
    try {
      multipart = await requireAttachmentBucket(env.CHAT_ATTACHMENTS).createMultipartUpload(objectKey,{httpMetadata:{contentType:mimeType}});
      const createdAt = now();
      const expiresAt = new Date(Date.now()+24*60*60*1000).toISOString();
      await env.DB.prepare("INSERT INTO attachment_uploads (id,conversation_id,sender_id,original_name,mime_type,size_bytes,sha256,object_key,provider_upload_id,chunk_size,total_parts,status,created_at,expires_at) VALUES (?,?,?,?,?,?,?,?,?,?,?,'uploading',?,?)")
        .bind(uploadId,conversationId,user!.id,filename,mimeType,sizeBytes,sha256,objectKey,multipart.uploadId,plan.chunkSizeBytes,plan.totalParts,createdAt,expiresAt).run();
      return json({uploadId,conversationId,filename,mimeType,sizeBytes,sha256,status:"uploading",receivedParts:[],chunkSizeBytes:plan.chunkSizeBytes,totalParts:plan.totalParts,expiresAt},201);
    } catch (cause) {
      try { if (multipart) await multipart.abort(); } catch (abortError) { console.warn("Multipart rollback failed",abortError); }
      await releaseAttachmentReservation(budgetDb,uploadId,sizeBytes).catch(releaseError=>console.warn("Attachment reservation rollback failed",releaseError));
      console.warn("Attachment upload initialization failed",cause);
      return error("Could not start the cloud upload. No file was sent.",503);
    }
  }

  // Cloud attachment storage remains unavailable to clients until the dedicated bucket,
  // migrations, native/web integration, cleanup and end-to-end verification are ready.
  if (request.method === "GET" && path === "/api/attachments/storage-status") {
    const configured = Boolean(env.CHAT_ATTACHMENTS);
    const schema = await env.DB.prepare(
      "SELECT name FROM sqlite_master WHERE type='table' AND name IN ('attachment_uploads','attachment_upload_parts','attachments','attachment_storage_budget','attachment_budget_events','attachment_deletion_jobs')"
    ).all<{ name: string }>();
    const requiredTables = ["attachment_uploads", "attachment_upload_parts", "attachments", "attachment_storage_budget", "attachment_budget_events", "attachment_deletion_jobs"];
    const presentTables = new Set((schema.results ?? []).map(row => row.name));
    const migrationReady = await cloudAttachmentSchemaReady(env.DB);
    const available = configured && migrationReady;
    return json({
      available,
      provider: "cloudflare-r2",
      configured,
      migrationReady,
      missingTables: requiredTables.filter(name => !presentTables.has(name)),
      appStorageCapBytes: APP_STORAGE_CAP_BYTES,
      maxFileBytes: APP_STORAGE_CAP_BYTES,
      message: !configured
        ? "Cloud file storage is not configured. Existing chat attachments remain unchanged."
        : !migrationReady
          ? "The dedicated bucket is bound, but attachment database migrations are incomplete."
          : "Cloud storage is configured and its required database schema is present. Transfer release still requires end-to-end verification."
    });
  }

  if (request.method === "POST" && path === "/api/push/fcm/register") {
    const input = await body(request);
    const token = typeof input?.token === "string" ? input.token.trim() : "";
    if (token.length < 40 || token.length > 4096 || !/^[A-Za-z0-9_:\-]+$/.test(token)) return error("Invalid Android notification token.");
    await env.DB.prepare("INSERT INTO fcm_device_tokens (id,user_id,token,platform,created_at,updated_at) VALUES (?,?,?,?,?,?) ON CONFLICT(token) DO UPDATE SET user_id=excluded.user_id,platform=excluded.platform,updated_at=excluded.updated_at")
      .bind(id(),user!.id,token,"android",now(),now()).run();
    return json({registered:true});
  }
  if (request.method === "POST" && path === "/api/push/fcm/unregister") {
    const input = await body(request);
    const token = typeof input?.token === "string" ? input.token.trim() : "";
    if (token) await env.DB.prepare("DELETE FROM fcm_device_tokens WHERE user_id=? AND token=?").bind(user!.id,token).run();
    else await env.DB.prepare("DELETE FROM fcm_device_tokens WHERE user_id=?").bind(user!.id).run();
    return json({unregistered:true});
  }
  if (request.method === "POST" && path === "/api/push/subscribe") {
    const input = await body(request);
    const endpoint = typeof input?.endpoint === "string" ? input.endpoint : "";
    const keys = input?.keys as Record<string, unknown> | undefined;
    const p256dh = typeof keys?.p256dh === "string" ? keys.p256dh : "";
    const auth = typeof keys?.auth === "string" ? keys.auth : "";
    if (!endpoint.startsWith("https://") || endpoint.length > 2048 || !p256dh || !auth) return error("Invalid push subscription.");
    await env.DB.prepare("INSERT INTO push_subscriptions (id, user_id, endpoint, p256dh, auth, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?) ON CONFLICT(endpoint) DO UPDATE SET user_id = excluded.user_id, p256dh = excluded.p256dh, auth = excluded.auth, updated_at = excluded.updated_at")
      .bind(id(), user!.id, endpoint, p256dh, auth, now(), now()).run();
    return json({ subscribed: true });
  }
  if (request.method === "POST" && path === "/api/push/unsubscribe") {
    const input = await body(request);
    const endpoint = typeof input?.endpoint === "string" ? input.endpoint : "";
    if (endpoint) await env.DB.prepare("DELETE FROM push_subscriptions WHERE user_id = ? AND endpoint = ?").bind(user!.id, endpoint).run();
    return json({ unsubscribed: true });
  }

  if (request.method === "POST" && path === "/api/presence/heartbeat") {
    await touchLastSeen(env, user!.id);
    return json({ ok: true, lastSeenAt: now() });
  }

  if (request.method === "GET" && path === "/api/auth/me") return json({ user: publicUser(user!), usernameRequired: !validUsername(user!.public_username) });


  // Generate short-lived TURN credentials only for authenticated accounts.
  // The long-lived TURN key never leaves this Worker.
  if (request.method === "GET" && path === "/api/calls/turn-credentials") {
    if (!env.TURN_KEY_ID || !env.TURN_KEY_API_TOKEN) return error("TURN relay is not configured yet.", 503);
    const turnResponse = await fetch(
      "https://rtc.live.cloudflare.com/v1/turn/keys/" + encodeURIComponent(env.TURN_KEY_ID) + "/credentials/generate-ice-servers",
      { method: "POST", headers: { authorization: "Bearer " + env.TURN_KEY_API_TOKEN, "content-type": "application/json" }, body: JSON.stringify({ ttl: 86400 }) },
    );
    if (!turnResponse.ok) {
      console.error("Cloudflare TURN credential generation failed:", turnResponse.status);
      return error("TURN relay credentials could not be generated.", 502);
    }
    const payload = await turnResponse.json() as { iceServers?: Array<{urls?:string|string[];username?:string;credential?:string}> };
    const iceServers = (payload.iceServers ?? []).filter(server =>
      (typeof server.urls === "string" && server.urls.length > 0) || (Array.isArray(server.urls) && server.urls.length > 0)
    );
    if (!iceServers.length) return error("TURN relay returned no ICE servers.", 502);
    return json({ iceServers, expiresIn: 86400 }, 200, { "cache-control": "no-store" });
  }

  // Account-scoped call history. Store one call row and derive each participant's
  // incoming/outgoing direction from caller_id/recipient_id on reads.
  if (request.method === "GET" && path === "/api/calls/history") {
    const rows = await env.DB.prepare(
      "SELECT h.call_id AS callId,h.conversation_id AS conversationId," +
      "CASE WHEN h.caller_id=? THEN h.recipient_id ELSE h.caller_id END AS peerId," +
      "u.display_name AS peerName,h.media,h.started_at AS startedAt,h.connected_at AS connectedAt," +
      "h.ended_at AS endedAt,h.error_code AS error," +
      "CASE WHEN h.caller_id=? THEN 'outgoing' ELSE 'incoming' END AS direction " +
      "FROM call_history h JOIN users u ON u.id=CASE WHEN h.caller_id=? THEN h.recipient_id ELSE h.caller_id END " +
      "WHERE h.caller_id=? OR h.recipient_id=? ORDER BY h.ended_at DESC LIMIT 100"
    ).bind(user!.id,user!.id,user!.id,user!.id,user!.id).all<{
      callId:string;conversationId:string;peerId:string;peerName:string;media:"audio"|"video";
      startedAt:string;connectedAt:string|null;endedAt:string;error:string|null;direction:"incoming"|"outgoing";
    }>();
    return json({ calls: (rows.results ?? []).map(row => ({
      callId:row.callId,conversationId:row.conversationId,peerId:row.peerId,peerName:row.peerName,
      media:row.media,direction:row.direction,startedAt:Date.parse(row.startedAt),
      connectedAt:row.connectedAt ? Date.parse(row.connectedAt) : null,
      endedAt:Date.parse(row.endedAt),error:row.error
    })) });
  }

  if (request.method === "POST" && path === "/api/calls/history") {
    const input = await body(request);
    const callId = typeof input?.callId === "string" ? input.callId.trim() : "";
    const conversationId = typeof input?.conversationId === "string" ? input.conversationId.trim() : "";
    const peerId = typeof input?.peerId === "string" ? input.peerId.trim() : "";
    const media = input?.media;
    const direction = input?.direction;
    const startedAt = input?.startedAt;
    const endedAt = input?.endedAt;
    const connectedAt = input?.connectedAt;
    const errorCode = input?.error;
    if (!/^[a-f0-9-]{12,64}$/i.test(callId) || !/^[a-f0-9-]{36}$/i.test(conversationId) ||
        !/^[a-f0-9-]{36}$/i.test(peerId) || peerId === user!.id ||
        (media !== "audio" && media !== "video") ||
        (direction !== "incoming" && direction !== "outgoing") ||
        !Number.isSafeInteger(startedAt) || !Number.isSafeInteger(endedAt) ||
        (connectedAt !== null && !Number.isSafeInteger(connectedAt))) {
      return error("Call history entry is invalid.");
    }
    const startMs = Number(startedAt), endMs = Number(endedAt);
    const connectedMs = connectedAt === null ? null : Number(connectedAt);
    if (startMs < 0 || endMs < startMs || endMs > Date.now()+300_000 ||
        (connectedMs !== null && (connectedMs < startMs || connectedMs > endMs))) {
      return error("Call history timestamps are invalid.");
    }
    const validErrors = new Set([
      "permission-denied","no-device","device-busy","insecure","unsupported","offline",
      "no-answer","rejected","busy","connection-failed","signalling-failed","peer-left"
    ]);
    if (errorCode !== null && (typeof errorCode !== "string" || !validErrors.has(errorCode))) {
      return error("Call history outcome is invalid.");
    }
    const peer = await env.DB.prepare(
      "SELECT 1 AS ok FROM conversation_members WHERE conversation_id=? AND user_id=?"
    ).bind(conversationId,peerId).first();
    const self = await env.DB.prepare(
      "SELECT 1 AS ok FROM conversation_members WHERE conversation_id=? AND user_id=?"
    ).bind(conversationId,user!.id).first();
    if (!peer || !self) return error("Call history conversation or participant was not found.",404);
    const callerId = direction === "outgoing" ? user!.id : peerId;
    const recipientId = direction === "outgoing" ? peerId : user!.id;
    await env.DB.prepare(
      "INSERT OR IGNORE INTO call_history (call_id,conversation_id,caller_id,recipient_id,media,started_at,connected_at,ended_at,error_code,created_at) VALUES (?,?,?,?,?,?,?,?,?,?)"
    ).bind(callId,conversationId,callerId,recipientId,media,new Date(startMs).toISOString(),
      connectedMs === null ? null : new Date(connectedMs).toISOString(),new Date(endMs).toISOString(),
      errorCode ?? null,now()).run();
    return json({ saved:true, callId },201);
  }

  if (request.method === "PATCH" && path === "/api/profile/username") {
    const input = await body(request);
    const username = typeof input?.username === "string" ? input.username.trim().replace(/^@/, "") : "";
    if (!validUsername(username)) return error("Choose a username with 3–24 letters, numbers or underscores. Email addresses are not usernames.");
    try { await env.DB.prepare("UPDATE users SET public_username = ? WHERE id = ?").bind(username, user!.id).run(); }
    catch { return error("That username is already taken. Choose another one.", 409); }
    const updated = await env.DB.prepare("SELECT id, username, public_username, display_name, password_hash, password_salt, bio, profile_visibility, created_at FROM users WHERE id = ?").bind(user!.id).first<UserRow>();
    return updated ? json({ user: publicUser(updated), usernameRequired: false }) : error("Could not update username.", 500);
  }

  if (request.method === "PATCH" && path === "/api/auth/me") {
    const input = await body(request);
    const displayName = typeof input?.displayName === "string" ? input.displayName.trim() : user!.display_name;
    const bio = typeof input?.bio === "string" ? input.bio.trim() : (user!.bio ?? "");
    const requestedVisibility = input?.profileVisibility;
    const requestedStatus = input?.status;
    if (requestedStatus !== undefined && requestedStatus !== "Online" && requestedStatus !== "Busy" && requestedStatus !== "Idle") return error("Choose Online, Busy or Idle status.");
    if (requestedVisibility !== undefined && requestedVisibility !== "public" && requestedVisibility !== "private") return error("Choose public or private profile visibility.");
    const profileVisibility: "public" | "private" = requestedVisibility ?? user!.profile_visibility ?? "public";
    const status: "Online" | "Busy" | "Idle" = requestedStatus ?? user!.status ?? "Online";
    if (!displayName || displayName.length > 40 || bio.length > 160) return error("Please check your display name and bio lengths.");
    await env.DB.prepare("UPDATE users SET display_name = ?, bio = ?, profile_visibility = ?, status = ? WHERE id = ?").bind(displayName, bio, profileVisibility, status, user!.id).run();
    const updated = { ...user!, display_name: displayName, bio, profile_visibility: profileVisibility, status };
    return json({ user: publicUser(updated) });
  }

  if (request.method === "POST" && path === "/api/contacts/match") {
    const input = await body(request);
    const emails = Array.isArray(input?.emails)
      ? [...new Set(input.emails.filter((value: unknown): value is string => typeof value === "string").map((value: string) => value.trim().toLowerCase()).filter((value: string) => value.length <= 254 && /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(value)))].slice(0, 100)
      : [];
    if (emails.length === 0) return json({ users: [] });
    const placeholders = emails.map(() => "?").join(", ");
    const result = await env.DB.prepare(`SELECT u.id, u.username, u.public_username, u.display_name, u.password_hash, u.password_salt, u.bio, u.created_at FROM firebase_identities f JOIN users u ON u.id = f.user_id WHERE u.id != ? AND f.email IN (${placeholders}) AND u.public_username IS NOT NULL AND u.profile_visibility != 'private' AND NOT EXISTS (SELECT 1 FROM user_blocks b WHERE (b.blocker_id = ? AND b.blocked_id = u.id) OR (b.blocker_id = u.id AND b.blocked_id = ?)) ORDER BY u.display_name LIMIT 100`)
      .bind(user!.id, ...emails, user!.id, user!.id).all<UserRow>();
    return json({ users: (result.results ?? []).map(publicUser) });
  }

  if (request.method === "GET" && path === "/api/users/search") {
    const query = (url.searchParams.get("q") ?? "").trim().replace(/^@/, "").toLowerCase();
    if (query.length < 2) return json({ users: [] });
    if (query.length > 40) return error("Search query is too long.");
    // Firebase accounts use their email as the username, so never reveal emails by partial match:
    // handle-style usernames match by substring, email usernames only on an exact match.
    const pattern = `%${query.replace(/[\\%_]/g, "\\$&")}%`;
    const result = await env.DB.prepare("SELECT id, username, public_username, display_name, password_hash, password_salt, bio, profile_visibility, status, created_at FROM users WHERE id != ? AND profile_visibility != 'private' AND NOT EXISTS (SELECT 1 FROM user_blocks b WHERE (b.blocker_id = ? AND b.blocked_id = users.id) OR (b.blocker_id = users.id AND b.blocked_id = ?)) AND ((public_username IS NOT NULL AND (public_username LIKE ? ESCAPE '\\' OR display_name LIKE ? ESCAPE '\\')) ) ORDER BY username LIMIT 10")
      .bind(user!.id, user!.id, user!.id, pattern, pattern).all<UserRow>();
    return json({ users: (result.results ?? []).map(publicUser) });
  }

  // Channels are a separate publishing product, not group conversations.
  if (path === "/api/channels" && request.method === "GET") {
    const result = await env.DB.prepare(
      "SELECT c.id, c.title, c.username, c.description, c.is_public, c.owner_id, c.created_at, (SELECT COUNT(*) FROM channel_subscribers s WHERE s.channel_id=c.id) AS subscriber_count, (SELECT s.role FROM channel_subscribers s WHERE s.channel_id=c.id AND s.user_id=? LIMIT 1) AS role, EXISTS(SELECT 1 FROM channel_subscribers s WHERE s.channel_id=c.id AND s.user_id=?) AS subscribed, EXISTS(SELECT 1 FROM channel_invites i WHERE i.channel_id=c.id AND i.user_id=?) AS invited FROM channels c WHERE c.is_public=1 OR EXISTS(SELECT 1 FROM channel_subscribers s WHERE s.channel_id=c.id AND s.user_id=?) OR EXISTS(SELECT 1 FROM channel_invites i WHERE i.channel_id=c.id AND i.user_id=?) ORDER BY c.updated_at DESC LIMIT 100"
    ).bind(user!.id, user!.id, user!.id, user!.id, user!.id).all<Record<string, unknown>>();
    return json({ channels: result.results ?? [] });
  }

  if (path === "/api/channels" && request.method === "POST") {
    const input = await body(request);
    const title = typeof input?.title === "string" ? input.title.trim() : "";
    const username = typeof input?.username === "string" ? input.username.trim().replace(/^@/, "").toLowerCase() : "";
    const description = typeof input?.description === "string" ? input.description.trim() : "";
    const isPublic = input?.isPublic !== false;
    if (title.length < 2 || title.length > 60) return error("Channel name must be 2–60 characters.");
    if (!validUsername(username)) return error("Channel username must be 3–24 letters, numbers or underscores.");
    if (description.length > 255) return error("Channel description must be 255 characters or less.");
    const channelId = id(); const created = now();
    try {
      await env.DB.batch([
        env.DB.prepare("INSERT INTO channels (id, owner_id, title, username, description, is_public, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)").bind(channelId, user!.id, title, username, description, isPublic ? 1 : 0, created, created),
        env.DB.prepare("INSERT INTO channel_subscribers (channel_id, user_id, role, joined_at) VALUES (?, ?, 'owner', ?)").bind(channelId, user!.id, created)
      ]);
    } catch { return error("That channel username is already taken. Choose another.", 409); }
    return json({ channel: { id: channelId, title, username, description, is_public: isPublic ? 1 : 0, owner_id: user!.id, subscriber_count: 1, subscribed: 1 } }, 201);
  }

  const channelMatch = path.match(/^\/api\/channels\/([a-f0-9-]+)(?:\/(subscribe|posts|invites))?$/i);
  if (channelMatch) {
    const channelId = channelMatch[1];
    const action = channelMatch[2] ?? "";
    const channel = await env.DB.prepare("SELECT id, owner_id, title, username, description, is_public FROM channels WHERE id=?").bind(channelId).first<{id:string;owner_id:string;title:string;username:string;description:string;is_public:number}>();
    if (!channel) return error("Channel not found.", 404);
    const membership = await env.DB.prepare("SELECT role FROM channel_subscribers WHERE channel_id=? AND user_id=?").bind(channelId, user!.id).first<{role:string}>();
    if (action === "subscribe" && request.method === "POST") {
      if (!channel.is_public && !membership) {
        const invite = await env.DB.prepare("SELECT 1 AS ok FROM channel_invites WHERE channel_id=? AND user_id=?").bind(channelId,user!.id).first();
        if (!invite) return error("This private channel requires an invitation.", 403);
        await env.DB.batch([
          env.DB.prepare("INSERT OR IGNORE INTO channel_subscribers (channel_id,user_id,role,joined_at) VALUES (?,?,'subscriber',?)").bind(channelId,user!.id,now()),
          env.DB.prepare("DELETE FROM channel_invites WHERE channel_id=? AND user_id=?").bind(channelId,user!.id)
        ]);
        return json({ subscribed: true });
      }
      await env.DB.prepare("INSERT OR IGNORE INTO channel_subscribers (channel_id,user_id,role,joined_at) VALUES (?,?,'subscriber',?)").bind(channelId,user!.id,now()).run();
      return json({ subscribed: true });
    }
    if (action === "subscribe" && request.method === "DELETE") {
      if (membership?.role === "owner") return error("The channel owner cannot leave their own channel. Transfer ownership or delete it first.", 409);
      await env.DB.prepare("DELETE FROM channel_subscribers WHERE channel_id=? AND user_id=?").bind(channelId,user!.id).run();
      return json({ subscribed: false });
    }
    if (action === "invites" && request.method === "POST") {
      if (membership?.role !== "owner" && membership?.role !== "admin") return error("Only channel owners and admins can invite members.",403);
      const input = await body(request);
      const username = typeof input?.username === "string" ? input.username.trim().replace(/^@/,"").toLowerCase() : "";
      if (!validUsername(username)) return error("Enter a valid HangOwler username.");
      const invited = await env.DB.prepare("SELECT id FROM users WHERE public_username=? COLLATE NOCASE").bind(username).first<{id:string}>();
      if (!invited) return error("No HangOwler account found with that username.",404);
      if (invited.id === user!.id) return error("You already own this channel.");
      if (await env.DB.prepare("SELECT 1 AS ok FROM channel_subscribers WHERE channel_id=? AND user_id=?").bind(channelId,invited.id).first()) return error("That person is already a channel member.",409);
      await env.DB.prepare("INSERT INTO channel_invites (channel_id,user_id,invited_by,created_at) VALUES (?,?,?,?) ON CONFLICT(channel_id,user_id) DO UPDATE SET invited_by=excluded.invited_by,created_at=excluded.created_at").bind(channelId,invited.id,user!.id,now()).run();
      await sendUserPush(env,invited.id,"HangOwler channel invitation",user!.display_name+" invited you to "+channel.title,"/#contacts","channel-invite-"+channelId);
      return json({ invited:true },201);
    }
    if (action === "posts" && request.method === "GET") {
      if (!channel.is_public && !membership) return error("Channel not found.", 404);
      const posts = await env.DB.prepare("SELECT p.id,p.text,p.created_at,p.edited_at,p.author_id,u.display_name AS author_name FROM channel_posts p JOIN users u ON u.id=p.author_id WHERE p.channel_id=? ORDER BY p.created_at DESC LIMIT 100").bind(channelId).all<Record<string,unknown>>();
      return json({ posts: posts.results ?? [] });
    }
    if (action === "posts" && request.method === "POST") {
      if (!membership || !["owner","admin"].includes(membership.role)) return error("Only channel owners and admins can publish posts.", 403);
      const input = await body(request);
      const content = typeof input?.text === "string" ? input.text.trim() : "";
      if (!content || content.length > 10000) return error("A channel post must be 1–10,000 characters.");
      const postId = id(); const created = now();
      await env.DB.prepare("INSERT INTO channel_posts (id,channel_id,author_id,text,created_at) VALUES (?,?,?,?,?)").bind(postId,channelId,user!.id,content,created).run();
      await env.DB.prepare("UPDATE channels SET updated_at=? WHERE id=?").bind(created,channelId).run();
      return json({ post: { id:postId, channel_id:channelId, author_id:user!.id, text:content, created_at:created } },201);
    }
    if (!action && request.method === "GET") {
      if (!channel.is_public && !membership) return error("Channel not found.",404);
      const count = await env.DB.prepare("SELECT COUNT(*) AS total FROM channel_subscribers WHERE channel_id=?").bind(channelId).first<{total:number}>();
      return json({ channel: { ...channel, subscriber_count:count?.total ?? 0, subscribed:Boolean(membership), role:membership?.role ?? null } });
    }
  }

  if (request.method === "GET" && path === "/api/conversations") {
    await touchLastSeen(env, user!.id);
    // For private chats the stored title is the creator's view of the other person; show each member the *other* person's name.
    const result = await env.DB.prepare("SELECT c.id, CASE WHEN c.is_group = 1 THEN c.title ELSE COALESCE((SELECT u.display_name FROM conversation_members om JOIN users u ON u.id = om.user_id WHERE om.conversation_id = c.id AND om.user_id != ? LIMIT 1), c.title) END AS title, CASE WHEN c.is_group = 1 THEN NULL ELSE (SELECT pm.user_id FROM conversation_members pm WHERE pm.conversation_id = c.id AND pm.user_id != ? LIMIT 1) END AS peer_id, c.is_group, c.created_at, c.updated_at, c.last_message, (SELECT COUNT(*) FROM messages unread WHERE unread.conversation_id = c.id AND unread.sender_id != ? AND unread.created_at > COALESCE((SELECT rr.last_read_at FROM conversation_read_receipts rr WHERE rr.conversation_id = c.id AND rr.user_id = ?), '1970-01-01T00:00:00.000Z') AND (unread.expires_at IS NULL OR unread.expires_at > ?)) AS unread_count FROM conversations c JOIN conversation_members m ON m.conversation_id = c.id WHERE m.user_id = ? ORDER BY c.updated_at DESC")
      .bind(user!.id, user!.id, user!.id, user!.id, now(), user!.id).all<ConversationRow>();
    return json({ conversations: result.results ?? [] });
  }

  if (request.method === "POST" && path === "/api/conversations") {
    const input = await body(request);
    const requested = typeof input?.title === "string" ? input.title.trim() : "";
    const isGroup = input?.isGroup === true;
    const maxMembers = isGroup ? Number(input?.maxParticipants ?? 250) : 2;
    if (isGroup && (!Number.isInteger(maxMembers) || maxMembers < 2 || maxMembers > 250)) return error("Group participant limit must be between 2 and 250.");
    if (!requested || requested.length > 80) return error("Enter a valid conversation name or username.");
    let title = requested;
    let recipient: UserRow | null = null;
    if (!isGroup) {
      const username = requested.replace(/^@/, "").toLowerCase();
      if (!validUsername(username)) return error("Enter the other person's @username (3–24 letters, numbers or underscores).");
      recipient = await env.DB.prepare("SELECT id, username, public_username, display_name, password_hash, password_salt, bio, created_at FROM users WHERE public_username = ? COLLATE NOCASE").bind(username).first<UserRow>();
      if (!recipient) return error("No HangOwler account found with that username.", 404);
      if (recipient.id === user!.id) return error("You cannot start a chat with yourself.");
      title = recipient.display_name;
      if (await env.DB.prepare("SELECT 1 AS ok FROM user_blocks WHERE (blocker_id = ? AND blocked_id = ?) OR (blocker_id = ? AND blocked_id = ?)").bind(user!.id, recipient.id, recipient.id, user!.id).first()) return error("You cannot start a chat with this person.", 403);
      const existing = await env.DB.prepare("SELECT c.id, c.title, c.is_group, c.last_message FROM conversations c JOIN conversation_members a ON a.conversation_id = c.id AND a.user_id = ? JOIN conversation_members b ON b.conversation_id = c.id AND b.user_id = ? WHERE c.is_group = 0 LIMIT 1").bind(user!.id, recipient.id).first<{id:string;title:string;is_group:number;last_message:string|null}>();
      if (existing) return json({ conversation: { id: existing.id, title: recipient.display_name, isGroup: false, lastMessage: existing.last_message || "No messages yet", messages: [] } });
    }
    const conversationId = id(); const created = now();
    const statements = [
      env.DB.prepare("INSERT INTO conversations (id, title, is_group, created_at, updated_at, participant_limit) VALUES (?, ?, ?, ?, ?, ?)").bind(conversationId, title, isGroup ? 1 : 0, created, created, maxMembers),
      env.DB.prepare("INSERT INTO conversation_members (conversation_id, user_id, role, joined_at) VALUES (?, ?, 'owner', ?)").bind(conversationId, user!.id, created)
    ];
    if (recipient) statements.push(env.DB.prepare("INSERT INTO conversation_members (conversation_id, user_id, role, joined_at) VALUES (?, ?, 'member', ?)").bind(conversationId, recipient.id, created));
    await env.DB.batch(statements);
    return json({ conversation: { id: conversationId, title, isGroup, lastMessage: "Conversation started", messages: [] } }, 201);
  }

  if (request.method === "GET" && path === "/api/group-invites") {
    const result = await env.DB.prepare("SELECT gi.id,gi.conversation_id,c.title,gi.inviter_id,u.display_name AS inviter_name,u.public_username AS inviter_username,gi.created_at FROM group_invites gi JOIN conversations c ON c.id=gi.conversation_id JOIN users u ON u.id=gi.inviter_id WHERE gi.invitee_id=? AND gi.status='pending' ORDER BY gi.created_at DESC LIMIT 50").bind(user!.id).all<Record<string,unknown>>();
    return json({ invites: result.results ?? [] });
  }

  const groupInviteDecision = path.match(/^\/api\/conversations\/([a-f0-9-]+)\/invites\/(accept|decline)$/i);
  if (groupInviteDecision && request.method === "POST") {
    const conversationId = groupInviteDecision[1];
    const decision = groupInviteDecision[2];
    const invite = await env.DB.prepare("SELECT id FROM group_invites WHERE conversation_id=? AND invitee_id=? AND status='pending'").bind(conversationId,user!.id).first<{id:string}>();
    if (!invite) return error("This group invitation is no longer pending.",404);
    const updated = now();
    if (decision === "accept") {
      const added = await env.DB.prepare("INSERT OR IGNORE INTO conversation_members (conversation_id,user_id,role,joined_at) SELECT ?,?,'member',? WHERE (SELECT COUNT(*) FROM conversation_members WHERE conversation_id=?) < (SELECT participant_limit FROM conversations WHERE id=?)").bind(conversationId,user!.id,updated,conversationId,conversationId).run();
      if (!added.meta?.changes) return error("This group has reached its participant limit.",409);
      await env.DB.prepare("UPDATE group_invites SET status='accepted',updated_at=? WHERE id=?").bind(updated,invite.id).run();
      return json({ accepted:true });
    }
    await env.DB.prepare("UPDATE group_invites SET status='declined',updated_at=? WHERE id=?").bind(updated,invite.id).run();
    return json({ declined:true });
  }

  const reportMatch = path.match(/^\/api\/conversations\/([a-f0-9-]+)\/report$/i);
  if (reportMatch && request.method === "POST") {
    const conversationId = reportMatch[1];
    const membership = await env.DB.prepare("SELECT role FROM conversation_members WHERE conversation_id = ? AND user_id = ?").bind(conversationId, user!.id).first<{role:string}>();
    if (!membership) return error("Conversation not found.", 404);
    const group = await env.DB.prepare("SELECT is_group FROM conversations WHERE id = ?").bind(conversationId).first<{is_group:number}>();
    if (!group?.is_group) return error("Only group conversations can be reported.", 400);
    const input = await body(request);
    const reason = typeof input?.reason === "string" ? input.reason.trim() : "";
    if (reason.length < 5 || reason.length > 1000) return error("Please enter a report reason between 5 and 1,000 characters.");
    await env.DB.prepare("INSERT INTO group_reports (id,conversation_id,reporter_id,reason,created_at) VALUES (?,?,?,?,?)").bind(id(),conversationId,user!.id,reason,now()).run();
    return json({ reported: true }, 201);
  }

  const memberMatch = path.match(/^\/api\/conversations\/([a-f0-9-]+)\/members$/i);
  if (memberMatch && request.method === "GET") {
    const access = await env.DB.prepare("SELECT role FROM conversation_members WHERE conversation_id = ? AND user_id = ?").bind(memberMatch[1], user!.id).first<{role:string}>();
    if (!access) return error("Conversation not found.", 404);
    const group = await env.DB.prepare("SELECT is_group FROM conversations WHERE id = ?").bind(memberMatch[1]).first<{is_group:number}>();
    if (!group?.is_group) return error("This conversation is not a group.", 400);
    const result = await env.DB.prepare("SELECT u.id, u.username, u.public_username, u.display_name, u.password_hash, u.password_salt, u.bio, u.created_at FROM users u JOIN conversation_members m ON m.user_id = u.id WHERE m.conversation_id = ? ORDER BY CASE WHEN m.role = 'owner' THEN 0 ELSE 1 END, u.username")
      .bind(memberMatch[1]).all<UserRow>();
    return json({ members: (result.results ?? []).map(publicUser), canInvite: access.role === "owner" });
  }

  if (memberMatch && request.method === "POST") {
    const conversationId = memberMatch[1];
    const owner = await env.DB.prepare("SELECT role FROM conversation_members WHERE conversation_id = ? AND user_id = ?").bind(conversationId, user!.id).first<{role:string}>();
    if (!owner || owner.role !== "owner") return error("Only the conversation owner can invite people.", 403);
    const conversation = await env.DB.prepare("SELECT is_group,participant_limit,title FROM conversations WHERE id = ?").bind(conversationId).first<{is_group:number;participant_limit:number;title:string}>();
    if (!conversation || !conversation.is_group) return error("People can only be invited to group chats.");
    const input = await body(request);
    const username = typeof input?.username === "string" ? input.username.trim().replace(/^@/, "").toLowerCase() : "";
    const inviteUserId = typeof input?.userId === "string" ? input.userId.trim() : "";
    if (!inviteUserId && !validUsername(username)) return error("Enter a valid HangOwler username.");
    const invited = inviteUserId
      ? await env.DB.prepare("SELECT id, username, public_username, display_name, password_hash, password_salt, bio, created_at FROM users WHERE id = ?").bind(inviteUserId).first<UserRow>()
      : await env.DB.prepare("SELECT id, username, public_username, display_name, password_hash, password_salt, bio, created_at FROM users WHERE public_username = ? COLLATE NOCASE").bind(username).first<UserRow>();
    if (!invited) return error("No HangOwler account found with that username.", 404);
    if (invited.id === user!.id) return error("You are already the group owner.");
    if (await env.DB.prepare("SELECT 1 AS ok FROM conversation_members WHERE conversation_id = ? AND user_id = ?").bind(conversationId, invited.id).first()) return error("That person is already a group member.", 409);
    const alreadyPending = await env.DB.prepare("SELECT 1 AS ok FROM group_invites WHERE conversation_id=? AND invitee_id=? AND status='pending'").bind(conversationId,invited.id).first();
    if (alreadyPending) return json({ invited: true });
    const counts = await env.DB.prepare("SELECT (SELECT COUNT(*) FROM conversation_members WHERE conversation_id=?) AS members,(SELECT COUNT(*) FROM group_invites WHERE conversation_id=? AND status='pending') AS pending").bind(conversationId,conversationId).first<{members:number;pending:number}>();
    if ((counts?.members ?? 0) + (counts?.pending ?? 0) >= (conversation.participant_limit ?? 250)) return error("This group has reached its invitation limit of 250.",409);
    const created = now();
    // Reserve a participant slot atomically so concurrent invitations cannot exceed the cap.
    const inserted = await env.DB.prepare("INSERT INTO group_invites (id,conversation_id,inviter_id,invitee_id,status,created_at,updated_at) SELECT ?,?,?,?,'pending',?,? WHERE (SELECT COUNT(*) FROM conversation_members WHERE conversation_id=?) + (SELECT COUNT(*) FROM group_invites WHERE conversation_id=? AND status='pending') < (SELECT participant_limit FROM conversations WHERE id=?) ON CONFLICT(conversation_id,invitee_id) DO NOTHING").bind(id(),conversationId,user!.id,invited.id,created,created,conversationId,conversationId,conversationId).run();
    if (!inserted.meta?.changes) return error("This group has reached its invitation limit of 250.",409);
    await sendUserPush(env,invited.id,"HangOwler group invitation",user!.display_name+" invited you to "+conversation.title,"/#contacts","group-invite-"+conversationId);
    return json({ invited: true }, 201);
  }

  const leaveMatch = path.match(/^\/api\/conversations\/([a-f0-9-]+)$/i);
  if (leaveMatch && request.method === "DELETE") {
    // "Delete" removes only the caller's membership; other members keep their history.
    const conversationId = leaveMatch[1];
    const membership = await env.DB.prepare("SELECT role FROM conversation_members WHERE conversation_id = ? AND user_id = ?").bind(conversationId, user!.id).first<{ role: string }>();
    if (!membership) return error("Conversation not found.", 404);
    await env.DB.prepare("DELETE FROM conversation_members WHERE conversation_id = ? AND user_id = ?").bind(conversationId, user!.id).run();
    // Stop delivering live messages to someone who just left. The membership is already gone, so a failure here is only logged.
    let eviction: { evicted?: number; open?: number; closing?: number } = {};
    try {
      const room = await env.CHAT_ROOMS.get(env.CHAT_ROOMS.idFromName(conversationId)).fetch("https://chat-room/evict", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ userId: user!.id, ...(request.headers.get("x-hangowler-diag-close") ? { diag: request.headers.get("x-hangowler-diag-close") } : {}) }) });
      eviction = await room.json().catch(() => ({})) as typeof eviction;
    } catch (cause) { console.warn("Could not evict live sockets", cause); }
    const next = await env.DB.prepare("SELECT user_id FROM conversation_members WHERE conversation_id = ? ORDER BY joined_at ASC LIMIT 1").bind(conversationId).first<{ user_id: string }>();
    if (!next) {
      // Snapshot cloud object keys before the conversation/attachment foreign-key cascade.
      // Migration 0028 deliberately keeps the deletion queue independent of attachments.
      if (await cloudAttachmentSchemaReady(env.DB)) {
        const deletedAt = now();
        await env.DB.prepare(
          "INSERT OR IGNORE INTO attachment_deletion_jobs (attachment_id,object_key,size_bytes,status,created_at) SELECT id,object_key,size_bytes,'pending',? FROM attachments WHERE conversation_id=? AND deleted_at IS NULL"
        ).bind(deletedAt,conversationId).run();
      }
      await env.DB.prepare("DELETE FROM conversations WHERE id = ?").bind(conversationId).run(); // messages and attachment metadata cascade; deletion queue survives
    } else if (membership.role === "owner") {
      await env.DB.prepare("UPDATE conversation_members SET role = 'owner' WHERE conversation_id = ? AND user_id = ?").bind(conversationId, next.user_id).run();
    }
    return json({ left: true, evicted: eviction.evicted, open: eviction.open, ...(eviction.closing ? { closing: eviction.closing } : {}) });
  }

  const locationMatch = path.match(/^\/api\/conversations\/([a-f0-9-]+)\/locations(?:\/(requests)(?:\/([a-f0-9-]+))?)?$/i);
  if (locationMatch) {
    const conversationId = locationMatch[1];
    const isRequests = locationMatch[2] === "requests";
    const ownerId = locationMatch[3] ?? "";
    const member = await env.DB.prepare("SELECT 1 AS ok FROM conversation_members WHERE conversation_id = ? AND user_id = ?").bind(conversationId, user!.id).first();
    if (!member) return error("Conversation not found.", 404);
    if (await privateChatBlocked(env, conversationId, user!.id)) return error("Location sharing is unavailable because one of you has blocked the other.", 403);
    if (isRequests && request.method === "POST" && !ownerId) {
      const others = await env.DB.prepare("SELECT user_id FROM conversation_members WHERE conversation_id = ? AND user_id != ?").bind(conversationId, user!.id).all<{user_id:string}>();
      if (!others.results?.length) return error("Invite someone to this conversation before sharing a location.");
      const created = now();
      await env.DB.batch(others.results.map(row => env.DB.prepare("INSERT INTO location_share_consents (conversation_id, owner_id, recipient_id, status, requested_at, decided_at) VALUES (?, ?, ?, 'pending', ?, NULL) ON CONFLICT(conversation_id, owner_id, recipient_id) DO UPDATE SET status = 'pending', requested_at = excluded.requested_at, decided_at = NULL").bind(conversationId, user!.id, row.user_id, created)));
      return json({ requested: others.results.length });
    }
    if (isRequests && request.method === "GET") {
      const pending = await env.DB.prepare("SELECT c.owner_id, u.display_name, u.public_username, c.requested_at FROM location_share_consents c JOIN users u ON u.id = c.owner_id WHERE c.conversation_id = ? AND c.recipient_id = ? AND c.status = 'pending' ORDER BY c.requested_at DESC").bind(conversationId, user!.id).all<{owner_id:string;display_name:string;public_username:string|null;requested_at:string}>();
      return json({ requests: pending.results ?? [] });
    }
    if (isRequests && request.method === "POST" && ownerId) {
      const input = await body(request);
      const decision = input?.decision === "approve" ? "approved" : input?.decision === "decline" ? "declined" : "";
      if (!decision) return error("Choose approve or decline.");
      const result = await env.DB.prepare("UPDATE location_share_consents SET status = ?, decided_at = ? WHERE conversation_id = ? AND owner_id = ? AND recipient_id = ? AND status = 'pending'").bind(decision, now(), conversationId, ownerId, user!.id).run();
      if (!result.meta?.changes) return error("This location request is no longer pending.", 404);
      return json({ decision });
    }
    if (!isRequests && request.method === "GET") {
      const result = await env.DB.prepare("SELECT s.owner_id, u.display_name, u.public_username, s.latitude, s.longitude, s.accuracy, s.expires_at, s.updated_at FROM location_shares s JOIN location_share_consents c ON c.conversation_id = s.conversation_id AND c.owner_id = s.owner_id AND c.recipient_id = ? AND c.status = 'approved' JOIN users u ON u.id = s.owner_id WHERE s.conversation_id = ? AND s.is_active = 1 AND s.expires_at > ? ORDER BY s.updated_at DESC").bind(user!.id, conversationId, now()).all<Record<string,unknown>>();
      return json({ locations: result.results ?? [] });
    }
    if (!isRequests && request.method === "POST") {
      const input = await body(request);
      const latitude = Number(input?.latitude); const longitude = Number(input?.longitude);
      const accuracy = input?.accuracy == null ? null : Number(input.accuracy);
      const durationMinutes = Number(input?.durationMinutes ?? 60);
      if (!Number.isFinite(latitude) || latitude < -90 || latitude > 90 || !Number.isFinite(longitude) || longitude < -180 || longitude > 180 || (accuracy !== null && (!Number.isFinite(accuracy) || accuracy < 0 || accuracy > 10000))) return error("Invalid location coordinates.");
      if (![15, 60, 240, 480].includes(durationMinutes)) return error("Choose a valid sharing duration.");
      const approved = await env.DB.prepare("SELECT COUNT(*) AS total FROM location_share_consents WHERE conversation_id = ? AND owner_id = ? AND status = 'approved'").bind(conversationId, user!.id).first<{total:number}>();
      if (!approved?.total) return error("No recipient has approved your location request yet.", 423);
      const updated = now(); const expires = new Date(Date.now() + durationMinutes * 60000).toISOString();
      await env.DB.prepare("UPDATE location_shares SET is_active = 0 WHERE conversation_id = ? AND owner_id = ?").bind(conversationId, user!.id).run();
      await env.DB.prepare("INSERT INTO location_shares (id, conversation_id, owner_id, latitude, longitude, accuracy, expires_at, updated_at, is_active) VALUES (?, ?, ?, ?, ?, ?, ?, ?, 1)").bind(id(), conversationId, user!.id, latitude, longitude, accuracy, expires, updated).run();
      return json({ shared: true, expiresAt: expires });
    }
    if (!isRequests && request.method === "DELETE") {
      await env.DB.prepare("UPDATE location_shares SET is_active = 0 WHERE conversation_id = ? AND owner_id = ?").bind(conversationId, user!.id).run();
      return json({ stopped: true });
    }
  }

  // Per-user call inbox: one authenticated socket per signed-in client, so an incoming call
  // reaches the callee whichever screen or conversation they currently have open.
  if (path === "/api/calls/live" && request.method === "GET") {
    if (request.headers.get("upgrade")?.toLowerCase() !== "websocket") return error("WebSocket upgrade required.", 426);
    const forwarded = new Request(request);
    forwarded.headers.set("x-hangowler-user", user!.id);
    return env.CHAT_ROOMS.get(env.CHAT_ROOMS.idFromName(`inbox:${user!.id}`)).fetch(forwarded);
  }

  const callSignalMatch = path.match(/^\/api\/conversations\/([a-f0-9-]+)\/call-signal$/i);
  if (callSignalMatch && request.method === "POST") {
    const conversationId = callSignalMatch[1];
    const member = await env.DB.prepare("SELECT 1 AS ok FROM conversation_members WHERE conversation_id = ? AND user_id = ?").bind(conversationId, user!.id).first();
    if (!member) return error("Conversation not found.", 404);
    const input = await body(request);
    const targetId = typeof input?.targetId === "string" ? input.targetId : "";
    if (!targetId || targetId === user!.id) return error("Invalid call signal.", 400);
    const target = await env.DB.prepare("SELECT 1 AS ok FROM conversation_members WHERE conversation_id = ? AND user_id = ?").bind(conversationId, targetId).first();
    if (!target) return error("Call recipient is not in this conversation.", 403);
    if (await privateChatBlocked(env, conversationId, user!.id)) return error("Calls are unavailable because one of you has blocked the other.", 403);
    const signal = cleanCallSignal(input?.signal);
    if (!signal) return error("Invalid call signal.", 400);
    if (JSON.stringify(signal).length > 16000) return error("Call signal is too large.", 413);
    const signalType = typeof signal.type === "string" ? signal.type : "";
    const signalCallId = typeof signal.callId === "string" ? signal.callId : "";
    const signalMedia = signal.media === "video" ? "video" : "audio";

    const conversation = await env.DB.prepare("SELECT is_group FROM conversations WHERE id=?").bind(conversationId).first<{is_group:number}>();
    if (signalType === "offer" && (!conversation || conversation.is_group !== 0)) {
      return error("Voice and video calls are only available in private conversations.", 403);
    }

    if (signalType === "offer") {
      const expiresAt = new Date(Date.now() + 45_000).toISOString();
      try {
        const created = await env.DB.prepare(
          "INSERT OR IGNORE INTO call_invitations (call_id,conversation_id,caller_id,recipient_id,caller_name,media,offer_json,status,created_at,expires_at,updated_at) " +
          "VALUES (?,?,?,?,?,?,?,'pending',?,?,?)"
        ).bind(
          signalCallId, conversationId, user!.id, targetId, user!.display_name,
          signalMedia, JSON.stringify(signal), now(), expiresAt, now()
        ).run();
        if (!created.meta?.changes) return error("This call invitation could not be created. Start a new call.", 409);
      } catch (inviteError) {
        console.warn("Call invitation storage is unavailable; refusing to relay an unrecorded offer:", inviteError);
        return error("Call setup is temporarily unavailable. Please try again.", 503);
      }
    } else {
      // Verify the call ID belongs to this exact caller/callee pair and conversation.
      let invitation: { caller_id: string; recipient_id: string; status: string; expires_at: string } | null = null;
      try {
        invitation = await env.DB.prepare("SELECT caller_id,recipient_id,status,expires_at FROM call_invitations WHERE call_id=? AND conversation_id=?")
          .bind(signalCallId, conversationId).first<{ caller_id: string; recipient_id: string; status: string; expires_at: string }>();
      } catch (inviteError) {
        console.warn("Call invitation could not be verified:", inviteError);
        return error("Call verification is temporarily unavailable.", 503);
      }
      if (!invitation || invitation.expires_at <= now() ||
          !((invitation.caller_id === user!.id && invitation.recipient_id === targetId) ||
            (invitation.recipient_id === user!.id && invitation.caller_id === targetId))) {
        return error("This call invitation is invalid or has expired.", 403);
      }
      if (["answer","reject","busy"].includes(signalType) &&
          (user!.id !== invitation.recipient_id || invitation.status !== "pending")) {
        return error("Only the invited recipient can respond to a pending call.", 403);
      }
      if (["ice-candidate","hangup"].includes(signalType) && !["pending","accepted"].includes(invitation.status)) {
        return error("This call is no longer active.", 409);
      }
      if (["answer","reject","hangup","busy"].includes(signalType)) {
        const status = signalType === "answer" ? "accepted" : "resolved";
        await env.DB.prepare("UPDATE call_invitations SET status=?,updated_at=? WHERE call_id=? AND conversation_id=? AND status IN ('pending','accepted')")
          .bind(status, now(), signalCallId, conversationId).run();
      }
    }

    const payload = JSON.stringify({ kind: "call-signal", conversationId, senderId: user!.id, senderName: user!.display_name, targetId, signal });
    const deliver = async (roomName: string): Promise<number> => {
      const room = env.CHAT_ROOMS.get(env.CHAT_ROOMS.idFromName(roomName));
      const result = await room.fetch("https://chat-room/broadcast", {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: payload
      });
      const delivery = await result.json().catch(() => ({})) as { sockets?: number };
      return Number(delivery.sockets) || 0;
    };
    let delivered = await deliver(`inbox:${targetId}`);
    if (delivered === 0) delivered = await deliver(conversationId);
    if (signalType === "offer") {
      // Send a high-priority data push even when a socket exists: Android may suspend
      // the process while the Durable Object still reports the socket as connected.
      // The native service suppresses the notification if the live call UI already rang.
      try {
        await sendFcmIncomingCallPush(env, targetId, conversationId, signalCallId, user!.id, user!.display_name, signalMedia);
      } catch (pushError) {
        console.warn("Incoming-call push could not be sent:", pushError);
      }
    }
    return json({ sent: true, delivered, pushAttempted: signalType === "offer" });
  }

  if (path === "/api/calls/pending" && request.method === "GET") {
    const timestamp = now();
    try {
      await env.DB.prepare(
        "UPDATE call_invitations SET status='expired',updated_at=? WHERE recipient_id=? AND status='pending' AND expires_at<=?"
      ).bind(timestamp, user!.id, timestamp).run();
      const rows = await env.DB.prepare(
        "SELECT call_id AS callId,conversation_id AS conversationId,caller_id AS callerId,caller_name AS callerName,offer_json AS offerJson " +
        "FROM call_invitations WHERE recipient_id=? AND status='pending' AND expires_at>? ORDER BY created_at DESC LIMIT 5"
      ).bind(user!.id, timestamp).all<{
        callId:string;conversationId:string;callerId:string;callerName:string;offerJson:string;
      }>();
      const calls = (rows.results ?? []).flatMap(row => {
        try {
          const signal = JSON.parse(row.offerJson) as Record<string, unknown>;
          return [{
            kind: "call-signal",
            conversationId: row.conversationId,
            senderId: row.callerId,
            senderName: row.callerName,
            signal,
          }];
        } catch {
          return [];
        }
      });
      return json({ calls, pendingAvailable: true });
    } catch (inviteError) {
      console.warn("Pending call invitations are unavailable until the D1 migration is applied:", inviteError);
      return json({ calls: [], pendingAvailable: false });
    }
  }

  const liveMatch = path.match(/^\/api\/conversations\/([a-f0-9-]+)\/live$/i);
  if (liveMatch && request.method === "GET") {
    if (request.headers.get("upgrade")?.toLowerCase() !== "websocket") return error("WebSocket upgrade required.", 426);
    const member = await env.DB.prepare("SELECT 1 AS ok FROM conversation_members WHERE conversation_id = ? AND user_id = ?").bind(liveMatch[1], user!.id).first();
    if (!member) return error("Conversation not found.", 404);
    if (await privateChatBlocked(env, liveMatch[1], user!.id)) return error("Live chat is unavailable because one of you has blocked the other.", 403);
    const roomId = env.CHAT_ROOMS.idFromName(liveMatch[1]);
    // Tell the room who this is. set() overwrites any client-supplied value, so it cannot be spoofed.
    const forwarded = new Request(request);
    forwarded.headers.set("x-hangowler-user", user!.id);
    return env.CHAT_ROOMS.get(roomId).fetch(forwarded);
  }

  if (path === "/api/blocks" && request.method === "GET") {
    const rows = await env.DB.prepare("SELECT u.id AS userId, u.display_name AS displayName, u.public_username AS username, b.created_at AS createdAt FROM user_blocks b JOIN users u ON u.id = b.blocked_id WHERE b.blocker_id = ? ORDER BY b.created_at DESC").bind(user!.id).all<{userId:string;displayName:string;username:string|null;createdAt:string}>();
    return json({ blocks: rows.results ?? [] });
  }
  if (path === "/api/blocks" && request.method === "POST") {
    const input = await body(request);
    const targetId = typeof input?.userId === "string" ? input.userId.trim() : "";
    if (!/^[a-f0-9-]{36}$/i.test(targetId)) return error("Choose a person to block.");
    if (targetId === user!.id) return error("You cannot block yourself.");
    const target = await env.DB.prepare("SELECT 1 AS ok FROM users WHERE id = ?").bind(targetId).first();
    if (!target) return error("That person was not found.", 404);
    await env.DB.prepare("INSERT OR IGNORE INTO user_blocks (blocker_id, blocked_id, created_at) VALUES (?,?,?)").bind(user!.id, targetId, now()).run();
    // Close both participants’ existing sockets in every shared conversation.
    // The live endpoint now rejects reconnects while this block remains active.
    const shared = await env.DB.prepare("SELECT a.conversation_id AS conversationId FROM conversation_members a JOIN conversation_members b ON b.conversation_id = a.conversation_id WHERE a.user_id = ? AND b.user_id = ?").bind(user!.id, targetId).all<{conversationId:string}>();
    for (const row of shared.results ?? []) {
      const room = env.CHAT_ROOMS.get(env.CHAT_ROOMS.idFromName(row.conversationId));
      await Promise.all([user!.id, targetId].map((userId) => room.fetch("https://chat-room/evict", {
        method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ userId })
      }).catch((cause) => { console.warn("Blocked conversation socket eviction deferred", cause); return new Response(null, { status: 503 }); })));
    }
    return json({ blocked: true }, 201);
  }
  const blockMatch = path.match(/^\/api\/blocks\/([a-f0-9-]{36})$/i);
  if (blockMatch && request.method === "DELETE") {
    await env.DB.prepare("DELETE FROM user_blocks WHERE blocker_id = ? AND blocked_id = ?").bind(user!.id, blockMatch[1]).run();
    return json({ blocked: false });
  }
  if (path === "/api/conversation-prefs" && request.method === "GET") {
    const rows = await env.DB.prepare("SELECT conversation_id AS conversationId, muted_until AS mutedUntil, archived, is_favorite AS isFavorite, folder_name AS folderName FROM conversation_prefs WHERE user_id = ?").bind(user!.id).all<{conversationId:string;mutedUntil:string|null;archived:number;isFavorite:number;folderName:string|null}>();
    return json({ prefs: (rows.results ?? []).map(row => ({ conversationId: row.conversationId, mutedUntil: row.mutedUntil, archived: row.archived === 1, isFavorite: row.isFavorite === 1, folderName: row.folderName })) });
  }
  const prefsMatch = path.match(/^\/api\/conversations\/([a-f0-9-]+)\/prefs$/i);
  if (prefsMatch && request.method === "PUT") {
    const conversationId = prefsMatch[1];
    const member = await env.DB.prepare("SELECT 1 AS ok FROM conversation_members WHERE conversation_id = ? AND user_id = ?").bind(conversationId, user!.id).first();
    if (!member) return error("Conversation not found.", 404);
    const input = await body(request);
    const current = await env.DB.prepare("SELECT muted_until AS mutedUntil, archived, is_favorite AS isFavorite, folder_name AS folderName FROM conversation_prefs WHERE user_id = ? AND conversation_id = ?").bind(user!.id, conversationId).first<{mutedUntil:string|null;archived:number;isFavorite:number;folderName:string|null}>();
    let mutedUntil = current?.mutedUntil ?? null;
    let archived = current?.archived === 1;
    let isFavorite = current?.isFavorite === 1;
    let folderName = current?.folderName ?? null;
    if (input && "mutedUntil" in input) {
      if (input.mutedUntil === null) mutedUntil = null;
      else if (typeof input.mutedUntil === "string" && Number.isFinite(Date.parse(input.mutedUntil))) mutedUntil = new Date(Date.parse(input.mutedUntil)).toISOString();
      else return error("Mute time is invalid.");
    }
    if (input && "archived" in input) {
      if (typeof input.archived !== "boolean") return error("Archived must be true or false.");
      archived = input.archived;
    }
    if (input && "isFavorite" in input) {
      if (typeof input.isFavorite !== "boolean") return error("Favorite must be true or false.");
      isFavorite = input.isFavorite;
    }
    if (input && "folderName" in input) {
      if (input.folderName !== null && (typeof input.folderName !== "string" || input.folderName.trim().length > 32)) return error("Folder name must be 32 characters or fewer.");
      folderName = typeof input.folderName === "string" && input.folderName.trim() ? input.folderName.trim() : null;
    }
    await env.DB.prepare("INSERT INTO conversation_prefs (user_id, conversation_id, muted_until, archived, is_favorite, folder_name, updated_at) VALUES (?,?,?,?,?,?,?) ON CONFLICT(user_id, conversation_id) DO UPDATE SET muted_until = excluded.muted_until, archived = excluded.archived, is_favorite = excluded.is_favorite, folder_name = excluded.folder_name, updated_at = excluded.updated_at").bind(user!.id, conversationId, mutedUntil, archived ? 1 : 0, isFavorite ? 1 : 0, folderName, now()).run();
    return json({ conversationId, mutedUntil, archived, isFavorite, folderName });
  }

  const presenceMatch = path.match(/^\/api\/conversations\/([a-f0-9-]+)\/presence$/i);
  if (presenceMatch && request.method === "GET") {
    const conversationId = presenceMatch[1];
    const member = await env.DB.prepare("SELECT 1 AS ok FROM conversation_members WHERE conversation_id = ? AND user_id = ?").bind(conversationId, user!.id).first();
    if (!member) return error("Conversation not found.", 404);
    const peer = await env.DB.prepare("SELECT u.last_seen_at AS lastSeenAt, u.last_seen_visibility AS visibility, u.status AS status FROM conversations c JOIN conversation_members m ON m.conversation_id = c.id AND m.user_id != ? JOIN users u ON u.id = m.user_id WHERE c.id = ? AND c.is_group = 0").bind(user!.id, conversationId).first<{ lastSeenAt: string | null; visibility: string; status: string | null }>();
    if (!peer || peer.visibility === "nobody" || !peer.lastSeenAt) return json({ visible: false });
    const online = Date.now() - Date.parse(peer.lastSeenAt) < 120_000;
    const status = peer.status === "Busy" || peer.status === "Idle" ? peer.status : "Online";
    return json({ visible: true, online, status, lastSeenAt: peer.lastSeenAt });
  }
  if (path === "/api/privacy" && request.method === "GET") {
    const row = await env.DB.prepare("SELECT last_seen_visibility AS lastSeen FROM users WHERE id = ?").bind(user!.id).first<{ lastSeen: string }>();
    return json({ lastSeen: row?.lastSeen === "nobody" ? "nobody" : "everyone" });
  }
  if (path === "/api/privacy" && request.method === "PUT") {
    const input = await body(request);
    if (input?.lastSeen !== "everyone" && input?.lastSeen !== "nobody") return error("Last seen must be 'everyone' or 'nobody'.");
    await env.DB.prepare("UPDATE users SET last_seen_visibility = ? WHERE id = ?").bind(input.lastSeen, user!.id).run();
    return json({ lastSeen: input.lastSeen });
  }
  const disappearingMatch = path.match(/^\/api\/conversations\/([a-f0-9-]+)\/disappearing$/i);
  if (disappearingMatch && request.method === "PUT") {
    const conversationId = disappearingMatch[1];
    const member = await env.DB.prepare("SELECT role FROM conversation_members WHERE conversation_id = ? AND user_id = ?").bind(conversationId, user!.id).first<{ role: string }>();
    if (!member) return error("Conversation not found.", 404);
    const conversation = await env.DB.prepare("SELECT is_group AS isGroup FROM conversations WHERE id = ?").bind(conversationId).first<{ isGroup: number }>();
    if (conversation?.isGroup && member.role !== "owner" && member.role !== "admin") return error("Only group owners and admins can change disappearing messages.", 403);
    const input = await body(request);
    const allowed = [0, 3600, 86400, 604800];
    if (typeof input?.seconds !== "number" || !allowed.includes(input.seconds)) return error("Choose off, 1 hour, 1 day or 7 days.");
    await env.DB.prepare("UPDATE conversations SET disappear_after_seconds = ? WHERE id = ?").bind(input.seconds || null, conversationId).run();
    await env.CHAT_ROOMS.get(env.CHAT_ROOMS.idFromName(conversationId)).fetch("https://chat-room/broadcast", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ kind: "disappearing-changed", conversationId, seconds: input.seconds }) });
    return json({ conversationId, seconds: input.seconds });
  }
  const disappearingGet = path.match(/^\/api\/conversations\/([a-f0-9-]+)\/disappearing$/i);
  if (disappearingGet && request.method === "GET") {
    const conversationId = disappearingGet[1];
    const member = await env.DB.prepare("SELECT 1 AS ok FROM conversation_members WHERE conversation_id = ? AND user_id = ?").bind(conversationId, user!.id).first();
    if (!member) return error("Conversation not found.", 404);
    const row = await env.DB.prepare("SELECT disappear_after_seconds AS seconds FROM conversations WHERE id = ?").bind(conversationId).first<{ seconds: number | null }>();
    return json({ seconds: row?.seconds ?? 0 });
  }

  const readMatch = path.match(/^\/api\/conversations\/([a-f0-9-]+)\/read$/i);
  if (readMatch && request.method === "POST") {
    const conversationId = readMatch[1];
    const member = await env.DB.prepare("SELECT 1 AS ok FROM conversation_members WHERE conversation_id = ? AND user_id = ?").bind(conversationId, user!.id).first();
    if (!member) return error("Conversation not found.", 404);
    const readAt = now();
    await env.DB.prepare("INSERT INTO conversation_read_receipts (conversation_id,user_id,last_read_at) VALUES (?,?,?) ON CONFLICT(conversation_id,user_id) DO UPDATE SET last_read_at=excluded.last_read_at").bind(conversationId,user!.id,readAt).run();
    return json({ read: true, readAt });
  }
  if (readMatch && request.method === "DELETE") {
    const conversationId = readMatch[1];
    const member = await env.DB.prepare("SELECT 1 AS ok FROM conversation_members WHERE conversation_id = ? AND user_id = ?").bind(conversationId, user!.id).first();
    if (!member) return error("Conversation not found.", 404);
    await env.DB.prepare("DELETE FROM conversation_read_receipts WHERE conversation_id=? AND user_id=?").bind(conversationId,user!.id).run();
    return json({ read: false });
  }

  // Message controls: every operation is scoped to a conversation the caller belongs to.
  const messageAction = path.match(/^\/api\/conversations\/([a-f0-9-]+)\/messages\/([a-f0-9-]+)(?:\/(pin|reactions|forward))?$/i);
  if (messageAction) {
    const conversationId = messageAction[1]; const messageId = messageAction[2]; const action = messageAction[3] ?? "";
    const member = await env.DB.prepare("SELECT 1 AS ok FROM conversation_members WHERE conversation_id=? AND user_id=?").bind(conversationId,user!.id).first();
    if (!member) return error("Conversation not found.",404);
    const cloudAttachmentsReady = await cloudAttachmentSchemaReady(env.DB);
    const attachmentField = cloudAttachmentsReady ? "attachment_id" : "NULL AS attachment_id";
    const message = await env.DB.prepare(`SELECT id,sender_id,text,deleted_at,${attachmentField} FROM messages WHERE id=? AND conversation_id=?`).bind(messageId,conversationId).first<{id:string;sender_id:string;text:string;deleted_at:string|null;attachment_id:string|null}>();
    if (!message) return error("Message not found.",404);
    if (action === "forward" && request.method === "POST") {
      if (message.deleted_at) return error("Deleted messages cannot be forwarded.",409);
      const input = await body(request);
      const destinationConversationId = typeof input?.destinationConversationId === "string" ? input.destinationConversationId : "";
      if (!/^[a-f0-9-]{36}$/i.test(destinationConversationId)) return error("Choose a valid destination conversation.");
      const destinationMember = await env.DB.prepare("SELECT 1 AS ok FROM conversation_members WHERE conversation_id=? AND user_id=?").bind(destinationConversationId,user!.id).first();
      if (!destinationMember) return error("Destination conversation not found.",404);
      if (await privateChatBlocked(env, destinationConversationId, user!.id)) return error("You cannot send messages in this chat because one of you has blocked the other.",403);
      const source = await env.DB.prepare("SELECT text,attachment_name,attachment_data_url FROM messages WHERE id=? AND conversation_id=? AND deleted_at IS NULL").bind(messageId,conversationId).first<{text:string;attachment_name:string|null;attachment_data_url:string|null}>();
      if (!source) return error("Message is no longer available.",404);
      const forwardedText = source.text ? "↪ " + source.text : "";
      const attachmentName = source.attachment_name ?? null;
      const attachmentDataUrl = source.attachment_data_url ?? null;
      if (!forwardedText && !attachmentDataUrl) return error("This message cannot be forwarded.",409);
      const created = now(); const forwardedId = id();
      const previewText = forwardedText || (attachmentName ? `Attachment: ${attachmentName}` : "Forwarded attachment");
      const disappear = await env.DB.prepare("SELECT disappear_after_seconds AS seconds FROM conversations WHERE id=?").bind(destinationConversationId).first<{seconds:number|null}>();
      const expiresAt = disappear?.seconds && disappear.seconds > 0 ? new Date(Date.parse(created) + disappear.seconds * 1000).toISOString() : null;
      await env.DB.batch([
        env.DB.prepare("INSERT INTO messages (id,conversation_id,sender_id,text,created_at,attachment_name,attachment_data_url) VALUES (?,?,?,?,?,?,?)").bind(forwardedId,destinationConversationId,user!.id,forwardedText,created,attachmentName,attachmentDataUrl),
        env.DB.prepare("UPDATE conversations SET last_message=?,updated_at=? WHERE id=?").bind(previewText.slice(0,240),created,destinationConversationId)
      ]);
      if (expiresAt) await env.DB.prepare("UPDATE messages SET expires_at=? WHERE id=?").bind(expiresAt,forwardedId).run();
      const forwardedMessage = {id:forwardedId,conversationId:destinationConversationId,senderId:user!.id,text:forwardedText,createdAt:created,expiresAt,attachmentName,attachmentDataUrl,forwarded:true};
      await env.CHAT_ROOMS.get(env.CHAT_ROOMS.idFromName(destinationConversationId)).fetch("https://chat-room/broadcast",{method:"POST",headers:{"content-type":"application/json"},body:JSON.stringify(forwardedMessage)});
      try { await sendConversationPushes(env,destinationConversationId,user!.id,previewText); } catch (cause) { console.warn("Forward notification step failed",cause); }
      return json({message:forwardedMessage},201);
    }
    if (action === "pin" && request.method === "POST") {
      await env.DB.prepare("UPDATE messages SET pinned_at=? WHERE id=? AND conversation_id=?").bind(now(),messageId,conversationId).run();
      await env.CHAT_ROOMS.get(env.CHAT_ROOMS.idFromName(conversationId)).fetch("https://chat-room/broadcast",{method:"POST",headers:{"content-type":"application/json"},body:JSON.stringify({kind:"message-pinned",conversationId,messageId,pinnedAt:now(),pinnedBy:user!.id})});
      return json({pinned:true});
    }
    if (action === "pin" && request.method === "DELETE") {
      await env.DB.prepare("UPDATE messages SET pinned_at=NULL WHERE id=? AND conversation_id=?").bind(messageId,conversationId).run();
      await env.CHAT_ROOMS.get(env.CHAT_ROOMS.idFromName(conversationId)).fetch("https://chat-room/broadcast",{method:"POST",headers:{"content-type":"application/json"},body:JSON.stringify({kind:"message-unpinned",conversationId,messageId})});
      return json({pinned:false});
    }
    if (action === "reactions" && request.method === "POST") {
      if (message.deleted_at) return error("Deleted messages cannot be reacted to.",409);
      const input = await body(request); const emoji = typeof input?.emoji === "string" ? input.emoji : "";
      if (!["👍","❤️","😂","😮","😢","🙏","🔥","🎉"].includes(emoji)) return error("Choose a supported reaction.");
      await env.DB.prepare("INSERT INTO message_reactions (message_id,user_id,emoji,created_at) VALUES (?,?,?,?) ON CONFLICT(message_id,user_id) DO UPDATE SET emoji=excluded.emoji,created_at=excluded.created_at").bind(messageId,user!.id,emoji,now()).run();
      const reactions = await env.DB.prepare("SELECT emoji,COUNT(*) AS count FROM message_reactions WHERE message_id=? GROUP BY emoji ORDER BY emoji").bind(messageId).all<{emoji:string;count:number}>();
      await env.CHAT_ROOMS.get(env.CHAT_ROOMS.idFromName(conversationId)).fetch("https://chat-room/broadcast",{method:"POST",headers:{"content-type":"application/json"},body:JSON.stringify({kind:"message-reactions",conversationId,messageId,reactions:reactions.results ?? []})});
      return json({reactions:reactions.results ?? []});
    }
    if (action === "reactions" && request.method === "DELETE") {
      await env.DB.prepare("DELETE FROM message_reactions WHERE message_id=? AND user_id=?").bind(messageId,user!.id).run();
      const reactions = await env.DB.prepare("SELECT emoji,COUNT(*) AS count FROM message_reactions WHERE message_id=? GROUP BY emoji ORDER BY emoji").bind(messageId).all<{emoji:string;count:number}>();
      await env.CHAT_ROOMS.get(env.CHAT_ROOMS.idFromName(conversationId)).fetch("https://chat-room/broadcast",{method:"POST",headers:{"content-type":"application/json"},body:JSON.stringify({kind:"message-reactions",conversationId,messageId,reactions:reactions.results ?? []})});
      return json({reactions:reactions.results ?? []});
    }
    if (!action && request.method === "PATCH") {
      if (message.sender_id !== user!.id) return error("Only the sender can edit this message.",403);
      if (message.deleted_at) return error("Deleted messages cannot be edited.",409);
      const input = await body(request); const text = typeof input?.text === "string" ? input.text.trim() : "";
      if (!text || text.length > 10000) return error("Edited message must contain 1–10,000 characters.");
      const editedAt = now();
      await env.DB.prepare("UPDATE messages SET text=?,edited_at=? WHERE id=? AND conversation_id=? AND sender_id=?").bind(text,editedAt,messageId,conversationId,user!.id).run();
      await env.DB.prepare("UPDATE conversations SET last_message=?,updated_at=? WHERE id=? AND last_message=?").bind(text.slice(0,240),editedAt,conversationId,message.text.slice(0,240)).run();
      const updated = {kind:"message-edited",conversationId,messageId,text,editedAt};
      await env.CHAT_ROOMS.get(env.CHAT_ROOMS.idFromName(conversationId)).fetch("https://chat-room/broadcast",{method:"POST",headers:{"content-type":"application/json"},body:JSON.stringify(updated)});
      return json({message:{id:messageId,text,editedAt}});
    }
    if (!action && request.method === "DELETE") {
      if (message.sender_id !== user!.id) return error("Only the sender can delete this message.",403);
      const deletedAt = now();
      const statements = [
        env.DB.prepare("UPDATE messages SET text='',attachment_name=NULL,attachment_data_url=NULL,deleted_at=? WHERE id=? AND conversation_id=? AND sender_id=? AND deleted_at IS NULL").bind(deletedAt,messageId,conversationId,user!.id),
        env.DB.prepare("DELETE FROM message_reactions WHERE message_id=?").bind(messageId),
        env.DB.prepare("UPDATE messages SET reply_to_text='This message was deleted',reply_to_sender_id=NULL WHERE reply_to_message_id=?").bind(messageId)
      ];
      if (message.attachment_id && await cloudAttachmentSchemaReady(env.DB)) {
        statements.push(
          env.DB.prepare("INSERT OR IGNORE INTO attachment_deletion_jobs (attachment_id,object_key,size_bytes,status,created_at) SELECT id,object_key,size_bytes,'pending',? FROM attachments WHERE id=? AND deleted_at IS NULL").bind(deletedAt,message.attachment_id),
          env.DB.prepare("UPDATE attachments SET deleted_at=? WHERE id=? AND deleted_at IS NULL").bind(deletedAt,message.attachment_id)
        );
      }
      await env.DB.batch(statements);
      const updated = {kind:"message-deleted",conversationId,messageId,deletedAt};
      await env.CHAT_ROOMS.get(env.CHAT_ROOMS.idFromName(conversationId)).fetch("https://chat-room/broadcast",{method:"POST",headers:{"content-type":"application/json"},body:JSON.stringify(updated)});
      return json({deleted:true,deletedAt});
    }
  }

  const scheduledCollection = path.match(/^\/api\/conversations\/([a-f0-9-]+)\/scheduled-messages$/i);
  if (scheduledCollection) {
    const conversationId = scheduledCollection[1];
    const member = await env.DB.prepare("SELECT 1 AS ok FROM conversation_members WHERE conversation_id=? AND user_id=?").bind(conversationId,user!.id).first();
    if (!member) return error("Conversation not found.",404);
    if (request.method === "GET") {
      const rows = await env.DB.prepare("SELECT id,conversation_id AS conversationId,text,send_at AS sendAt,status,created_at AS createdAt FROM scheduled_messages WHERE conversation_id=? AND sender_id=? AND status IN ('pending','sending') ORDER BY send_at ASC LIMIT 100").bind(conversationId,user!.id).all();
      return json({ scheduledMessages: rows.results ?? [] });
    }
    if (request.method === "POST") {
      const input = await body(request);
      const text = typeof input?.text === "string" ? input.text.trim() : "";
      const sendAt = typeof input?.sendAt === "string" ? input.sendAt : "";
      const timestamp = Date.parse(sendAt);
      const minimum = Date.now() + 60_000;
      const maximum = Date.now() + 30 * 24 * 60 * 60 * 1000;
      if (!text || text.length > 10000) return error("Write a message of up to 10,000 characters.");
      if (!Number.isFinite(timestamp) || timestamp < minimum || timestamp > maximum) return error("Choose a send time at least one minute from now and within 30 days.");
      if (await privateChatBlocked(env,conversationId,user!.id)) return error("You cannot send messages in this chat because one of you has blocked the other.",403);
      const scheduledId = id();
      await env.DB.prepare("INSERT INTO scheduled_messages (id,conversation_id,sender_id,text,send_at,status,created_at) VALUES (?,?,?,?,?,'pending',?)").bind(scheduledId,conversationId,user!.id,text,new Date(timestamp).toISOString(),now()).run();
      return json({ scheduledMessage: { id: scheduledId, conversationId, text, sendAt: new Date(timestamp).toISOString(), status: "pending" } },201);
    }
  }
  const scheduledCancel = path.match(/^\/api\/scheduled-messages\/([a-f0-9-]+)$/i);
  if (scheduledCancel && request.method === "DELETE") {
    const cancelled = await env.DB.prepare("UPDATE scheduled_messages SET status='cancelled' WHERE id=? AND sender_id=? AND status='pending'").bind(scheduledCancel[1],user!.id).run();
    if (!cancelled.meta?.changes) return error("Scheduled message was already sent, is being sent, or is unavailable.",409);
    return json({ cancelled: true });
  }

  const pollsCollection = path.match(/^\/api\/conversations\/([a-f0-9-]+)\/polls$/i);
  if (pollsCollection) {
    const conversationId = pollsCollection[1];
    const member = await env.DB.prepare("SELECT 1 AS ok FROM conversation_members WHERE conversation_id=? AND user_id=?").bind(conversationId,user!.id).first();
    if (!member) return error("Conversation not found.",404);
    if (request.method === "GET") {
      const polls = await env.DB.prepare("SELECT id,question,creator_id AS creatorId,created_at AS createdAt,is_quiz AS isQuiz,correct_option_id AS correctOptionId,explanation,closed_at AS closedAt FROM polls WHERE conversation_id=? ORDER BY created_at DESC LIMIT 50").bind(conversationId).all<{id:string;question:string;creatorId:string;createdAt:string;isQuiz:number;correctOptionId:string|null;explanation:string|null;closedAt:string|null}>();
      const items = [];
      for (const poll of polls.results ?? []) {
        const options = await env.DB.prepare("SELECT o.id,o.option_text AS text,o.position,COUNT(v.user_id) AS votes FROM poll_options o LEFT JOIN poll_votes v ON v.option_id=o.id WHERE o.poll_id=? GROUP BY o.id ORDER BY o.position").bind(poll.id).all<{id:string;text:string;position:number;votes:number}>();
        const myVote = await env.DB.prepare("SELECT option_id AS optionId FROM poll_votes WHERE poll_id=? AND user_id=?").bind(poll.id,user!.id).first<{optionId:string}>();
        const totalVotes = (options.results ?? []).reduce((sum,option)=>sum+Number(option.votes||0),0);
        items.push({...poll,isQuiz:poll.isQuiz===1,correctOptionId:poll.isQuiz===1 && myVote ? poll.correctOptionId : null,explanation:poll.isQuiz===1 && myVote ? poll.explanation : null,options:options.results ?? [],totalVotes,myVote:myVote?.optionId ?? null});
      }
      return json({polls:items});
    }
    if (request.method === "POST") {
      const input = await body(request);
      const question = typeof input?.question === "string" ? input.question.trim() : "";
      const rawOptions = Array.isArray(input?.options) ? input.options : [];
      const options = rawOptions.map((value: unknown)=>typeof value==="string"?value.trim():"").filter((value: string)=>value.length>0);
      const isQuiz = input?.isQuiz === true;
      const correctIndex = input && Number.isInteger(input.correctIndex) ? Number(input.correctIndex) : -1;
      const explanation = typeof input?.explanation === "string" ? input.explanation.trim().slice(0,500) : "";
      if (!question || question.length>300) return error("Enter a question of up to 300 characters.");
      if (options.length<2 || options.length>10 || options.some((option: string)=>option.length>120)) return error("Add between 2 and 10 options, each up to 120 characters.");
      if (new Set(options.map((option: string)=>option.toLowerCase())).size!==options.length) return error("Poll options must be unique.");
      if (isQuiz && (correctIndex<0 || correctIndex>=options.length)) return error("Choose the correct quiz answer.");
      if (await privateChatBlocked(env,conversationId,user!.id)) return error("You cannot create a poll in this chat.",403);
      const pollId=id(), created=now(), optionIds=options.map(()=>id());
      const statements: D1PreparedStatement[] = [
        env.DB.prepare("INSERT INTO polls (id,conversation_id,creator_id,question,created_at,is_quiz,correct_option_id,explanation) VALUES (?,?,?,?,?,?,?,?)")
          .bind(pollId,conversationId,user!.id,question,created,isQuiz?1:0,isQuiz?optionIds[correctIndex]:null,isQuiz?explanation:null),
        ...options.map((option: string,index: number)=>env.DB.prepare("INSERT INTO poll_options (id,poll_id,option_text,position) VALUES (?,?,?,?)").bind(optionIds[index],pollId,option,index))
      ];
      await env.DB.batch(statements);
      const payload={id:pollId,conversationId,question,creatorId:user!.id,createdAt:created,isQuiz,options:options.map((text: string,index: number)=>({id:optionIds[index],text,position:index,votes:0})),totalVotes:0,myVote:null,correctOptionId:null,explanation:null};
      await env.CHAT_ROOMS.get(env.CHAT_ROOMS.idFromName(conversationId)).fetch("https://chat-room/broadcast",{method:"POST",headers:{"content-type":"application/json"},body:JSON.stringify({type:"poll_created",poll:payload})});
      return json({poll:payload},201);
    }
  }
  const pollVote = path.match(/^\/api\/polls\/([a-f0-9-]+)\/vote$/i);
  if (pollVote && request.method === "POST") {
    const input=await body(request);
    const optionId=typeof input?.optionId==="string"?input.optionId:"";
    const poll=await env.DB.prepare("SELECT p.id,p.conversation_id AS conversationId,p.closed_at AS closedAt FROM polls p JOIN conversation_members m ON m.conversation_id=p.conversation_id AND m.user_id=? WHERE p.id=?").bind(user!.id,pollVote[1]).first<{id:string;conversationId:string;closedAt:string|null}>();
    if (!poll) return error("Poll not found.",404);
    if (poll.closedAt) return error("This poll is closed.",409);
    const option=await env.DB.prepare("SELECT id FROM poll_options WHERE id=? AND poll_id=?").bind(optionId,poll.id).first();
    if (!option) return error("Choose a valid poll option.");
    await env.DB.prepare("INSERT INTO poll_votes (poll_id,option_id,user_id,created_at) VALUES (?,?,?,?) ON CONFLICT(poll_id,user_id) DO UPDATE SET option_id=excluded.option_id,created_at=excluded.created_at").bind(poll.id,optionId,user!.id,now()).run();
    const totals=await env.DB.prepare("SELECT option_id AS optionId,COUNT(*) AS votes FROM poll_votes WHERE poll_id=? GROUP BY option_id").bind(poll.id).all<{optionId:string;votes:number}>();
    const result={pollId:poll.id,conversationId:poll.conversationId,optionId,totals:totals.results??[]};
    await env.CHAT_ROOMS.get(env.CHAT_ROOMS.idFromName(poll.conversationId)).fetch("https://chat-room/broadcast",{method:"POST",headers:{"content-type":"application/json"},body:JSON.stringify({type:"poll_vote",...result})});
    return json({vote:result});
  }

  const messagesMatch = path.match(/^\/api\/conversations\/([a-f0-9-]+)\/messages$/i);
  if (messagesMatch) {
    const conversationId = messagesMatch[1];
    const member = await env.DB.prepare("SELECT 1 AS ok FROM conversation_members WHERE conversation_id = ? AND user_id = ?").bind(conversationId, user!.id).first();
    if (!member) return error("Conversation not found.", 404);
    if (request.method === "GET") {
      const cloudAttachmentsReady = await cloudAttachmentSchemaReady(env.DB);
      const outerAttachmentFields = cloudAttachmentsReady
        ? "m.attachment_id, (SELECT a.size_bytes FROM attachments a WHERE a.id=m.attachment_id) AS attachment_size, (SELECT a.mime_type FROM attachments a WHERE a.id=m.attachment_id) AS attachment_mime_type"
        : "NULL AS attachment_id, NULL AS attachment_size, NULL AS attachment_mime_type";
      const innerAttachmentField = cloudAttachmentsReady ? "attachment_id" : "NULL AS attachment_id";
      const result = await env.DB.prepare(`SELECT m.id, m.conversation_id, m.sender_id, m.text, m.created_at, m.attachment_name, m.attachment_data_url, ${outerAttachmentFields}, m.edited_at, m.deleted_at, m.pinned_at, m.reply_to_message_id, m.reply_to_text, m.reply_to_sender_id, (SELECT json_group_array(json_object('emoji',r.emoji,'count',r.count)) FROM (SELECT emoji,COUNT(*) AS count FROM message_reactions WHERE message_id=m.id GROUP BY emoji) r) AS reactions, (SELECT COUNT(*) FROM conversation_members cm JOIN conversation_read_receipts rr ON rr.conversation_id=cm.conversation_id AND rr.user_id=cm.user_id WHERE cm.conversation_id=m.conversation_id AND cm.user_id!=m.sender_id AND rr.last_read_at>=m.created_at) AS read_by_count, m.expires_at AS expires_at FROM (SELECT id, conversation_id, sender_id, text, created_at, attachment_name, attachment_data_url, ${innerAttachmentField}, edited_at, deleted_at, pinned_at, reply_to_message_id, reply_to_text, reply_to_sender_id, expires_at FROM messages WHERE conversation_id = ? AND (expires_at IS NULL OR expires_at > ?) ORDER BY created_at DESC LIMIT 500) m ORDER BY m.created_at ASC`).bind(conversationId, now()).all<MessageRow>();
      return json({ messages: result.results ?? [] });
    }
    if (request.method === "POST") {
      const input = await body(request);
      const messageText = typeof input?.text === "string" ? input.text.trim() : "";
      const attachmentName = typeof input?.attachmentName === "string" ? input.attachmentName.trim().slice(0, 180) : "";
      const attachmentDataUrl = typeof input?.attachmentDataUrl === "string" ? input.attachmentDataUrl : "";
      const replyToMessageId = typeof input?.replyToMessageId === "string" ? input.replyToMessageId : "";
      let replyTo: { id: string; text: string; senderId: string } | null = null;
      if (replyToMessageId) {
        if (!/^[a-f0-9-]{36}$/i.test(replyToMessageId)) return error("Reply target is invalid.");
        replyTo = await env.DB.prepare("SELECT id, COALESCE(NULLIF(text,''),attachment_name,'Attachment') AS text, sender_id AS senderId FROM messages WHERE id=? AND conversation_id=? AND deleted_at IS NULL").bind(replyToMessageId,conversationId).first<{id:string;text:string;senderId:string}>();
        if (!replyTo) return error("The message you are replying to is unavailable.",404);
      }
      if (!messageText && !attachmentDataUrl) return error("Write a message or attach a file.");
      if (messageText.length > 10000) return error("Message must be no more than 10,000 characters.");
      if (attachmentDataUrl && (!attachmentName || attachmentDataUrl.length > 1400000 || !/^data:[\w.+-]+\/[\w.+-]+;base64,[A-Za-z0-9+/]+=*$/.test(attachmentDataUrl))) return error("Attachment is invalid or exceeds the 1 MB limit.");
      if (attachmentDataUrl && !["image/png","image/jpeg","image/gif","image/webp","video/mp4","video/webm","video/quicktime","audio/mp4","application/pdf","text/plain"].includes(attachmentDataUrl.slice(5, attachmentDataUrl.indexOf(";")))) return error("This file type is not supported. Choose a JPG, PNG, GIF, WebP, MP4, WebM, M4A audio, PDF or text file.");
      if (await privateChatBlocked(env, conversationId, user!.id)) return error("You cannot send messages in this chat because one of you has blocked the other.", 403);
      const previewText = messageText || `Attachment: ${attachmentName}`;
      const messageId = id(); const created = now();
      const disappear = await env.DB.prepare("SELECT disappear_after_seconds AS seconds FROM conversations WHERE id = ?").bind(conversationId).first<{ seconds: number | null }>();
      const expiresAt = disappear?.seconds && disappear.seconds > 0 ? new Date(Date.parse(created) + disappear.seconds * 1000).toISOString() : null;
      await touchLastSeen(env, user!.id);
      await env.DB.batch([
        env.DB.prepare("INSERT INTO messages (id, conversation_id, sender_id, text, created_at, attachment_name, attachment_data_url, reply_to_message_id, reply_to_text, reply_to_sender_id) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)").bind(messageId, conversationId, user!.id, messageText, created, attachmentName || null, attachmentDataUrl || null, replyTo?.id ?? null, replyTo?.text.slice(0,500) ?? null, replyTo?.senderId ?? null),
        env.DB.prepare("UPDATE conversations SET last_message = ?, updated_at = ? WHERE id = ?").bind(previewText.slice(0, 240), created, conversationId)
      ]);
      if (expiresAt) await env.DB.prepare("UPDATE messages SET expires_at = ? WHERE id = ?").bind(expiresAt, messageId).run();
      const message = { id: messageId, conversationId, senderId: user!.id, text: messageText, createdAt: created, expiresAt, attachmentName: attachmentName || null, attachmentDataUrl: attachmentDataUrl || null, replyToMessageId: replyTo?.id ?? null, replyToText: replyTo?.text.slice(0,500) ?? null, replyToSenderId: replyTo?.senderId ?? null };
      await env.CHAT_ROOMS.get(env.CHAT_ROOMS.idFromName(conversationId)).fetch("https://chat-room/broadcast", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify(message) });
      try { await sendConversationPushes(env, conversationId, user!.id, previewText); } catch (cause) { console.warn("Push notification step failed", cause); }
      return json({ message }, 201);
    }
  }

  if (path.startsWith("/api/")) return error("API route not found.", 404);
  return env.ASSETS.fetch(request);
}

async function cleanupExpiredAttachmentUploads(env: Env): Promise<void> {
  if (!env.CHAT_ATTACHMENTS || !await cloudAttachmentSchemaReady(env.DB)) return;
  const expired = await env.DB.prepare(
    "SELECT id,object_key,provider_upload_id,size_bytes FROM attachment_uploads WHERE status='uploading' AND expires_at<=? ORDER BY expires_at ASC LIMIT 25"
  ).bind(now()).all<{id:string;object_key:string;provider_upload_id:string|null;size_bytes:number}>();
  const budgetDb = env.DB as unknown as AttachmentBudgetDatabase;
  for (const upload of expired.results ?? []) {
    if (!upload.provider_upload_id) continue;
    if (!await consumeAttachmentClassAOperation(budgetDb,upload.id+":expire-abort")) continue;
    try {
      await requireAttachmentBucket(env.CHAT_ATTACHMENTS).resumeMultipartUpload(upload.object_key,upload.provider_upload_id).abort();
      const marked = await env.DB.prepare("UPDATE attachment_uploads SET status='aborted' WHERE id=? AND status='uploading' AND expires_at<=?")
        .bind(upload.id,now()).run();
      if (marked.meta?.changes && !await releaseAttachmentReservation(budgetDb,upload.id,upload.size_bytes)) {
        console.error("Expired upload aborted but reservation release needs recovery",upload.id);
      }
    } catch (cause) {
      console.warn("Expired attachment multipart cleanup failed",upload.id,cause);
    }
  }

  // Recover the narrow crash window where the provider abort and the DB status
  // update succeeded but the reservation release did not. The release ledger is
  // idempotent, so repeated cron executions cannot decrement reserved bytes twice.
  const pendingReleases = await env.DB.prepare(
    "SELECT u.id,u.size_bytes FROM attachment_uploads u WHERE u.status='aborted' AND u.expires_at<=? AND NOT EXISTS (SELECT 1 FROM attachment_budget_events e WHERE e.reference_id=u.id || ':release') ORDER BY u.expires_at ASC LIMIT 25"
  ).bind(now()).all<{id:string;size_bytes:number}>();
  for (const upload of pendingReleases.results ?? []) {
    try {
      if (!await releaseAttachmentReservation(budgetDb,upload.id,upload.size_bytes)) {
        console.error("Aborted attachment reservation release remains pending",upload.id);
      }
    } catch (cause) {
      console.warn("Aborted attachment reservation recovery failed",upload.id,cause);
    }
  }
}

async function cleanupDeletedAttachments(env: Env): Promise<void> {
  if (!env.CHAT_ATTACHMENTS || !await cloudAttachmentSchemaReady(env.DB)) return;
  const pending = await env.DB.prepare(
    "SELECT attachment_id,object_key,size_bytes FROM attachment_deletion_jobs WHERE status='pending' ORDER BY created_at ASC LIMIT 20"
  ).all<{attachment_id:string;object_key:string;size_bytes:number}>();
  const budgetDb = env.DB as unknown as AttachmentBudgetDatabase;
  for (const job of pending.results ?? []) {
    try {
      const reference = job.attachment_id+":delete-op";
      const charged = await env.DB.prepare("SELECT 1 AS ok FROM attachment_budget_events WHERE reference_id=?").bind(reference).first();
      if (!charged && !await consumeAttachmentClassAOperation(budgetDb,reference)) continue;
      await requireAttachmentBucket(env.CHAT_ATTACHMENTS).delete(job.object_key);
      const accounted = await env.DB.prepare("SELECT 1 AS ok FROM attachment_budget_events WHERE reference_id=?").bind(job.attachment_id+":delete").first();
      if (!accounted && !await accountDeletedAttachment(budgetDb,job.attachment_id,job.size_bytes)) {
        console.error("Cloud object deleted but storage accounting remains pending",job.attachment_id);
        continue;
      }
      await env.DB.prepare("UPDATE attachment_deletion_jobs SET status='completed',completed_at=? WHERE attachment_id=? AND status='pending'")
        .bind(now(),job.attachment_id).run();
    } catch (cause) {
      console.warn("Cloud attachment deletion deferred for retry",job.attachment_id,cause);
    }
  }
}

async function recoverFinalizingAttachments(env: Env): Promise<void> {
  if (!env.CHAT_ATTACHMENTS || !await cloudAttachmentSchemaReady(env.DB)) return;
  const rows = await env.DB.prepare(
    "SELECT id,conversation_id,sender_id,original_name,mime_type,size_bytes,sha256,object_key,final_attachment_id,final_message_id,final_message_text,final_created_at FROM attachment_uploads WHERE status='finalizing' AND final_attachment_id IS NOT NULL AND final_message_id IS NOT NULL AND final_created_at IS NOT NULL ORDER BY created_at ASC LIMIT 20"
  ).all<{id:string;conversation_id:string;sender_id:string;original_name:string;mime_type:string;size_bytes:number;sha256:string;object_key:string;final_attachment_id:string;final_message_id:string;final_message_text:string;final_created_at:string}>();
  const budgetDb = env.DB as unknown as AttachmentBudgetDatabase;
  for (const upload of rows.results ?? []) {
    try {
      // R2 object lookups are Class B operations; account for every actual attempt.
      if (!await consumeAttachmentClassBOperation(budgetDb,upload.id+":recovery-check:"+id())) continue;
      const object = await requireAttachmentBucket(env.CHAT_ATTACHMENTS).get(upload.object_key);
      if (!object || object.size !== upload.size_bytes) continue;
      const committed = await env.DB.prepare("SELECT 1 AS ok FROM attachment_budget_events WHERE reference_id=?").bind(upload.id+":complete").first();
      if (!committed && !await commitAttachmentReservation(budgetDb,upload.id,upload.size_bytes)) {
        console.error("Completed R2 object awaits quota reconciliation",upload.id);
        continue;
      }
      const createdAt = upload.final_created_at;
      const preview = upload.final_message_text || "Attachment: "+upload.original_name;
      await env.DB.batch([
        env.DB.prepare("INSERT OR IGNORE INTO attachments (id,conversation_id,sender_id,original_name,mime_type,size_bytes,sha256,object_key,created_at,message_id) VALUES (?,?,?,?,?,?,?,?,?,?)").bind(upload.final_attachment_id,upload.conversation_id,upload.sender_id,upload.original_name,upload.mime_type,upload.size_bytes,upload.sha256,upload.object_key,createdAt,upload.final_message_id),
        env.DB.prepare("INSERT OR IGNORE INTO messages (id,conversation_id,sender_id,text,created_at,attachment_name,attachment_data_url,attachment_id) VALUES (?,?,?,?,?,?,NULL,?)").bind(upload.final_message_id,upload.conversation_id,upload.sender_id,upload.final_message_text,createdAt,upload.original_name,upload.final_attachment_id),
        env.DB.prepare("UPDATE conversations SET last_message=?,updated_at=? WHERE id=?").bind(preview.slice(0,240),createdAt,upload.conversation_id),
        env.DB.prepare("UPDATE attachment_uploads SET status='completed' WHERE id=? AND status='finalizing'").bind(upload.id)
      ]);
      const payload = {id:upload.final_message_id,conversationId:upload.conversation_id,senderId:upload.sender_id,text:upload.final_message_text,createdAt,attachmentName:upload.original_name,attachmentId:upload.final_attachment_id,attachmentSize:upload.size_bytes,attachmentMimeType:upload.mime_type,attachmentSha256:upload.sha256};
      await env.CHAT_ROOMS.get(env.CHAT_ROOMS.idFromName(upload.conversation_id)).fetch("https://chat-room/broadcast",{method:"POST",headers:{"content-type":"application/json"},body:JSON.stringify(payload)});
      try { await sendConversationPushes(env,upload.conversation_id,upload.sender_id,preview); } catch (cause) { console.warn("Recovered cloud attachment push failed",cause); }
    } catch (cause) {
      console.warn("Finalizing attachment recovery deferred",upload.id,cause);
    }
  }
}

async function deliverDueScheduledMessages(env: Env): Promise<void> {
  const due = await env.DB.prepare("SELECT id,conversation_id,sender_id,text,send_at,sent_message_id FROM scheduled_messages WHERE (status='pending' AND send_at<=?) OR (status='sending' AND claimed_at<=?) ORDER BY send_at ASC LIMIT 50")
    .bind(now(),new Date(Date.now()-5*60*1000).toISOString())
    .all<{id:string;conversation_id:string;sender_id:string;text:string;send_at:string;sent_message_id:string|null}>();
  for (const item of due.results ?? []) {
    const messageId = item.sent_message_id || id();
    const claimed = await env.DB.prepare("UPDATE scheduled_messages SET status='sending',sent_message_id=?,claimed_at=? WHERE id=? AND ((status='pending' AND send_at<=?) OR (status='sending' AND claimed_at<=?))")
      .bind(messageId,now(),item.id,now(),new Date(Date.now()-5*60*1000).toISOString()).run();
    if (!claimed.meta?.changes) continue;
    const member = await env.DB.prepare("SELECT 1 AS ok FROM conversation_members WHERE conversation_id=? AND user_id=?").bind(item.conversation_id,item.sender_id).first();
    if (!member || await privateChatBlocked(env,item.conversation_id,item.sender_id)) {
      await env.DB.prepare("UPDATE scheduled_messages SET status='failed',last_error=? WHERE id=?").bind("Sender is no longer allowed to send to this conversation.",item.id).run();
      continue;
    }
    const existing = await env.DB.prepare("SELECT id FROM messages WHERE id=?").bind(messageId).first();
    if (!existing) {
      const created = now();
      await env.DB.batch([
        env.DB.prepare("INSERT INTO messages (id,conversation_id,sender_id,text,created_at) VALUES (?,?,?,?,?)").bind(messageId,item.conversation_id,item.sender_id,item.text,created),
        env.DB.prepare("UPDATE conversations SET last_message=?,updated_at=? WHERE id=?").bind(item.text.slice(0,240),created,item.conversation_id)
      ]);
    }
    await env.DB.prepare("UPDATE scheduled_messages SET status='sent',last_error=NULL WHERE id=?").bind(item.id).run();
    const createdMessage = await env.DB.prepare("SELECT id,conversation_id,sender_id,text,created_at FROM messages WHERE id=?").bind(messageId).first<{id:string;conversation_id:string;sender_id:string;text:string;created_at:string}>();
    if (createdMessage) {
      const payload = {id:createdMessage.id,conversationId:createdMessage.conversation_id,senderId:createdMessage.sender_id,text:createdMessage.text,createdAt:createdMessage.created_at,scheduled:true};
      await env.CHAT_ROOMS.get(env.CHAT_ROOMS.idFromName(item.conversation_id)).fetch("https://chat-room/broadcast",{method:"POST",headers:{"content-type":"application/json"},body:JSON.stringify(payload)});
      try { await sendConversationPushes(env,item.conversation_id,item.sender_id,item.text); } catch (cause) { console.warn("Scheduled message push failed",cause); }
    }
  }
}

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    try { return await route(request, env); }
    catch (cause) {
      console.error("HangOwler request failed", cause);
      return error("Something went wrong. Please try again.", 500);
    }
  },
  async scheduled(
    _controller: { scheduledTime: number; cron: string; noRetry(): void },
    env: Env,
    _ctx: { waitUntil(promise: Promise<unknown>): void; passThroughOnException(): void }
  ): Promise<void> {
    await cleanupExpiredAttachmentUploads(env);
    await cleanupDeletedAttachments(env);
    await recoverFinalizingAttachments(env);
    const callCleanupTime = now();
    try {
      await env.DB.prepare(
        "UPDATE call_invitations SET status='expired',updated_at=? WHERE status='pending' AND expires_at<=?"
      ).bind(callCleanupTime, callCleanupTime).run();
    } catch (inviteError) {
      console.warn("Call invitation cleanup is waiting for its D1 migration:", inviteError);
    }
    try {
      // Keep the hash-only sign-in throttle table bounded without retaining
      // stale abuse-prevention metadata longer than necessary.
      await env.DB.prepare("DELETE FROM auth_login_attempts WHERE window_started_at < ? AND blocked_until < ?")
        .bind(Math.floor(Date.now() / 1000) - 24 * 60 * 60, Math.floor(Date.now() / 1000)).run();
    } catch (rateLimitCleanupError) {
      console.warn("Sign-in rate-limit cleanup is waiting for its D1 migration:", rateLimitCleanupError);
    }
    await deliverDueScheduledMessages(env);
  }
};

const WS_CLOSING = 2;
const EVICT_HANDSHAKE_WAIT_MS = 2000;

export class ChatRoom {
  private state: DurableObjectStateLike;
  constructor(state: DurableObjectStateLike) { this.state = state; }
  async fetch(request: Request): Promise<Response> {
    const url = new URL(request.url);
    if (request.method === "POST" && url.pathname === "/broadcast") {
      const payload = await request.text();
      let parsed: Record<string, unknown> | null = null;
      try { parsed = JSON.parse(payload) as Record<string, unknown>; } catch { return error("Invalid broadcast payload.", 400); }
      // Call offers, answers and ICE candidates are private: deliver only to the
      // authenticated recipient socket. Ordinary chat messages remain room-wide.
      const callSignal = parsed?.kind === "call-signal";
      const targetId = callSignal && typeof parsed.targetId === "string" ? parsed.targetId : "";
      if (callSignal && !targetId) return error("Call recipient required.", 400);
      const recipients = callSignal ? this.state.getWebSockets(targetId) : this.state.getWebSockets();
      let delivered = 0;
      for (const socket of recipients) {
        try { socket.send(payload); delivered++; } catch { try { socket.close(1011, "Delivery failed"); } catch {} }
      }
      return json({ delivered: true, sockets: delivered });
    }
    if (request.method === "POST" && url.pathname === "/evict") {
      const input = await request.json().catch(() => null) as { userId?: unknown } | null;
      const userId = typeof input?.userId === "string" ? input.userId : "";
      if (!userId) return error("userId required.", 400);
      const targets = this.state.getWebSockets(userId);
      let closed = 0;
      for (const socket of targets) {
        try { socket.close(4403, "Removed from conversation"); closed++; } catch { /* already closed */ }
      }
      // close() only starts the handshake; the socket stays CLOSING until the peer acknowledges it.
      // Wait briefly for that acknowledgement so the response reports what is really still open.
      const stillClosing = () => targets.filter((socket) => socket.readyState === WS_CLOSING).length;
      const deadline = Date.now() + EVICT_HANDSHAKE_WAIT_MS;
      while (stillClosing() > 0 && Date.now() < deadline) await new Promise((resolve) => setTimeout(resolve, 50));
      const closing = stillClosing();
      return json({ evicted: closed, open: this.state.getWebSockets().length, ...(closing ? { closing } : {}) });
    }
    if (request.headers.get("upgrade")?.toLowerCase() !== "websocket") return error("WebSocket upgrade required.", 426);
    const socketOwner = request.headers.get("x-hangowler-user") ?? "";
    if (!socketOwner) return error("Unauthorized.", 401);
    const pair = new WebSocketPair();
    const client = pair[0];
    const server = pair[1];
    this.state.acceptWebSocket(server, [socketOwner]);
    return new Response(null, { status: 101, webSocket: client, headers: { "Sec-WebSocket-Protocol": "hangowler" } } as ResponseInit);
  }
  // Complete the WebSocket closing handshake when a client acknowledges a
  // server-initiated close (for example, after leaving a conversation).
  // This is safe with web_socket_auto_reply_to_close enabled as well.
  // Clients may only send small "typing" hints. They are relayed to the other sockets in the room and never stored.
  webSocketMessage(socket: WebSocket, data: string | ArrayBuffer): void {
    if (typeof data !== "string" || data.length > 100) return;
    let parsed: { kind?: unknown } | null = null;
    try { parsed = JSON.parse(data) as { kind?: unknown }; } catch { return; }
    if (parsed?.kind !== "typing") return;
    const senderId = this.state.getTags?.(socket)?.[0] ?? "";
    if (!senderId) return;
    const payload = JSON.stringify({ kind: "typing", senderId });
    for (const other of this.state.getWebSockets()) {
      if (other === socket) continue;
      try { other.send(payload); } catch { /* the peer is gone */ }
    }
  }
  webSocketClose(socket: WebSocket, code: number, reason: string): void {
    try { socket.close(code, reason); } catch { /* the runtime may have completed the handshake */ }
  }
}
