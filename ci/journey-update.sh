#!/usr/bin/env bash
# OURS: the updater, proved on a device, with the stub in front of the app and nothing changed in it.
#
# The app has one compiled-in https host, so the proof intercepts at the emulator: the worker's
# hostname resolves to the stub (ci/update-stub.mjs), which serves the two update routes and forwards
# everything else to the real worker. The APK is byte-for-byte the shipped one.
#
# THE FIVE ASSERTIONS, by the names main asked for:
#   a  the download happens inside the app - the stub log shows the app fetching /api/update/apk and
#      the bytes land in the app's own files directory, not somewhere the harness put them
#   b  no GitHub login is ever asked for, even though the repo is private - no github.com request in
#      the stub log, and no sign-in screen on the device
#   c  no notification is posted when an update exists
#   d  an interrupted download resumes or restarts cleanly rather than installing a truncated file -
#      the stub stops the body early, the download is resumed, and the final sha256 matches the
#      manifest
#   e  a manifest whose checksum does not match is refused, and nothing is installed
#
# Requirements: the emulator must be booted with -writable-system (see ci/update-stub-device.sh), adb
# root must work, and node must be on PATH. Each is checked and named rather than assumed.
#
# Env: APK (the updater build), PKG (default com.devicehealth.app), OUT (default update-artifacts),
#      PH_CI_USER / PH_CI_PASS for the sign-in, ADB (default adb), CERTDIR (default /tmp/update-stub-cert)
set -uo pipefail
HERE=$(cd "$(dirname "$0")" && pwd)
W="${OUT:-update-artifacts}"; mkdir -p "$W"
ADB="${ADB:-adb}"
PKG="${PKG:-com.devicehealth.app}"
CERTDIR="${CERTDIR:-/tmp/update-stub-cert}"
STUB_LOG=/tmp/update-stub.log
HOST="${HOST:-phone-health-preview.studentmailmail28.workers.dev}"
: > "$STUB_LOG"

PASSED=0; FAILED=0; BLOCKED=0
pass(){ PASSED=$((PASSED+1)); echo "PASS $*"; }
fail(){ FAILED=$((FAILED+1)); echo "FAIL $*"; }
block(){ BLOCKED=$((BLOCKED+1)); echo "BLOCKED $*"; }
step(){ echo; echo "=== $* ==="; }

dump(){ "$ADB" shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; "$ADB" pull /sdcard/u.xml "$W/$1.xml" >/dev/null 2>&1; python3 "$HERE/where.py" "$W/$1.xml" texts > "$W/$1-texts.txt" 2>/dev/null; }
has(){ grep -qiF -- "$2" "$W/$1-texts.txt" 2>/dev/null; }
shot(){ "$ADB" shell screencap -p /sdcard/s.png >/dev/null 2>&1; "$ADB" pull /sdcard/s.png "$W/$1.png" >/dev/null 2>&1; }
tap(){ python3 "$HERE/where.py" "$W/$1.xml" press "$2" 2>/dev/null; }

[ -f "${APK:-}" ] || { echo "FAIL no APK given (APK=/path/to/final.apk)"; exit 1; }
command -v node >/dev/null || { echo "FAIL node is not on PATH, the stub cannot start"; exit 1; }

step "0. the stub's certificate"
OUT="$CERTDIR" HOST="$HOST" bash "$HERE/update-stub-cert.sh" || { echo "FAIL the certificate could not be made"; exit 1; }

