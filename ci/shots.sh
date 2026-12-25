#!/usr/bin/env bash
# Runs on the emulator, line by line is not safe: the emulator action runs each line in its own
# shell, so every step here lives in one script and every value stays in scope.
set -euxo pipefail

APK=$(ls /tmp/shots/*.apk | head -1)
echo "apk: $APK"
sha256sum "$APK"

adb wait-for-device
adb shell settings put global window_animation_scale 0.0 || true
adb install -r "$APK"
adb shell pm list packages | grep devicehealth || true

adb shell am start -n "${TARGET_ACTIVITY:-com.devicehealth.app/.NativeHealthActivity}"
sleep 12
adb exec-out screencap -p > /tmp/shots/01-launch.png
adb shell dumpsys window | grep -E 'mCurrentFocus|mFocusedApp' > /tmp/shots/01-focus.txt || true

adb shell am start -n com.devicehealth.app/.NativeLoginActivity || true
sleep 8
adb exec-out screencap -p > /tmp/shots/02-login.png
adb shell dumpsys window | grep -E 'mCurrentFocus' > /tmp/shots/02-focus.txt || true

adb logcat -d -t 400 > /tmp/shots/logcat.txt || true
ls -l /tmp/shots
