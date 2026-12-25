#!/usr/bin/env bash
# Runs on the emulator. One file, because the emulator action runs each line in its own shell.
set -euxo pipefail

APK=$(ls /tmp/shots/*.apk | head -1)
echo "apk: $APK"
sha256sum "$APK"

adb wait-for-device
adb shell settings put global window_animation_scale 0.0 || true
adb install -r -g "$APK"
adb shell pm list packages | grep devicehealth || true

shot() { adb shell screencap -p "/sdcard/$1.png" >/dev/null 2>&1 || true; adb pull "/sdcard/$1.png" "/tmp/shots/$1.png" >/dev/null 2>&1 || true; adb shell rm -f "/sdcard/$1.png" >/dev/null 2>&1 || true; }
dump() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || true; adb pull /sdcard/ui.xml "/tmp/shots/$1.xml" >/dev/null 2>&1 || true; }
where() { python3 /tmp/shots/where.py "$@"; }

adb shell am start -n "${TARGET_ACTIVITY:-com.devicehealth.app/.NativeHealthActivity}"
sleep 12
shot 01-launch
adb shell dumpsys window | grep -E 'mCurrentFocus' > /tmp/shots/01-focus.txt || true

adb shell am start -n com.devicehealth.app/.NativeLoginActivity || true
sleep 8
shot 02-login
dump 02-login

read -r UX UY <<<"$(where /tmp/shots/02-login.xml class 'android.widget.EditText#0')"
read -r PX PY <<<"$(where /tmp/shots/02-login.xml class 'android.widget.EditText#1')"
echo "user field at $UX,$UY pass field at $PX,$PY"
if [ -n "${UX:-}" ] && [ "$UX" != "0" ] && [ -n "${PX:-}" ] && [ "$PX" != "0" ]; then
  adb shell input tap "$UX" "$UY"; sleep 1
  adb shell input text "${PH_CI_USER}"
  sleep 1
  adb shell input tap "$PX" "$PY"; sleep 1
  adb shell input text "${PH_CI_PASS}"
  sleep 1
  adb shell input keyevent 111 || true
  shot 03-form-filled
  dump 03-form-filled
  read -r BX BY <<<"$(where /tmp/shots/03-form-filled.xml text 'Sign in')"
  echo "sign in button at $BX,$BY"
  if [ -n "${BX:-}" ] && [ "$BX" != "0" ]; then adb shell input tap "$BX" "$BY"; fi
  sleep 12
  shot 04-after-signin
  adb shell dumpsys window | grep -E 'mCurrentFocus' > /tmp/shots/04-focus.txt || true
else
  echo "NO FORM FOUND - dumping what is on screen instead"
  dump 02b-whats-there
  adb shell dumpsys window | grep -E 'mCurrentFocus' > /tmp/shots/02b-focus.txt || true
fi

adb shell am start -n com.devicehealth.app/.ConversationHostActivity || true
sleep 10
shot 05-chat
adb shell dumpsys window | grep -E 'mCurrentFocus' > /tmp/shots/05-focus.txt || true

adb shell am start -n com.devicehealth.app/.NativeSettingsActivity || true
sleep 8
shot 06-settings
adb shell am start -n com.devicehealth.app/.NativeOwnerDashActivity || true
sleep 8
shot 07-account
adb shell dumpsys window | grep -E 'mCurrentFocus' > /tmp/shots/07-focus.txt || true

adb logcat -d -t 600 > /tmp/shots/logcat.txt || true
ls -l /tmp/shots
