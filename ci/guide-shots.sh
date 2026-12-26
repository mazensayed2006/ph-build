#!/usr/bin/env bash
# Capture only, for the user guide: the screens the TWO-DEVICE walk can reach.
#
# Called at the end of ci/features.sh, with both chats already open, so nothing below can disturb a
# check above it. There is no assertion here that decides anything: a screen that cannot be reached on
# this build says so in the output and is skipped, and the guide gets what the build really shows
# rather than a stand-in.
#
# Names are numbered in the order the guide uses them: g06..g13. Screens 01-05 come from ci/guide.sh,
# which runs on one device (sign-in, five taps, PIN, the account screen).
#
# usage: guide-shots.sh <device-A> <device-B> <work-dir>
set -uo pipefail

A=${1:?device A}
B=${2:?device B}
W=${3:?work dir}
HERE=$(cd "$(dirname "$0")" && pwd)
cp "$HERE/where.py" "$W/where.py" 2>/dev/null || true
S=$A

shot(){ adb -s "$1" shell screencap -p "/sdcard/$2.png" >/dev/null 2>&1; adb -s "$1" pull "/sdcard/$2.png" "$W/$2.png" >/dev/null 2>&1; adb -s "$1" shell rm -f "/sdcard/$2.png" >/dev/null 2>&1; echo "shot $2"; }
dump(){ adb -s "$1" shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb -s "$1" pull /sdcard/ui.xml "$W/$2.xml" >/dev/null 2>&1; python3 "$W/where.py" "$W/$2.xml" texts > "$W/$2-texts.txt" 2>/dev/null; }
has(){ grep -qiF -- "$2" "$W/$1-texts.txt" 2>/dev/null; }
fx(){ python3 "$W/where.py" "$W/$1.xml" find "$2" 2>/dev/null; }
tile(){ python3 "$W/where.py" "$W/$1.xml" class "$2" 2>/dev/null; }
tapf(){ p=$(fx "$1" "$2"); if [ -z "$p" ] || [ "$p" = "0 0" ]; then echo "MISS [$2] on $1"; return 1; fi; adb -s "$S" shell input tap $p; echo "tap [$2] at $p"; sleep 2; }
capture(){ dump "$S" "$1"; shot "$S" "$1"; echo "===== $1"; sed -n '1,30p' "$W/$1-texts.txt"; }

echo "##### GUIDE 06: the conversation as it opens"
S=$A
capture g06

echo "##### GUIDE 07: the newest messages, with a picture and its footer"
adb -s "$A" shell input swipe 540 1700 540 800 300; sleep 1
adb -s "$A" shell input swipe 540 1700 540 800 300; sleep 2
capture g07

echo "##### GUIDE 08: the composer with the attach sheet open"
if tapf g07 "Add attachment"; then
  capture g08
else
  echo "SKIP g08: no 'Add attachment' control in the chat dump (the native composer has none)"
fi

echo "##### GUIDE 09: several pictures picked in one visit, and whatever the send opens"
if has g08 "Gallery" || has g08 "Photos"; then
  tapf g08 "Gallery" || tapf g08 "Photos"
  sleep 5; dump "$S" g09picker
  picked=0
  for i in 0 1 2 3 4 5; do
    [ "$picked" -ge 3 ] && break
    t=$(tile g09picker "android.widget.ImageView#$i")
    [ -z "$t" ] || [ "$t" = "0 0" ] && continue
    adb -s "$A" shell input tap $t; sleep 2; picked=$((picked + 1))
  done
  echo "picked $picked tile(s)"
  capture g09a
  if tapf g09a "Send"; then
    sleep 5; capture g09b
  fi
else
  echo "SKIP g09: the attach sheet did not show a Gallery/Photos entry"
fi

echo "##### GUIDE 10: chat settings, then the colour and wallpaper screen"
adb -s "$A" shell input keyevent 4; sleep 2
adb -s "$A" shell input keyevent 4; sleep 2
dump "$S" g10back
if tapf g10back "Settings"; then
  capture g10
  if tapf g10 "Chat color" || tapf g10 "Chat colour"; then
    capture g10b
  fi
else
  echo "SKIP g10: no Settings control on the screen that came back"
fi

echo "##### GUIDE 11: the wallpaper preview, as this build really behaves"
if has g10b "wallpaper" || has g10b "Wallpaper"; then
  if tapf g10b "choose from photos" || tapf g10b "Choose from photos"; then
    sleep 5; dump "$S" g11picker
    t=$(tile g11picker "android.widget.ImageView#0")
    if [ -n "$t" ] && [ "$t" != "0 0" ]; then
      adb -s "$A" shell input tap $t; sleep 8
      capture g11
    else
      echo "SKIP g11: no picture tile in the picker"
      capture g11-picker
    fi
  else
    echo "SKIP g11: no 'choose from photos' control on the wallpaper screen"
  fi
else
  echo "SKIP g11: the colour and wallpaper screen did not open"
fi

echo "##### GUIDE 12: the logs screen with its Clear button"
adb -s "$A" shell am start -n com.devicehealth.app/.ErrorsActivity >/dev/null 2>&1
sleep 5
capture g12
adb -s "$A" shell input keyevent 4; sleep 2

echo "##### GUIDE 13: the delete dialog with both options"
adb -s "$A" shell am start -n com.devicehealth.app/.ConversationHostActivity >/dev/null 2>&1
sleep 6; dump "$S" g13chat
# a long press on a bubble: the selection toolbar, then its delete action
adb -s "$A" shell input swipe 540 1200 540 1200 900; sleep 3
dump "$S" g13sel
capture g13sel
if tapf g13sel "Delete"; then
  sleep 3
  capture g13
else
  echo "SKIP g13: no Delete action after the long press; the screen is in g13sel-texts.txt"
fi
adb -s "$A" shell input keyevent 4; sleep 1
adb -s "$A" shell input keyevent 4; sleep 1

echo "##### guide capture done"
ls "$W" | grep -E '^g(0[6-9]|1[0-3])' || true
exit 0
