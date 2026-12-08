// Minimal ambient types for Workers runtime globals used by worker/index.ts, so the Worker can be
// type-checked without installing the full @cloudflare/workers-types package.
declare class WebSocketPair { 0: WebSocket; 1: WebSocket; }
interface Fetcher { fetch(request: Request): Promise<Response>; }
