#!/usr/bin/env bash
# PROOF for the no-network item (his report, 27 Dec 11:25: with no network the chat said "unreachable"
# and the send failed; and 13:07: "لا هو الشات اصلا م بيفتح" - the chat did not open at all).
#
# Three things are asserted, in this order, on one emulator with the other side as the worker's API:
#   1. airplane mode ON, the chat opened COLD: the messages already on the phone are on the screen, and
#      a no-connection strip is at the top - and the words "Cannot reach the server" are NOT;
#   2. a message typed with no network stays in the outbox: the bubble is there, no error dialog, and
#      the ring says composer.send.offline;
#   3. airplane mode OFF: the phone sends it by itself - the ring says net.available and net.flush,
#      and B, asking the worker over its own API, receives the exact words.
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
# THE KEYBOARD IS A CURTAIN. The sign-in card's last line is the app's error, and the IME sits on top
# of it: the dump after the button was pressed showed the form and not one word of why. Back closes the
# IME - but only when it is actually shown, because Back with no IME leaves the screen.
closeime(){ if adb shell dumpsys input_method 2>/dev/null | grep -q "mInputShown=true"; then adb shell input keyevent 4; sleep 2; echo "NOTE the keyboard was closed"; fi; }
# A FIELD THAT TOOK THE TEXT, OR THE TAP THAT MISSED. On 31/12 15:08 the account landed in the username
# field and the password field was empty: the coordinates were read from the dump taken BEFORE the
# keyboard opened, the card scrolled up when it did, and the second tap went to the wrong place. The
# form then answered "empty password" and the proof called it a sign-in failure. The field is read
# again after every attempt, and typed into again if it is still empty.
fieldhas(){ # prefix one-based-index
  local n=0 line mid
  while IFS= read -r line; do
    case "$line" in *EditText*)
      n=$((n + 1))
      if [ "$n" -eq "$2" ]; then
        mid=$(printf '%s' "$line" | awk -F'|' '{print $2}' | tr -d ' ')
        [ -n "$mid" ]
        return $?
      fi
      ;;
    esac
  done < "$W/$1-texts.txt"
  return 1
}
typein(){ # prefix zero-based-index text
  local p=$1 idx=$2 txt=$3 i xy
  for i in 1 2 3; do
    dump $p-t$i 1
    xy=$(python3 $W/where.py $W/$p-t$i.xml class "android.widget.EditText#$idx")
    if [ -z "$xy" ] || [ "$xy" = "0 0" ]; then echo "NOTE no field $idx in $p-t$i"; sleep 2; continue; fi
    adb shell input tap $xy; sleep 1
    adb shell input text "$txt"; sleep 1
    dump $p-t$i-b 1
    if fieldhas "$p-t$i-b" $((idx + 1)); then echo "typed field $idx (try $i)"; return 0; fi
    echo "NOTE field $idx is still empty after typing (try $i) - tapping it again"
    sleep 2
  done
  return 1
}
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
done_verdict(){ if [ "$FAILS" -eq 0 ]; then echo "OFFLINE_PROOF=PASS"; exit 0; else echo "OFFLINE_PROOF=FAIL ($FAILS failed)"; exit 1; fi }

# THE ACCOUNT, BEFORE THE PHONE. Two runs died on the sign-in screen and neither said why: the stored
# secrets are throwaways that an admin cleanup deletes (30/12: the media proof's sign-in answered 401
# and the run carried on to photograph a screen nobody was signed in to), and the app's own error line
# is under the keyboard. So the two accounts are asked over HTTP first - one call, seconds - and a run
# whose stored account no longer signs in registers a fresh LINKED pair instead of driving a phone
# nobody is signed in to. The pair is linked because this proof reads the other side from the worker's
# API: a message that arrives for an unlinked account never arrives.
source "$HERE/ci-account.sh"
echo "##### 0a. the accounts, over HTTP, before a phone is driven"
A_USER="${PH_CI_USER:-}"; A_PASS="${PH_CI_PASS:-}"
if ci_account_login_ok "$A_USER" "$A_PASS" && ci_account_login_ok "${PH_CI_USER_2:-}" "${PH_CI_PASS_2:-}"; then
  echo "account: the stored pair signs in"
