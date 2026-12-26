#!/usr/bin/env bash
# Stage 0: does the identity survive a sign-out?
#
# The assertion, in the order that matters:
#   1. the peer screen's safety number - sixty digits derived from both identities - is the SAME
#      before the sign-out and after the sign-in. If the phone minted a new key, it changes.
#   2. the account still opens its chat afterwards (no "not ready", no session ended).
#
# HOW THE SCREENS ARE REACHED, AND WHY IT IS WRITTEN THIS WAY.
#
# NativePeerProfileActivity and NativeOwnerDashActivity are not exported: they are reached by a tap
# inside the app, so the gate starts them as root. That works ONLY while the app's process is alive
# and its session is unlocked. PhoneHealthApp.onActivityResumed puts the health page over any screen
# that is not its own when the app thinks it has come back from the background, so an injected
# screen started after a force-stop is covered by the home a moment later and the dump reads
# "Device care". That is what made the first x86_64 run report "the peer screen is not up": the
# app was force-stopped, the injected activity was started cold, and the home came up over it.
#
# So: enter the app the way a person does - five taps inside the 2.5 s window on the battery card,
# then the sign-in form or the PIN - and only then start the internal screen, on the live process,
# with no force-stop anywhere between the two. `to_chat` is the same loop ci/delivery.sh uses.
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
# Measured on the x86_64 build of 34e3d77c (run 51827228733): neither happens. SignalDatabase opens,
# the incoming observer runs, the sign-in form and the PIN keypad both render, and errors.log is
# empty. So: anything that touches native crypto must be gated on an x86_64 build, not on the arm64
# one that ships. Make one with the `abi: x86_64` input on build.yml (PH_ABI is also honoured by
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
# IS THE CONVERSATION ON SCREEN? The composer is the honest test, and its hint is NOT one string:
# this build's reads "Device Health message" with "Message composition" in the content description,
# older ones read "Type a message". The gate spent a whole run reporting "the chat did not open"
# while the dump held the peer name, "Name not verified", a message bubble, "Message read" and the
# composer - because it only ever looked for one of the three. All three now, plus the bubble.
chat_open() { # prefix
  has "$1" "Message composition" || has "$1" "Device Health message" ||
    has "$1" "Type a message" || has "$1" "Name not verified"
}
composer() { # prefix -> the composer's coordinates
  local p
  p=$(fx "$1" "Message composition"); [ "$p" = "0 0" ] && p=$(fx "$1" "Device Health message")
  [ "$p" = "0 0" ] && p=$(fx "$1" "Type a message")
  printf '%s' "$p"
}
fx() { python3 "$W/where.py" "$W/$1.xml" find "$2" 2>/dev/null; }
exact() { python3 "$W/where.py" "$W/$1.xml" "$2" 2>/dev/null; }
tapf() { local p; p=$(fx "$1" "$2"); if [ -z "$p" ] || [ "$p" = "0 0" ]; then echo "MISS [$2] on $1"; return 1; fi; adb -s "$3" shell input tap $p; echo "TAP [$2] at $p on $3"; sleep 2; return 0; }
tapx() { local p; p=$(exact "$1" "$2"); if [ -z "$p" ] || [ "$p" = "0 0" ]; then echo "MISS exact [$2] on $1"; return 1; fi; adb -s "$3" shell input tap $p; echo "TAP exact [$2] at $p on $3"; sleep 2; return 0; }
clear_dialog() { # serial, prefix
  local s=$1 p=$2
  has "$p" "isn't responding" || has "$p" "keeps stopping" || return 0
  echo "a system dialog is over the app on $s"
  if ! tapf "$p" "Wait" "$s"; then
    if ! tapf "$p" "Close app" "$s"; then tapf "$p" "OK" "$s" || true; fi
  fi
  sleep 2
}
wait_for() { local s=$1 p=$2 n=$3 t=${4:-60} i=0; while [ "$i" -lt "$t" ]; do dump "$s" "$p"; has "$p" "$n" && return 0; clear_dialog "$s" "$p"; sleep 3; i=$((i+3)); done; return 1; }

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

