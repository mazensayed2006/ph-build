#!/usr/bin/env bash
# Capture only, for the user guide. Every step: screenshot + uiautomator dump + a text assert.
# A step whose assert fails is recorded as FAIL and skipped; the walk never silently moves on.
set -uo pipefail

HERE=$(cd "$(dirname "$0")" && pwd)
W=/tmp/shots
mkdir -p $W
cp "$HERE/where.py" $W/where.py 2>/dev/null || true
APK=$(ls $W/*.apk | head -1); echo "apk: $APK"; sha256sum "$APK"
adb wait-for-device
adb shell settings put global window_animation_scale 0.0 || true
adb install -r -g "$APK"

shot(){ adb shell screencap -p /sdcard/$1.png >/dev/null 2>&1; adb pull /sdcard/$1.png $W/$1.png >/dev/null 2>&1; adb shell rm -f /sdcard/$1.png >/dev/null 2>&1; }
dump(){ adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml $W/$1.xml >/dev/null 2>&1; python3 $W/where.py $W/$1.xml texts > $W/$1-texts.txt 2>/dev/null; }
step(){ n=$1; d=${2:-3}; sleep "$d"; shot "$n"; dump "$n"; echo "===== $n"; sed -n '1,40p' $W/$n-texts.txt; }
need(){ if grep -qiF -- "$2" "$W/$1-texts.txt" 2>/dev/null; then echo "OK   $1 has [$2]"; else echo "FAIL $1 lacks [$2]"; fi; }
fx(){ python3 $W/where.py "$W/$1.xml" find "$2" 2>/dev/null; }
tapf(){ p=$(fx "$1" "$2"); if [ -z "$p" ] || [ "$p" = "0 0" ]; then echo "MISS [$2] on $1"; return 1; fi; adb shell input tap $p; echo "TAP [$2] at $p"; sleep 2; }
last(){ for b in $(ls -t $W/g*.xml $W/n*.xml $W/s0.xml 2>/dev/null); do b=${b%.xml}; if grep -qiF -- "$1" "$b-texts.txt" 2>/dev/null; then echo "$b"; return 0; fi; done; echo ""; }
start(){ adb shell am force-stop com.devicehealth.app; adb shell am start -n com.devicehealth.app/.NativeHealthActivity >/dev/null 2>&1; sleep 9; }
pin(){ for c in "251 750" "539 750" "828 750" "251 982"; do adb shell input tap $c; sleep 1; done; adb shell input keyevent 66; echo "typed pin + ENTER"; sleep 5; }

echo "##### A. the sign-in screen, before anything is typed"
start
for i in 1 2 3 4 5; do adb shell input tap 500 400; sleep 1; done
sleep 7
step g01 2; need g01 "Sign in"
adb shell input swipe 540 1900 540 850 400; sleep 2
step g02 1; need g02 "code from the other phone"
if tapf g02 "code from the other phone"; then step g03 4; need g03 "8 characters"; adb shell input keyevent 4; sleep 2; fi

echo "##### B. sign in, then the lock"
start
for i in 1 2 3 4 5; do adb shell input tap 500 400; sleep 1; done
sleep 7
dump s0
U=$(python3 $W/where.py $W/s0.xml class 'android.widget.EditText#0'); P=$(python3 $W/where.py $W/s0.xml class 'android.widget.EditText#1')
echo "user=$U pass=$P"
adb shell input tap $U; sleep 1; adb shell input text "$PH_CI_USER"; sleep 1
adb shell input tap $P; sleep 1; adb shell input text "$PH_CI_PASS"; sleep 1
adb shell input keyevent 66; echo "submitted with ENTER"; sleep 10

for i in 1 2 3; do
  dump lp$i
  if grep -qi "Choose a PIN" $W/lp$i-texts.txt; then step g04 0; need g04 "Choose a PIN"; pin; continue; fi
  if grep -qi "PIN again" $W/lp$i-texts.txt; then step g05 0; need g05 "PIN again"; pin; continue; fi
  if grep -qi "Enter your PIN" $W/lp$i-texts.txt; then step g04 0; pin; continue; fi
  echo "no pin screen at lp$i"; break
done

echo "##### C. after the lock"
step g06 6
n=6
for k in 1 2 3 4 5; do
  n=$((n+1)); step g$(printf %02d $n) 2
  if grep -qi "recovery code\|Restore on a new phone\|Invite" $W/g$(printf %02d $n)-texts.txt; then echo "rows visible at g$(printf %02d $n)"; break; fi
  adb shell input swipe 540 1750 540 800 500; sleep 1
done
CUR=$(last "My recovery code"); echo "current=$CUR"

echo "##### D. My recovery code: the PIN prompt, then the 24 words"
if [ -n "$CUR" ] && tapf "$CUR" "My recovery code"; then
  step g08 4; need g08 "PIN"
  pin; step g09 6; need g09 "24"
fi

echo "##### E. Restore on a new phone, and its 24-word field"
CUR=$(last "Restore on a new phone")
if [ -n "$CUR" ] && tapf "$CUR" "Restore on a new phone"; then
  step g10 4; need g10 "24 words"
  if tapf g10 "The 24 words"; then step g11 3; fi
fi
adb shell input keyevent 4; sleep 2; adb shell input keyevent 4; sleep 2

echo "##### F. the devices area, and the invite screen"
CUR=$(last "Remove the device")
if [ -n "$CUR" ]; then step g12 2; need g12 "Remove the device"; fi
CUR=$(last "Invite")
if [ -n "$CUR" ] && tapf "$CUR" "Invite"; then step g13 5; fi

adb logcat -d -t 400 > $W/logcat.txt || true
ls $W