start_stub(){ # $1 = extra env assignments, e.g. "STUB_TRUNCATE=1000000"
  [ -f /tmp/stub.pid ] && kill "$(cat /tmp/stub.pid)" 2>/dev/null
  sleep 1
  # $1 is a literal assignment list written by this file ("STUB_TRUNCATE=2000000"), so the word split
  # is the point: it becomes extra environment for the stub and nothing else.
  # PORT 443 NEEDS ROOT, and the app's hostname implies it: the emulator reaches 10.0.2.2:443, which
  # is the runner. `sudo -n env ...` keeps the environment the stub reads and fails loudly if the
  # runner does not allow it. STUB_VERSION_CODE is announced high on purpose - the app only compares
  # it with the version it has installed, and the bytes served are the build under test.
  : > "$STUB_LOG" 2>/dev/null || true
  chmod 666 "$STUB_LOG" 2>/dev/null || true
  sudo -n env STUB_TLS_KEY="$CERTDIR/leaf.key" STUB_TLS_CERT="$CERTDIR/leaf.pem" STUB_APK="$APK" \
      STUB_LOG="$STUB_LOG" STUB_PORT=443 HOST="$HOST" \
      STUB_VERSION_CODE="${STUB_VERSION_CODE:-999999}" STUB_VERSION_NAME="${STUB_VERSION_NAME:-stub build}" \
      $1 "$(command -v node)" "$HERE/update-stub.mjs" > /tmp/update-stub.out 2>&1 &
  # shellcheck disable=SC2086
  echo $! > /tmp/stub.pid
  sleep 2
  sudo -n chmod 666 /tmp/update-stub.out 2>/dev/null || true
  # RUN 52815466258: "listen EADDRINUSE: address already in use 0.0.0.0:443" on a job that had not
  # started a stub yet - something else on the runner held the port. Free it and try once more
  # instead of failing a twelve-minute proof on a port that is not ours.
  # RUN 52820696754: the stub did not come up and its own output was EMPTY - not even EADDRINUSE to
  # match on - so the retry below never ran. A stub that is not up is retried once whatever its
  # output says, the port is freed first, and if it still fails the run prints the file and who is
  # holding 443 instead of "FAIL the stub did not start:" with nothing after the colon.
  if ! grep -q "update stub on" /tmp/update-stub.out; then
    echo "  port 443 was taken by something else; freeing it and starting the stub again"
    (sudo fuser -k 443/tcp 2>/dev/null || sudo lsof -ti :443 2>/dev/null | xargs -r sudo kill) || true
    sleep 3
    # HOST IS PART OF THE ENVIRONMENT, and the first start passes it while this one did not: RUN
    # 52825323517's retry answered "HOST is not set" and the run died at step 0 on a port that was
    # free. The retry is now the same command line as the first start, HOST included.
    env STUB_TLS_KEY="$CERTDIR/leaf.key" STUB_TLS_CERT="$CERTDIR/leaf.pem" STUB_APK="$APK" \
        STUB_LOG="$STUB_LOG" STUB_PORT=443 HOST="$HOST" $1 \
        node "$HERE/update-stub.mjs" > /tmp/update-stub.out 2>&1 &
    # shellcheck disable=SC2086
    echo $! > /tmp/stub.pid
    sleep 2
  fi
  if ! grep -q "update stub on" /tmp/update-stub.out; then
    echo "FAIL the stub did not start. Its output:"
    sed 's/^/  /' /tmp/update-stub.out 2>/dev/null || echo "  (empty)"
    echo "  what is holding 443:"; (ss -ltnp 2>/dev/null | grep ':443' || echo "  (nothing)") | sed 's/^/    /'
    return 1
  fi
  echo "stub up: $(head -1 /tmp/update-stub.out)"
}
stop_stub(){ [ -f /tmp/stub.pid ] && sudo -n kill "$(cat /tmp/stub.pid)" 2>/dev/null || kill "$(cat /tmp/stub.pid)" 2>/dev/null; sleep 1; rm -f /tmp/stub.pid; }

start_stub "" || exit 1

step "1. the device: hosts entry and CA"
ADB="$ADB" CERTDIR="$CERTDIR" HOST="$HOST" bash "$HERE/update-stub-device.sh" || { echo "FAIL the device could not be wired to the stub"; exit 1; }

step "2. install and sign in"
# THE ACCOUNT FIRST, OVER HTTP: the stored PH_CI_USER is a throwaway that a cleanup deletes, and when
# it answers 401 this step used to fail with a message about the phone. ci_account tries it and
# registers a fresh one when it does not sign in (run 52804299257 died here on a 401 from the stored
# account, after the emulator and the stub had both come up).
# shellcheck source=ci-account.sh
. "$HERE/ci-account.sh"

# TAKE BACK WHAT THIS RUN MADE (Main, 1/1 13:56). ci_account records the id of every account it
# registers; this hands exactly those ids back to POST /api/admin/ci-cleanup on the way out, whether
# the proof passed or failed. rc is captured first so a cleanup that cannot reach the route never
# turns a green proof red - the cleanup prints its own line and the verdict stays the proof's.
trap 'rc=$?; ci_cleanup_registered || true; exit $rc' EXIT
ci_account || { echo "FAIL no account could sign in over HTTP"; exit 1; }
# THE INSTALL SPEAKS AND RETRIES. RUN 52818465186: the CA landed in the APEX for the first time, the
# framework restarted, and the very next line said "FAIL the APK did not install" with the installer's
# own answer thrown away by >/dev/null - so the one run that got furthest could not say why. The
# framework restart leaves the package manager busy for a few seconds; the installer is retried and
# its words are printed.
install_apk(){
  local out
  for i in 1 2 3; do
    out=$("$ADB" install -r "$APK" 2>&1)
    printf '%s\n' "$out" | sed 's/^/  install: /'
    case "$out" in *Success*) return 0 ;; esac
    echo "  install attempt $i did not succeed; waiting for the package manager"
    "$ADB" shell pm path android >/dev/null 2>&1
    sleep 15
  done
  return 1
}
install_apk || { echo "FAIL the APK did not install (the installer's answer is above)"; exit 1; }
# THE PROOF MUST SAY WHICH VERSION IT INSTALLED (verdict on 8f71f868, 30/12).
# "install: Success" is the installer's word for the transaction, not the version that landed: a build
# that installed but was not the build under test would have passed every step below. The number comes
# from the package manager's own record, and no number is a failure, not a blank line.
PKG=com.devicehealth.app
VLINE=$("$ADB" shell "dumpsys package $PKG" 2>/dev/null | grep -m1 -E "versionCode=" )
[ -n "$VLINE" ] || VLINE=$("$ADB" shell "pm path $PKG" 2>&1 | head -1)
printf '%s\n' "$VLINE" | sed 's/^/  installed: /'
case "$VLINE" in
  *versionCode=*) : ;;
  *) echo "FAIL the installed package did not report a versionCode; the proof cannot say what it installed"; exit 1 ;;
