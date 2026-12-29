#!/usr/bin/env bash
# OURS: put the delivered APK where the app's Updates row can find it.
#
# The row asks the worker which build is newest and then downloads it. The worker only learns about
# a build from this script, and this script only runs on a delivery build. Two things follow:
#
#   - the app carries NO token. It can read a build and it cannot publish one, so a phone that is
#     unpacked and inspected cannot hand a package to other phones;
#   - the numbers the phone will check against - versionCode, size, sha256 - are read out of the APK
#     itself here, not out of a file the build wrote. If the two ever disagree, the phone refuses the
#     package, which is the failure we want rather than the one we would not notice.
#
# PH_UPDATE_URL    defaults to the live worker; set it to publish somewhere else
# PH_UPDATE_TOKEN  the shared secret the worker checks; a CI secret, never in the APK
#
# Skipped, loudly, when the token is not there: a gate build has nothing to publish.
set -uo pipefail

APK=$(ls -1 android/app/build/outputs/apk/release/*.apk 2>/dev/null | head -1)
URL="${PH_UPDATE_URL:-https://phone-health-bridge.studentmailmail28.workers.dev}"
TOKEN="${PH_UPDATE_TOKEN:-}"

if [ -z "$TOKEN" ]; then
  echo "publish: no PH_UPDATE_TOKEN in this job - nothing published (the app keeps the build it knows)"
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

echo "publish: $APK"
echo "publish: versionCode $VC versionName $VN $SIZE bytes sha256 $SHA"

CODE=$(curl -sS --max-time 600 -o /tmp/publish.json -w '%{http_code}' \
  -X POST "$URL/api/update/publish" \
  -H "x-build-token: $TOKEN" \
  -H "x-version-code: $VC" \
  -H "x-version-name: $VN" \
  -H "x-sha256: $SHA" \
  -H "content-type: application/vnd.android.package-archive" \
  --data-binary @"$APK")

echo "publish: the worker said $CODE"
cat /tmp/publish.json 2>/dev/null
echo
if [ "$CODE" != "200" ]; then
  echo "publish: FAILED - the app will not see this build until it is published"
  exit 1
fi
echo "publish: done"
