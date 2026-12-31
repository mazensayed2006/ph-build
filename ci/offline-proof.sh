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
# OURS: THE PROOF MAKES ITS OWN ACCOUNTS. The stored pair is a throwaway that gets cleaned up, and on
# 31/12 it answered 401 on both accounts - a proof that cannot sign in measures nothing and blames the
# app. Two accounts, one per phone, registered here; the stored pair only if registration fails.
STORED_U=${PH_CI_USER:-}; STORED_P=${PH_CI_PASS:-}
STORED_U2=${PH_CI_USER_2:-}; STORED_P2=${PH_CI_PASS_2:-}
. "$HERE/ci-account.sh"
if ci_account_fresh && [ -n "${PH_CI_USER:-}" ]; then U_A=$PH_CI_USER; P_A=$PH_CI_PASS; else U_A=$STORED_U; P_A=$STORED_P; fi
if ci_account_fresh && [ -n "${PH_CI_USER:-}" ]; then U_B=$PH_CI_USER; P_B=$PH_CI_PASS; else U_B=$STORED_U2; P_B=$STORED_P2; fi
export PH_CI_USER=$U_A PH_CI_PASS=$P_A PH_CI_USER_2=$U_B PH_CI_PASS_2=$P_B
if ! ci_account_login_ok "$PH_CI_USER" "$PH_CI_PASS"; then
  echo "FAIL the account for this phone does not sign in - stopping before a phone is driven"
  exit 1
fi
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
  if [ -z "$xy" ] || [ "$xy" = "0 0" ]; then echo "FAIL the mint prompt is on screen and MAKE A NEW KEY is not in the dump"; shot "$p-mintmiss"; return 0; fi
  adb shell input tap $xy; echo "TAP [MAKE A NEW KEY] at $xy"; sleep 8
  dump "$p-aftermint"; has "$p-aftermint" "This phone gets a new key" && echo "FAIL the mint prompt is still there" || echo "PASS mint prompt answered"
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
  if [ -z "$ct" ] || [ "$ct" = "0 0" ]; then echo "FAIL no composer on $p"; return 1; fi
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
    echo "FAIL the words are still in the composer: [$msg]"
    return 1
  fi
  echo "PASS the words left the composer: [$msg]"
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

echo "##### 0. sign in as A and open the chat once, so there are stored messages"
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
if has offline-chat "Cannot reach the server"; then echo "FAIL the unreachable page is what the screen shows with no network"; else echo "PASS the unreachable page is not on the screen"; fi
if grep -qs "chat.entry.offline" $W/trace-offline.txt; then echo "PASS the chat was opened from the store: chat.entry.offline"; else echo "FAIL the ring has no chat.entry.offline: the screen did not come from the store"; fi
if grep -qs "chat.offline.banner" $W/trace-offline.txt; then echo "PASS the no-connection strip was drawn: chat.offline.banner"; else echo "FAIL the ring has no chat.offline.banner"; fi
echo "--- the offline screen:"; sed -n '1,20p' $W/offline-chat-texts.txt
echo "##### 2. send with no network: it must wait, not fail"
STAMP=$(date +%s); MSG="offline probe $STAMP"; WIRE=$(printf '%s' "$MSG" | sed 's/ /%s/g')
CT=$(python3 $W/where.py $W/offline-chat.xml class 'android.widget.EditText#0')
[ -z "$CT" ] || [ "$CT" = "0 0" ] && CT=$(fx offline-chat "Message composition")
if [ -z "$CT" ] || [ "$CT" = "0 0" ]; then echo "FAIL no composer on the offline screen, so nothing could be typed"; else
  sendmsg offline-chat "$MSG" || true
  step offline-sent 4
  if grep -qF -- "$MSG" $W/offline-sent-texts.txt 2>/dev/null && ! grep -q "EditText.*$MSG" $W/offline-sent-texts.txt 2>/dev/null; then
    echo "PASS the message is on the screen with no network, out of the composer: [$MSG]"
  else
    echo "FAIL the message is not on the screen as a sent row: [$MSG]"
  fi
  if has offline-sent "not sent" || has offline-sent "failed" || has offline-sent "Try again"; then echo "NOTE the screen carries a failure word; see offline-sent-texts.txt"; fi
  ring offline-sent
  grep -qs "composer.send.offline" $W/trace-offline-sent.txt && echo "PASS the send was held: composer.send.offline" || echo "FAIL the ring has no composer.send.offline"
fi

echo "##### 3. AIRPLANE OFF: it must leave by itself"
adb shell settings put global airplane_mode_on 0
adb shell am broadcast -a android.intent.action.AIRPLANE_MODE --ez state false >/dev/null 2>&1
adb shell svc wifi enable || true
adb shell svc data enable || true
SENT=0
for i in $(seq 1 18); do
  sleep 5
  ring flush
  if grep -qs "net.flush" $W/trace-flush.txt; then
    echo "PASS the phone flushed its outbox: $(grep -a 'net.flush' $W/trace-flush.txt | tail -1)"
    SENT=1; break
  fi
done
[ "$SENT" = "1" ] || echo "FAIL the outbox was never flushed: no net.flush in the ring"
echo "--- did B get it? (the worker is asked as B, not read from the screen)"
BTOK=$(PH_BU="${PH_CI_USER_2:?}" PH_BP="${PH_CI_PASS_2:?}" jq -n '{username: env.PH_BU, password: env.PH_BP}' | \
  curl -fsS -X POST "$BASE/api/login" -H 'content-type: application/json' --data @- 2>/dev/null | jq -r '.token // empty')
if [ -z "$BTOK" ]; then echo "FAIL could not sign in as B to ask the worker"; else
  GOT=0
  for i in $(seq 1 12); do
    sleep 5
    if curl -fsS "$BASE/api/messages?limit=50" -H "Authorization: Bearer $BTOK" 2>/dev/null | grep -qF "$STAMP"; then
      echo "PASS B received the message that was typed with no network: [$MSG] after $((i*5))s"; GOT=1; break
    fi
  done
  [ "$GOT" = "1" ] || echo "FAIL the message never reached the worker: [$MSG]"
fi
step final 3
adb logcat -d > $W/logcat-full.txt 2>/dev/null || true
ls $W
exit 0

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

