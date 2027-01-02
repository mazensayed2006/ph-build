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
# OURS, 30/12: THE LIVE WORKER, NOT THE DORMANT ONE. This defaulted to phone-health-bridge, which
# answers 404 on every /api route, so the publish step failed with "publish said 404" on a route that
# exists and answers 403 without a key on the live backend (run 52794860372). The two workers have
# different jobs: bridge is dormant, preview is the backend the app talks to.
URL="${PH_UPDATE_URL:-https://phone-health-preview.studentmailmail28.workers.dev}"
# THE SCOPED KEY (Main, 2/1). The worker now publishes `updateKeyOk`: UPDATE_KEY opens
# /api/update/publish and /api/update/commit and nothing else - /api/admin/* answers 403 with it. The
# admin key still works and is still read as a fallback, so a job that has only the older secret
# keeps publishing.
KEY="${UPDATE_KEY:-${ADMIN_KEY:-}}"

if [ -z "$KEY" ]; then
  echo "publish: no UPDATE_KEY in this job - nothing published (the app keeps the build it knows)"
  exit 0
fi
if [ -z "$APK" ] || [ ! -f "$APK" ]; then
  echo "publish: no APK at android/app/build/outputs/apk/release/ - nothing published"
  exit 1
fi

# THE FILE PUBLISHED IS THE FILE THAT WAS SIGNED AND RELEASED. A hash taken from the wrong artifact -
# an unsigned output, a universal build, a stale copy - makes every phone fail verification with
# nothing on the server looking wrong, so the bytes are cross-checked against the build's own record
# before anything is uploaded.
if [ -f /tmp/BUILD-OK ]; then
  RECORDED=$(sed -n 's/^sha256 //p' /tmp/BUILD-OK | head -1)
  RECORDED_APK=$(head -1 /tmp/BUILD-OK)
  if [ -n "$RECORDED" ] && [ "$RECORDED" != "$(sha256sum "$APK" | cut -d' ' -f1)" ]; then
    echo "publish: $APK does not match the sha256 the build recorded in /tmp/BUILD-OK - refusing to publish"
    exit 1
  fi
  # THE SAME FILE, WRITTEN TWO WAYS, IS THE SAME FILE. On 30/12 (runs 52770164208 and 52785549489)
  # this refused a build it had just made: the record carried the absolute path and the job passed the
  # relative one, and a string comparison called them different. Both are resolved before they are
  # compared, so the guard still refuses a different artifact - which is the only thing it is for -
  # and stops refusing the artifact it signed.
  if [ -n "$RECORDED_APK" ]; then
    RECORDED_REAL=$(realpath "$RECORDED_APK" 2>/dev/null || printf '%s' "$RECORDED_APK")
    APK_REAL=$(realpath "$APK" 2>/dev/null || printf '%s' "$APK")
    if [ "$RECORDED_REAL" != "$APK_REAL" ]; then
      echo "publish: the build recorded $RECORDED_REAL but this job is publishing $APK_REAL - refusing"
      exit 1
    fi
  fi
  echo "publish: the bytes match the build's own record"
else
  echo "publish: no /tmp/BUILD-OK in this job - cannot cross-check the artifact against the build"
  exit 1
fi

SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/android-sdk}}"
AAPT2=$(ls -1 "$SDK"/build-tools/*/aapt2 2>/dev/null | head -1)
if [ -z "$AAPT2" ]; then
  echo "publish: no aapt2 under $SDK/build-tools - cannot read the build's own numbers"
  exit 1
fi

# the signer, and the ABI, straight out of the artifact: a build that is not the app key's arm64
# release must never be published as the update
APKSIGNER=$(ls -1 "$SDK"/build-tools/*/apksigner 2>/dev/null | head -1)
if [ -n "$APKSIGNER" ]; then
  "$APKSIGNER" verify --print-certs "$APK" 2>/dev/null | tee /tmp/pub-certs.txt >/dev/null
  if ! grep -qi "81bb37e69289183583060d3ea43d340e0e03d3acc7b43484473373ef0272cc6e" /tmp/pub-certs.txt; then
    echo "publish: this APK is not signed with the app key - refusing to publish"
    exit 1
  fi
  echo "publish: signed with the app key"
fi
if ! unzip -l "$APK" 2>/dev/null | grep -q "lib/arm64-v8a/"; then
  echo "publish: this APK carries no arm64-v8a libraries - refusing to publish a build a phone cannot run"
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
  -H "x-admin-key: $KEY" -H "x-key: $KEY" -H "content-type: application/json" \
  --data-binary "$BODY")
