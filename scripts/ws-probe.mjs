import http from "node:http";
import crypto from "node:crypto";
// Raw RFC 6455 server: sends a Close frame itself (like the Durable Object does), reads the client's reply,
// then either closes the TCP connection ("server-closes-tcp") or leaves it open ("server-keeps-tcp").
function run(mode) {
  return new Promise((resolve) => {
    const server = http.createServer();
    server.on("upgrade", (req, socket) => {
      const accept = crypto.createHash("sha1").update(req.headers["sec-websocket-key"] + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").digest("base64");
      socket.write(`HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: ${accept}\r\nSec-WebSocket-Protocol: hangowler\r\n\r\n`);
      setTimeout(() => {
        const reason = Buffer.from("Removed from conversation");
        const payload = Buffer.concat([Buffer.from([4403 >> 8, 4403 & 255]), reason]);
        socket.write(Buffer.concat([Buffer.from([0x88, payload.length]), payload]));
        socket.on("data", () => { if (mode === "server-closes-tcp") socket.end(); }); // client's Close reply arrives here
      }, 200);
    });
    server.listen(0, () => {
      const ws = new WebSocket(`ws://127.0.0.1:${server.address().port}/`, ["hangowler"]);
      let opened = 0, sawClosing = 0;
      ws.onopen = () => { opened = Date.now(); const p = setInterval(() => { if (ws.readyState !== 1 && !sawClosing) { sawClosing = Date.now() - opened; clearInterval(p); } }, 10); };
      ws.onclose = (e) => { resolve(`${mode}: left OPEN after ${sawClosing}ms, close event after ${Date.now() - opened}ms (code ${e.code}, wasClean ${e.wasClean})`); ws.onclose = null; server.close(); server.closeAllConnections?.(); };
      setTimeout(() => { if (ws.onclose) { resolve(`${mode}: left OPEN after ${sawClosing}ms, NO close event within 25s (readyState ${ws.readyState})`); try { server.closeAllConnections?.(); server.close(); } catch {} } }, 25000);
    });
  });
}
console.log("node", process.version, "undici", process.versions.undici);
console.log(await run("server-closes-tcp"));
console.log(await run("server-keeps-tcp"));
process.exit(0);