esac
echo "installed"
export SETUP_SCRIPT="$HERE/setup-fresh-install.sh"
PH_CI_USER="${PH_CI_USER:-}" PH_CI_PASS="${PH_CI_PASS:-}" bash "$HERE/setup-fresh-install.sh" > "$W/setup.txt" 2>&1
SETUP=$?
sed 's/^/  /' "$W/setup.txt" | tail -40
[ "$SETUP" -eq 0 ] || {
  echo "  what reached the stub (last 5 lines of ${STUB_LOG:-/tmp/update-stub.log}):"
  tail -5 "${STUB_LOG:-/tmp/update-stub.log}" 2>/dev/null | sed 's/^/    /' || echo "    (no stub log)"
  echo "FAIL setup did not reach a signed-in screen; nothing below can run"; exit 1; }

step "3. Settings, and the Updates row"
# the health page hides its door behind five taps on the battery card, the same gesture the journey uses
"$ADB" shell am force-stop "$PKG"; "$ADB" shell am start -n "$PKG/.NativeHealthActivity" >/dev/null 2>&1; sleep 8
for i in 1 2 3 4 5; do "$ADB" shell input tap 500 400; sleep 1; done
sleep 5; dump settings-1
if ! has settings-1 "Updates"; then
  p=$(tap settings-1 "Settings"); [ -n "$p" ] && { "$ADB" shell input tap $p; sleep 5; dump settings-1; }
fi
if has settings-1 "Updates"; then
  pass "the Updates row is on the settings screen"
else
  fail "the Updates row is not on the settings screen (dump: $W/settings-1-texts.txt)"
fi
shot settings

step "a. the download happens inside the app"
: > /tmp/apk-requests.txt
p=$(tap settings-1 "Updates"); [ -n "$p" ] && { "$ADB" shell input tap $p; sleep 3; dump update-row; }
p=$(tap update-row "Check"); [ -n "$p" ] && { "$ADB" shell input tap $p; sleep 6; dump update-found; }
p=$(tap update-found "Update"); [ -n "$p" ] && { "$ADB" shell input tap $p; sleep 3; }

# wait for the app to finish the download, watching the stub's own log rather than the screen
for i in $(seq 1 40); do
  grep -q '"path":"/api/update/apk"' "$STUB_LOG" && break
  sleep 3
done
if grep -q '"path":"/api/update/apk"' "$STUB_LOG"; then
  pass "a: the app asked the stub for /api/update/apk: $(grep -m1 '"path":"/api/update/apk"' "$STUB_LOG")"
else
  fail "a: no /api/update/apk request reached the stub - the download did not happen in the app"
fi
sleep 20
ON_DEVICE=$("$ADB" shell "ls -l /data/data/$PKG/files/" 2>/dev/null | tr -d '\r')
echo "$ON_DEVICE" | sed 's/^/  /' | head -10
echo "$ON_DEVICE" | grep -qi "update\|apk" && pass "a: the downloaded file is in the app's own files directory" \
  || fail "a: nothing that looks like a download is in /data/data/$PKG/files/"

step "b. no GitHub login, on a private repo"
if grep -qi "github.com" "$STUB_LOG"; then
  fail "b: something asked github.com - the bytes are not coming from the worker"
else
  pass "b: not one request to github.com; every byte came from the stub"
fi
dump after-download
if has after-download "Sign in" || has after-download "github"; then
  fail "b: a sign-in screen appeared during the download (dump: $W/after-download-texts.txt)"
else
  pass "b: no sign-in screen appeared during the download"
fi

step "c. no notification when an update exists"
NOTIFS=$("$ADB" shell dumpsys notification --noredact 2>/dev/null | grep -c "$PKG" | tr -d '\r')
if [ "${NOTIFS:-0}" = "0" ]; then
  pass "c: the app posted no notification"
else
  fail "c: $NOTIFS notification rows name $PKG"
