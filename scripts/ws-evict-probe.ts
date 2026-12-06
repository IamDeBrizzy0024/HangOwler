// TEMPORARY diagnostic (Preview only, never fails the job): does the way the server closes change how long a Node client waits?
import { signToken } from "../worker/auth.ts";
const base = (process.env.PREVIEW_URL ?? "").replace(/\/$/, ""); const secret = process.env.JWT_SECRET ?? "";
const [A, C] = ["A", "C"].map((k) => ({ id: process.env[`USER_${k}_ID`] ?? "", username: process.env[`USER_${k}_NAME`] ?? "" }));
const tokA = await signToken(A, secret), tokC = await signToken(C, secret);
const api = async (path: string, token: string, init: { method?: string; body?: unknown; headers?: Record<string, string> } = {}) => {
  const r = await fetch(base + path, { method: init.method ?? "GET", headers: { authorization: `Bearer ${token}`, ...(init.body ? { "content-type": "application/json" } : {}), ...(init.headers ?? {}) }, ...(init.body ? { body: JSON.stringify(init.body) } : {}) });
  return { status: r.status, data: await r.json().catch(() => ({})) as any };
};
async function variant(name: string, diag: string) {
  const g = await api("/api/conversations", tokA, { method: "POST", body: { title: `probe ${name}`, isGroup: true } });
  const id = g.data.conversation.id;
  await api(`/api/conversations/${id}/members`, tokA, { method: "POST", body: { username: C.username } });
  const socket = await new Promise<WebSocket>((res, rej) => { const s = new WebSocket(base.replace(/^http/, "ws") + `/api/conversations/${id}/live`, ["hangowler", `bearer.${tokC}`]); s.onopen = () => res(s); s.onerror = () => rej(new Error("no socket")); });
  const t0 = Date.now(); let notOpen = -1;
  const poll = setInterval(() => { if (socket.readyState !== 1 && notOpen < 0) notOpen = Date.now() - t0; }, 25);
  const closed = new Promise<string>((res) => { socket.onclose = (e) => res(`${Date.now() - t0}ms code=${e.code} clean=${e.wasClean}`); setTimeout(() => res("NO close event in 40s"), 40000); });
  const left = await api(`/api/conversations/${id}`, tokC, { method: "DELETE", headers: { "x-hangowler-diag-close": diag } });
  console.log(`PROBE ${name}: leave response ${JSON.stringify(left.data)} (leave call returned ${Date.now() - t0}ms)`);
  const result = await closed; clearInterval(poll);
  console.log(`PROBE ${name}: client left OPEN after ${notOpen}ms; close event after ${result}`);
}
await Promise.all([variant("code-4403", ""), variant("code-1000", "1000"), variant("no-code", "nocode")]);
process.exit(0);
