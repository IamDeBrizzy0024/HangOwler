#!/usr/bin/env bash
# Publish a signed com.hangowler.beta APK built from the NativeBeta Kotlin app.
# The isolated Orion feed uses bounded Cloudflare KV chunks, not a single oversized KV value.
# Usage: publish-nativebeta-apk.sh <nativebeta-release.apk>
set -euo pipefail
APK=${1:?usage: publish-nativebeta-apk.sh <nativebeta-release.apk>}
: "${CLOUDFLARE_API_TOKEN:?set CLOUDFLARE_API_TOKEN}"
ACCOUNT=${CLOUDFLARE_ACCOUNT_ID:-316ef76f207f29f188b160485f538f9f}
NAMESPACE=eb0ad82fee6041099c56a995a934b2b1
# Must match the NativeBeta release workflow and the verified EAS preview-1005 signer.
EXPECTED_CERT=e892f1288a971555bd8712e9052332127be304628681af9db986743dbc2d0896
CHUNK_SIZE=$((20 * 1024 * 1024))
MAX_CHUNKS=64
API="https://api.cloudflare.com/client/v4/accounts/$ACCOUNT/storage/kv/namespaces/$NAMESPACE/values"
AUTH="Authorization: Bearer $CLOUDFLARE_API_TOKEN"
WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT

# Cloudflare KV may briefly return an older cached value after a successful PUT.
# Do not treat a readable-but-stale chunk or manifest as a successful round trip.
kv_get_retry() {
  local key="$1" output="$2" expected="$3"
  for _ in $(seq 1 60); do
    if curl --silent --fail "$API/$key" --header "$AUTH" --output "$output"; then
      if cmp -s "$output" "$expected"; then return 0; fi
    fi
    sleep 2
  done
  echo "Cloudflare KV key $key did not converge to the uploaded content after 120 seconds." >&2
  return 1
}

test -s "$APK"
apksigner verify --verbose "$APK" >/dev/null
CERT=$(apksigner verify --print-certs "$APK" | sed -n 's/.*certificate SHA-256 digest: //p' | tr -d ':' | tr '[:upper:]' '[:lower:]' | sort -u)
[ "$CERT" = "$EXPECTED_CERT" ] || { echo "FAIL: APK is not signed with the verified NativeBeta release certificate"; exit 1; }
BADGING=$(aapt2 dump badging "$APK")
PACKAGE=$(printf '%s\n' "$BADGING" | sed -n "s/^package:.* name='\\([^']*\\)'.*/\\1/p")
CODE=$(printf '%s\n' "$BADGING" | sed -n "s/^package:.* versionCode='\\([0-9]*\\)'.*/\\1/p")
NAME=$(printf '%s\n' "$BADGING" | sed -n "s/^package:.* versionName='\\([^']*\\)'.*/\\1/p")
[ "$PACKAGE" = "com.hangowler.beta" ] || { echo "FAIL: expected existing upgrade package com.hangowler.beta, got $PACKAGE"; exit 1; }
[ -n "$CODE" ] && [ -n "$NAME" ] || { echo "FAIL: APK version metadata is missing"; exit 1; }

HTTP=$(curl --silent --show-error --output "$WORK/current.json" --write-out '%{http_code}' "$API/nativebeta-latest.json" --header "$AUTH")
if [ "$HTTP" = "200" ]; then CURRENT=$(jq -er '.versionCode' "$WORK/current.json")
elif [ "$HTTP" = "404" ]; then CURRENT=0
else echo "Could not read current Orion release (HTTP $HTTP)."; exit 1
fi
[ "$CODE" -gt "$CURRENT" ] || { echo "FAIL: versionCode $CODE must be greater than current $CURRENT"; exit 1; }

