#!/usr/bin/env bash
# Publish a verified release APK to the in-app update feed that installed copies poll.
# This offers the APK to real users. Usage: publish-apk.sh <app.apk>
# Needs CLOUDFLARE_API_TOKEN (Workers KV write), apksigner, aapt2, curl and jq.
set -euo pipefail
APK=${1:?usage: publish-apk.sh <app.apk>}
: "${CLOUDFLARE_API_TOKEN:?set CLOUDFLARE_API_TOKEN}"
ACCOUNT=${CLOUDFLARE_ACCOUNT_ID:-316ef76f207f29f188b160485f538f9f}
API="https://api.cloudflare.com/client/v4/accounts/$ACCOUNT/storage/kv/namespaces/eb0ad82fee6041099c56a995a934b2b1/values"
AUTH="Authorization: Bearer $CLOUDFLARE_API_TOKEN"
WORK=$(mktemp -d); trap 'rm -rf "$WORK"' EXIT

curl --fail --silent --show-error "$API/latest.json" --header "$AUTH" --output "$WORK/current.json"
CURRENT=$(jq -er '.versionCode' "$WORK/current.json")
bash "$(dirname "$0")/verify-apk.sh" "$APK" $((CURRENT + 1))

badging=$(aapt2 dump badging "$APK")
CODE=$(printf '%s\n' "$badging" | sed -n "s/^package:.* versionCode='\([0-9]*\)'.*/\1/p")
NAME=$(printf '%s\n' "$badging" | sed -n "s/^package:.* versionName='\([^']*\)'.*/\1/p")
SHA=$(sha256sum "$APK" | awk '{print $1}')
printf '{"versionCode":%s,"versionName":"%s","sha256":"%s"}\n' "$CODE" "$NAME" "$SHA" > "$WORK/update.json"

read -r -p "Offer versionCode $CODE (currently $CURRENT) to users? Type yes: " answer
[ "$answer" = yes ] || { echo "Not published."; exit 1; }

# APK first, so the metadata never points at a file that is not there yet.
curl --fail --silent --show-error --request PUT "$API/latest.apk" --header "$AUTH" --header "Content-Type: application/octet-stream" --data-binary @"$APK" | jq -e '.success == true' >/dev/null
curl --fail --silent --show-error --request PUT "$API/latest.json" --header "$AUTH" --header "Content-Type: application/json" --data-binary @"$WORK/update.json" | jq -e '.success == true' >/dev/null
curl --fail --silent --show-error "$API/latest.apk" --header "$AUTH" --output "$WORK/roundtrip.apk"
test "$(sha256sum "$WORK/roundtrip.apk" | awk '{print $1}')" = "$SHA"
echo "Published versionCode $CODE (sha256 $SHA)."
