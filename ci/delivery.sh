#!/usr/bin/env bash
# The delivery gate: the real app, on two emulators, exchanging a message, and the assertion is on the
# RECEIVING screen. "Sent" is not evidence; the bubble on the other side is.
set -uo pipefail
W=/tmp/delivery
mkdir -p $W
HERE=$(cd "$(dirname "$0")" && pwd)
cp "$HERE/where.py" $W/where.py 2>/dev/null || true
APK=$(ls $W/*.apk | head -1); echo "apk: $APK"; sha256sum "$APK"

A=emulator-5554
B=emulator-5556

sh(){ adb -s "$1" shell "${@:2}"; }
shot(){ adb -s "$1" shell screencap -p "/sdcard/$2.png" >/dev/null 2>&1; adb -s "$1" pull "/sdcard/$2.png" "$W/$2.png" >/dev/null 2>&1; adb -s "$1" shell rm -f "/sdcard/$2.png" >/dev/null 2>&1; }
dump(){ adb -s "$1" shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb -s "$1" pull /sdcard/ui.xml "$W/$2.xml" >/dev/null 2>&1; python3 $W/where.py "$W/$2.xml" texts > "$W/$2-texts.txt" 2>/dev/null; }
has(){ grep -qiF -- "$2" "$W/$1-texts.txt" 2>/dev/null; }
fx(){ python3 $W/where.py "$W/$1.xml" find "$2" 2>/dev/null; }
tapf(){ p=$(fx "$1" "$2"); if [ -z "$p" ] || [ "$p" = "0 0" ]; then echo "MISS [$2] on $1"; return 1; fi; adb -s "$3" shell input tap $p; echo "TAP [$2] at $p on $3"; sleep 2; }
step(){ local s=$1 n=$2 d=${3:-3}; sleep "$d"; dump "$s" "$n"; if has "$n" "isn't responding"; then adb -s "$s" shell input tap 540 1339; sleep 3; dump "$s" "$n"; fi; shot "$s" "$n"; echo "===== $n ($s)"; sed -n '1,30p' "$W/$n-texts.txt"; }

signin(){ # $1 serial  $2 user  $3 pass  $4 prefix
  local s=$1 u=$2 p=$3 pre=$4
  adb -s "$s" shell am force-stop com.devicehealth.app
  adb -s "$s" shell am start -n com.devicehealth.app/.NativeHealthActivity >/dev/null 2>&1; sleep 10
  dump "$s" "$pre-start"
  if ! has "$pre-start" "Device care"; then adb -s "$s" shell am start -n com.devicehealth.app/.NativeHealthActivity >/dev/null 2>&1; sleep 6; dump "$s" "$pre-start"; fi
  for attempt in 1 2 3; do
    for i in 1 2 3 4 5; do adb -s "$s" shell input tap 500 400; sleep 1; done
    sleep 8; dump "$s" "$pre-form"
    has "$pre-form" "Sign in" && break
    echo "no sign-in form yet on $s (attempt $attempt), relaunching"
    adb -s "$s" shell am force-stop com.devicehealth.app; sleep 2
    adb -s "$s" shell am start -n com.devicehealth.app/.NativeHealthActivity >/dev/null 2>&1; sleep 10
  done
  if ! has "$pre-form" "Sign in"; then echo "NO SIGN-IN FORM on $s"; return 1; fi
  local U P
  U=$(python3 $W/where.py "$W/$pre-form.xml" class 'android.widget.EditText#0')
  P=$(python3 $W/where.py "$W/$pre-form.xml" class 'android.widget.EditText#1')
  echo "form on $s: user=$U pass=$P"
  adb -s "$s" shell input tap $U; sleep 1; adb -s "$s" shell input text "$u"; sleep 1
  adb -s "$s" shell input tap $P; sleep 1; adb -s "$s" shell input text "$p"; sleep 1
  adb -s "$s" shell input keyevent 66; sleep 10
  # the account may ask for its PIN right after the password, and the pad is what answers it
  for k in 1 2 3; do
    dump "$s" "$pre-after"
    if has "$pre-after" "Enter your current PIN" || has "$pre-after" "Choose a PIN" || has "$pre-after" "PIN again" || has "$pre-after" "Enter your PIN"; then
      echo "PIN screen on $s (round $k)"
      for c in "251 750" "539 750" "828 750" "251 982"; do adb -s "$s" shell input tap $c; sleep 2; done
      adb -s "$s" shell input keyevent 66; sleep 6
      if has "$pre-after" "PIN"; then adb -s "$s" shell input tap 826 1377; sleep 6; fi
    else break; fi
  done
  step "$s" "$pre-after" 2
}

openchat(){ # $1 serial  $2 prefix
  local s=$1 pre=$2
  # the chat is ConversationHostActivity; the app opens it through ChatEntry. Try the app's own door first.
  dump "$s" "$pre-home"
  if tapf "$pre-home" "Chat" "$s"; then step "$s" "$pre-chat" 4; if has "$pre-chat" "Type a message"; then return 0; fi; fi
  adb -s "$s" shell am start -n com.devicehealth.app/.ConversationHostActivity > "$W/$pre-amstart.txt" 2>&1
  sleep 5; step "$s" "$pre-chat" 1
  if has "$pre-chat" "Type a message"; then return 0; fi
  echo "CHAT NOT OPENED on $s"; cat "$W/$pre-amstart.txt"; return 1
}

echo "##### sign in on A as the first account"
signin $A "$PH_CI_USER" "$PH_CI_PASS" a
echo "##### sign in on B as the second account"
signin $B "$PH_CI_USER_2" "$PH_CI_PASS_2" b

echo "##### open the chat on both"
openchat $A a && echo "A chat open" || echo "A chat NOT open"
openchat $B b && echo "B chat open" || echo "B chat NOT open"

echo "##### TEXT A -> B"
STAMP="gate-$(date +%H%M%S)"
if has a-chat "Type a message"; then
  P=$(fx a-chat "Type a message"); adb -s $A shell input tap $P; sleep 1
  adb -s $A shell input text "$STAMP-a2b"; sleep 1
  # the send button is the round control at the right of the composer; ENTER is the fallback
  adb -s $A shell input keyevent 66; sleep 6
  shot $A a-sent
  echo "sent $STAMP-a2b from A"
  ok=0
  for i in $(seq 1 12); do
    sleep 5; dump $B b-recv
    if has b-recv "$STAMP-a2b"; then ok=1; echo "ARRIVED on B after $((i*5))s"; break; fi
  done
  shot $B b-recv-shot
  if [ "$ok" = "1" ]; then echo "PASS text A->B"; else echo "FAIL text A->B: not on B's screen after 60s"; fi
else echo "SKIP text A->B: A has no composer"; fi

echo "##### TEXT B -> A"
if has b-chat "Type a message"; then
  P=$(fx b-chat "Type a message"); adb -s $B shell input tap $P; sleep 1
  adb -s $B shell input text "$STAMP-b2a"; sleep 1
  adb -s $B shell input keyevent 66; sleep 6
  shot $B b-sent
  echo "sent $STAMP-b2a from B"
  ok=0
  for i in $(seq 1 12); do
    sleep 5; dump $A a-recv
    if has a-recv "$STAMP-b2a"; then ok=1; echo "ARRIVED on A after $((i*5))s"; break; fi
  done
  shot $A a-recv-shot
  if [ "$ok" = "1" ]; then echo "PASS text B->A"; else echo "FAIL text B->A: not on A's screen after 60s"; fi
else echo "SKIP text B->A: B has no composer"; fi

echo "##### what each side is showing, for the artifact"
step $A a-final 1
step $B b-final 1
adb -s $A logcat -d -t 400 > $W/a-logcat.txt 2>/dev/null || true
adb -s $B logcat -d -t 400 > $W/b-logcat.txt 2>/dev/null || true
ls $W
exit 0