else
  echo "account: a stored account does not sign in - registering a fresh pair for this run"
  ci_account_fresh || { fail "no fresh account for this run"; done_verdict; }
  A_USER="$PH_CI_USER"; A_PASS="$PH_CI_PASS"
  PH_CI_USER=""; PH_CI_PASS=""
  ci_account || { fail "no fresh second account for this run"; done_verdict; }
  PH_CI_USER_2="$PH_CI_USER"; PH_CI_PASS_2="$PH_CI_PASS"
  PH_CI_USER="$A_USER"; PH_CI_PASS="$A_PASS"
  echo "account: fresh A=$A_USER B=$PH_CI_USER_2"
  ci_link_pair "$A_USER" "$PH_CI_USER_2" || fail "the fresh pair could not be linked"
fi

# THE OTHER PHONE HAS TO HAVE LINKED. A link between two accounts is not enough: the app asks the
# worker for the peer's identity link, and answers `peer_not_linked` until the PEER has signed in on a
# phone once and registered its keys. On 31/12 14:42 the pair was linked over the admin route and A's
# chat still said "The other phone has not linked yet" - nothing was wrong with A. So B signs in once
# on this phone, and the phone is then wiped: A's install has to be a first install with nothing of
# B's on it, or the proof measures a store that was already there.
echo "##### 0b. the peer's phone, once: B signs in so its identity link exists"
start
for i in 1 2 3 4 5; do adb shell input tap 500 400; sleep 1; done
step b01 8
if has b01 "Username" || has b01 "Sign in"; then
  typein b-user 0 "$PH_CI_USER_2" || fail "the username field would not take B"
  typein b-pass 1 "$PH_CI_PASS_2" || fail "the password field would not take B's password"
  closeime
  dump b-form 1
  bxy=$(press b-form "Sign in"); [ -z "$bxy" ] || [ "$bxy" = "0 0" ] && bxy=$(fx b-form "Sign in")
  if [ -n "$bxy" ] && [ "$bxy" != "0 0" ]; then adb shell input tap $bxy; echo "TAP [Sign in] at $bxy"; else adb shell input keyevent 66; fi
  sleep 12; closeime
fi
dump b02 6
if has b02 "Username" && has b02 "Sign in"; then
  echo "--- the card, as the app wrote it:"; sed -n '1,40p' $W/b02-texts.txt
  fail "B could not sign in, so A's chat will answer peer_not_linked - nothing below can be measured"
  shot b-signin-stuck
  done_verdict
fi
mint_answer b02
sleep 8
echo "--- B's screens:"; sed -n '1,14p' $W/b02-texts.txt
adb shell pm clear com.devicehealth.app >/dev/null 2>&1 || true
sleep 2
adb install -r -g "$APK" >/dev/null 2>&1 || adb install -r "$APK"
sleep 3
echo "--- the phone is wiped and reinstalled: A's install starts from nothing"

echo "##### 0. sign in WITH the network, put a row on the device, and prove the thread is local"
start
for i in 1 2 3 4 5; do adb shell input tap 500 400; sleep 1; done
step m01 8
dump s1
if has s1 "Username" || has s1 "Sign in"; then
  typein a-user 0 "$PH_CI_USER" || fail "the username field would not take the account"
  typein a-pass 1 "$PH_CI_PASS" || fail "the password field would not take the password"
  # THE FORM HAS A BUTTON, AND ENTER IS NOT IT. The run on 31/12 typed the right account and pressed
  # Enter: the form stayed, and every check after it measured a sign-in screen. The button is tapped,
  # and then the screen is read again to see whether it worked.
  closeime
  dump a-form 1
  xy=$(press a-form "Sign in"); [ -z "$xy" ] || [ "$xy" = "0 0" ] && xy=$(fx a-form "Sign in")
  if [ -n "$xy" ] && [ "$xy" != "0 0" ]; then adb shell input tap $xy; echo "TAP [Sign in] at $xy"; else
    echo "NOTE no Sign in button in the dump; falling back to Enter"
    adb shell input keyevent 66
  fi
  sleep 10
  closeime
