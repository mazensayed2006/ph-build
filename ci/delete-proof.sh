#!/usr/bin/env bash
# Proof for "delete for me": a message deleted on this phone must still be gone after the worker's
# own sync passes have run. Capture only: every step screenshots and dumps, and the text that was
# deleted is compared against the screen afterwards.
set -uo pipefail
HERE=$(cd "$(dirname "$0")" && pwd)
W=/tmp/shots; mkdir -p $W
cp "$HERE/where.py" $W/where.py 2>/dev/null || true
APK=$(ls $W/*.apk | head -1); echo "apk: $APK"; sha256sum "$APK"
adb wait-for-device
for i in $(seq 1 40); do b=$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r'); echo "boot=$b ($i)"; [ "$b" = "1" ] && break; sleep 5; done
sleep 12
adb root >/dev/null 2>&1; sleep 4; adb wait-for-device; sleep 4
adb shell settings put global window_animation_scale 0.0 || true
adb shell settings put global transition_animation_scale 0.0 || true
adb install -r -g "$APK"
shot(){ adb shell screencap -p /sdcard/$1.png >/dev/null 2>&1; adb pull /sdcard/$1.png $W/$1.png >/dev/null 2>&1; adb shell rm -f /sdcard/$1.png >/dev/null 2>&1; }
dump(){ adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml $W/$1.xml >/dev/null 2>&1; python3 $W/where.py $W/$1.xml texts > $W/$1-texts.txt 2>/dev/null; }
step(){ n=$1; d=${2:-3}; sleep "$d"; dump "$n"; if grep -qi "isn't responding" "$W/$n-texts.txt" 2>/dev/null; then adb shell input tap 540 1339; sleep 4; dump "$n"; fi; shot "$n"; echo "===== $n"; sed -n '1,40p' "$W/$n-texts.txt"; }
has(){ grep -qiF -- "$2" "$W/$1-texts.txt" 2>/dev/null; }
fx(){ python3 $W/where.py "$W/$1.xml" find "$2" 2>/dev/null; }
tapf(){ p=$(python3 $W/where.py "$W/$1.xml" exact "$2" 2>/dev/null); [ -z "$p" ] || [ "$p" = "0 0" ] && p=$(fx "$1" "$2"); if [ -z "$p" ] || [ "$p" = "0 0" ]; then echo "MISS [$2] on $1"; return 1; fi; adb shell input tap $p; echo "TAP [$2] at $p"; sleep 2; }
start(){ adb shell am force-stop com.devicehealth.app; adb shell am start -n com.devicehealth.app/.NativeHealthActivity >/dev/null 2>&1; sleep 10; }

echo "##### 0. launch, the door, sign-in (the same path the guide walks)"
start
step g01 3
for i in 1 2 3 4 5; do adb shell input tap 500 400; sleep 1; done
step g02 8
dump s1
if has s1 "Username" || has s1 "Sign in"; then
  U=$(python3 $W/where.py $W/s1.xml class 'android.widget.EditText#0'); P=$(python3 $W/where.py $W/s1.xml class 'android.widget.EditText#1')
  adb shell input tap $U; sleep 1; adb shell input text "$PH_CI_USER"; sleep 1
  adb shell input tap $P; sleep 1; adb shell input text "$PH_CI_PASS"; sleep 1
  adb shell input keyevent 66; sleep 10
fi
for i in 1 2 3 4; do
  dump lp$i
  if has lp$i "gets a new key"; then tapf lp$i "MAKE A NEW KEY"; sleep 10; continue; fi
  break
done
# THE DOOR, NOT THE HEALTH SCREEN: signing in lands on the dashboard, and the conversation opens
# from the five taps on the battery card (the same path the guide walks at its step 2b).
start
for i in 1 2 3 4 5; do adb shell input tap 500 400; sleep 1; done
sleep 12
step chat 8
if has chat "Opening the chat"; then sleep 10; step chat 8; fi
echo "##### 1. the message that will be deleted"
dump before
# THE BOTTOM-MOST MESSAGE BUBBLE, from the dump's own text list: a TextView in the message band whose
# text is short enough to be a message, skipping the header chrome. awk, not python: the first attempt
# threw inside the heredoc and the walk stopped before it deleted anything.
awk -F' \\| ' '
  $1 ~ /TextView$/ && length($2) >= 3 && length($2) <= 40 {
    b=$4; gsub(/[^0-9]/," ",b); n=split(b,a," ");
    if (n < 4) next;
    x1=a[1]; y1=a[2]; x2=a[3]; y2=a[4]; cy=int((y1+y2)/2);
    if (cy < 500 || cy > 1450) next;  # clear of the composer: a bubble at the bottom edge is half under it
    t=tolower($2);
    if (t ~ /device care|charging|storage|memory|processor|network|uptime|security|options|back|delivered|minutes|isn.t responding|close app|wait|pixel launcher/) next;
    printf "%d %d %s\n", int((x1+x2)/2), cy, $2;
  }' "$W/before-texts.txt" | tail -1 > $W/target.txt
cat $W/target.txt
TXT=$(sed -n 's/^[0-9-]* [0-9-]* //p' $W/target.txt | head -1)
XY=$(cut -d' ' -f1,2 $W/target.txt)
if [ -z "${TXT:-}" ] || [ -z "${XY:-}" ]; then echo "FAIL no message found to delete"; exit 0; fi
echo "target message: [$TXT] at $XY"
shot before-delete
echo "##### 2. long-press, delete, delete for me"
# A SYSTEM DIALOG IS NOT A MESSAGE: attempt 3 long-pressed "Pixel Launcher isn't responding" and
# called it the target. Dismiss any ANR first, then take the message again.
if grep -qi "isn't responding" "$W/before-texts.txt" 2>/dev/null; then
  echo "ANR on screen before the press - dismissing with Wait"
  adb shell input tap 540 1339; sleep 4; dump before
  awk -F' \\| ' '$1 ~ /TextView$/ && length($2) >= 3 && length($2) <= 40 {
    b=$4; gsub(/[^0-9]/," ",b); n=split(b,a," "); if (n < 4) next;
    cy=int((a[2]+a[4])/2); if (cy < 500 || cy > 1450) next;
    t=tolower($2); if (t ~ /device care|charging|storage|memory|processor|network|uptime|security|options|back|delivered|minutes|isn.t responding|close app|wait|pixel launcher/) next;
    printf "%d %d %s\n", int((a[1]+a[3])/2), cy, $2; }' "$W/before-texts.txt" | tail -1 > $W/target.txt
  TXT=$(sed -n 's/^[0-9-]* [0-9-]* //p' $W/target.txt | head -1); XY=$(cut -d' ' -f1,2 $W/target.txt)
  echo "target message after the ANR: [$TXT] at $XY"
fi
adb shell input touchscreen swipe $XY $XY 1300; sleep 4
step sel 2
tapf sel "Delete" || { python3 $W/where.py $W/sel.xml buttons | grep -i delete; }
step dlg 3
tapf dlg "Delete for me" || tapf dlg "Delete for me."
step d1 4
echo "##### 3. two sync passes (5 s each) and the screen again"
sleep 14
step d2 2
if has d2 "$TXT"; then echo "FAIL the deleted message is BACK on screen after two passes: [$TXT]"; else echo "PASS the deleted message is still gone after two passes: [$TXT]"; fi
adb logcat -d > $W/logcat-full.txt 2>/dev/null || true
grep -iE "delete|hide|removed|MessageDelete|forMe" $W/logcat-full.txt | tail -40 > $W/delete-log.txt || true
cat $W/delete-log.txt | tail -20
ls $W
exit 0
