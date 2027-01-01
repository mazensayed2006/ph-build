#!/usr/bin/env bash
# WHICH THREAD THE SEND CALLBACKS ARRIVE ON - measured, not argued (1/1, QA's REJECT of 0d35ce94).
#
# The tree this runs on carries two Log.i lines, one at the top of ConversationFragment.onSendComplete
# and one at the top of the send's onError: SEND_CB onSendComplete thread=<name> and
# SEND_CB onError thread=<name>. This script installs that apk on one emulator, signs in with the CI
# account, opens the chat, sends one typed message, and prints every SEND_CB line logcat kept.
#
# It reads nothing else and asserts nothing else: the lines are the answer, and their absence is a red
# run rather than a note.
#
# Env: PH_CI_USER, PH_CI_PASS (the CI pair). The apk is the one already in /tmp/shots.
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
ring(){ adb shell 'cat /data/data/com.devicehealth.app/files/trace.txt 2>/dev/null' > $W/trace-$1.txt 2>/dev/null || true; }
mint_answer(){
  local p=$1 xy
  has "$p" "This phone gets a new key" || return 1
  xy=$(press "$p" "MAKE A NEW KEY"); if [ -z "$xy" ] || [ "$xy" = "0 0" ]; then xy=$(fx "$p" "MAKE A NEW KEY"); fi
  if [ -z "$xy" ] || [ "$xy" = "0 0" ]; then fail "the mint prompt is on screen and MAKE A NEW KEY is not in the dump"; shot "$p-mintmiss"; return 0; fi
  adb shell input tap $xy; echo "TAP [MAKE A NEW KEY] at $xy"; sleep 8
  dump "$p-aftermint"; has "$p-aftermint" "This phone gets a new key" && fail "the mint prompt is still there" || pass "mint prompt answered"
  return 0
}



# A SEND THAT IS VERIFIED, NOT ASSUMED. `input keyevent 66` was accepted by the composer as a newline
# in one run: the text stayed in the EditText, the "message is on the screen" check found it there and
# passed, and the offline path was never exercised. So the send is done twice over - Enter, then the
# send control if the words are still in the field - and the check is that they LEFT the field.
sendmsg(){ # dump-prefix text
  local p=$1 msg=$2 ct xy
  ct=$(python3 $W/where.py $W/$p.xml class 'android.widget.EditText#0')
  [ -z "$ct" ] || [ "$ct" = "0 0" ] && ct=$(fx $p "Message composition")
  if [ -z "$ct" ] || [ "$ct" = "0 0" ]; then fail "no composer on $p"; return 1; fi
  adb shell input tap $ct; sleep 1
  adb shell input text "$(printf '%s' "$msg" | sed 's/ /%s/g')"; sleep 2
  adb shell input keyevent 66; sleep 4
  dump $p-sent
  if grep -qF -- "$msg" $W/$p-sent-texts.txt 2>/dev/null && grep -q "EditText.*$msg" $W/$p-sent-texts.txt 2>/dev/null; then
    xy=$(press $p-sent "Send"); [ -z "$xy" ] || [ "$xy" = "0 0" ] && xy=$(fx $p-sent "Send")
    if [ -n "$xy" ] && [ "$xy" != "0 0" ]; then adb shell input tap $xy; echo "TAP [Send] at $xy"; else
      xy=$(python3 $W/where.py $W/$p-sent.xml rightbutton 2>/dev/null)
      [ -n "$xy" ] && [ "$xy" != "0 0" ] && { adb shell input tap $xy; echo "TAP [composer right control] at $xy"; }
    fi
    sleep 5; dump $p-sent
  fi
  if grep -q "EditText.*$msg" $W/$p-sent-texts.txt 2>/dev/null; then
    fail "the words are still in the composer: [$msg]"
    return 1
  fi
  pass "the words left the composer: [$msg]"
  return 0
}


# THE KEY-CHANGE DIALOG COVERS THE SCREEN. "The other phone has a new key ... ACCEPT THIS KEY" is the
# app doing its job: the peer's identity moved (every gate run mints one), and it asks before it
# trusts the new key. On these CI accounts the harness accepts it, then reads the screen again.
keydialog(){ # dump-prefix (one device)
  local p=$1 xy
  if has $p "ACCEPT THIS KEY"; then
    xy=$(press $p "ACCEPT THIS KEY"); [ -z "$xy" ] || [ "$xy" = "0 0" ] && xy=$(fx $p "ACCEPT THIS KEY")
    if [ -n "$xy" ] && [ "$xy" != "0 0" ]; then adb shell input tap $xy; echo "TAP [ACCEPT THIS KEY] at $xy"; sleep 4; dump $p 3; fi
  fi
}