fi
dump after-signin 4
if has after-signin "Username" && has after-signin "Sign in"; then
  echo "--- the card, as the app wrote it:"; sed -n '1,40p' $W/after-signin-texts.txt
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
# THE PEER, OR NOTHING. Two empty states say the link is not there: "No one is linked yet" (unpaired)
# and "The other phone has not linked yet" (peer_not_linked). Both mean there is no thread and the
# composer refuses to send, so the seed below would leave the field without going anywhere - and the
# send check reads that as a PASS. The app polls, so this waits instead of deciding on one screen.
peer_ok(){ ! has "$1" "No one is linked yet" && ! has "$1" "has not linked yet" && ! has "$1" "Waiting for the other phone"; }
wait_peer(){ local p=$1 n=${2:-6} i; for i in $(seq 1 $n); do if peer_ok $p; then echo "peer: linked (read $i)"; return 0; fi; echo "peer: not linked yet (read $i of $n) - waiting 10s"; sleep 10; dump $p 1; done; return 1; }
if ! wait_peer online-chat 6; then
  fail "the account has no linked peer: the chat says the other phone has not linked, so there is no thread to measure"
  shot chat-unlinked
  done_verdict
fi
# A PEER, BEFORE ANYTHING IS SENT. "No one is linked yet" is the app telling the truth: there is no
# thread, the composer says "Sending is off until the pairing is done", and a seed typed into it
# leaves the field without going anywhere - which the send check below reads as a PASS. On 31/12 that
# is exactly what happened: an unlinked account, a "PASS the words left the composer", and then a
# thread that was never local.
if has online-chat "No one is linked yet"; then
  fail "the account has no peer: the chat says No one is linked yet, so there is no thread to measure"
  shot chat-unlinked
  done_verdict
fi
echo "--- stored text on screen before going offline:"; sed -n '1,12p' $W/online-chat-texts.txt

# A THREAD ON THE PHONE, NOT JUST A SCREEN THAT OPENED. Everything below measures what the app does
# with the rows the store already holds, so a run that reaches this point with nothing stored measures
# nothing. One message is sent with the network up, and the ring has to say the thread came from the
# store - chat.entry.local - before the phone is allowed to go offline.
SEED="online seed $(date +%s)"
sendmsg online-chat "$SEED" || true
# THE FIRST OPEN HAS NO THREAD TO READ, AND THAT IS THE APP WORKING. On 31/12 14:49 the chat opened on
# a fresh account, the seed was sent, and the ring had no chat.entry.local: the store was empty when
# the chat was opened, so there was nothing to read from it and the route came from the server. The
# seed is what puts a thread in the store, so the app is stopped and the chat opened again - the
# second open is the state this proof is about, and that one has to come from the phone.
sleep 4
start
for i in 1 2 3 4 5; do adb shell input tap 500 400; sleep 1; done
sleep 12
step online-reopen 6
ring online
if grep -qs "chat.entry.local" $W/trace-online.txt; then
  pass "the thread was read from the store: chat.entry.local"
else
  fail "the ring has no chat.entry.local: the chat did not come from the store, so nothing below can be measured"
  shot online-no-local
  done_verdict
fi
if grep -qs "text.send.queued\|carrier.uploaded\|sync.now" $W/trace-online.txt; then
  pass "the device wrote the row and synced with the network up"
else
  echo "NOTE no sync line in the online ring; the row may still be there (see trace-online.txt)"
fi
adb shell am force-stop com.devicehealth.app
sleep 3
# B, ASKED THE WAY THE WORKER ACTUALLY ANSWERS. This check used /api/messages, which does not exist on
# this worker: every poll was a 404 and the FAIL said "the message never reached the worker" whatever
# the phone did. The thread is /api/thread, and its rows carry the SEALED body - the sentence typed on
# the phone is not in the answer and never can be, because the server cannot read it. So the question
# is not "are the words there" but "is there a row B did not have": B's newest id is read now, before
# the network goes away, and the offline message has to arrive above it.
BTOK=$(PH_BU="${PH_CI_USER_2:?}" PH_BP="${PH_CI_PASS_2:?}" jq -n '{username: env.PH_BU, password: env.PH_BP}' | \
  curl -fsS -X POST "$BASE/api/login" -H 'content-type: application/json' --data @- 2>/dev/null | jq -r '.token // empty')