# OURS, 30/12: THE ANSWER IS SHAPED, NOT PRINTED. This repository is public and every run log is
# readable by anyone; the publish answer carries a presigned upload URL, which is a credential for
# fifteen minutes. So a failure prints the status, the keys and the types - never a value.
shape() { python3 - "$1" <<'PYSHAPE'
import json, sys
try:
    d = json.load(open(sys.argv[1]))
except Exception:
    print("  (not json)"); raise SystemExit(0)
if isinstance(d, dict):
    print("  " + ", ".join("%s:<%s>" % (k, ("len %d" % len(v)) if isinstance(v, (list, str)) else type(v).__name__) for k, v in d.items()))
else:
    print("  <" + type(d).__name__ + ">")
PYSHAPE
}
echo "publish: publish said $CODE"
if [ "$CODE" != "200" ]; then echo "publish: the answer's shape, not its body:"; shape /tmp/pub.json; exit 1; fi
PUT=$(python3 -c "import json,sys;print(json.load(open('/tmp/pub.json')).get('uploadUrl',''))")
if [ -z "$PUT" ]; then echo "publish: no uploadUrl in the answer"; shape /tmp/pub.json; exit 1; fi

# 2. the bytes
CODE=$(curl -sS --max-time 900 -o /tmp/put.out -w '%{http_code}' \
  -X PUT --upload-file "$APK" -H "content-type: application/vnd.android.package-archive" "$PUT")
echo "publish: upload said $CODE"
# the store's answer is a body too; its size and its type, never its text
if [ "$CODE" != "200" ] && [ "$CODE" != "201" ]; then
  echo "publish: the store answered $CODE with $(wc -c < /tmp/put.out) bytes"; exit 1
fi

# 3. say it is there; the worker checks the size the store reports before it writes the manifest
CODE=$(curl -sS --max-time 120 -o /tmp/commit.json -w '%{http_code}' \
  -X POST "$URL/api/update/commit" \
  -H "x-admin-key: $KEY" -H "x-key: $KEY" -H "content-type: application/json" \
  --data-binary "$BODY")
echo "publish: commit said $CODE"
# the commit answer says which build the manifest now offers; the numbers, never the body
python3 - /tmp/commit.json <<'PYCOMMIT'
import json, sys
try:
    d = json.load(open(sys.argv[1]))
except Exception:
    print("publish: commit answer is not json"); raise SystemExit(0)
if isinstance(d, dict):
    print("publish: commit answer keys " + ",".join(sorted(d.keys())))
    for k in ("versionCode", "versionName", "size"):
        if k in d: print("publish: manifest %s=%s" % (k, d[k]))
PYCOMMIT
if [ "$CODE" != "200" ]; then
  echo "publish: FAILED - the app will not see this build until the commit lands"
  exit 1
fi
# 4. THE COMMIT ANSWER IS THE VERIFICATION (Main, 2/1). GET /api/update answers 401 without an
# app session - measured against the live worker - so a read-back there would fail on every run for
# a reason that is not a failure. What the commit returns is the manifest it just wrote: versionCode,
# versionName and size. Those are compared with the file that was uploaded, and any disagreement
# stops the run.
COMMITTED=$(python3 - <<'PYCOMMIT'
import json
try:
    d = json.load(open('/tmp/commit.json'))
except Exception:
    print("")
    raise SystemExit
print("%s %s %s" % (d.get("versionCode", ""), d.get("versionName", ""), d.get("size", "")))
PYCOMMIT
)
echo "publish: the manifest the commit wrote: ${COMMITTED:-unknown}"
if [ "$COMMITTED" != "$VC $VN $SIZE" ]; then
  echo "::error::publish: the commit wrote [$COMMITTED] and this build is [$VC $VN $SIZE] - the endpoint does not name this file"
  exit 1
fi
echo "publish: verified - the endpoint offers exactly this build ($VN / $VC / $SIZE bytes)"

# 5. AND THE SHA, IF THE ENDPOINT WILL READ IT (Main, 2/1). The update key is scoped to publishing;
# if it also opens the manifest this is the strongest check available, and if it does not, the run
# says so in one line and carries on - the commit comparison above already passed. Never a silent
# pass: SHA_VERIFIED is printed either way.
SHA_CODE=$(curl -sS --max-time 30 -o /tmp/manifest.json -w '%{http_code}' "$URL/api/update" -H "x-key: $KEY" || echo "000")
# BOTH NUMBERS, AND BOTH FROM THE FILE ON DISK (Main, 2/1). $SHA and $SIZE are sha256sum and wc -c of
# the APK this job built - not of anything it uploaded. Comparing them with what the endpoint serves
# is the difference between proving what a phone will download and proving what the job thinks it
# sent.
SEEN=$(python3 - <<'PYSEEN'
import json
try:
    d = json.load(open('/tmp/manifest.json'))
except Exception:
    print("  ")
    raise SystemExit
b = d.get('build') or {}
print("%s %s" % (d.get('sha256') or b.get('sha256') or '', d.get('size') or b.get('size') or ''))
PYSEEN
)
echo "publish: the endpoint serves [${SEEN}]"
if [ "$SHA_CODE" = "200" ] && [ "$SEEN" = "$SHA $SIZE" ]; then
  echo "SHA_VERIFIED=yes (the endpoint serves this build: sha256 $SHA, $SIZE bytes)"
else
  echo "SHA_VERIFIED=no (GET /api/update answered $SHA_CODE with this key, or its numbers are not [$SHA $SIZE]; the commit comparison above is what verified this publish, and the sha is unconfirmed)"
fi
echo "publish: done - the row will offer $VN ($VC) to anyone on a lower build"
