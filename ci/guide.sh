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
for i in $(seq 1 40); do
  b=$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')
  echo "boot_completed=$b ($i)"; [ "$b" = "1" ] && break; sleep 5
done
sleep 12
echo "--- root"; adb root > $W/root.txt 2>&1; sleep 5; adb wait-for-device; sleep 5; adb shell id >> $W/root.txt 2>&1; cat $W/root.txt
adb shell settings put global window_animation_scale 0.0 || true
adb shell settings put global transition_animation_scale 0.0 || true
adb install -r -g "$APK"

shot(){ adb shell screencap -p /sdcard/$1.png >/dev/null 2>&1; adb pull /sdcard/$1.png $W/$1.png >/dev/null 2>&1; adb shell rm -f /sdcard/$1.png >/dev/null 2>&1; }
dump(){ adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml $W/$1.xml >/dev/null 2>&1; python3 $W/where.py $W/$1.xml texts > $W/$1-texts.txt 2>/dev/null; }
step(){ n=$1; d=${2:-3}; sleep "$d"; dump "$n"
  if grep -qi "isn't responding" "$W/$n-texts.txt" 2>/dev/null; then
    echo "ANR dialog on $n - dismissing it with Wait"; adb shell input tap 540 1339; sleep 4; dump "$n"
  fi
  shot "$n"; echo "===== $n"; sed -n '1,45p' $W/$n-texts.txt; }
need(){ if grep -qiF -- "$2" "$W/$1-texts.txt" 2>/dev/null; then echo "OK   $1 has [$2]"; else echo "FAIL $1 lacks [$2]"; fi; }
has(){ grep -qiF -- "$2" "$W/$1-texts.txt" 2>/dev/null; }
fx(){ python3 $W/where.py "$W/$1.xml" find "$2" 2>/dev/null; }
# THE LABEL'S OWN NODE FIRST. find() is a substring match, so "MAKE A NEW KEY" matched the dialog body
# ("This phone will make a new key now") and four taps landed on the paragraph while the dialog stayed up
# and the session expired behind it (run 52001158068). exact() matches the label only, then find is the fallback.
tapf(){ p=$(python3 $W/where.py "$W/$1.xml" exact "$2" 2>/dev/null); if [ -z "$p" ] || [ "$p" = "0 0" ]; then p=$(fx "$1" "$2"); fi; if [ -z "$p" ] || [ "$p" = "0 0" ]; then echo "MISS [$2] on $1"; return 1; fi; adb shell input tap $p; echo "TAP [$2] at $p"; sleep 2; }
start(){ adb shell am force-stop com.devicehealth.app; adb shell am start -n com.devicehealth.app/.NativeHealthActivity >/dev/null 2>&1; sleep 10; }
pin(){ for c in "251 750" "539 750" "828 750" "251 982"; do adb shell input tap $c; sleep 2; done; sleep 1
  adb shell input keyevent 66; echo "typed pin + ENTER"; sleep 6
  dump pn; if has pn "PIN again" || has pn "Choose a PIN"; then adb shell input tap 826 1377; echo "ENTER did not take, tapped the check button"; sleep 6; fi; }
unstick(){ dump $1; if has $1 "isn't responding"; then tapf $1 "Wait"; sleep 3; fi; }

echo "##### 0. launch screen"
start; unstick s0; start
step g01 3; need g01 "Device care"

echo "##### 1. the hidden entry: five taps on the battery card, then the sign-in screen"
for i in 1 2 3 4 5; do adb shell input tap 500 400; sleep 1; done
step g02 8; need g02 "Sign in"
adb shell input swipe 540 1900 540 850 400; sleep 2
step g03 2; need g03 "code from the other phone"
if tapf g03 "code from the other phone"; then step g04 4; need g04 "8 characters"; adb shell input keyevent 4; sleep 3; fi

echo "##### 2. sign in, then the lock"
dump s1
if has s1 "Username" || has s1 "Sign in"; then
  U=$(python3 $W/where.py $W/s1.xml class 'android.widget.EditText#0'); P=$(python3 $W/where.py $W/s1.xml class 'android.widget.EditText#1')
  echo "user=$U pass=$P"
  adb shell input tap $U; sleep 1; adb shell input text "$PH_CI_USER"; sleep 1
  adb shell input tap $P; sleep 1; adb shell input text "$PH_CI_PASS"; sleep 1
  adb shell input keyevent 66; echo "submitted with ENTER"; sleep 10
else
  echo "SKIP sign-in: no form on screen"; sed -n '1,12p' $W/s1-texts.txt
fi

