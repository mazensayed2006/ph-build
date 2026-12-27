#!/usr/bin/env bash
# Proof for the long-press menu: a long press on a message bubble must open the reaction menu, and
# the bubbles must no longer carry the "insecure" warning that a missing SECURE_MESSAGE_BIT put on
# every one of them.
#
# Why this exists: the feature gate walks nine checks and none of them long-presses a bubble, so it
# could be all green with the menu still dead. This walk does one thing - press a bubble and look.
#
# Capture only: every step screenshots and dumps. The verdict is what the dump and the screenshot
# show, never what the code was supposed to do.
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
step(){ n=$1; d=${2:-3}; sleep "$d"; dump "$n"; if grep -qi "isn't responding" "$W/$n-texts.txt" 2>/dev/null; then adb shell input tap 540 1339; sleep 4; dump "$n"; fi; shot "$n"; echo "===== $n"; sed -n '1,60p' "$W/$n-texts.txt"; }
has(){ grep -qiF -- "$2" "$W/$1-texts.txt" 2>/dev/null; }
fx(){ python3 $W/where.py "$W/$1.xml" find "$2" 2>/dev/null; }
tapf(){ p=$(python3 $W/where.py "$W/$1.xml" exact "$2" 2>/dev/null); [ -z "$p" ] || [ "$p" = "0 0" ] && p=$(fx "$1" "$2"); if [ -z "$p" ] || [ "$p" = "0 0" ]; then echo "MISS [$2] on $1"; return 1; fi; adb shell input tap $p; echo "TAP [$2] at $p"; sleep 2; }
# THE MINT PROMPT, answered from the dump and asserted afterwards. The app asks "This phone gets a new
# key" when it has none; a selector that reads the label off the dump cannot silently miss, and the
# dialog's absence is checked so a miss is a FAIL with the dump kept rather than a wall later on.
mint_answer(){ # prefix -> 0 when the prompt was on screen and has been dealt with
  local p=$1 blob xy
  has "$p" "This phone gets a new key" || return 1
  blob=$(adb shell 'ls -l /data/user/0/com.devicehealth.app/no_backup/ph_ek.blob 2>/dev/null' | tr -d '\r')
  echo "MINT PROMPT: the app asks only when this phone has none; key blob before the tap: ${blob:-absent}"
  # the CLICKABLE node, so the tap lands on the button and not on the sentence that mentions it
  xy=$(python3 $W/where.py "$W/$p.xml" press "MAKE A NEW KEY" 2>/dev/null)
  if [ -z "$xy" ] || [ "$xy" = "0 0" ]; then xy=$(fx "$p" "MAKE A NEW KEY"); fi
  if [ -z "$xy" ] || [ "$xy" = "0 0" ]; then
    echo "FAIL the mint prompt is on screen and MAKE A NEW KEY is not in the dump; the screen reads:"
    head -14 "$W/$p-texts.txt" 2>/dev/null; shot "$p-mintmiss"
    return 0
  fi
  adb shell input tap $xy; echo "TAP [MAKE A NEW KEY] at $xy"
  sleep 8
  dump "$p-aftermint"; shot "$p-aftermint"
  if has "$p-aftermint" "This phone gets a new key"; then
    echo "FAIL the mint prompt is still on screen after the tap; the dump is $p-aftermint"
    head -14 "$W/$p-aftermint-texts.txt" 2>/dev/null
  else
    echo "PASS mint prompt answered and gone"
  fi
  return 0
}

start(){ adb shell am force-stop com.devicehealth.app; adb shell am start -n com.devicehealth.app/.NativeHealthActivity >/dev/null 2>&1; sleep 10; }

echo "##### 0. launch, the door, sign-in (the same path the guide walks)"
start
step m01 3
for i in 1 2 3 4 5; do adb shell input tap 500 400; sleep 1; done
step m02 8
dump s1
if has s1 "Username" || has s1 "Sign in"; then
  U=$(python3 $W/where.py $W/s1.xml class 'android.widget.EditText#0'); P=$(python3 $W/where.py $W/s1.xml class 'android.widget.EditText#1')
  adb shell input tap $U; sleep 1; adb shell input text "$PH_CI_USER"; sleep 1
  adb shell input tap $P; sleep 1; adb shell input text "$PH_CI_PASS"; sleep 1
  adb shell input keyevent 66; sleep 10
fi
for i in 1 2 3 4; do
  dump lp$i
  if mint_answer lp$i; then sleep 2; continue; fi
  break
done
start
for i in 1 2 3 4 5; do adb shell input tap 500 400; sleep 1; done
sleep 12
step chat 8
if has chat "Opening the chat"; then sleep 10; step chat 8; fi
# the prompt can come up here instead of at sign-in: answer it from the dump and go on
if mint_answer chat; then sleep 6; step chat 8; fi

