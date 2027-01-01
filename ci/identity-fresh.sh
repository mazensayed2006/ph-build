#!/usr/bin/env bash
# OURS: does the app hold an identity on a CLEAN INSTALL? (Main, 1/1 15:48, the condition the
# key-transfer pass waits on)
#
# The avatar run on 8b17018d was read as "state=<none>" and that reading was wrong: ci/features.sh
# prints `jq -r '.state'` on a body whose state is nested under `.link`, so the line said "there is no
# top-level state field", not "the app has no identity". This script asks the question with fields that
# exist, on a phone that was wiped first, and prints when each answer was written.
#
# WHAT COUNTS AS HOLDING AN IDENTITY, in the app's own terms:
#   1. the phone's own trace carries a key publish after the sign-in - `key.publish.fresh` (a new key
#      went out) or `key.publish.skipped` (this phone already had one) - and an `identity.jwk` mark;
#   2. the worker answers GET /api/keys with a key for the account, which is the server's copy of what
#      the phone published - a phone that minted nothing has nothing there;
#   3. the bridge's /v1/identity/session says `link.state` (nested, read properly) and `account.aci`.
#
# A run that cannot answer says so and exits 1. It never reports PASS on a screen it did not read.
#
# Env: PH_CI_USER/PH_CI_PASS (the account), APK, PH_BASE, PH_BRIDGE_BASE, W (default /tmp/shots).
set -uo pipefail
HERE=$(cd "$(dirname "$0")" && pwd)
W="${W:-/tmp/shots}"; mkdir -p "$W"
PKG=com.devicehealth.app
BASE="${PH_BASE:-https://phone-health-preview.studentmailmail28.workers.dev}"
BRIDGE="${PH_BRIDGE_BASE:-https://phone-health-bridge.studentmailmail28.workers.dev}"
APK=$(ls $W/*.apk 2>/dev/null | head -1)
step(){ echo; echo "== $*"; }
trace_to(){ adb shell cat "/data/data/$PKG/files/trace.txt" 2>/dev/null > "$W/$1.txt"; echo "$W/$1.txt: $(wc -l < "$W/$1.txt") lines"; }

step "0. emulator, or nothing"
QEMU=$(adb shell getprop ro.kernel.qemu 2>/dev/null | tr -d '\r')
if [ "$QEMU" != "1" ]; then echo "FAIL ro.kernel.qemu='$QEMU' - a clean install is only meaningful on a disposable device"; exit 1; fi
echo "emulator: $(adb shell getprop ro.product.model 2>/dev/null | tr -d '\r')"

step "1. install, then wipe it: this must be a phone that never held this account"
[ -n "$APK" ] || { echo "FAIL no apk in $W"; exit 1; }
adb install -r "$APK" || { echo "FAIL the APK did not install"; exit 1; }
adb shell pm clear "$PKG" | sed 's/^/pm clear: /'
adb root >/dev/null 2>&1; sleep 2; adb wait-for-device
adb shell rm -f "/data/data/$PKG/files/trace.txt" 2>/dev/null

step "2. before signing in: no identity on the phone"
trace_to before
BEFORE_KEY=$(grep -c 'key.publish\|identity.jwk' "$W/before.txt" 2>/dev/null || true)
echo "identity marks before sign-in: ${BEFORE_KEY:-0}"

step "3. sign in from the start, as a phone that has never done it"
[ -n "${PH_CI_USER:-}" ] && [ -n "${PH_CI_PASS:-}" ] || { echo "FAIL no account in the environment"; exit 1; }
SIGNED_AT=$(date -u +%s)
PH_CI_USER="$PH_CI_USER" PH_CI_PASS="$PH_CI_PASS" W="$W/setup" bash "$HERE/setup-fresh-install.sh" > "$W/setup.txt" 2>&1
SETUP=$?; echo "setup exit $SETUP"; tail -12 "$W/setup.txt"
[ "$SETUP" -eq 0 ] || { echo "FAIL the phone did not reach a signed-in screen"; exit 1; }

step "4. the phone's own trace, after the sign-in"
sleep 5
trace_to after
grep -oE '(key\.publish\.[a-z]+|identity\.jwk[a-z.]*|key\.no-peer-key|body\.key\.no-peer)' "$W/after.txt" 2>/dev/null | sort | uniq -c | sed 's/^/  /'
PUB=$(grep -c 'key\.publish\.fresh\|key\.publish\.skipped' "$W/after.txt" 2>/dev/null || true)
JWK=$(grep -c 'identity\.jwk' "$W/after.txt" 2>/dev/null || true)
echo "after sign-in: key.publish=${PUB:-0} identity.jwk=${JWK:-0} (sign-in started at ${SIGNED_AT}Z)"

step "5. the server's copy of what the phone published"
TOK=$(PH_U="$PH_CI_USER" PH_P="$PH_CI_PASS" python3 -c 'import json,os;print(json.dumps({"username":os.environ["PH_U"],"password":os.environ["PH_P"]}))' \
  | curl -sS -X POST -H 'content-type: application/json' --data @- "$BASE/api/login" 2>/dev/null | jq -r '.token // empty')
if [ -z "$TOK" ]; then echo "FAIL the account does not sign in over HTTP"; exit 1; fi
KCODE=$(curl -sS -o "$W/keys.json" -w '%{http_code}' -H "Authorization: Bearer $TOK" "$BASE/api/keys" 2>/dev/null)
KEYS=$(cat "$W/keys.json" 2>/dev/null)
echo "GET /api/keys -> HTTP $KCODE $(printf '%s' "$KEYS" | head -c 300)"
# the answer is a key object or a list of them; either way an empty answer is not a published identity
KEYCOUNT=$(printf '%s' "$KEYS" | jq -r 'if type=="array" then length elif type=="object" then (if (.keys|type)=="array" then (.keys|length) else (if length>0 then 1 else 0 end) end) else 0 end' 2>/dev/null || echo 0)

step "6. the bridge's own view, with the field that actually holds the state"
ICODE=$(curl -sS -o "$W/identity.json" -w '%{http_code}' "$BRIDGE/v1/identity/session" -H "Authorization: Bearer $TOK" 2>/dev/null)
IDENT=$(cat "$W/identity.json" 2>/dev/null)
echo "GET /v1/identity/session -> HTTP $ICODE $(printf '%s' "$IDENT" | head -c 300)"
LINK_STATE=$(printf '%s' "$IDENT" | jq -r '.link.state // "<absent>"' 2>/dev/null)
ACI=$(printf '%s' "$IDENT" | jq -r '.account.aci // "<absent>"' 2>/dev/null)
APP_ID=$(printf '%s' "$IDENT" | jq -r '.app.id // "<absent>"' 2>/dev/null)
echo "identity: link.state=$LINK_STATE account.aci=$ACI app.id=$APP_ID (the nested fields, not .state)"

step "7. the verdict"
echo "IDENTITY_FRESH: key.publish=${PUB:-0} identity.jwk=${JWK:-0} api_keys=${KEYCOUNT:-0} link.state=$LINK_STATE aci=$ACI"
if [ "${PUB:-0}" -gt 0 ] && [ "${JWK:-0}" -gt 0 ] && [ "${KEYCOUNT:-0}" -gt 0 ] && [ "$LINK_STATE" = "active" ] && [ "$ACI" != "<absent>" ]; then
  echo "IDENTITY=held (the phone minted and published a key after a clean install, and the server holds it)"
  exit 0
fi
echo "IDENTITY=not-held"
echo "WHY: a clean install that holds an identity needs all of: a key publish in the phone's own trace, an identity.jwk mark, a key on the worker at /api/keys, link.state=active, and an account.aci. The line above shows which of them is missing."
exit 1
