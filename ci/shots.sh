#!/usr/bin/env bash
# Runs on the emulator. One file, because the emulator action runs each line in its own shell.
set -uo pipefail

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
start() { adb shell am force-stop com.devicehealth.app; adb shell am start -n com.devicehealth.app/.NativeHealthActivity; sleep 10; }

echo "=== 1 launch"
start; shot 01-launch; dump 01-launch; focus 01
texts /tmp/shots/01-launch.xml | head -40

echo "=== 2 options"
adb shell input tap 981 235
sleep 6; shot 02-settings; dump 02-settings; focus 02
texts /tmp/shots/02-settings.xml | head -50

echo "=== 3 five taps on the battery card"
start
for i in 1 2 3 4 5; do adb shell input tap 500 400; done
sleep 6; shot 03-five-taps; dump 03-five-taps; focus 03
texts /tmp/shots/03-five-taps.xml | head -40
sleep 5; shot 04-there; dump 04-there; focus 04
texts /tmp/shots/04-there.xml | head -40

adb logcat -d -t 800 > /tmp/shots/logcat.txt || true
ls -l /tmp/shots
