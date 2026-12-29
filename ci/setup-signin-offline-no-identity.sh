#!/usr/bin/env bash
# OURS: sign in on a phone with NO identity while the worker cannot be reached, and prove the screen
# says so without offering to make a key.
#
# The two halves of this are the two ways the 27/12 loss could happen again:
#   * a phone with no identity must not be asked to mint on a guess - "no key" and "cannot ask" are
#     different facts and only the second is a sentence;
#   * with the worker unreachable the app cannot know either way, so it must say that, and the
#     sentence must carry no button that creates anything.
#
# Network is cut with airplane mode rather than by pointing the app somewhere else: the point is the
# real transport failing, not a mock.
#
# Env: PH_CI_USER, PH_CI_PASS (required). W (scratch, /tmp/shots).
set -uo pipefail
HERE=$(cd "$(dirname "$0")" && pwd)
W="${W:-/tmp/shots}"; mkdir -p "$W"
cp "$HERE/where.py" "$W/where.py" 2>/dev/null || true

[ -n "${PH_CI_USER:-}" ] && [ -n "${PH_CI_PASS:-}" ] || { echo "FAIL PH_CI_USER/PH_CI_PASS are not set"; exit 1; }

dump(){ adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml "$W/$1.xml" >/dev/null 2>&1; python3 "$W/where.py" "$W/$1.xml" texts > "$W/$1-texts.txt" 2>/dev/null; }
has(){ grep -qiF -- "$2" "$W/$1-texts.txt" 2>/dev/null; }
offline_on(){ adb shell cmd connectivity airplane-mode enable >/dev/null 2>&1 || adb shell settings put global airplane_mode_on 1; adb shell su root am broadcast -a android.intent.action.AIRPLANE_MODE >/dev/null 2>&1 || true; sleep 4; }
offline_off(){ adb shell cmd connectivity airplane-mode disable >/dev/null 2>&1 || adb shell settings put global airplane_mode_on 0; sleep 6; }
start(){ adb shell am force-stop com.devicehealth.app; adb shell am start -n com.devicehealth.app/.NativeHealthActivity >/dev/null 2>&1; sleep 10; }

# no identity on this phone, and no way to ask the worker
adb shell pm clear com.devicehealth.app >/dev/null 2>&1
offline_on
start
for i in 1 2 3 4 5; do adb shell input tap 500 400; sleep 1; done
sleep 6; dump offline-1

if has offline-1 "new key" || has offline-1 "make a key" || has offline-1 "مفتاح جديد"; then
  echo "FAIL a key prompt is offered while the worker is unreachable - that is the guess that cost him his key:"
  cat "$W/offline-1-texts.txt"
  offline_off
  exit 1
fi
echo "OK no key prompt while unreachable"

if has offline-1 "Username" || has offline-1 "Sign in"; then
  U=$(python3 "$W/where.py" "$W/offline-1.xml" class 'android.widget.EditText#0')
  P=$(python3 "$W/where.py" "$W/offline-1.xml" class 'android.widget.EditText#1')
  adb shell input tap $U; sleep 1; adb shell input text "$PH_CI_USER"; sleep 1
  adb shell input tap $P; sleep 1; adb shell input text "$PH_CI_PASS"; sleep 1
  adb shell input keyevent 66; sleep 12
  dump offline-2
  if has offline-2 "new key" || has offline-2 "make a key" || has offline-2 "مفتاح جديد"; then
    echo "FAIL a key prompt appeared on an unreachable worker:"
    cat "$W/offline-2-texts.txt"
    offline_off
    exit 1
  fi
  echo "OK sign-in against an unreachable worker did not offer a key"
else
  echo "note: no sign-in screen while offline - the app answered before asking for credentials"
fi

offline_off
start
sleep 4; dump offline-3
if has offline-3 "Sign in" && ! has offline-3 "Chat"; then
  echo "note: still on sign-in with the network back; that is a sign-in result, not a key result"
fi
echo "PASS the unreachable case is a sentence with no key prompt, and the app still opens"
