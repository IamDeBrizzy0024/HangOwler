#!/usr/bin/env bash
# Check that an APK can update the released HangOwler install.
# Usage: scripts/verify-apk.sh <app.apk> [minimum-version-code]
# Needs apksigner and aapt2 (Android SDK build-tools) on PATH.
set -euo pipefail
APK=${1:?usage: verify-apk.sh <app.apk> [minimum-version-code]}
MIN=${2:-228}
PACKAGE=com.hangowler.beta
# Public certificate fingerprint of the release key (GitHub builds #28-#227). Not a secret.
CERT=1890a40c73fe1aae6ff51644eeef39e1c9a797246c21ffae48d8edbf69ff459c

certs=$(apksigner verify --print-certs "$APK" | sed -n 's/.*certificate SHA-256 digest: //p' | sort -u)
badging=$(aapt2 dump badging "$APK")
line=$(printf '%s\n' "$badging" | grep '^package:')
name=$(printf '%s' "$line" | sed -n "s/.* name='\([^']*\)'.*/\1/p")
code=$(printf '%s' "$line" | sed -n "s/.* versionCode='\([0-9]*\)'.*/\1/p")

fail=0
echo "certificate SHA-256: ${certs:-none}"
echo "package: $name"
echo "versionCode: $code"
[ "$certs" = "$CERT" ] || { echo "FAIL: signing certificate differs from the released app"; fail=1; }
[ "$name" = "$PACKAGE" ] || { echo "FAIL: package must be $PACKAGE"; fail=1; }
[ -n "$code" ] && [ "$code" -ge "$MIN" ] || { echo "FAIL: versionCode must be at least $MIN"; fail=1; }
[ "$fail" = 0 ] && echo "PASS: identity, signature and version allow an in-place update"
exit "$fail"