# ---------------------------------------------------------------------------------------------------
# THE PIN. The app's chat lock is an ACCOUNT pin, checked on the server (POST /api/pin/verify), and it
# is not the password. Every run tonight reached this screen and stopped on it: four taps of 1234, a
# confirm, and the lock still up - because the CI account already HAS a pin and 1234 is not it.
#
# The gate clears it first, over HTTP with the account's own credentials, so the digits the keypad
# types are the digits the account will hold. POST /api/pin/clear {password} with the session token
# sets pin_hash NULL (src/api.js:2668); /api/pin/verify then answers {ok:true, hasPin:false} and the
# app's first entry becomes the pin. Reversible: the same account can set one again with
# POST /api/pin/set. Said plainly because it changes shared CI state: the two CI accounts run with
# their pin cleared while this gate is driving them.
BASE="${PH_BASE:-https://phone-health-preview.studentmailmail28.workers.dev}"

pin_clear() { # username, password
  local tok
  export U="$1" P="$2"
  tok=$(jq -n '{username: env.U, password: env.P}' \
        | curl -fsS -X POST "$BASE/api/login" -H 'content-type: application/json' --data @- 2>/dev/null \
        | jq -r '.token // empty')
  if [ -z "$tok" ]; then echo "pin_clear: could not sign in as $U - the pin was not cleared"; return 1; fi
  jq -n '{password: env.P}' \
    | curl -fsS -X POST "$BASE/api/pin/clear" -H "Authorization: Bearer $tok" -H 'content-type: application/json' --data @- 2>/dev/null \
    | jq -c . 2>/dev/null || { echo "pin_clear: the call failed for $U"; return 1; }
}

# THIS PHONE'S OWN PUBLIC HALF, read the way the other phone reads it: sign in as the PEER over HTTP and
# ask GET /api/keys, which answers the peer's key - this account's published point. That is the value
# #13 is about, and it is NOT the same thing as the safety number on the profile screen:
# NativePeerProfileActivity.deriveSafetyNumber is SHA-256(peerId + ":" + username), so identical sixty
# digits only prove the link still names the same peer. This proves the key itself did not change.
BASE="${PH_BASE:-https://phone-health-preview.studentmailmail28.workers.dev}"