# A REVOKED LINK IS NOT A CHAT. The screen says "The chat is closed / The link between your account and
# this device was revoked" and offers LINK IT AGAIN; every bubble and every composer is gone until it is
# pressed. One run of this proof pressed the paragraph on that screen and called it a message bubble.
dump link 3
if has link "The chat is closed" || has link "LINK IT AGAIN"; then
  echo "the chat is closed on this account; pressing LINK IT AGAIN"
  tapf link "LINK IT AGAIN" || true
  sleep 8
  dump link-after 3
  if has link-after "The chat is closed"; then echo "FAIL the chat is still closed after LINK IT AGAIN"; else echo "PASS the link was reopened"; fi
fi

echo "##### 0b. a message request hides the menu by design - accept it first"
# ConversationFragment.kt:4724-4729 gates the reaction menu on !hasMessageRequestState, so a long press
# in a chat that is still a request goes to multiselect no matter what else is true. The first run of
# this proof landed exactly there: "1 selected" with the "Review requests carefully" banner on screen.
# So the request is accepted first, from the dump's own button, and the press happens after it.
dump req 3
if has req "Review requests carefully" || has req "Continue your chat"; then
  xy=$(python3 $W/where.py "$W/req.xml" press "Continue")
  if [ -z "$xy" ] || [ "$xy" = "0 0" ]; then xy=$(fx req "Continue"); fi
  echo "message request on screen; tapping Continue at ${xy:-none}"
  adb shell input tap $xy; sleep 4; dump req-confirm 2
  # CONTINUE IS NOT ACCEPT. For an individual request the Continue button opens a confirmation
  # ("Accept request?" / Accept / Cancel) and only its Accept calls the accept path
  # (DisabledInputView.kt:110-127). One tap therefore leaves the request a request, which is exactly
  # what the ring said: menu.blocked request, after this proof had reported the banner gone.
  if has req-confirm "Accept request" || has req-confirm "Accept"; then
    echo "the accept confirmation is up; tapping Accept"
    tapf req-confirm "Accept" || true
    sleep 5
  fi
  dump req-after 3
  if has req-after "Review requests carefully"; then echo "FAIL the message request banner is still there after accepting"; else echo "PASS the message request was accepted"; fi
else
  echo "no message request banner; nothing to accept"
fi

echo "##### 1. the bubble the press will land on"
dump anr2 2
if has anr2 "isn't responding" || has anr2 "keeps stopping"; then
  echo "a system dialog is over the app before the press; answering it with Wait"
  tapf anr2 "Wait" || tapf anr2 "Close app" || true
  sleep 4
fi
dump before
# THE BOTTOM-MOST MESSAGE BUBBLE, from the dump's own text list: a TextView in the message band whose
# text is short enough to be a message, skipping the header chrome. awk, not python: a python heredoc
# inside this script threw on the delete walk and stopped it before it pressed anything.
# THE BOTTOM-MOST MESSAGE BUBBLE, and nothing that merely looks like text. The first run of this
# proof picked "[9:48 PM]" - a timestamp in the message band - and long-pressed it, so the dump
# showed no menu and no multiselect and the verdict was "the press did nothing". A message bubble
# has words in it: at least three letters, no time of day, none of the screen's own furniture, and
# it reaches the right edge of the band the way a bubble does.
awk -F' \\| ' '
  $1 ~ /TextView$/ {
    t=$2; gsub(/^ +| +$/,"",t);
    if (length(t) < 3 || length(t) > 60) next;
    b=$4; gsub(/[^0-9]/," ",b); n=split(b,a," ");
    if (n < 4) next;
    x1=a[1]; y1=a[2]; x2=a[3]; y2=a[4]; cy=int((y1+y2)/2);
    if (cy < 420 || cy > 1450) next;
    l=tolower(t);
    if (l ~ /^[0-9]{1,2}:[0-9]{2}/) next;
    if (l ~ /^(am|pm|[0-9]+ ?(m|h|d|min|minutes?|hours?))$/) next;
    if (l ~ /isn.t responding|keeps stopping|^wait$|^close app$|device care|charging|storage|memory|processor|network|uptime|security|options|delivered|yesterday|today|monday|tuesday|wednesday|thursday|friday|saturday|sunday|name not verified|no groups in common|safety tips|review requests|continue your chat|selected|go back|block$|report$|continue$|edit$|copy$|delete$|locked for now|the chat is closed|link it again|message composition|device health message/) next;
    /* nothing that is only digits, punctuation or spaces: a message has words, in either language */
    if (t ~ /^[0-9[:punct:][:space:]]+$/) next;
    if (x2 < 900) next;
    printf "%d %d %s\n", int((x1+x2)/2), cy, t;
  }' "$W/before-texts.txt" > $W/candidates.txt