# OURS: A PROOF THAT CANNOT FAIL ITS OWN RUN IS A CERTIFICATE, NOT A PROOF.
# On 31/12 this script printed six FAIL lines and the job came back green: nothing it says can be
# trusted until a FAIL is a non-zero exit. Every FAIL below goes through fail(), which counts.
FAILS=0
# the definitions themselves: the sed that converted every verdict to fail()/pass() rewrote these two
# lines as well, and a function that calls itself is a stack overflow - the run died with a
# Segmentation fault twice before the log showed which line it was.
fail(){ echo "FAIL $*"; FAILS=$((FAILS + 1)); }
pass(){ echo "PASS $*"; }
echo "##### 0. sign in WITH the network, put a row on the device, and prove the thread is local"
start
for i in 1 2 3 4 5; do adb shell input tap 500 400; sleep 1; done
step m01 8
dump s1
if has s1 "Username" || has s1 "Sign in"; then
  U=$(python3 $W/where.py $W/s1.xml class 'android.widget.EditText#0'); P=$(python3 $W/where.py $W/s1.xml class 'android.widget.EditText#1')
  adb shell input tap $U; sleep 1; adb shell input text "$PH_CI_USER"; sleep 1
  adb shell input tap $P; sleep 1; adb shell input text "$PH_CI_PASS"; sleep 1
  # THE FORM HAS A BUTTON, AND ENTER IS NOT IT. The run on 31/12 typed the right account and pressed
  # Enter: the form stayed, and every check after it measured a sign-in screen. The button is tapped,
  # and then the screen is read again to see whether it worked.
  xy=$(press s1 "Sign in"); [ -z "$xy" ] || [ "$xy" = "0 0" ] && xy=$(fx s1 "Sign in")
  if [ -n "$xy" ] && [ "$xy" != "0 0" ]; then adb shell input tap $xy; echo "TAP [Sign in] at $xy"; else
    echo "NOTE no Sign in button in the dump; falling back to Enter"
    adb shell input keyevent 66
  fi
  sleep 10
fi
dump after-signin 4
if has after-signin "Username" && has after-signin "Sign in"; then
  fail "the sign-in form is still on screen after the account was typed and the button pressed - nothing below can be measured"
  shot signin-stuck
  done_verdict
fi
dump mint 2; mint_answer mint
for i in 1 2 3 4; do dump lp$i 2; mint_answer lp$i && continue; break; done
start
for i in 1 2 3 4 5; do adb shell input tap 500 400; sleep 1; done
sleep 12
step chat 8
if has chat "Opening the chat"; then sleep 10; step chat 8; fi
dump req 3
if has req "Review requests carefully" || has req "Continue your chat"; then tapf req "Continue"; sleep 4; dump req-confirm 2; if has req-confirm "Accept"; then tapf req-confirm "Accept"; sleep 4; fi; fi
dump online-chat 4
shot online-chat
echo "--- stored text on screen before going offline:"; sed -n '1,12p' $W/online-chat-texts.txt

# A THREAD ON THE PHONE, NOT JUST A SCREEN THAT OPENED. Everything below measures what the app does
# with the rows the store already holds, so a run that reaches this point with nothing stored measures
# nothing. One message is sent with the network up, and the ring has to say the thread came from the
# store - chat.entry.local - before the phone is allowed to go offline.
SEED="online seed $(date +%s)"
sendmsg online-chat "$SEED" || true

echo "##### the send, with logcat cleared first so the two lines can only come from it"
adb logcat -c >/dev/null 2>&1 || true
MSG="cb thread $(date +%s)"
sendmsg online-chat "$MSG" || true
sleep 3
adb logcat -d -v brief > $W/logcat.txt 2>/dev/null || true
grep -F 'SEND_CB' $W/logcat.txt | tee $W/send-cb.txt || true
LINES=$(grep -c 'SEND_CB' $W/send-cb.txt 2>/dev/null || true)
echo "SEND_CB_LINES=${LINES:-0}"
if grep -q 'SEND_CB onSendComplete thread=' $W/send-cb.txt; then
  echo "SEND_CB_PROOF=present"
else
  echo "SEND_CB_PROOF=absent"
  FAILS=$((FAILS + 1))
fi
if [ "$FAILS" -eq 0 ]; then echo "SEND_CB_RUN=PASS"; exit 0; else echo "SEND_CB_RUN=FAIL ($FAILS failed)"; exit 1; fi
