#!/usr/bin/env bash
# Verify the LIVE NativeBeta Orion feed end to end, exactly as the Android updater consumes it.
#
# usage: verify-nativebeta-live.sh [expected.apk]
#   ORION_BASE_URL         feed host (default: the production Worker)
#   EXPECTED_VERSION_CODE  optional; fail unless the live manifest advertises exactly this versionCode
#
# Checks: manifest is valid JSON with every required field; HEAD and GET of the APK agree with the
# manifest byte count; the downloaded bytes match manifest sizeBytes and sha256; and, when a local
# APK is given, the live bytes are identical to it. Exits non-zero on the first mismatch.
set -euo pipefail

BASE=${ORION_BASE_URL:-https://hangowler.iamdebrizzy.workers.dev}
LOCAL_APK=${1:-}
WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT
fail() { echo "FAIL: $*" >&2; exit 1; }

# Retry transient edge/KV hiccups, but never accept a wrong answer.
fetch() { curl --silent --show-error --fail --location --retry 4 --retry-delay 3 --retry-all-errors \
  --header 'Cache-Control: no-cache' "$@"; }

fetch "$BASE/api/nativebeta/app-update?ts=$(date +%s)" --output "$WORK/manifest.json" \
  || fail "could not read the live manifest"
jq -e . "$WORK/manifest.json" >/dev/null || fail "live manifest is not valid JSON"

CODE=$(jq -er '.versionCode | select(type=="number" and . > 0 and (. | floor) == .)' "$WORK/manifest.json") \
  || fail "manifest versionCode is missing or not a positive integer"
NAME=$(jq -er '.versionName | select(type=="string" and length > 0)' "$WORK/manifest.json") \
  || fail "manifest versionName is missing"
SHA=$(jq -er '.sha256 | select(type=="string" and test("^[0-9a-f]{64}$"))' "$WORK/manifest.json") \
  || fail "manifest sha256 is missing or malformed"
SIZE=$(jq -er '.sizeBytes | select(type=="number" and . > 0 and . <= 1073741824)' "$WORK/manifest.json") \
  || fail "manifest sizeBytes is missing or outside 1..1 GiB"
if [ "$(jq -r '.apkStorage // empty' "$WORK/manifest.json")" = "kv-chunks" ]; then
  CHUNKS=$(jq -er '.chunkCount' "$WORK/manifest.json")
  CHUNK_SIZE=$(jq -er '.chunkSizeBytes' "$WORK/manifest.json")
  [ "$CHUNKS" -eq $(( (SIZE + CHUNK_SIZE - 1) / CHUNK_SIZE )) ] \
    || fail "chunkCount $CHUNKS does not equal ceil(sizeBytes/chunkSizeBytes)"
  echo "Chunks: $CHUNKS x up to $CHUNK_SIZE bytes"
fi
if [ -n "${EXPECTED_VERSION_CODE:-}" ]; then
  [ "$CODE" = "$EXPECTED_VERSION_CODE" ] || fail "live versionCode $CODE, expected $EXPECTED_VERSION_CODE"
fi

HEAD_LEN=$(fetch --head "$BASE/api/nativebeta/app-update/apk" | tr -d '\r' | awk 'tolower($1)=="content-length:"{v=$2} END{print v}')
[ "$HEAD_LEN" = "$SIZE" ] || fail "HEAD Content-Length '$HEAD_LEN' does not equal manifest sizeBytes $SIZE"

fetch "$BASE/api/nativebeta/app-update/apk" --output "$WORK/live.apk" || fail "APK download failed"
GOT_SIZE=$(stat -c '%s' "$WORK/live.apk")
GOT_SHA=$(sha256sum "$WORK/live.apk" | awk '{print $1}')
[ "$GOT_SIZE" = "$SIZE" ] || fail "downloaded $GOT_SIZE bytes, manifest says $SIZE"
[ "$GOT_SHA" = "$SHA" ] || fail "downloaded SHA-256 $GOT_SHA, manifest says $SHA"
if [ -n "$LOCAL_APK" ]; then
  cmp "$LOCAL_APK" "$WORK/live.apk" || fail "live APK bytes differ from $LOCAL_APK"
fi

echo "OK live NativeBeta feed: $NAME (versionCode $CODE)"
echo "  bytes  : $GOT_SIZE"
echo "  sha256 : $GOT_SHA"
if [ -n "${GITHUB_STEP_SUMMARY:-}" ]; then
  {
    echo "### Live Orion feed verified"
    echo "- Version: \`$NAME\` (versionCode \`$CODE\`)"
    echo "- Bytes: \`$GOT_SIZE\`"
    echo "- SHA-256: \`$GOT_SHA\`"
  } >> "$GITHUB_STEP_SUMMARY"
fi
