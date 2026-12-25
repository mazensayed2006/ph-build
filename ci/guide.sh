#!/usr/bin/env bash
# Capture only, for the user guide. One screenshot and one uiautomator dump per screen, in the
# order the five recovery situations need. Every tap is read from a fresh dump, never guessed.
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
step() { sleep "${2:-4}"; shot "$1"; dump "$1"; focus "$1"; echo "== $1"; python3 /tmp/shots/where.py "/tmp/shots/$1.xml" texts | head -14; }
pos() { python3 /tmp/shots/where.py "$@"; }
tap_at() { if [ -n "${1:-}" ] && [ "$1" != "0" ]; then adb shell input tap $1; sleep 2; else echo "NO TARGET"; fi; }
key() { adb shell input tap "$1" "$2" || true; sleep 1; }
pin1234() { key 251 750; key 539 750; key 828 750; key 251 982; }
start() { adb shell am force-stop com.devicehealth.app; adb shell am start -n com.devicehealth.app/.NativeHealthActivity; sleep 9; }

echo "### sign in"
start
for i in 1 2 3 4 5; do adb shell input tap 500 400; done
sleep 7; dump s0; shot s0
U=$(pos /tmp/shots/s0.xml class 'android.widget.EditText#0')
P=$(pos /tmp/shots/s0.xml class 'android.widget.EditText#1')
echo "user=$U pass=$P"
tap_at "$U"; adb shell input text "${PH_CI_USER}"; sleep 1
tap_at "$P"; adb shell input text "${PH_CI_PASS}"; sleep 1
adb shell input keyevent 66 || true
sleep 8

echo "### the lock"
n=0
while [ $n -lt 5 ]; do
  n=$((n+1)); dump lock; h=$(pos /tmp/shots/lock.xml texts | head -3); echo "lock $n: $h"
  case "$h" in
    *"Choose a PIN"*|*"Enter the PIN again"*|*"Enter your PIN"*|*"PIN"*) pin1234; sleep 4 ;;
    *) break ;;
  esac
done
sleep 6; dump s1; shot s1; focus s1

echo "### 01 the chat, with the menu that reaches the account page"
step guide-01 5
M=$(pos /tmp/shots/guide-01.xml class 'android.widget.ImageView#0')
echo "menu=$M"; tap_at "$M"
step guide-02 4

echo "### the account page"
A=$(pos /tmp/shots/guide-02.xml find 'account'); echo "account=$A"; tap_at "$A"
step guide-03 6
adb shell input swipe 540 1900 540 1000 400; sleep 2; dump s2; shot s2
adb shell input swipe 540 1900 540 1000 400; sleep 2
step guide-04 3

echo "### the recovery rows"
R=$(pos /tmp/shots/guide-04.xml find 'restore'); echo "restore=$R"
if [ "$R" = "0 0" ]; then R=$(pos /tmp/shots/s2.xml find 'restore'); echo "restore from s2=$R"; fi
tap_at "$R"
step guide-05 5

W=$(pos /tmp/shots/guide-05.xml find '24 words'); echo "24words=$W"; tap_at "$W"
step guide-06 5

C=$(pos /tmp/shots/guide-04.xml find 'recovery code'); echo "recoverycode=$C"; tap_at "$C"
step guide-07 4
pin1234; sleep 4
step guide-08 5

echo "### the sign-in screen with the other phone's code"
start
for i in 1 2 3 4 5; do adb shell input tap 500 400; done
step guide-09 7
L=$(pos /tmp/shots/guide-09.xml find 'كود'); echo "code link=$L"; tap_at "$L"
step guide-10 5

adb logcat -d -t 900 > /tmp/shots/logcat.txt || true
ls /tmp/shots
