#!/usr/bin/env bash
# Runs on the emulator. One file, because the emulator action runs each line in its own shell.
# No screen but the health screen is exported, so everything is reached by touch:
#   five taps on the battery card -> the sign-in screen -> (ENTER submits) -> choose a PIN -> the chat
set -uo pipefail

HERE=$(cd "$(dirname "$0")" && pwd)
cp "$HERE/where.py" /tmp/shots/where.py
APK=$(ls /tmp/shots/*.apk | head -1)
echo "apk: $APK"; sha256sum "$APK"
adb wait-for-device
adb shell settings put global window_animation_scale 0.0 || true
adb install -r -g "$APK"

shot() { adb shell screencap -p "/sdcard/$1.png" >/dev/null 2>&1 || true; adb pull "/sdcard/$1.png" "/tmp/shots/$1.png" >/dev/null 2>&1 || true; adb shell rm -f "/sdcard/$1.png" >/dev/null 2>&1 || true; }
dump() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || true; adb pull /sdcard/ui.xml "/tmp/shots/$1.xml" >/dev/null 2>&1 || true; }
focus() { adb shell dumpsys window | grep -E 'mCurrentFocus' > "/tmp/shots/$1-focus.txt" || true; }
texts() { python3 /tmp/shots/where.py "$1" texts; }
where() { python3 /tmp/shots/where.py "$@"; }
start() { adb shell am force-stop com.devicehealth.app; adb shell am start -n com.devicehealth.app/.NativeHealthActivity; sleep 9; }
tapw() { if [ -n "${1:-}" ] && [ "$1" != "0" ]; then adb shell input tap $1 || true; else echo "no target"; fi; }
key() { adb shell input tap "$1" "$2" || true; sleep 1; }
pin() { key 251 750; key 539 750; key 828 750; key 251 982; }

echo "=== 1 launch"; start; shot 01-launch; focus 01

echo "=== 2 the five taps"; for i in 1 2 3 4 5; do adb shell input tap 500 400; done; sleep 7
shot 02-signin; dump 02-signin; focus 02

echo "=== 3 fill and submit with ENTER"
U=$(where /tmp/shots/02-signin.xml class 'android.widget.EditText#0')
P=$(where /tmp/shots/02-signin.xml class 'android.widget.EditText#1')
echo "user at $U pass at $P"
tapw "$U"; sleep 1; adb shell input text "${PH_CI_USER}"; sleep 1
tapw "$P"; sleep 1; adb shell input text "${PH_CI_PASS}"; sleep 1
adb shell input keyevent 66 || true
sleep 8; shot 03-after-enter; dump 03-after-enter; focus 03
texts /tmp/shots/03-after-enter.xml | head -8

echo "=== 4 choose the PIN, twice if it asks to confirm"
n=0
while [ $n -lt 4 ]; do
  n=$((n+1))
  sleep 4
  shot "04-pin-$n"; dump "04-pin-$n"; focus "04-pin-$n"
  head3=$(python3 /tmp/shots/where.py "/tmp/shots/04-pin-$n.xml" texts | head -3)
  echo "screen $n: $head3"
  case "$head3" in
    *"Choose a PIN"*|*"Enter the PIN again"*) pin ;;
    *) echo "the lock is done"; break ;;
  esac
done
sleep 6; shot 05-after-pin; dump 05-after-pin; focus 05
texts /tmp/shots/05-after-pin.xml | head -10

echo "=== 5 the chat"
sleep 8; shot 06-chat; dump 06-chat; focus 06
texts /tmp/shots/06-chat.xml | head -25

echo "=== 6 the account page, from the chat's own menu"
M=$(where /tmp/shots/06-chat.xml class 'android.widget.ImageView#0')
echo "menu at $M"; tapw "$M"; sleep 4
shot 07-chat-menu; dump 07-chat-menu; focus 07
texts /tmp/shots/07-chat-menu.xml | head -20

adb logcat -d -t 800 > /tmp/shots/logcat.txt || true
ls -l /tmp/shots