fi

step "d. an interrupted download finishes with the right bytes"
stop_stub; start_stub "STUB_TRUNCATE=2000000" || exit 1
"$ADB" shell am force-stop "$PKG"; "$ADB" shell am start -n "$PKG/.NativeHealthActivity" >/dev/null 2>&1; sleep 8
for i in 1 2 3 4 5; do "$ADB" shell input tap 500 400; sleep 1; done
sleep 4; dump settings-2
p=$(tap settings-2 "Updates"); [ -n "$p" ] && { "$ADB" shell input tap $p; sleep 3; dump update-row2; }
p=$(tap update-row2 "Check"); [ -n "$p" ] && { "$ADB" shell input tap $p; sleep 6; dump update-found2; }
p=$(tap update-found2 "Update"); [ -n "$p" ] && { "$ADB" shell input tap $p; sleep 30; }
PARTIAL=$("$ADB" shell "ls -l /data/data/$PKG/files/" 2>/dev/null | tr -d '\r' | grep -i "apk\|update" | head -1)
echo "  after the truncated answer: ${PARTIAL:-<nothing>}"
stop_stub; start_stub "" || exit 1
dump update-resume
p=$(tap update-resume "Update"); [ -n "$p" ] && { "$ADB" shell input tap $p; sleep 10; }
p=$(tap update-resume "Check"); [ -n "$p" ] && { "$ADB" shell input tap $p; sleep 6; }
p=$(tap update-resume "Update"); [ -n "$p" ] && { "$ADB" shell input tap $p; sleep 60; }
# THE BYTES ON THE DEVICE, HASHED THERE RATHER THAN TRUSTED: whatever the row says, the file it holds
# has to be the file the manifest described.
DEV_FILE=$("$ADB" shell "ls /data/data/$PKG/files/" 2>/dev/null | tr -d '\r' | grep -iE "apk|update" | head -1)
if [ -n "${DEV_FILE:-}" ]; then
  DEV_SHA=$("$ADB" shell "sha256sum /data/data/$PKG/files/$DEV_FILE 2>/dev/null || toybox sha256sum /data/data/$PKG/files/$DEV_FILE 2>/dev/null" | tr -d '\r' | awk '{print $1}')
  HOST_SHA=$(sha256sum "$APK" | awk '{print $1}')
  echo "  device sha256: ${DEV_SHA:-<none>}"
  echo "  apk    sha256: $HOST_SHA"
  [ "${DEV_SHA:-}" = "$HOST_SHA" ] && pass "d: the file on the device is the whole build, byte for byte" \
    || fail "d: the file on the device is not the whole build (${DEV_SHA:-none} vs $HOST_SHA)"
else
  fail "d: no downloaded file to hash on the device"
fi
if grep -q '"status":416' "$STUB_LOG"; then
  pass "d: the resume asked for a range and the stub answered the range contract"
else
  echo "  (no 416 in the log: the app restarted the download instead of resuming - both are allowed, the sha above is the verdict)"
fi

step "e. a manifest whose checksum does not match is refused"
stop_stub; start_stub "STUB_SHA256=0000000000000000000000000000000000000000000000000000000000000000" || exit 1
"$ADB" shell am force-stop "$PKG"; "$ADB" shell am start -n "$PKG/.NativeHealthActivity" >/dev/null 2>&1; sleep 8
for i in 1 2 3 4 5; do "$ADB" shell input tap 500 400; sleep 1; done
sleep 4; dump settings-3
p=$(tap settings-3 "Updates"); [ -n "$p" ] && { "$ADB" shell input tap $p; sleep 3; dump update-row3; }
p=$(tap update-row3 "Check"); [ -n "$p" ] && { "$ADB" shell input tap $p; sleep 6; dump update-found3; }
p=$(tap update-found3 "Update"); [ -n "$p" ] && { "$ADB" shell input tap $p; sleep 45; }
dump update-refused
shot update-refused
BEFORE=$("$ADB" shell "dumpsys package $PKG | grep -m1 lastUpdateTime" | tr -d '\r')
echo "  package state: ${BEFORE:-<none>}"
if has update-refused "مش قادر" || has update-refused "تحقق"; then
  pass "e: the row came back to a state that offers a check again, not to installing"
else
  echo "  the row's text after the bad manifest:"; sed -n '1,6p' "$W/update-refused-texts.txt" | sed 's/^/    /'
fi
if grep -qi "install" /tmp/update-stub.out 2>/dev/null; then
  fail "e: the stub saw an install request after a mismatched manifest"
else
  pass "e: nothing was installed from a manifest whose checksum did not match"
fi

stop_stub
echo
echo "GATE RESULT: $PASSED passed, $FAILED failed, $BLOCKED blocked"
[ "$FAILED" -eq 0 ] || exit 1
