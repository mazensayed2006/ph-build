#!/usr/bin/env bash
# Capture only: one screenshot per screen plus the uiautomator dump beside it, so every tap point
# can be read off the dump afterwards. Walks the real flow in order.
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
step() { sleep "${2:-5}"; shot "$1"; dump "$1"; focus "$1"; echo "captured $1"; }
start() { adb shell am force-stop com.devicehealth.app; adb shell am start -n com.devicehealth.app/.NativeHealthActivity; sleep 9; }
key() { adb shell input tap "$1" "$2" || true; sleep 1; }
pin1234() { key 251 750; key 539 750; key 828 750; key 251 982; }
pos() { python3 /tmp/shots/where.py "$@"; }

echo "=== 01 launch"; start; step guide-01 3

echo "=== 02 the five taps on the battery card"
for i in 1 2 3 4 5; do adb shell input tap 500 400; done
step guide-02 7

echo "=== 03 fill the sign-in form and submit"
U=$(pos /tmp/shots/guide-02.xml class 'android.widget.EditText#0')
P=$(pos /tmp/shots/guide-02.xml class 'android.widget.EditText#1')
echo "user=$U pass=$P"
if [ -n "${U:-}" ] && [ "$U" != "0" ]; then
  adb shell input tap $U; sleep 1; adb shell input text "${PH_CI_USER}"; sleep 1
  adb shell input tap $P; sleep 1; adb shell input text "${PH_CI_PASS}"; sleep 1
  step guide-03 3
  adb shell input keyevent 66 || true
  step guide-04 8
fi

echo "=== 05/06 the PIN: choose, then confirm"
n=0
while [ $n -lt 4 ]; do
  n=$((n+1))
  h=$(pos "/tmp/shots/guide-04.xml" texts | head -3)
  case "$h" in
    *"Choose a PIN"*) step "guide-05" 2; pin1234 ;;
    *"Enter the PIN again"*) step "guide-06" 2; pin1234 ;;
    *) echo "no PIN screen: $h"; break ;;
  esac
done
step guide-07 6

echo "=== 08 the chat"
step guide-08 6

echo "=== 09 the chat menu that reaches the account page"
M=$(pos /tmp/shots/guide-08.xml class 'android.widget.ImageView#0')
echo "menu=$M"
if [ -n "${M:-}" ] && [ "$M" != "0" ]; then adb shell input tap $M; fi
step guide-09 4

echo "=== 10 the account page"
A=$(pos /tmp/shots/guide-09.xml text 'Account')
echo "account=$A"
if [ -n "${A:-}" ] && [ "$A" != "0" ]; then adb shell input tap $A; fi
step guide-10 6
adb shell input swipe 540 1900 540 900 400; step guide-11 3
adb shell input swipe 540 1900 540 900 400; step guide-12 3

echo "=== 13 the recovery rows"
R=$(pos /tmp/shots/guide-12.xml text 'Recovery')
echo "recovery=$R"
if [ -n "${R:-}" ] && [ "$R" != "0" ]; then adb shell input tap $R; fi
step guide-13 5

adb logcat -d -t 900 > /tmp/shots/logcat.txt || true
ls -l /tmp/shots
