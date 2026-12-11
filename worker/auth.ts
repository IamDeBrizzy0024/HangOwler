// Pure authentication helpers. They depend only on Web Crypto, so they run in Workers,
// Node and the unit tests without any Cloudflare bindings.

const encoder = new TextEncoder();
const decoder = new TextDecoder();

export const SESSION_LIFETIME_SECONDS = 60 * 60 * 24 * 30;

export function toBase64Url(bytes: Uint8Array): string {
  let binary = "";
  bytes.forEach((b) => { binary += String.fromCharCode(b); });
  return btoa(binary).replace(/=/g, "").replace(/\+/g, "-").replace(/\//g, "_");
}

export function fromBase64Url(value: string): Uint8Array<ArrayBuffer> {
  const normalized = value.replace(/-/g, "+").replace(/_/g, "/");
  const padded = normalized + "=".repeat((4 - (normalized.length % 4)) % 4);
  const binary = atob(padded);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) bytes[i] = binary.charCodeAt(i);
  return bytes;
}

export async function passwordHash(password: string, salt: string): Promise<string> {
  const key = await crypto.subtle.importKey("raw", encoder.encode(password), "PBKDF2", false, ["deriveBits"]);
  const bits = await crypto.subtle.deriveBits({ name: "PBKDF2", salt: encoder.encode(salt), iterations: 100000, hash: "SHA-256" }, key, 256);
  return [...new Uint8Array(bits)].map((b) => b.toString(16).padStart(2, "0")).join("");
}

/** Compares two strings without returning early on the first differing character. */
export function safeEqual(a: string, b: string): boolean {
  const left = encoder.encode(a);
  const right = encoder.encode(b);
  let diff = left.length ^ right.length;
  const length = Math.max(left.length, right.length);
  for (let i = 0; i < length; i++) diff |= (left[i] ?? 0) ^ (right[i] ?? 0);
  return diff === 0;
}

export async function signToken(user: { id: string; username: string }, secret: string, nowSeconds = Math.floor(Date.now() / 1000), sessionId?: string): Promise<string> {
  if (!secret) throw new Error("JWT_SECRET is not configured.");
  const header = toBase64Url(encoder.encode(JSON.stringify({ alg: "HS256", typ: "JWT" })));
  const payload = toBase64Url(encoder.encode(JSON.stringify({ sub: user.id, username: user.username, iat: nowSeconds, exp: nowSeconds + SESSION_LIFETIME_SECONDS, ...(sessionId ? { sid: sessionId } : {}) })));
  const data = `${header}.${payload}`;
  const key = await crypto.subtle.importKey("raw", encoder.encode(secret), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  const signature = new Uint8Array(await crypto.subtle.sign("HMAC", key, encoder.encode(data)));
  return `${data}.${toBase64Url(signature)}`;
}

/** Returns the server-issued session id (sid) from a signed token payload. Signature validation remains verifyToken's responsibility. */
export function tokenSessionId(token: string): string | null {
  try {
    const parts = token.split(".");
    if (parts.length !== 3) return null;
    const claims = JSON.parse(decoder.decode(fromBase64Url(parts[1]))) as { sid?: unknown };
    return typeof claims.sid === "string" && /^[0-9a-f-]{36}$/i.test(claims.sid) ? claims.sid : null;
  } catch { return null; }
}

/** Returns the user id (`sub`) of a valid, unexpired token, or null for anything else. */
export async function verifyToken(token: string, secret: string, nowSeconds = Math.floor(Date.now() / 1000)): Promise<string | null> {
  // Session cookies are compact HS256 JWTs; reject oversized values before splitting,
  // decoding, or invoking Web Crypto to bound work on unauthenticated requests.
  if (!token || token.length > 4096 || !secret) return null;
  try {
    const parts = token.split(".");
    if (parts.length !== 3 || parts.some((part) => !part)) return null;
    const [encodedHeader, payload, signature] = parts;
    const header = JSON.parse(decoder.decode(fromBase64Url(encodedHeader))) as { alg?: unknown; typ?: unknown };
    if (header.alg !== "HS256" || header.typ !== "JWT") return null;
    const key = await crypto.subtle.importKey("raw", encoder.encode(secret), { name: "HMAC", hash: "SHA-256" }, false, ["verify"]);
    if (!await crypto.subtle.verify("HMAC", key, fromBase64Url(signature), encoder.encode(`${encodedHeader}.${payload}`))) return null;
    const claims = JSON.parse(decoder.decode(fromBase64Url(payload))) as { sub?: unknown; exp?: unknown };
    if (typeof claims.sub !== "string" || !claims.sub) return null;
    if (typeof claims.exp !== "number" || !Number.isFinite(claims.exp) || claims.exp <= nowSeconds) return null;
    return claims.sub;
  } catch { return null; }
}

export function validUsername(value: unknown): value is string {
  return typeof value === "string" && /^[a-zA-Z0-9_]{3,24}$/.test(value);
}

/**
 * Defence in depth for Firebase sign-in: before asking Google to look the token up, confirm the
 * (unverified) claims say it was minted for THIS Firebase project. Google's lookup remains the
 * authority on signature and expiry; this only rejects tokens issued for other projects early.
 */
export function firebaseTokenIsForProject(idToken: string, projectId: string): boolean {
  try {
    const parts = idToken.split(".");
    if (parts.length !== 3) return false;
    const claims = JSON.parse(decoder.decode(fromBase64Url(parts[1]))) as { aud?: unknown; iss?: unknown };
    return claims.aud === projectId && claims.iss === `https://securetoken.google.com/${projectId}`;
  } catch { return false; }
}

/** Security headers for API responses and the pages served by the Worker. */
export const SECURITY_HEADERS: Record<string, string> = {
  "x-content-type-options": "nosniff",
  "referrer-policy": "strict-origin-when-cross-origin",
  "x-frame-options": "DENY",
  "permissions-policy": "camera=(self), microphone=(self), payment=()"
};