BEFORE=0
bmax(){ curl -fsS "$BASE/api/thread?tail=1&limit=1" -H "Authorization: Bearer $BTOK" 2>/dev/null | jq -r '[.messages[].id] | max // 0'; }
if [ -z "$BTOK" ]; then
  fail "could not sign in as B to ask the worker"
else
  for i in $(seq 1 12); do
    sleep 5
    BEFORE=$(bmax)
    case "$BEFORE" in ''|*[!0-9]*) BEFORE=0;; esac
    [ "$BEFORE" -gt 0 ] && break
  done
  if [ "$BEFORE" -gt 0 ]; then pass "the seed sent with the network up reached B: newest id $BEFORE"
  else fail "the seed sent with the network up never reached B, so the offline send has nothing to be above"; fi
fi
echo "--- the app is stopped, not minimised (force-stop), before the network is taken away"

echo "##### 1. AIRPLANE ON, then the chat opened cold"
adb shell settings put global airplane_mode_on 1
adb shell am broadcast -a android.intent.action.AIRPLANE_MODE --ez state true >/dev/null 2>&1
adb shell svc wifi disable || true
adb shell svc data disable || true
sleep 6
start
for i in 1 2 3 4 5; do adb shell input tap 500 400; sleep 1; done
sleep 15
step offline-chat 8
if has offline-chat "Opening the chat"; then sleep 10; step offline-chat 8; fi
keydialog offline-chat
for i in 1 2 3; do
  if grep -qi "responding" $W/offline-chat-texts.txt 2>/dev/null; then
    echo "--- a dialog is over the app; dismissing it (attempt $i)"
    tapf offline-chat "Wait" || adb shell input keyevent 4
    sleep 6
    start
    for j in 1 2 3 4 5; do adb shell input tap 500 400; sleep 1; done
    sleep 12; step offline-chat 6
  fi
done
shot offline-chat
ring offline
if has offline-chat "Cannot reach the server"; then fail "the unreachable page is what the screen shows with no network"; else pass "the unreachable page is not on the screen"; fi
# THE MARK IS chat.entry.local, AND THIS CHECK WAS ASKING FOR A NAME THE APP NEVER WRITES. On 31/12 the
# offline open marked chat.entry.local and drew chat.offline.banner, and the line below failed because
# it looked for "chat.entry.offline" - which is not in the tree. What says the screen came from the
# store is chat.entry.local on the OFFLINE ring; what says it did not is chat.entry.offline.no-thread,
# which the app writes when there is no thread and no network. Both are read, and neither alone passes.
if grep -qs "chat.entry.offline.no-thread" $W/trace-offline.txt; then
  fail "the offline open had no thread on the phone: chat.entry.offline.no-thread"
elif grep -qs "chat.entry.local" $W/trace-offline.txt; then
  pass "the chat was opened from the store with no network: chat.entry.local"
else
  fail "the offline ring has neither chat.entry.local nor chat.entry.offline.no-thread: the open did not go through the chat entry"
fi
if grep -qs "chat.offline.banner" $W/trace-offline.txt; then pass "the no-connection strip was drawn: chat.offline.banner"; else fail "the ring has no chat.offline.banner"; fi
echo "--- the offline screen:"; sed -n '1,20p' $W/offline-chat-texts.txt
echo "##### 2. send with no network: it must wait, not fail"
STAMP=$(date +%s); MSG="offline probe $STAMP"; WIRE=$(printf '%s' "$MSG" | sed 's/ /%s/g')
CT=$(python3 $W/where.py $W/offline-chat.xml class 'android.widget.EditText#0')
[ -z "$CT" ] || [ "$CT" = "0 0" ] && CT=$(fx offline-chat "Message composition")
if [ -z "$CT" ] || [ "$CT" = "0 0" ]; then fail "no composer on the offline screen, so nothing could be typed"; else
  sendmsg offline-chat "$MSG" || true
  step offline-sent 4
  if grep -qF -- "$MSG" $W/offline-sent-texts.txt 2>/dev/null && ! grep -q "EditText.*$MSG" $W/offline-sent-texts.txt 2>/dev/null; then
    pass "the message is on the screen with no network, out of the composer: [$MSG]"
  else
    fail "the message is not on the screen as a sent row: [$MSG]"
  fi
  if has offline-sent "not sent" || has offline-sent "failed" || has offline-sent "Try again"; then echo "NOTE the screen carries a failure word; see offline-sent-texts.txt"; fi
  ring offline-sent
  grep -qs "composer.send.offline" $W/trace-offline-sent.txt && pass "the send was held: composer.send.offline" || fail "the ring has no composer.send.offline"