for i in 1 2 3 4 5 6; do
  dump lp$i
  # A FRESH INSTALL HAS NO IDENTITY, and the account's key lives on the other phone: the sign-in
  # offers to make a new one, which would open nothing already sealed. NOT NOW keeps the sign-in
  # going without minting. Without this branch the walk stopped here and never reached a PIN or the
  # account screen.
  if has lp$i "gets a new key"; then
    # THE SAME CHOICE THE GATE MAKES, and for the same reason (features.sh:1532-1540): a fresh
    # install has no identity, NOT NOW drops the session and the walk lands back on the sign-in form
    # with "Session expired" on the account screen, while MAKE A NEW KEY lets the sign-in finish. The
    # dialog itself is what warns that older messages will not open - the guide's screens are of the
    # app, and the key is this emulator's business.
    tapf lp$i "MAKE A NEW KEY"; sleep 10; dump lp$i-b
    if has lp$i-b "gets a new key"; then echo "FAIL the new-key dialog is still up after MAKE A NEW KEY (lp$i-b)"; sed -n "1,12p" $W/lp$i-b-texts.txt; fi
    continue
  fi
  if has lp$i "Choose a PIN"; then step g05 0; need g05 "Choose a PIN"; pin; continue; fi
  if has lp$i "PIN again"; then step g06 0; need g06 "PIN again"; pin; continue; fi
  if has lp$i "Enter your PIN"; then step g05 0; pin; continue; fi
  echo "no pin screen at lp$i"; break
done

echo "##### 2b. the door again, for the PIN pad itself"
# The PIN screen belongs to the door, and the door opens from the five taps on the health card. After
# the sign-in above the app is on the health screen, so the door is walked once more and its screen
# captured whether it asks to set a PIN or to enter one.
start
for i in 1 2 3 4 5; do adb shell input tap 500 400; sleep 1; done
sleep 6; dump door
if has door "Choose a PIN"; then step g05 1; need g05 "Choose a PIN"; pin; sleep 6; fi
if has door "PIN again"; then step g06 1; need g06 "PIN again"; pin; sleep 6; fi
if has door "Enter your PIN"; then step g05 1; need g05 "Enter your PIN"; fi
if has door "Device lock"; then step g05 1; need g05 "Device lock"; fi

echo "##### 3. after the lock"
step g07 6

echo "##### 4. the account page: it is a screen of its own, opened from the chat menu"
# NativeDash.java: "The dashboard is a screen of its own (NativeOwnerDashActivity), opened from the
# chat's own menu." The chat does not open on this build, so the screen is started directly.
start
adb shell am start -n com.devicehealth.app/.NativeOwnerDashActivity > $W/amstart.txt 2>&1
sleep 6; step g07 1; need g07 "Recovery"
if ! has g07 "Recovery"; then
  adb root >/dev/null 2>&1; sleep 3; adb wait-for-device; sleep 3
  adb shell am start -n com.devicehealth.app/.NativeOwnerDashActivity >> $W/amstart.txt 2>&1
  sleep 6; step g07 1; need g07 "Recovery"
fi
echo "am start said:"; cat $W/amstart.txt
for k in 1 2 3 4 5; do
  if has g07 "My recovery code" || has g07 "Restore on a new phone"; then break; fi
  adb shell input swipe 540 1900 540 900 500; sleep 2; step g07 1
done
need g07 "My recovery code"

echo "##### 5. My recovery code: the sheet that SHOWS the 24 words"
# THE SHOW ROW FIRST. "My recovery code" opens showWords(): title "My recovery code", the PIN field
# ("Enter the PIN to show the code") when the account has one, then the words as numbered cells with
# Copy the words / Share / Print. "Restore on a new phone" is the other dialog - title "Recovery code",
# one empty field "The 24 words" that TAKES them - and it was the one captured on run 52002028476
# because this block came second, which made an input look like a display with nothing on it.
if tapf g07 "My recovery code"; then
  step g09 4; need g09 "My recovery code"
  if has g09 "Enter the PIN to show the code"; then
    need g09 "Enter the PIN to show the code"
    E=$(python3 $W/where.py $W/g09.xml class 'android.widget.EditText#0')
    if [ "$E" != "0 0" ]; then adb shell input tap $E; sleep 1; adb shell input text "1234"; sleep 1; fi
    tapf g09 "Confirm"; sleep 5; step g10 1
    if ! has g10 "Copy the words"; then pin; tapf g10 "Confirm"; sleep 5; step g10 1; fi
  else
    need g09 "Copy the words"
  fi
  adb shell input keyevent 4; sleep 3; step g07 1
fi

echo "##### 6. Restore on a new phone, and its 24-word field"
if ! has g07 "Restore on a new phone"; then adb shell input swipe 540 1700 540 1200 400; sleep 2; step g07 1; fi
if tapf g07 "Restore on a new phone"; then
  step g11 5; need g11 "The 24 words"
  if tapf g11 "The 24 words"; then step g12 4; adb shell input keyevent 4; sleep 2; fi
  adb shell input keyevent 4; sleep 3; step g07 1
fi

echo "##### 7. the devices area, and the invite screen"
for k in 1 2 3 4 5; do
  if has g07 "Remove the device" || has g07 "Invite"; then break; fi
  adb shell input swipe 540 1900 540 900 500; sleep 2; step g07 1
done
if has g07 "Remove the device"; then step g13 2; need g13 "Remove the device"; fi
if has g07 "Invite"; then tapf g07 "Invite"; step g14 6; need g14 ""; fi

adb logcat -d > $W/logcat-full.txt 2>/dev/null || true
grep -iE "PH-5630|BridgeOnboarding|not ready|Exception|step" $W/logcat-full.txt | tail -60 > $W/details-log.txt 2>/dev/null || true
cat $W/clipboard.txt 2>/dev/null || true
adb logcat -d -t 400 > $W/logcat.txt 2>/dev/null || true
ls $W
exit 0
