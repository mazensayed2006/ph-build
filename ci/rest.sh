#!/usr/bin/env bash
set -uo pipefail
W=/tmp/shots
mkdir -p $W
HERE=$(cd "$(dirname "$0")" && pwd)
cp "$HERE/where.py" $W/where.py 2>/dev/null || true
APK=$(ls $W/*.apk | head -1); echo "apk: $APK"
adb wait-for-device
echo "--- root"; adb root >/dev/null 2>&1; sleep 5; adb wait-for-device; sleep 4; adb shell id
adb shell settings put global window_animation_scale 0.0 || true
adb install -r -g "$APK"
shot(){ adb shell screencap -p /sdcard/$1.png >/dev/null 2>&1; adb pull /sdcard/$1.png $W/$1.png >/dev/null 2>&1; adb shell rm -f /sdcard/$1.png >/dev/null 2>&1; }
dump(){ adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml $W/$1.xml >/dev/null 2>&1; python3 $W/where.py $W/$1.xml texts > $W/$1-texts.txt 2>/dev/null; }
has(){ grep -qiF -- "$2" "$W/$1-texts.txt" 2>/dev/null; }
fx(){ python3 $W/where.py "$W/$1.xml" find "$2" 2>/dev/null; }
tapf(){ p=$(fx "$1" "$2"); if [ -z "$p" ] || [ "$p" = "0 0" ]; then echo "MISS [$2] on $1"; return 1; fi; adb shell input tap $p; echo "TAP [$2] at $p"; sleep 2; }
step(){ n=$1; d=${2:-3}; sleep "$d"; dump "$n"; if has "$n" "isn't responding"; then adb shell input tap 540 1339; sleep 3; dump "$n"; fi; shot "$n"; echo "===== $n"; sed -n '1,28p' $W/$n-texts.txt; }
pin(){ for c in "251 750" "539 750" "828 750" "251 982"; do adb shell input tap $c; sleep 2; done; adb shell input keyevent 66; sleep 6; }

waitfor(){ local n=$1 needle=$2 tries=${3:-15}; local i; for i in $(seq 1 "$tries"); do dump "$n"; has "$n" "$needle" && return 0; sleep 2; done; return 1; }

adb shell am force-stop com.devicehealth.app
adb shell am start -n com.devicehealth.app/.NativeHealthActivity >/dev/null 2>&1
# the dashboard has to be on screen before the five taps mean anything
if ! waitfor s0 "Device care" 20; then echo "dashboard never appeared"; shot s0; fi
for round in 1 2 3; do
  for i in 1 2 3 4 5; do adb shell input tap 500 400; sleep 1; done
  if waitfor s0 "Sign in" 10; then echo "sign-in form up (round $round)"; break; fi
  echo "no sign-in form after the taps (round $round)"
done
dump s0
U=$(python3 $W/where.py $W/s0.xml class 'android.widget.EditText#0'); P=$(python3 $W/where.py $W/s0.xml class 'android.widget.EditText#1')
echo "user=$U pass=$P"
adb shell input tap $U; sleep 1; adb shell input text "$PH_CI_USER"; sleep 1
adb shell input tap $P; sleep 1; adb shell input text "$PH_CI_PASS"; sleep 1
adb shell input keyevent 66; sleep 10
for k in 1 2 3; do
  dump s1
  if has s1 "PIN"; then echo "PIN round $k"; pin; else break; fi
done
step s2 2

echo "##### the account screen"
adb shell am start -n com.devicehealth.app/.NativeOwnerDashActivity >/dev/null 2>&1; sleep 6
step a01 1
if ! has a01 "Recovery"; then adb shell am start -n com.devicehealth.app/.NativeOwnerDashActivity >/dev/null 2>&1; sleep 6; step a01 1; fi
has a01 "Recovery" && echo "OK account screen" || echo "FAIL account screen"

echo "##### #5 the 24 words behind the PIN"
if tapf a01 "My recovery code"; then
  step a02 4
  E=$(python3 $W/where.py $W/a02.xml class 'android.widget.EditText#0'); echo "pin field=$E"
  if [ "$E" != "0 0" ]; then adb shell input tap $E; sleep 1; adb shell input text "1234"; sleep 1; fi
  tapf a02 "CONFIRM"; sleep 5; step a03 1
  if ! has a03 "words"; then pin; sleep 2; tapf a03 "CONFIRM"; sleep 5; step a03 1; fi
  has a03 "words" && echo "OK #5 words" || echo "FAIL #5 words"
  adb shell input keyevent 4; sleep 2
fi

echo "##### #8 and #9 further down the same screen"
dump a04
for k in 1 2 3 4 5 6; do
  if has a04 "Remove the device" || has a04 "Invite"; then break; fi
  adb shell input swipe 540 1900 540 900 500; sleep 2; dump a04
done
if has a04 "Remove the device"; then step a05 1; has a05 "Remove the device" && echo "OK #8 present" || echo "FAIL #8"; else echo "FAIL #8 not on the screen"; fi
if has a04 "Invite"; then tapf a04 "Invite"; step a06 6; echo "invite screen captured"; else echo "FAIL #9 not on the screen"; fi
ls $W
exit 0
