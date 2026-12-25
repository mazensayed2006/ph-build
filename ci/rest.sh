#!/usr/bin/env bash
# The captures the guide is still missing, on one emulator, against a real signed-in account:
#   guide-01  the chat itself
#   guide-05-words  the 24 words behind "My recovery code"
#   guide-08  Remove the device (captured, NEVER pressed)
#   guide-09  Invite
#
# The account screen is the door for #5, #8 and #9 (NativeOwnerDashActivity, not exported, so it is
# started as root). The chat is the five taps on the battery card, the same door a person uses.
#
# A screen that says why it cannot go further is recorded and the run carries on to the next capture
# instead of stopping there: the last attempt ended at "Linked, but the other phone key has not
# arrived yet" and lost #8 and #9 with it.
set -uo pipefail
W=/tmp/shots
mkdir -p "$W"
HERE=$(cd "$(dirname "$0")" && pwd)
cp "$HERE/where.py" "$W/where.py" 2>/dev/null || true
APK=$(ls "$W"/*.apk 2>/dev/null | head -1); echo "apk: $APK"
adb wait-for-device

FAIL=0
declare -a REPORT
say() { echo "$*"; REPORT+=("$*"); }
fail() { echo "FAIL: $*"; REPORT+=("FAIL: $*"); FAIL=1; }

echo "--- root"; adb root >/dev/null 2>&1; sleep 5; adb wait-for-device; sleep 4; adb shell id
adb shell settings put global window_animation_scale 0.0 || true
adb shell settings put global transition_animation_scale 0.0 || true
adb shell settings put global animator_duration_scale 0.0 || true
adb shell settings put global hide_error_dialogs 1 || true
adb shell svc power stayon true || true
adb shell input keyevent 224 || true
adb shell wm dismiss-keyguard || true
adb install -r -g "$APK"

shot() { adb shell screencap -p "/sdcard/$1.png" >/dev/null 2>&1; adb pull "/sdcard/$1.png" "$W/$1.png" >/dev/null 2>&1; adb shell rm -f "/sdcard/$1.png" >/dev/null 2>&1; }
dump() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml "$W/$1.xml" >/dev/null 2>&1; python3 "$W/where.py" "$W/$1.xml" texts > "$W/$1-texts.txt" 2>/dev/null; }
has() { grep -qiF -- "$2" "$W/$1-texts.txt" 2>/dev/null; }
fx() { python3 "$W/where.py" "$W/$1.xml" find "$2" 2>/dev/null; }
tapf() { local p; p=$(fx "$1" "$2"); if [ -z "$p" ] || [ "$p" = "0 0" ]; then echo "MISS [$2] on $1"; return 1; fi; adb shell input tap $p; echo "TAP [$2] at $p"; sleep 2; return 0; }
clear_dialog() {
  local p=$1 k
  for k in 1 2 3; do
    dump "$p"
    if has "$p" "isn't responding" || has "$p" "not responding" || has "$p" "keeps stopping" || has "$p" "has stopped"; then
      echo "system dialog: $(grep -i -m1 -E 'responding|stopping|stopped' "$W/$p-texts.txt")"
      tapf "$p" "Wait" || tapf "$p" "Close app" || true
      sleep 2
    else return 0; fi
  done
}
waitfor() { local n=$1 needle=$2 tries=${3:-15} i; for i in $(seq 1 "$tries"); do dump "$n"; has "$n" "$needle" && return 0; clear_dialog "$n"; sleep 2; done; return 1; }
step() { local n=$1 d=${2:-3}; sleep "$d"; dump "$n"; clear_dialog "$n"; shot "$n"; echo "===== $n"; sed -n '1,26p' "$W/$n-texts.txt"; }
pin() { local c; for c in "251 750" "539 750" "828 750" "251 982"; do adb shell input tap $c; sleep 2; done; adb shell input keyevent 66; sleep 6; }
applog() { adb shell 'cat /data/data/com.devicehealth.app/files/errors.log' > "$W/errors.log" 2>/dev/null || true; adb shell logcat -d -b crash > "$W/crash.txt" 2>/dev/null || true; echo "--- errors.log (last 30) ---"; tail -30 "$W/errors.log" 2>/dev/null; }

signin() { # user, pass
  local u=$1 pw=$2 round k U P
  adb shell am force-stop com.devicehealth.app
  adb shell am start -n com.devicehealth.app/.NativeHealthActivity >/dev/null 2>&1
  if ! waitfor s0 "Device care" 20; then echo "dashboard never appeared"; shot s0; fi
  clear_dialog s0
  for round in 1 2 3; do
    for i in 1 2 3 4 5; do adb shell input tap 500 400; sleep 1; done
    if waitfor s0 "Sign in" 10; then echo "sign-in form up (round $round)"; break; fi
    echo "no sign-in form after the taps (round $round)"
    adb shell am start -n com.devicehealth.app/.NativeHealthActivity >/dev/null 2>&1; sleep 6
  done
  dump s0
  U=$(python3 "$W/where.py" "$W/s0.xml" class 'android.widget.EditText#0')
  P=$(python3 "$W/where.py" "$W/s0.xml" class 'android.widget.EditText#1')
  echo "user=$U pass=$P"
  if [ "$U" = "0 0" ] || [ "$P" = "0 0" ]; then fail "no sign-in form"; applog; return 1; fi
  adb shell input tap $U; sleep 1; adb shell input text "$u"; sleep 1
  adb shell input tap $P; sleep 1; adb shell input text "$pw"; sleep 1
  adb shell input keyevent 66; sleep 10
  for k in 1 2 3; do
    dump s1
    if has s1 "PIN"; then echo "PIN round $k"; pin; else break; fi
  done
  step s2 2
  return 0
}

echo "##### the other phone's key, first"
# The 24 words, and every sealed body, need the PEER's published key, and nothing publishes it until
# that account opens the app once: this is why the last capture run stopped at "the other phone key
# has not arrived yet". Sign in as the second account, let it publish, then clear this install and
# sign in as the account the captures are about.
if [ -n "${PH_CI_USER_2:-}" ]; then
  signin "$PH_CI_USER_2" "$PH_CI_PASS_2" && say "signed in as the second account so it publishes its key"
  sleep 20
  dump s2b
  adb shell am force-stop com.devicehealth.app
  adb shell pm clear com.devicehealth.app
  sleep 3
else
  echo "no PH_CI_USER_2 in the environment: the peer key may not be published"
fi

echo "##### sign in as the capture account"
signin "$PH_CI_USER" "$PH_CI_PASS" && say "signed in as the CI account"

echo "##### #1 the chat, through the five taps"
CHAT_OK=0
for attempt in 1 2 3; do
  waitfor s3 "Device care" 15
  clear_dialog s3
  for i in 1 2 3 4 5; do adb shell input tap 500 400; sleep 1; done
  sleep 6
  dump s4
  if has s4 "Type a message"; then CHAT_OK=1; break; fi
  if has s4 "PIN"; then pin; sleep 6; dump s4; has s4 "Type a message" && { CHAT_OK=1; break; }; fi
  if has s4 "not ready" || has s4 "Session ended" || has s4 "linked yet" || has s4 "Waiting for the other phone" || has s4 "Cannot reach the server" || has s4 "needs its password"; then
    echo "the app answered instead of opening the chat:"; sed -n '1,20p' "$W/s4-texts.txt"
    break
  fi
done
if [ "$CHAT_OK" = "1" ]; then
  shot guide-01
  say "captured #1 the chat"
else
  shot guide-01-blocked
  fail "#1 the chat did not open"
  applog
fi

echo "##### the account screen"
adb shell am start -n com.devicehealth.app/.NativeOwnerDashActivity >/dev/null 2>&1; sleep 8
step a01 1
if ! has a01 "Recovery"; then
  adb shell am start -n com.devicehealth.app/.NativeOwnerDashActivity >/dev/null 2>&1; sleep 8
  step a01 1
fi
has a01 "Recovery" && say "the account screen is up" || fail "the account screen did not open"

echo "##### #5 the 24 words behind the PIN"
if tapf a01 "My recovery code"; then
  step a02 4
  E=$(python3 "$W/where.py" "$W/a02.xml" class 'android.widget.EditText#0'); echo "pin field=$E"
  if [ "$E" != "0 0" ]; then adb shell input tap $E; sleep 1; adb shell input text "1234"; sleep 1; fi
  tapf a02 "CONFIRM" || true
  sleep 6
  step a03 1
  if ! has a03 "words"; then
    # a dialog in the way: the PIN pad, or the peer key that has not arrived
    if has a03 "PIN"; then pin; sleep 3; tapf a03 "CONFIRM" || true; sleep 6; step a03 1; fi
  fi
  if has a03 "words"; then
    shot guide-05-words
    say "captured #5 the 24 words"
  else
    shot guide-05-blocked
    fail "#5 the words were not reachable - $(grep -i -m1 -E 'key has not arrived|not arrived|words|Linked' "$W/a03-texts.txt" | tr -s ' ')"
    adb shell input keyevent 4; sleep 2
  fi
fi

echo "##### #8 and #9 further down the same screen"
adb shell am start -n com.devicehealth.app/.NativeOwnerDashActivity >/dev/null 2>&1; sleep 6
dump a04
for k in 1 2 3 4 5 6 7 8; do
  if has a04 "Remove the device" || has a04 "Invite"; then break; fi
  adb shell input swipe 540 1900 540 900 500; sleep 2; dump a04
done
if has a04 "Remove the device"; then
  step a05 1
  if has a05 "Remove the device"; then shot guide-08; say "captured #8 Remove the device"; else fail "#8 scrolled out of view"; fi
else
  fail "#8 Remove the device was not on the screen"
fi
# NEVER tap Remove the device - capture it, nothing else
if has a04 "Invite"; then
  if tapf a04 "Invite"; then step a06 6; shot guide-09; say "captured #9 Invite"; else fail "#9 Invite did not open"; fi
else
  fail "#9 Invite was not on the screen"
fi

applog
echo
echo "================ captures ================"
printf '%s\n' "${REPORT[@]}"
ls -l "$W"/*.png 2>/dev/null | awk '{print $5, $9}'
[ "$FAIL" = "0" ] && echo "RESULT: PASS" || echo "RESULT: FAIL"
exit "$FAIL"
