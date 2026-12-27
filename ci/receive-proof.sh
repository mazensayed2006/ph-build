#!/usr/bin/env bash
# PROOF for the receive-side fix: a message the other phone writes while this phone is not polling must
# still arrive, even after this phone sends something with a higher Worker id.
#
# The defect it proves fixed: the sync's cursor used to be MAX(ph:<id>) over the rows the store holds,
# and this app's own sends write their row with the Worker's id (ComposerSend.kt:392, MediaOutbox.kt:223).
# So one send moved the mark to the top of the id space, and every message the other phone wrote before
# that - while this phone was not polling - sat below it and was never asked for again. Sends worked,
# nothing came in, and every pass answered +0.
#
# The exact sequence, in this order and no other:
#   1. A is signed in and its chat is open, then A's app is force-stopped - A is not polling.
#   2. B sends a message (over the worker's own API, as B - the row is B's, with the id the worker gives
#      it at that moment).
#   3. A starts again and sends a message of its own, which gives A a row with a HIGHER id.
#   4. A's next pass must still bring B's message in, and it must be on A's screen.
set -uo pipefail
HERE=$(cd "$(dirname "$0")" && pwd)
W=/tmp/shots; mkdir -p $W
cp "$HERE/where.py" $W/where.py 2>/dev/null || true
APK=$(ls $W/*.apk | head -1); echo "apk: $APK"; sha256sum "$APK"
BASE="${PH_BASE:-https://phone-health-preview.studentmailmail28.workers.dev}"
adb wait-for-device
for i in $(seq 1 40); do b=$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r'); echo "boot=$b ($i)"; [ "$b" = "1" ] && break; sleep 5; done
sleep 12
adb root >/dev/null 2>&1; sleep 4; adb wait-for-device; sleep 4
adb shell settings put global window_animation_scale 0.0 || true
adb shell settings put global transition_animation_scale 0.0 || true
adb install -r -g "$APK"
shot(){ adb shell screencap -p /sdcard/$1.png >/dev/null 2>&1; adb pull /sdcard/$1.png $W/$1.png >/dev/null 2>&1; adb shell rm -f /sdcard/$1.png >/dev/null 2>&1; }
dump(){ adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml $W/$1.xml >/dev/null 2>&1; python3 $W/where.py $W/$1.xml texts > $W/$1-texts.txt 2>/dev/null; }
step(){ n=$1; d=${2:-3}; sleep "$d"; dump "$n"; if grep -qi "isn't responding" "$W/$n-texts.txt" 2>/dev/null; then adb shell input tap 540 1339; sleep 4; dump "$n"; fi; shot "$n"; echo "===== $n"; sed -n '1,50p' "$W/$n-texts.txt"; }
has(){ grep -qiF -- "$2" "$W/$1-texts.txt" 2>/dev/null; }
fx(){ python3 $W/where.py "$W/$1.xml" find "$2" 2>/dev/null; }
press(){ python3 $W/where.py "$W/$1.xml" press "$2" 2>/dev/null; }
tapf(){ p=$(press "$1" "$2"); [ -z "$p" ] || [ "$p" = "0 0" ] && p=$(fx "$1" "$2"); if [ -z "$p" ] || [ "$p" = "0 0" ]; then echo "MISS [$2] on $1"; return 1; fi; adb shell input tap $p; echo "TAP [$2] at $p"; sleep 2; }
start(){ adb shell am force-stop com.devicehealth.app; adb shell am start -n com.devicehealth.app/.NativeHealthActivity >/dev/null 2>&1; sleep 10; }
mint_answer(){ # prefix -> 0 when the prompt was on screen and has been dealt with
  local p=$1 xy
  has "$p" "This phone gets a new key" || return 1
  xy=$(press "$p" "MAKE A NEW KEY")
  if [ -z "$xy" ] || [ "$xy" = "0 0" ]; then xy=$(fx "$p" "MAKE A NEW KEY"); fi
  if [ -z "$xy" ] || [ "$xy" = "0 0" ]; then echo "FAIL the mint prompt is on screen and MAKE A NEW KEY is not in the dump"; shot "$p-mintmiss"; return 0; fi
  adb shell input tap $xy; echo "TAP [MAKE A NEW KEY] at $xy"; sleep 8
  dump "$p-aftermint"
  if has "$p-aftermint" "This phone gets a new key"; then echo "FAIL the mint prompt is still on screen after the tap"; else echo "PASS mint prompt answered and gone"; fi
  return 0
}

echo "##### 0. sign in as A"
start
for i in 1 2 3 4 5; do adb shell input tap 500 400; sleep 1; done
step m01 8
dump s1
if has s1 "Username" || has s1 "Sign in"; then
  U=$(python3 $W/where.py $W/s1.xml class 'android.widget.EditText#0'); P=$(python3 $W/where.py $W/s1.xml class 'android.widget.EditText#1')
  adb shell input tap $U; sleep 1; adb shell input text "$PH_CI_USER"; sleep 1
  adb shell input tap $P; sleep 1; adb shell input text "$PH_CI_PASS"; sleep 1
  adb shell input keyevent 66; sleep 8
fi
dump mint 2
mint_answer mint
for i in 1 2 3 4; do dump lp$i 2; mint_answer lp$i && continue; break; done
start
for i in 1 2 3 4 5; do adb shell input tap 500 400; sleep 1; done
sleep 12
step chat 8
if has chat "Opening the chat"; then sleep 10; step chat 8; fi
dump req 3
if has req "Review requests carefully" || has req "Continue your chat"; then
  tapf req "Continue"; sleep 4; dump req-after 3
fi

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

echo "##### 1. A is not polling: the app is force-stopped"
adb shell am force-stop com.devicehealth.app; sleep 3
adb shell ps -A 2>/dev/null | grep -c devicehealth | sed 's/^/devicehealth processes while stopped: /'

echo "##### 2. B sends, over the worker's own API, as B"
BTOK=$(PH_BU="${PH_CI_USER_2:?}" PH_BP="${PH_CI_PASS_2:?}" jq -n '{username: env.PH_BU, password: env.PH_BP}' | \
  curl -fsS -X POST "$BASE/api/login" -H 'content-type: application/json' --data @- 2>/dev/null | jq -r '.token // empty')
if [ -z "$BTOK" ]; then echo "FAIL could not sign in as B"; exit 0; fi
STAMP=$(date +%s)
BSENT="probe before $STAMP"
jq -n --arg b "$BSENT" '{kind: "text", body: $b}' | \
  curl -fsS -X POST "$BASE/api/send" -H "Authorization: Bearer $BTOK" -H 'content-type: application/json' --data @- > $W/b-send.json 2>/dev/null
cat $W/b-send.json; echo
BID=$(jq -r '.message.id // .id // empty' $W/b-send.json 2>/dev/null)
echo "B's message: [$BSENT] worker id ${BID:-unknown}"

echo "##### 3. A comes back and sends its own message, which takes a higher id"
start
for i in 1 2 3 4 5; do adb shell input tap 500 400; sleep 1; done
sleep 12
step chat2 8
if has chat2 "Opening the chat"; then sleep 10; step chat2 8; fi
dump req2 2
if has req2 "Review requests carefully" || has req2 "Continue your chat"; then tapf req2 "Continue"; sleep 4; fi
dump comp 3
CT=$(python3 $W/where.py $W/comp.xml class 'android.widget.EditText#0')
if [ -z "$CT" ] || [ "$CT" = "0 0" ]; then
  CT=$(fx comp "Message composition")
fi
if [ -z "$CT" ] || [ "$CT" = "0 0" ]; then
  echo "FAIL no composer on A, so A could not send and the sequence is not proven"
  head -30 $W/comp-texts.txt; shot comp-miss; exit 0
fi
MY="probe mine $STAMP"
# `input text` treats a space as the end of the text: the spaces are sent as %s, which is what the
# input command reads as a space. Without this the composer got one word and the send proved nothing.
MYWIRE=$(printf '%s' "$MY" | sed 's/ /%s/g')
adb shell input tap $CT; sleep 1; adb shell input text "$MYWIRE"; sleep 2
adb shell input keyevent 66; sleep 6
step sent 4
if has sent "$MY"; then echo "PASS A's own message is on screen: [$MY]"; else echo "FAIL A's own message did not appear"; fi

echo "##### 4. A's next pass must still bring B's message in"
for i in $(seq 1 12); do
  sleep 5; dump recv$i 0
  if has recv$i "$BSENT"; then
    echo "PASS B's message arrived on A after $((i * 5))s: [$BSENT]"
    shot recv-ok
    break
  fi
done
# the loop above breaks on the first dump that holds the message; this checks that break really
# happened instead of reading a later dump that may never have been taken
if grep -qsF -- "$BSENT" $W/recv*-texts.txt; then
  echo "PASS B's message is in A's dumps: [$BSENT]"
else
  echo "FAIL B's message never arrived on A: [$BSENT]"
  shot recv-fail
fi
echo "--- A's screen at the end"
sed -n '1,40p' $W/recv12-texts.txt 2>/dev/null
adb shell 'cat /data/data/com.devicehealth.app/files/trace.txt 2>/dev/null' > $W/trace.txt 2>/dev/null || true
grep -aE "sync.now|sync.row-failed" $W/trace.txt | tail -20
adb logcat -d > $W/logcat-full.txt 2>/dev/null || true
ls $W
exit 0
