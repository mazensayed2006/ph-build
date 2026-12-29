#!/usr/bin/env bash
# OURS: hand the delivered APK to the worker, so the app's Updates row can find it.
#
# The contract is the worker's, not ours (docs/UPDATE-API.md):
#
#   POST /api/update/publish   admin key, {versionCode, versionName, sha256, size}
#                              -> a presigned PUT for apk/<versionCode>.apk, 15 minutes
#   PUT  <presigned url>       the APK itself
#   POST /api/update/commit    admin key, the same four numbers: reads the size the store reports,
#                              refuses 409 on a mismatch or a missing object, writes the manifest
#
# The app carries nothing that can publish: it reads the manifest and the APK with its own session.
# The admin key is in CI only.
#
# PH_UPDATE_URL  the worker origin; defaults to the live one
# ADMIN_KEY      the worker's admin key, a CI secret
#
# Skipped, loudly, when the key is not there: a gate build has nothing to publish.
set -uo pipefail

APK=$(ls -1 android/app/build/outputs/apk/release/*.apk 2>/dev/null | head -1)
URL="${PH_UPDATE_URL:-https://phone-health-bridge.studentmailmail28.workers.dev}"
KEY="${ADMIN_KEY:-}"

if [ -z "$KEY" ]; then
  echo "publish: no ADMIN_KEY in this job - nothing published (the app keeps the build it knows)"
  exit 0
fi
if [ -z "$APK" ] || [ ! -f "$APK" ]; then
  echo "publish: no APK at android/app/build/outputs/apk/release/ - nothing published"
  exit 1
fi

SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/android-sdk}}"
AAPT2=$(ls -1 "$SDK"/build-tools/*/aapt2 2>/dev/null | head -1)
if [ -z "$AAPT2" ]; then
  echo "publish: no aapt2 under $SDK/build-tools - cannot read the build's own numbers"
  exit 1
fi

BADGING=$("$AAPT2" dump badging "$APK" 2>/dev/null)
VC=$(printf '%s\n' "$BADGING" | sed -n "s/.*versionCode='\([0-9][0-9]*\)'.*/\1/p" | head -1)
VN=$(printf '%s\n' "$BADGING" | sed -n "s/.*versionName='\([^']*\)'.*/\1/p" | head -1)
SIZE=$(wc -c < "$APK" | tr -d ' ')
SHA=$(sha256sum "$APK" | cut -d' ' -f1)

if [ -z "$VC" ] || [ -z "$VN" ] || [ "$SIZE" -lt 1 ] || [ ${#SHA} -ne 64 ]; then
  echo "publish: could not read the build's numbers (versionCode='$VC' versionName='$VN' size=$SIZE sha256=${#SHA} chars)"
  exit 1
fi

BODY=$(printf '{"versionCode":%s,"versionName":"%s","sha256":"%s","size":%s}' "$VC" "$VN" "$SHA" "$SIZE")
echo "publish: versionCode $VC versionName $VN $SIZE bytes sha256 $SHA"

# 1. ask where to put it
CODE=$(curl -sS --max-time 120 -o /tmp/pub.json -w '%{http_code}' \
  -X POST "$URL/api/update/publish" \
  -H "x-admin-key: $KEY" -H "content-type: application/json" \
  --data-binary "$BODY")
echo "publish: publish said $CODE"
if [ "$CODE" != "200" ]; then cat /tmp/pub.json; echo; exit 1; fi
PUT=$(python3 -c "import json,sys;print(json.load(open('/tmp/pub.json')).get('uploadUrl',''))")
if [ -z "$PUT" ]; then echo "publish: no uploadUrl in the answer"; cat /tmp/pub.json; echo; exit 1; fi

# 2. the bytes
CODE=$(curl -sS --max-time 900 -o /tmp/put.out -w '%{http_code}' \
  -X PUT --upload-file "$APK" -H "content-type: application/vnd.android.package-archive" "$PUT")
echo "publish: upload said $CODE"
if [ "$CODE" != "200" ] && [ "$CODE" != "201" ]; then cat /tmp/put.out; echo; exit 1; fi

# 3. say it is there; the worker checks the size the store reports before it writes the manifest
CODE=$(curl -sS --max-time 120 -o /tmp/commit.json -w '%{http_code}' \
  -X POST "$URL/api/update/commit" \
  -H "x-admin-key: $KEY" -H "content-type: application/json" \
  --data-binary "$BODY")
echo "publish: commit said $CODE"
cat /tmp/commit.json 2>/dev/null; echo
if [ "$CODE" != "200" ]; then
  echo "publish: FAILED - the app will not see this build until the commit lands"
  exit 1
fi
echo "publish: done - the row will offer $VN ($VC) to anyone on a lower build"
