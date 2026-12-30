#!/usr/bin/env bash
# OURS: the first-run steps a fresh install needs before the chat is reachable, for the device journey.
#
# The journey installs the APK and expects the conversation to be one tap away. On a fresh install it is
# not: there is no session, so the app opens on sign-in, and the first sign-in on a new install is asked
# to make its own key. This does exactly the three things the offline proof does by hand, and nothing
# else - sign in, answer the mint prompt, and land on a screen with the chat's entry on it.
#
# Env: PH_CI_USER, PH_CI_PASS (required). W (scratch dir, default /tmp/shots).
set -uo pipefail
HERE=$(cd "$(dirname "$0")" && pwd)
W="${W:-/tmp/shots}"; mkdir -p "$W"
cp "$HERE/where.py" "$W/where.py" 2>/dev/null || true

[ -n "${PH_CI_USER:-}" ] && [ -n "${PH_CI_PASS:-}" ] || { echo "FAIL PH_CI_USER/PH_CI_PASS are not set"; exit 1; }

dump(){ adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml "$W/$1.xml" >/dev/null 2>&1; python3 "$W/where.py" "$W/$1.xml" texts > "$W/$1-texts.txt" 2>/dev/null; }
has(){ grep -qiF -- "$2" "$W/$1-texts.txt" 2>/dev/null; }
fx(){ python3 "$W/where.py" "$W/$1.xml" find "$2" 2>/dev/null; }
press(){ python3 "$W/where.py" "$W/$1.xml" press "$2" 2>/dev/null; }
tapf(){ local p xy; p=$(press "$1" "$2"); { [ -z "$p" ] || [ "$p" = "0 0" ]; } && p=$(fx "$1" "$2"); if [ -z "$p" ] || [ "$p" = "0 0" ]; then echo "MISS [$2] on $1"; return 1; fi; adb shell input tap $p; echo "TAP [$2] at $p"; sleep 2; }
start(){ adb shell am force-stop com.devicehealth.app; adb shell am start -n com.devicehealth.app/.NativeHealthActivity >/dev/null 2>&1; sleep 10; }

start
# the health page hides its door behind taps on the battery card; five of them open it
for i in 1 2 3 4 5; do adb shell input tap 500 400; sleep 1; done
sleep 6; dump setup-1 3

if has setup-1 "Username" || has setup-1 "Sign in"; then
  U=$(python3 "$W/where.py" "$W/setup-1.xml" class 'android.widget.EditText#0')
  P=$(python3 "$W/where.py" "$W/setup-1.xml" class 'android.widget.EditText#1')
  adb shell input tap $U; sleep 1; adb shell input text "$PH_CI_USER"; sleep 1
  adb shell input tap $P; sleep 1; adb shell input text "$PH_CI_PASS"; sleep 1
  adb shell input keyevent 66; sleep 8
  echo "signed in as $PH_CI_USER"
else
  echo "no sign-in screen: the install already has a session"
fi

# the mint prompt: a new install has no key of its own until it makes one
for i in 1 2 3 4; do
  dump setup-mint 2
  has setup-mint "This phone gets a new key" || break
  tapf setup-mint "MAKE A NEW KEY" || break
  sleep 8
done

# land somewhere the chat is reachable from, and say which screen that is
start
for i in 1 2 3 4 5; do adb shell input tap 500 400; sleep 1; done
sleep 12
dump setup-ready 4
echo "--- the screen the journey starts from:"; sed -n '1,8p' "$W/setup-ready-texts.txt"

# OURS (30/12): SAY SO WHEN THE SIGN-IN DID NOT TAKE.
#
# Every journey run tonight printed "setup ran" and then photographed the SIGN IN screen - the app was
# never signed in, so there was no conversation to open and the composer could not be found. A setup
# step that reports success while the app is still on the sign-in screen is the same disease as a gate
# that is green over zero classes: the run is not evidence, whatever it printed afterwards.
if has setup-ready "Sign in" || has setup-ready "Username" || has setup-ready "Create new account"; then
  echo "SETUP=FAILED (still on the sign-in screen after signing in as ${PH_CI_USER:-?})"
  echo "  the dump that says so: $W/setup-ready-texts.txt"
  exit 1
fi
echo "SETUP=OK (signed in, and the screen the journey starts from is not the sign-in screen)"