# THE TOP-MOST BUBBLE, NOT THE BOTTOM-MOST. New messages append at the bottom, so the bottom row moves
# under the finger while the walk runs; the first candidate in the visible band does not.
head -1 $W/candidates.txt > $W/target.txt
echo "candidate bubbles: $(wc -l < $W/candidates.txt)"; head -5 $W/candidates.txt
cat $W/target.txt
TXT=$(sed -n 's/^[0-9-]* [0-9-]* //p' $W/target.txt | head -1)
XY=$(cut -d' ' -f1,2 $W/target.txt)
if [ -z "${TXT:-}" ] || [ -z "${XY:-}" ]; then echo "FAIL no message bubble found to press"; exit 0; fi
# THE LIST MOVES. With the receive fix in, messages arrive while this walk runs, and the bubble the
# dump named a second ago can be a row higher or lower by the time the finger lands - one run pressed
# empty space that way and the ring had no menu line at all. So the coordinates are taken again from a
# fresh dump, by the same text, immediately before the press.
dump press-now 1
FRESH=$(python3 $W/where.py "$W/press-now.xml" "$TXT" 2>/dev/null)
if [ -n "$FRESH" ] && [ "$FRESH" != "0 0" ]; then XY=$FRESH; fi
echo "target bubble: [$TXT] at $XY"

echo "##### 2. long press, and what opens"
# A LONG PRESS, AND THE DUMP TAKEN WHILE THE FINGER IS STILL DOWN.
#
# Two runs pressed a real bubble with `input touchscreen swipe x y x y 1300`, which completes before the
# next adb command runs - so a menu that opens and is dismissed by the RELEASE can never be seen by a
# dump taken afterwards. Here the swipe is started in the background and held for 2500 ms, the dump is
# taken at 1500 ms while it is still down, and another after the release. A menu in the first and gone
# in the second is a dismissal, not a dead press.
# AND THE SWIPE MOVES THREE PIXELS. `input swipe x y x y <ms>` - start and end identical - is treated
# as a tap by the input command on this emulator, which is why two runs produced no menu, no selection
# and no scrim in a dump taken mid-gesture. Three pixels is a hold, not a scroll.
MX=$(echo $XY | cut -d' ' -f1); MY=$(echo $XY | cut -d' ' -f2)
( adb shell input swipe $MX $MY $((MX + 3)) $MY 2500 ) &
SWIPE=$!
sleep 1.5
dump menu-during 0
shot menu-during
wait $SWIPE 2>/dev/null || true
sleep 2
step menu 2
shot menu-press

# WHAT THE MENU IS, from the dump. The labels the reaction menu can show, plus the words the
# multiselect bar shows instead - so "nothing happened" and "the wrong branch" are told apart.
ITEMS="Reply Forward Copy Save Info Pin Delete Select"
FOUND=""
for it in $ITEMS; do has menu "$it" && FOUND="$FOUND $it"; done
echo "menu labels found:$FOUND"
MULTI=""
for it in "selected" "Selected" "1 selected"; do has menu "$it" && MULTI="$MULTI $it"; done
echo "multiselect markers found:$MULTI"

if [ -n "$FOUND" ]; then
  echo "PASS the long press opened a menu:$FOUND"
elif [ -n "$MULTI" ]; then
  echo "FAIL no menu: the press took the multiselect branch instead$MULTI"
else
  echo "FAIL no menu and no multiselect: the press did nothing the dump can see"
fi

echo "##### 2b. the app's own ring: which term the press hit"
# THE STORE IS SQLCIPHER, so pulling signal.db and reading it with sqlite3 answers "file is not a
# database" - that was a dead end. The app writes the answer itself instead: ConversationFragment marks
# `menu.open` or `menu.blocked <term>` on every long press, and the ring is a plain file.
adb shell 'cat /data/data/com.devicehealth.app/files/trace.txt 2>/dev/null' > $W/trace.txt 2>/dev/null || true
grep -aE "menu\.(open|blocked)" $W/trace.txt | tail -10
if ! grep -qaE "menu\.(open|blocked)" $W/trace.txt; then
  echo "the ring holds no menu line - the press did not reach onItemLongClick"
fi

echo "##### 3. back out, then the warning on the bubbles and the repair line"
adb shell input keyevent 4; sleep 2
step after 3
adb logcat -d > $W/logcat-full.txt 2>/dev/null || true
grep -iE "secure\.bits|SecureBits|repaired" $W/logcat-full.txt | tail -20 > $W/secure-log.txt || true
echo "--- secure bits log"; cat $W/secure-log.txt
ls $W
exit 0
