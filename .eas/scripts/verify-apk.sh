#!/usr/bin/env bash
# Check that a fresh-install HangOwler release APK has the expected identity.
# Usage: scripts/verify-apk.sh <app.apk> [minimum-version-code]
# Needs apksigner and aapt2 (Android SDK build-tools) on PATH.
set -euo pipefail
APK=${1:?usage: verify-apk.sh <app.apk> [minimum-version-code]}
MIN=${2:-228}
PACKAGE=com.hangowler.beta
# Public certificate fingerprint of the new Expo release key. Not a secret.
# This key creates a fresh-install identity; it cannot update APKs signed with the lost old key.
CERT=e892f1288a971555bd8712e9052332127be304628681af9db986743dbc2d0896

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
[ "$fail" = 0 ] && echo "PASS: package, new Expo signature and version are valid for a fresh install"
exit "$fail"
