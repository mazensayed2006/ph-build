#!/usr/bin/env bash
# Runs on the emulator. One file, because the emulator action runs each line in its own shell.
# No screen but the health screen is exported, so everything is reached by touch:
#   the five taps on the battery card -> the sign-in screen -> the chat
set -uo pipefail

HERE=$(cd "$(dirname "$0")" && pwd)
cp "$HERE/where.py" /tmp/shots/where.py
APK=$(ls /tmp/shots/*.apk | head -1)
echo "apk: $APK"; sha256sum "$APK"
adb wait-for-device
adb shell settings put global window_animation_scale 0.0 || true
adb install -r -g "$APK"
adb shell pm list packages | grep devicehealth || true

shot() { adb shell screencap -p "/sdcard/$1.png" >/dev/null 2>&1 || true; adb pull "/sdcard/$1.png" "/tmp/shots/$1.png" >/dev/null 2>&1 || true; adb shell rm -f "/sdcard/$1.png" >/dev/null 2>&1 || true; }
dump() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || true; adb pull /sdcard/ui.xml "/tmp/shots/$1.xml" >/dev/null 2>&1 || true; }
focus() { adb shell dumpsys window | grep -E 'mCurrentFocus' > "/tmp/shots/$1-focus.txt" || true; }
texts() { python3 /tmp/shots/where.py "$1" texts; }
where() { python3 /tmp/shots/where.py "$@"; }
start() { adb shell am force-stop com.devicehealth.app; adb shell am start -n com.devicehealth.app/.NativeHealthActivity; sleep 9; }
tapw() { # tap the centre of "$1" (an "x y" pair), or nothing when there is none
  if [ -n "${1:-}" ] && [ "$1" != "0" ]; then adb shell input tap $1 || true; else echo "no target"; fi
}

echo "=== 1 launch"; start; shot 01-launch; dump 01-launch; focus 01

echo "=== 2 settings"; adb shell input tap 981 235; sleep 5; shot 02-settings; dump 02-settings; focus 02

echo "=== 3 the five taps"; start
for i in 1 2 3 4 5; do adb shell input tap 500 400; done
sleep 7; shot 03-signin; dump 03-signin; focus 03
texts /tmp/shots/03-signin.xml | head -20

echo "=== 4 fill the form"
U=$(where /tmp/shots/03-signin.xml class 'android.widget.EditText#0')
P=$(where /tmp/shots/03-signin.xml class 'android.widget.EditText#1')
echo "user at $U pass at $P"
tapw "$U"; sleep 1; adb shell input text "${PH_CI_USER}"; sleep 1
tapw "$P"; sleep 1; adb shell input text "${PH_CI_PASS}"; sleep 1
sleep 1
adb shell input keyevent 66 || true   # ENTER on the password field: the form's own submit action
sleep 6; shot 04-form-filled; dump 04-form-filled; focus 04
adb shell input keyevent 4 || true    # BACK closes the keyboard, which otherwise eats the tap
sleep 2; shot 04b-keyboard-closed; dump 04b-keyboard-closed

echo "=== 5 sign in"
B=$(where /tmp/shots/04b-keyboard-closed.xml text 'Sign in')
echo "button at $B"
tapw "$B"; sleep 3; tapw "$B"
sleep 15; shot 05-after-signin; dump 05-after-signin; focus 05
if grep -q 'NativeLoginActivity' /tmp/shots/05-focus.txt; then
  echo "still on the form: one more tap"
  sleep 5; tapw "$B"; sleep 15; shot 05b-after-signin; dump 05b-after-signin; focus 05b
fi
texts /tmp/shots/05-after-signin.xml | head -25

echo "=== 6 give it a moment, then look again"
sleep 12; shot 06-chat; dump 06-chat; focus 06
texts /tmp/shots/06-chat.xml | head -30

echo "=== 7 the account path: 3s press on the battery percentage"
start; shot 07-relaunch
adb shell input swipe 345 437 345 437 3200
sleep 1; adb shell input swipe 540 2100 540 800 400
sleep 2; shot 08-scrolled; dump 08-scrolled
texts /tmp/shots/08-scrolled.xml | tail -12

adb logcat -d -t 800 > /tmp/shots/logcat.txt || true
ls -l /tmp/shots
