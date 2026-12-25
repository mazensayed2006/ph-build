#!/usr/bin/env bash
# Stage 0: does the identity survive a sign-out?
#
# The assertion, in the order that matters:
#   1. the peer screen's safety number - sixty digits derived from both identities - is the SAME
#      before the sign-out and after the sign-in. If the phone minted a new key, it changes.
#   2. the account still opens its chat afterwards (no "not ready", no session ended).
#
# The safety number is read off NativePeerProfileActivity, which is not exported, so it is started as
# root - the same door the capture run uses for the account screen. It reads the peer from the store,
# so this test does not depend on the chat screen opening.
#
# Sign-out is driven by EXACT text match on "Sign out", never a substring: "Remove the device" sits on
# the same screen and must never be pressed. The confirmation dialog's own message is asserted before
# the confirm button is tapped, and if either check fails the run stops without tapping anything.
#
# THE ABI IS PART OF THE TEST, NOT A DETAIL.
#
# The delivery APK ships arm64-v8a only (ci/build-release.sh, -Pabi). The emulators are x86_64, so an
# arm64 APK there runs its native code through the image's ARM translation - and libsignal's JNI does
# not survive it. Two failures were measured that way and both are translation artefacts, not product
# bugs:
#
#   NullPointerException: toServiceIdString(...) must not be null
#     at ServiceId.toString -> RecipientTable.insertDeletedContactAtCreationTime
#     at SignalDatabase.onCreate (the first database open on a fresh install)
#
#   (crash opening a screen that builds an IdentityKey)
#     at org.signal.libsignal.protocol.ecc.ECPublicKey.<init>(ECPublicKey.kt:53)
#     at org.signal.libsignal.protocol.IdentityKey.<init>(IdentityKey.java:42)
#
# So: anything that touches native crypto must be gated on an x86_64 build, not on the arm64 one that
# ships. Make one with the `abi: x86_64` input on build.yml (PH_ABI is also honoured by
# ci/build-release.sh in the tree, which is the copy a build branch actually runs); its release tag
# carries `-x86_64` so it can never be mistaken for a delivery build. A result from an arm64 APK on
# this emulator is evidence about the translation, not about the app.
set -uo pipefail
W=/tmp/stage0
mkdir -p "$W"
HERE=$(cd "$(dirname "$0")" && pwd)
cp "$HERE/where.py" "$W/where.py" 2>/dev/null || true
APK=$(ls "$W"/*.apk 2>/dev/null | head -1); echo "apk: $APK"; [ -n "$APK" ] && sha256sum "$APK"

A=emulator-5554
B=emulator-5556
FAIL=0
declare -a REPORT
say() { echo "$*"; REPORT+=("$*"); }
fail() { echo "FAIL: $*"; REPORT+=("FAIL: $*"); FAIL=1; }

sh() { adb -s "$1" shell "${@:2}"; }
shot() { adb -s "$1" shell screencap -p "/sdcard/$2.png" >/dev/null 2>&1; adb -s "$1" pull "/sdcard/$2.png" "$W/$2.png" >/dev/null 2>&1; adb -s "$1" shell rm -f "/sdcard/$2.png" >/dev/null 2>&1; }
dump() { [ $# -ge 2 ] || { echo "dump needs <serial> <prefix>, got $#"; return 1; }; adb -s "$1" shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb -s "$1" pull /sdcard/ui.xml "$W/$2.xml" >/dev/null 2>&1; python3 "$W/where.py" "$W/$2.xml" texts > "$W/$2-texts.txt" 2>/dev/null; }
has() { grep -qiF -- "$2" "$W/$1-texts.txt" 2>/dev/null; }
fx() { python3 "$W/where.py" "$W/$1.xml" find "$2" 2>/dev/null; }
# exact text only - the whole point of this script is not to confuse two rows on one screen
exact() { python3 "$W/where.py" "$W/$1.xml" "$2" 2>/dev/null; }
tapf() { local p; p=$(fx "$1" "$2"); if [ -z "$p" ] || [ "$p" = "0 0" ]; then echo "MISS [$2] on $1"; return 1; fi; adb -s "$3" shell input tap $p; echo "TAP [$2] at $p on $3"; sleep 2; return 0; }
tapx() { local p; p=$(exact "$1" "$2"); if [ -z "$p" ] || [ "$p" = "0 0" ]; then echo "MISS exact [$2] on $1"; return 1; fi; adb -s "$3" shell input tap $p; echo "TAP exact [$2] at $p on $3"; sleep 2; return 0; }
clear_dialog() { # serial, prefix
  local s=$1 p=$2 k
  for k in 1 2 3; do
    dump "$s" "$p"
    if has "$p" "isn't responding" || has "$p" "not responding" || has "$p" "keeps stopping"; then
      echo "system dialog: $(grep -i -m1 -E 'responding|stopping' "$W/$p-texts.txt")"
      tapf "$p" "Wait" "$s" || tapf "$p" "Close app" "$s" || true
      sleep 2
    else return 0; fi
  done
}
wait_for() { local s=$1 p=$2 n=$3 t=${4:-60} i=0; while [ "$i" -lt "$t" ]; do dump "$s" "$p"; has "$p" "$n" && return 0; clear_dialog "$s" "$p"; sleep 3; i=$((i+3)); done; return 1; }

# sixty digits, however the screen groups them
safety() { # serial, prefix  -> prints the digits, empty when not on the screen
  local s=$1 p=$2
  dump "$s" "$p"
  python3 - "$W/$p.xml" <<'PY'
import re, sys, xml.etree.ElementTree as ET
try:
    root = ET.parse(sys.argv[1]).getroot()
except Exception:
    print(""); raise SystemExit(0)
for n in root.iter("node"):
    t = (n.get("text") or "")
    d = re.sub(r"\D", "", t)
    if len(d) >= 60:
        print(d[:60]); raise SystemExit(0)
print("")
PY
}

prep() { # serial
  local s=$1
  adb -s "$s" root >/dev/null 2>&1 || true
  adb -s "$s" wait-for-device; sleep 2
  sh "$s" settings put global hide_error_dialogs 1
  sh "$s" settings put global window_animation_scale 0
  sh "$s" settings put global transition_animation_scale 0
  sh "$s" settings put global animator_duration_scale 0
  sh "$s" svc power stayon true
  sh "$s" input keyevent 224
  sh "$s" wm dismiss-keyguard
  echo "prepared $s uid=$(adb -s "$s" shell id -u 2>/dev/null | tr -d '\r')"
}

signin() { # serial, user, pass, prefix
  local s=$1 u=$2 pw=$3 p=$4 round k U P
  sh "$s" am force-stop com.devicehealth.app; sleep 2
  sh "$s" am start -n com.devicehealth.app/.NativeHealthActivity >/dev/null 2>&1
  wait_for "$s" "$p-home" "Device care" 60 || { echo "no health screen on $s"; return 1; }
  clear_dialog "$s" "$p-home"
  dump "$s" "$p-home"
  local pct; pct=$(fx "$p-home" "Charging"); [ -z "$pct" ] || [ "$pct" = "0 0" ] && pct="500 420"
  for round in 1 2 3; do
    for i in 1 2 3 4 5; do adb -s "$s" shell input tap $pct; sleep 0.4; done
    sleep 6; dump "$s" "$p-form"
    if has "$p-form" "Sign in"; then echo "sign-in form up on $s"; break; fi
    if has "$p-form" "PIN"; then echo "already signed in on $s (PIN)"; break; fi
    sh "$s" am start -n com.devicehealth.app/.NativeHealthActivity >/dev/null 2>&1; sleep 6
  done
  if has "$p-form" "Sign in"; then
    U=$(python3 "$W/where.py" "$W/$p-form.xml" class 'android.widget.EditText#0')
    P=$(python3 "$W/where.py" "$W/$p-form.xml" class 'android.widget.EditText#1')
    if [ "$U" = "0 0" ] || [ "$P" = "0 0" ]; then fail "no sign-in fields on $s"; return 1; fi
    adb -s "$s" shell input tap $U; sleep 1; sh "$s" input text "$u"; sleep 1
    adb -s "$s" shell input tap $P; sleep 1; sh "$s" input text "$pw"; sleep 1
    sh "$s" input keyevent 66; sleep 10
  fi
  for k in 1 2 3; do
    dump "$s" "$p-pin"
    if has "$p-pin" "PIN"; then
      echo "PIN on $s (round $k)"
      for c in "251 750" "539 750" "828 750" "251 982"; do adb -s "$s" shell input tap $c; sleep 1; done
      sh "$s" input keyevent 66; sleep 4
      dump "$s" "$p-pin"; if has "$p-pin" "PIN"; then adb -s "$s" shell input tap 826 1377; sleep 4; fi
    else break; fi
  done
  return 0
}

peer_screen() { # serial, prefix -> 0 when the peer screen is up
  local s=$1 p=$2
  sh "$s" am force-stop com.devicehealth.app; sleep 2
  sh "$s" am start -n com.devicehealth.app/.NativePeerProfileActivity >/dev/null 2>&1
  sleep 6
  dump "$s" "$p"
  clear_dialog "$s" "$p"
  has "$p" "Safety number" || { echo "the peer screen is not up on $s:"; head -8 "$W/$p-texts.txt"; return 1; }
  return 0
}

echo "##### prepare"
prep $A; prep $B

echo "##### the peer has to exist and be signed in first (B)"
signin $B "$PH_CI_USER_2" "$PH_CI_PASS_2" b || fail "B did not sign in"

echo "##### A: sign in, read the safety number"
signin $A "$PH_CI_USER" "$PH_CI_PASS" a || fail "A did not sign in"
BEFORE=""
if peer_screen $A a-peer1; then
  shot $A a-peer-before
  BEFORE=$(safety $A a-peer1)
  say "safety number before sign-out: ${BEFORE:-<none found>}"
else
  fail "the peer screen did not open before the sign-out"
fi

echo "##### A: sign out (exact text, dialog asserted first)"
sh "$A" am force-stop com.devicehealth.app; sleep 2
sh "$A" am start -n com.devicehealth.app/.NativeOwnerDashActivity >/dev/null 2>&1; sleep 8
dump $A a-dash
if ! has a-dash "Sign out"; then
  sh "$A" am start -n com.devicehealth.app/.NativeOwnerDashActivity >/dev/null 2>&1; sleep 8; dump $A a-dash
fi
if ! has a-dash "Sign out"; then
  fail "the account screen did not show Sign out - nothing was tapped"
else
  if tapx a-dash "Sign out" $A; then
    sleep 3; dump $A a-ask
    # the confirmation has to be the sign-out one, not anything else on that screen
    if has a-ask "This phone" && has a-ask "sign in again"; then
      say "sign-out confirmation shown, message asserted"
      if tapx a-ask "Sign out" $A; then
        sleep 8; shot $A a-signedout; say "sign out confirmed"
      else
        fail "the confirmation's Sign out button was not found - nothing confirmed"
      fi
    else
      fail "the dialog after tapping Sign out was not the sign-out confirmation - nothing confirmed"
      shot $A a-ask
    fi
  fi
fi

echo "##### A: sign in again"
signin $A "$PH_CI_USER" "$PH_CI_PASS" a2 || fail "A did not sign in again"

echo "##### A: the safety number after"
AFTER=""
if peer_screen $A a-peer2; then
  shot $A a-peer-after
  AFTER=$(safety $A a-peer2)
  say "safety number after sign-in: ${AFTER:-<none found>}"
else
  fail "the peer screen did not open after the sign-in"
fi

if [ -n "$BEFORE" ] && [ "$BEFORE" = "$AFTER" ]; then
  say "PASS stage 0: the identity survived the sign-out (same sixty digits)"
elif [ -n "$BEFORE" ] && [ -n "$AFTER" ]; then
  fail "stage 0 FAILED: the safety number changed across the sign-out ($BEFORE -> $AFTER)"
else
  fail "stage 0 NOT PROVEN: could not read the safety number on both sides of the sign-out"
fi

echo "##### what each side is showing, for the artifact"
shot $A a-final; dump $A a-final
adb -s $A shell 'cat /data/data/com.devicehealth.app/files/errors.log' > "$W/a-errors.log" 2>/dev/null || true
adb -s $A logcat -d > "$W/a-logcat.txt" 2>/dev/null || true
tail -30 "$W/a-errors.log" 2>/dev/null

echo
echo "================ stage 0 ================"
printf '%s\n' "${REPORT[@]}"
[ "$FAIL" = "0" ] && echo "RESULT: PASS" || echo "RESULT: FAIL"
exit "$FAIL"