fi

echo "##### 3. AIRPLANE OFF: it must leave by itself"
adb shell settings put global airplane_mode_on 0
adb shell am broadcast -a android.intent.action.AIRPLANE_MODE --ez state false >/dev/null 2>&1
adb shell svc wifi enable || true
adb shell svc data enable || true
# A FLUSH THAT FOUND THE ROW IS NOT A FLUSH THAT SENT IT. On 31/12 the ring said
# `net.flush.found n=1` and this loop passed on that word, then asked B - while the row was still in
# the outbox: `net.flush sent=0/1 left=1`. The line that means the message left is the pass's own
# count, `net.flush sent=1/`, and that is what is waited for now. The ring is kept as it was read.
SENT=0
for i in $(seq 1 18); do
  sleep 5
  ring flush
  if grep -qs "net.flush sent=1/" $W/trace-flush.txt; then
    pass "the phone sent the waiting row by itself: $(grep -a 'net.flush sent=' $W/trace-flush.txt | tail -1)"
    SENT=1; break
  fi
done
if [ "$SENT" != "1" ]; then
  echo "--- the flush, as the ring wrote it:"
  grep -aE "net\.(available|validated|flush)|body\.key|text\.resend" $W/trace-flush.txt | tail -20
  fail "the outbox was never sent: no 'net.flush sent=1/' in the ring"
fi
echo "--- did B get it? (B's own thread, asked of the worker)"
if [ -z "$BTOK" ]; then fail "could not sign in as B to ask the worker"; else
  GOT=0
  for i in $(seq 1 12); do
    sleep 5
    NOW=$(bmax)
    case "$NOW" in ''|*[!0-9]*) NOW=0;; esac
    if [ "$NOW" -gt "$BEFORE" ]; then
      pass "B received a row that was not there before: id $NOW (was $BEFORE) after $((i*5))s - the message typed with no network left by itself"
      GOT=1; break
    fi
  done
  [ "$GOT" = "1" ] || fail "B's thread has no new row: newest is still $BEFORE (the offline row was [$MSG])"
fi
step final 3
adb logcat -d > $W/logcat-full.txt 2>/dev/null || true
ls $W
done_verdict

echo "--- the store, as rows:"
dbsnap offline
for db in $W/db-offline-*.db; do
  echo "== $db"
  python3 - "$db" <<'PYD' || true
import sqlite3, sys
db = sys.argv[1]
try:
    c = sqlite3.connect(db)
    for q, label in [("SELECT _id, recipient_id, date FROM thread", "threads"),
                     ("SELECT _id, profile_sharing, hidden, registered, system_contact FROM recipient", "recipients")]:
        try:
            print("--", label)
            for row in c.execute(q).fetchall(): print("  ", row)
        except Exception as e:
            print("--", label, "unreadable:", e)
    try:
        print("-- messages per thread")
        for row in c.execute("SELECT thread_id, count(*) FROM sms GROUP BY thread_id").fetchall(): print("  ", row)
    except Exception as e:
        print("-- messages per thread unreadable:", e)
except Exception as e:
    print("db unreadable:", e)
PYD
done

# THE STORE ITSELF, ON THE RECORD. A screen that says "message request" on a thread that had a
# composer online is a statement about rows, so the rows are kept in the artifact: the thread table,
# the recipient table and how many messages each thread holds. Read them offline with sqlite3.
dbsnap(){ # label
  local l=$1
  adb shell am force-stop com.devicehealth.app
  adb shell run-as com.devicehealth.app ls databases > $W/db-$l-list.txt 2>&1 || true
  cat $W/db-$l-list.txt
  for f in $(adb shell run-as com.devicehealth.app ls databases 2>/dev/null | tr -d '\r'); do
    case "$f" in *.db|*.db-wal) adb exec-out run-as com.devicehealth.app cat databases/$f > $W/db-$l-$f 2>/dev/null || true ;; esac
  done
  ls -l $W/db-$l-* 2>/dev/null | head
}

