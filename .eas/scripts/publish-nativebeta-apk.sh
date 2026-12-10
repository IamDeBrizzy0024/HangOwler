#!/usr/bin/env bash
# Publish only a signed com.hangowler.beta APK (native Kotlin implementation) to Orion's isolated KV keys.
# Usage: publish-nativebeta-apk.sh <nativebeta-release.apk>
# Needs CLOUDFLARE_API_TOKEN, apksigner, aapt2, curl, jq and sha256sum.
set -euo pipefail
APK=${1:?usage: publish-nativebeta-apk.sh <nativebeta-release.apk>}
: "${CLOUDFLARE_API_TOKEN:?set CLOUDFLARE_API_TOKEN}"
ACCOUNT=${CLOUDFLARE_ACCOUNT_ID:-316ef76f207f29f188b160485f538f9f}
NAMESPACE=eb0ad82fee6041099c56a995a934b2b1
EXPECTED_CERT=1890a40c73fe1aae6ff51644eeef39e1c9a797246c21ffae48d8edbf69ff459c
API="https://api.cloudflare.com/client/v4/accounts/$ACCOUNT/storage/kv/namespaces/$NAMESPACE/values"
AUTH="Authorization: Bearer $CLOUDFLARE_API_TOKEN"
WORK=$(mktemp -d); trap 'rm -rf "$WORK"' EXIT

test -s "$APK"
apksigner verify --verbose "$APK" >/dev/null
CERT=$(apksigner verify --print-certs "$APK" | sed -n 's/.*certificate SHA-256 digest: //p' | tr -d ':' | tr '[:upper:]' '[:lower:]' | sort -u)
[ "$CERT" = "$EXPECTED_CERT" ] || { echo "FAIL: nativebeta APK is not signed with the original HangOwler release certificate"; exit 1; }
BADGING=$(aapt2 dump badging "$APK")
PACKAGE=$(printf '%s\n' "$BADGING" | sed -n "s/^package:.* name='\([^']*\)'.*/\1/p")
CODE=$(printf '%s\n' "$BADGING" | sed -n "s/^package:.* versionCode='\([0-9]*\)'.*/\1/p")
NAME=$(printf '%s\n' "$BADGING" | sed -n "s/^package:.* versionName='\([^']*\)'.*/\1/p")
[ "$PACKAGE" = "com.hangowler.beta" ] || { echo "FAIL: expected com.hangowler.beta (the existing in-place upgrade package), got $PACKAGE"; exit 1; }
[ -n "$CODE" ] && [ -n "$NAME" ] || { echo "FAIL: APK version metadata is missing"; exit 1; }

HTTP=$(curl --silent --show-error --output "$WORK/current.json" --write-out '%{http_code}' "$API/nativebeta-latest.json" --header "$AUTH")
if [ "$HTTP" = "200" ]; then CURRENT=$(jq -er '.versionCode' "$WORK/current.json")
elif [ "$HTTP" = "404" ]; then CURRENT=0
else echo "Could not read the current Orion nativebeta release (HTTP $HTTP)."; exit 1
fi
[ "$CODE" -gt "$CURRENT" ] || { echo "FAIL: versionCode $CODE must be greater than current $CURRENT"; exit 1; }

SHA=$(sha256sum "$APK" | awk '{print $1}')
jq -n --argjson versionCode "$CODE" --arg versionName "$NAME" --arg sha256 "$SHA" --arg releaseNotes "${ORION_RELEASE_NOTES:-}" \
  '{versionCode:$versionCode,versionName:$versionName,sha256:$sha256,releaseNotes:$releaseNotes}' > "$WORK/update.json"

echo "Package: $PACKAGE"
echo "Version: $NAME ($CODE), current nativebeta: $CURRENT"
echo "SHA-256: $SHA"
read -r -p "Publish this signed nativebeta APK to Orion Store? Type yes: " answer
[ "$answer" = yes ] || { echo "Not published."; exit 1; }

# Upload the binary first; metadata is published last so it never points to a missing APK.
curl --fail --silent --show-error --request PUT "$API/nativebeta-latest.apk" --header "$AUTH" --header "Content-Type: application/octet-stream" --data-binary @"$APK" | jq -e '.success == true' >/dev/null
curl --fail --silent --show-error --request PUT "$API/nativebeta-latest.json" --header "$AUTH" --header "Content-Type: application/json" --data-binary @"$WORK/update.json" | jq -e '.success == true' >/dev/null
curl --fail --silent --show-error "$API/nativebeta-latest.apk" --header "$AUTH" --output "$WORK/roundtrip.apk"
test "$(sha256sum "$WORK/roundtrip.apk" | awk '{print $1}')" = "$SHA"
echo "Published nativebeta version $CODE to Orion Store."
