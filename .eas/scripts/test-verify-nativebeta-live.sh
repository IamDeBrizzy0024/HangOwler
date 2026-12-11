#!/usr/bin/env bash
# Self-test for verify-nativebeta-live.sh using a local mock feed: it must accept a correct feed
# and reject a wrong version, a corrupted byte, and a truncated APK.
set -euo pipefail
HERE=$(cd "$(dirname "$0")" && pwd)
WORK=$(mktemp -d)
trap 'kill $(jobs -p) 2>/dev/null || true; rm -rf "$WORK"' EXIT
cd "$WORK"
head -c 3000000 /dev/urandom > app.apk
cat > srv.py <<'PY'
import http.server, json, hashlib, sys
APK = open("app.apk", "rb").read()
SHA = hashlib.sha256(APK).hexdigest()
mode, port = sys.argv[1], int(sys.argv[2])
class H(http.server.BaseHTTPRequestHandler):
    def log_message(self, *a): pass
    def do_HEAD(self): self.do_GET(True)
    def do_GET(self, head=False):
        if self.path.startswith("/api/nativebeta/app-update/apk"):
            body = APK
            if mode == "corrupt": body = APK[:-1] + b"x"
            if mode == "truncated": body = APK[:-10]
            self.send_response(200)
            self.send_header("Content-Length", str(len(body) if mode != "truncated" else len(APK)))
            self.end_headers()
            if not head: self.wfile.write(body)
        else:
            m = json.dumps({"versionCode": 1299, "versionName": "2.0.299", "sha256": SHA, "sizeBytes": len(APK),
                            "apkStorage": "kv-chunks", "chunkCount": 1, "chunkSizeBytes": 20971520}).encode()
            self.send_response(200); self.send_header("Content-Length", str(len(m))); self.end_headers(); self.wfile.write(m)
http.server.HTTPServer(("127.0.0.1", port), H).serve_forever()
PY
for MODE in good corrupt truncated; do
  PORT=$((18100 + RANDOM % 800))
  python3 srv.py "$MODE" "$PORT" & sleep 1
  run() { NO_PROXY=127.0.0.1 no_proxy=127.0.0.1 ORION_BASE_URL="http://127.0.0.1:$PORT" "$@" bash "$HERE/verify-nativebeta-live.sh" app.apk; }
  if [ "$MODE" = good ]; then
    EXPECTED_VERSION_CODE=1299 run env >/dev/null
    if EXPECTED_VERSION_CODE=1300 run env >/dev/null 2>&1; then echo "FAIL: accepted wrong version"; exit 1; fi
  else
    if run env >/dev/null 2>&1; then echo "FAIL: accepted $MODE APK"; exit 1; fi
  fi
  kill %% 2>/dev/null || true; wait 2>/dev/null || true
  echo "ok: $MODE"
done
echo "verify-nativebeta-live self-test passed"
