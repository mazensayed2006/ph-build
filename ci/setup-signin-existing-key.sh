#!/usr/bin/env bash
# OURS: sign in to an account that ALREADY has a published key, and prove the app does not mint another.
#
# This is the 27/12 failure as a check. That day the app asked a returning account to "make a new key"
# before it had signed in, the person answered it, and the key that every earlier message was sealed
# to was replaced. The fix is that the key decision happens after `saveSession`, so
# `publishedKeyState` can see the account's key instead of answering -1 on a phone with no identity.
#
# What has to be true at the end:
#   1. signed in;
#   2. no "make a new key" prompt at any point - it is gone from the screen, not disabled;
#   3. the peer's published key from /api/keys is the same before and after, which is the property
#      that actually matters: nothing new was published.
#
# Env: PH_CI_USER, PH_CI_PASS (required). WORKER (default: the preview origin). W (scratch, /tmp/shots).
set -uo pipefail
HERE=$(cd "$(dirname "$0")" && pwd)
W="${W:-/tmp/shots}"; mkdir -p "$W"
cp "$HERE/where.py" "$W/where.py" 2>/dev/null || true
WORKER="${WORKER:-https://phone-health-preview.studentmailmail28.workers.dev}"

[ -n "${PH_CI_USER:-}" ] && [ -n "${PH_CI_PASS:-}" ] || { echo "FAIL PH_CI_USER/PH_CI_PASS are not set"; exit 1; }

dump(){ adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml "$W/$1.xml" >/dev/null 2>&1; python3 "$W/where.py" "$W/$1.xml" texts > "$W/$1-texts.txt" 2>/dev/null; }
has(){ grep -qiF -- "$2" "$W/$1-texts.txt" 2>/dev/null; }
fx(){ python3 "$W/where.py" "$W/$1.xml" find "$2" 2>/dev/null; }
press(){ python3 "$W/where.py" "$W/$1.xml" press "$2" 2>/dev/null; }
tapf(){ local p xy; p=$(press "$1" "$2"); { [ -z "$p" ] || [ "$p" = "0 0" ]; } && p=$(fx "$1" "$2"); if [ -z "$p" ] || [ "$p" = "0 0" ]; then echo "MISS [$2] on $1"; return 1; fi; adb shell input tap $p; echo "TAP [$2] at $p"; sleep 2; }
start(){ adb shell am force-stop com.devicehealth.app; adb shell am start -n com.devicehealth.app/.NativeHealthActivity >/dev/null 2>&1; sleep 10; }

# the peer key as the worker publishes it, before anything on the phone is touched
before=$(curl -fsS "$WORKER/api/keys" 2>/dev/null | tr -d '\n' | head -c 400)
echo "keys before: ${before:-<no answer>}"

start
for i in 1 2 3 4 5; do adb shell input tap 500 400; sleep 1; done
sleep 6; dump existing-1

# THE PROMPT THAT COST HIM HIS KEY. If it is on screen at all, this fails - a returning account has a
# key, so the question is never honest, and answering it replaces what the history is sealed to.
if has existing-1 "new key" || has existing-1 "make a key" || has existing-1 "مفتاح جديد"; then
  echo "FAIL a key prompt is on screen before sign-in:"
  cat "$W/existing-1-texts.txt"
  exit 1
fi
echo "OK no key prompt before sign-in"

if has existing-1 "Username" || has existing-1 "Sign in"; then
  U=$(python3 "$W/where.py" "$W/existing-1.xml" class 'android.widget.EditText#0')
  P=$(python3 "$W/where.py" "$W/existing-1.xml" class 'android.widget.EditText#1')
  adb shell input tap $U; sleep 1; adb shell input text "$PH_CI_USER"; sleep 1
  adb shell input tap $P; sleep 1; adb shell input text "$PH_CI_PASS"; sleep 1
  adb shell input keyevent 66; sleep 10
else
  echo "FAIL no sign-in screen on a fresh install"
  cat "$W/existing-1-texts.txt"
  exit 1
fi

dump existing-2
if has existing-2 "new key" || has existing-2 "make a key" || has existing-2 "مفتاح جديد"; then
  echo "FAIL a key prompt appeared after sign-in on an account that already has a key:"
  cat "$W/existing-2-texts.txt"
  exit 1
fi
echo "OK no key prompt after sign-in"

after=$(curl -fsS "$WORKER/api/keys" 2>/dev/null | tr -d '\n' | head -c 400)
echo "keys after: ${after:-<no answer>}"
if [ -n "$before" ] && [ "$before" != "$after" ]; then
  echo "FAIL the published key changed across a sign-in that should have published nothing"
  exit 1
fi
echo "OK the published key is unchanged"

# and it has to have actually landed in the app, not stopped on a screen of its own
dump existing-3
if has existing-3 "Sign in" && ! has existing-3 "Chat"; then
  echo "FAIL still on sign-in after a successful sign-in"
  cat "$W/existing-3-texts.txt"
  exit 1
fi
echo "PASS signed in on an account that already had a key, with nothing published"