published_key() { # peer_username, peer_password
  local tok
  export U="$1" P="$2"
  tok=$(jq -n '{username: env.U, password: env.P}' \
        | curl -fsS -X POST "$BASE/api/login" -H 'content-type: application/json' --data @- 2>/dev/null \
        | jq -r '.token // empty')
  [ -z "$tok" ] && { echo ""; return 0; }
  curl -fsS "$BASE/api/keys" -H "Authorization: Bearer $tok" 2>/dev/null | jq -r '.pub // empty'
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

# The door: five taps on the battery card, then whatever the app answered with.
# Answers 0 when one of the app's own screens is up (sign-in, PIN, chat, or a notice that names why).
door() { # serial, prefix
  local s=$1 p=$2 attempt i pct
  for attempt in 1 2 3 4; do
    sh "$s" am force-stop com.devicehealth.app
    sleep 2
    sh "$s" am start -n com.devicehealth.app/.NativeHealthActivity >/dev/null 2>&1
    if ! wait_for "$s" "$p-home" "Device care" 60; then
      echo "the health screen did not come up on $s (attempt $attempt)"
      continue
    fi
    clear_dialog "$s" "$p-home"
    dump "$s" "$p-home"
    pct=$(fx "$p-home" "Charging")
    if [ -z "$pct" ] || [ "$pct" = "0 0" ]; then pct=$(fx "$p-home" "Overall status"); fi
    if [ -z "$pct" ] || [ "$pct" = "0 0" ]; then pct="500 420"; fi
    echo "battery card at $pct on $s"
    # the app counts five taps where each is inside 2.5s of the one before it
    for i in 1 2 3 4 5; do
      adb -s "$s" shell input tap $pct
      sleep 0.4
    done
    for i in $(seq 1 12); do
      dump "$s" "$p-door"
      if has "$p-door" "Sign in" || has "$p-door" "PIN" || chat_open "$p-door" ||
        has "$p-door" "not ready" || has "$p-door" "linked yet" || has "$p-door" "Session ended" ||
        has "$p-door" "Waiting for the other phone" || has "$p-door" "This account needs its password" ||
        has "$p-door" "Cannot reach the server"; then
        echo "the door on $s answered with:"
        head -14 "$W/$p-door-texts.txt"
        return 0
      fi
      clear_dialog "$s" "$p-door"
      sleep 2
    done
    echo "the door did not open on $s (attempt $attempt)"
  done
  return 1
}

# answer whatever the door asked, until the chat itself is up
# THE SCREEN'S OWN ANSWER, in one line. When the app will not open the chat it says why on the
# screen ("The chat is closed - the link ... was revoked", "Waiting for the other phone", "Session
# ended"). That sentence is the finding; a door gesture replayed on a device that is already past the
# door only buries it. Empty when the screen says none of these.
refusal() { # prefix
  grep -m1 -iE 'the chat is closed|revoked|not ready|Session ended|linked yet|Waiting for the other phone|needs its password|Cannot reach the server' "$W/$1-texts.txt" 2>/dev/null | tr -s ' '
}

to_chat() { # serial, user, pass, prefix
  local s=$1 u=$2 pw=$3 p=$4 attempt U P k c line
  for attempt in 1 2 3; do
    dump "$s" "$p-state"
    if chat_open "$p-state"; then echo "chat is open on $s"; return 0; fi
    # the app may already be sitting on the screen that says why it will not open the chat. Report
    # that once and stop: it is the finding, and a door gesture cannot apply from inside.
    line=$(refusal "$p-state")
    if [ -n "$line" ]; then
      echo "===== $s is not showing the chat; the screen reads: $line ====="
      cat "$W/$p-state-texts.txt" 2>/dev/null; shot "$s" "$p-refused"
      fail "$s: the chat is not open - $line"
      return 1
    fi

    if ! door "$s" "$p"; then
      dump "$s" "$p-nodoor"
      line=$(refusal "$p-nodoor")
      echo "===== the door did not come up on $s; the screen reads ====="
      head -14 "$W/$p-nodoor-texts.txt" 2>/dev/null; shot "$s" "$p-nodoor"
      fail "$s: no door - the screen reads: ${line:-$(head -1 "$W/$p-nodoor-texts.txt" 2>/dev/null | tr -s ' ')}"
      return 1
    fi

    if has "$p-door" "Sign in"; then
      dump "$s" "$p-door"
      U=$(python3 "$W/where.py" "$W/$p-door.xml" class 'android.widget.EditText#0')
      P=$(python3 "$W/where.py" "$W/$p-door.xml" class 'android.widget.EditText#1')
      echo "sign-in form on $s: user=$U pass=$P"
      if [ "$U" = "0 0" ] || [ "$P" = "0 0" ]; then fail "sign-in form on $s has no fields"; return 1; fi
      adb -s "$s" shell input tap $U; sleep 1; sh "$s" input text "$u"; sleep 1
      adb -s "$s" shell input tap $P; sleep 1; sh "$s" input text "$pw"; sleep 1
      sh "$s" input keyevent 66
      sleep 8
    fi

    # the PIN, once for the lock and twice when it is being chosen
    for k in 1 2 3; do
      dump "$s" "$p-pin"
      if has "$p-pin" "PIN"; then
        echo "PIN screen on $s (round $k)"
        for c in "251 750" "539 750" "828 750" "251 982"; do
          adb -s "$s" shell input tap $c
          sleep 1
        done
        adb -s "$s" shell input keyevent 66
        sleep 4
        dump "$s" "$p-pin"
        if has "$p-pin" "PIN"; then adb -s "$s" shell input tap 826 1377; sleep 4; fi
      else
        break
      fi
    done

    sleep 3
    dump "$s" "$p-state"
    if chat_open "$p-state"; then echo "chat is open on $s"; return 0; fi

    if has "$p-state" "not ready" || has "$p-state" "Session ended" || has "$p-state" "linked yet" ||
      has "$p-state" "Waiting for the other phone" || has "$p-state" "needs its password" ||
      has "$p-state" "Cannot reach the server"; then
      echo "===== the app answered instead of opening the chat on $s ====="
      cat "$W/$p-state-texts.txt"
      shot "$s" "$p-refused"
      fail "$s: the chat did not open - $(grep -m1 -E 'not ready|Session ended|linked yet|Waiting|password|Cannot reach' "$W/$p-state-texts.txt" | tr -s ' ')"
      return 1
    fi
    echo "the chat did not open on $s (attempt $attempt), retrying the door"
  done
  fail "$s: the chat never opened"
  return 1
}

# An internal screen, started on the LIVE process. No force-stop: the app covers an injected screen
# with the health page when it thinks it came back from the background, and a cold process looks
# exactly like that. Answers 0 when the screen named in $3 is up.
open_screen() { # serial, activity, marker text, prefix
  local s=$1 act=$2 marker=$3 p=$4 i
  for i in 1 2 3; do
    sh "$s" am start -n "com.devicehealth.app/.$act" >/dev/null 2>&1
    sleep 5
    dump "$s" "$p"
    clear_dialog "$s" "$p"
    if has "$p" "$marker"; then echo "$act is up on $s"; return 0; fi
    echo "$act is not up on $s (try $i); the screen reads:"
    head -8 "$W/$p-texts.txt"
    # the app put the home over it: go back through the door and try once more on a warm process
    sh "$s" am start -n com.devicehealth.app/.NativeHealthActivity >/dev/null 2>&1
    sleep 3
  done
  return 1
}

echo "##### prepare"
prep $A; prep $B

echo "##### clear the account pins so the keypad's digits are the account's"
if [ -n "${PH_CI_USER:-}" ]; then pin_clear "$PH_CI_USER" "$PH_CI_PASS" || fail "the pin was not cleared for the first account"; fi
if [ -n "${PH_CI_USER_2:-}" ]; then pin_clear "$PH_CI_USER_2" "$PH_CI_PASS_2" || fail "the pin was not cleared for the second account"; fi

echo "##### the peer has to exist and be signed in first (B)"
to_chat $B "$PH_CI_USER_2" "$PH_CI_PASS_2" b || fail "B did not reach its chat"

echo "##### A: sign in, open the peer screen, read the safety number"
to_chat $A "$PH_CI_USER" "$PH_CI_PASS" a || fail "A did not reach its chat"
BEFORE=""
KEY_BEFORE=$(published_key "$PH_CI_USER_2" "$PH_CI_PASS_2")
say "this phone's published key before sign-out: ${KEY_BEFORE:-<could not read it>}"
if open_screen $A NativePeerProfileActivity "Safety number" a-peer1; then
  shot $A a-peer-before
  BEFORE=$(safety $A a-peer1)
  say "safety number before sign-out: ${BEFORE:-<none found>}"
else
  fail "the peer screen did not open before the sign-out"
fi

echo "##### A: sign out (exact text, dialog asserted first)"
if open_screen $A NativeOwnerDashActivity "Sign out" a-dash; then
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
else
  fail "the account screen did not show Sign out - nothing was tapped"
fi

echo "##### A: sign in again"
to_chat $A "$PH_CI_USER" "$PH_CI_PASS" a2 || fail "A did not reach its chat again"

echo "##### A: the safety number after"
AFTER=""
KEY_AFTER=$(published_key "$PH_CI_USER_2" "$PH_CI_PASS_2")
say "this phone's published key after sign-in: ${KEY_AFTER:-<could not read it>}"
if open_screen $A NativePeerProfileActivity "Safety number" a-peer2; then
  shot $A a-peer-after
  AFTER=$(safety $A a-peer2)
  say "safety number after sign-in: ${AFTER:-<none found>}"
else
  fail "the peer screen did not open after the sign-in"
fi

# THE KEY IS THE ASSERTION. The sixty digits are corroboration; they cannot see this phone's key at
# all, and a stage 0 that passed on them alone could not fail for the right reason.
if [ -z "$KEY_BEFORE" ] || [ -z "$KEY_AFTER" ]; then
  fail "stage 0 NOT PROVEN: could not read this phone's published key on one side of the sign-out"
elif [ "$KEY_BEFORE" != "$KEY_AFTER" ]; then
  fail "stage 0 FAILED: the published key changed across the sign-out (${KEY_BEFORE:0:12}... -> ${KEY_AFTER:0:12}...)"
elif [ -n "$BEFORE" ] && [ "$BEFORE" = "$AFTER" ]; then
  say "PASS stage 0: the identity survived the sign-out - the published key is identical (${KEY_BEFORE:0:12}...) and the sixty digits match"
elif [ -n "$BEFORE" ] && [ -n "$AFTER" ]; then
  fail "stage 0 FAILED: the published key survived but the safety number changed - the link names a different peer"
else
  fail "stage 0 NOT PROVEN: the key survived but the safety number could not be read on both sides"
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