SIZE=$(stat -c '%s' "$APK")
SHA=$(sha256sum "$APK" | awk '{print $1}')
PREFIX="nativebeta-release-$CODE"
mkdir -p "$WORK/parts"
split -b "$CHUNK_SIZE" -d -a 4 "$APK" "$WORK/parts/part-"
shopt -s nullglob
PARTS=("$WORK"/parts/part-*)
COUNT=${#PARTS[@]}
[ "$COUNT" -ge 1 ] && [ "$COUNT" -le "$MAX_CHUNKS" ] || { echo "FAIL: APK exceeds supported Orion KV chunk capacity"; exit 1; }

echo "Package: $PACKAGE"
echo "Version: $NAME ($CODE), current Orion version: $CURRENT"
echo "Size: $SIZE bytes in $COUNT KV chunks"
echo "SHA-256: $SHA"
read -r -p "Publish this signed APK to the isolated NativeBeta Orion feed? Type yes: " answer
[ "$answer" = yes ] || { echo "Not published."; exit 1; }

for PART in "${PARTS[@]}"; do
  SUFFIX="${PART##*-}"
  KEY="$PREFIX-part-$SUFFIX"
  curl --fail-with-body --silent --show-error --request PUT "$API/$KEY" --header "$AUTH" --header "Content-Type: application/octet-stream" --data-binary @"$PART" --output "$WORK/put-part.json"
  jq -e '.success == true' "$WORK/put-part.json" >/dev/null
done

: > "$WORK/roundtrip.apk"
for ((INDEX=0; INDEX<COUNT; INDEX++)); do
  PART_NUMBER=$(printf '%04d' "$INDEX")
  kv_get_retry "$PREFIX-part-$PART_NUMBER" "$WORK/part" "$WORK/parts/part-$PART_NUMBER"
  cat "$WORK/part" >> "$WORK/roundtrip.apk"
done
test "$(stat -c '%s' "$WORK/roundtrip.apk")" = "$SIZE"
test "$(sha256sum "$WORK/roundtrip.apk" | awk '{print $1}')" = "$SHA"

jq -n \
  --argjson versionCode "$CODE" \
  --arg versionName "$NAME" \
  --arg sha256 "$SHA" \
  --arg prefix "$PREFIX" \
  --argjson sizeBytes "$SIZE" \
  --argjson chunkCount "$COUNT" \
  --argjson chunkSizeBytes "$CHUNK_SIZE" \
  --arg releaseNotes "${ORION_RELEASE_NOTES:-NativeBeta 2.0 update}" \
  --arg publishedAt "$(date -u +%Y-%m-%dT%H:%M:%SZ)" \
  '{versionCode:$versionCode,versionName:$versionName,sha256:$sha256,sizeBytes:$sizeBytes,apkStorage:"kv-chunks",apkKeyPrefix:$prefix,chunkCount:$chunkCount,chunkSizeBytes:$chunkSizeBytes,releaseNotes:$releaseNotes,publishedAt:$publishedAt}' > "$WORK/update.json"

# Publish metadata last: the Worker will not advertise a release until every chunk passed round-trip verification.
curl --fail-with-body --silent --show-error --request PUT "$API/nativebeta-latest.json" --header "$AUTH" --header "Content-Type: application/json" --data-binary @"$WORK/update.json" --output "$WORK/put-metadata.json"
jq -e '.success == true' "$WORK/put-metadata.json" >/dev/null
kv_get_retry "nativebeta-latest.json" "$WORK/roundtrip.json" "$WORK/update.json"

# Keep the currently installed EAS/Capacitor APK's legacy updater pointed at the
# same verified chunks; otherwise it cannot receive its first NativeBeta APK.
curl --fail-with-body --silent --show-error --request PUT "$API/latest.json" \
  --header "$AUTH" --header "Content-Type: application/json" \
  --data-binary @"$WORK/update.json" --output "$WORK/put-legacy-metadata.json"
jq -e '.success == true' "$WORK/put-legacy-metadata.json" >/dev/null
kv_get_retry "latest.json" "$WORK/roundtrip-legacy.json" "$WORK/update.json"

echo "Published and verified NativeBeta Orion version $CODE for both NativeBeta and legacy installed-app update routes. Previous chunks were left untouched."
