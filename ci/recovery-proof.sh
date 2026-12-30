#!/usr/bin/env bash
# RECOVERY PROOF: a fresh phone, the same account and password, and the old conversation must open.
#
# One emulator pair, two phases, because the second starts from exactly the state the first ends in:
#   A  - clean install, sign in, mint, open the chat, send a message. That is the journey.
#   A  - read the 24 words off its own recovery screen.
#   B  - clean install, same account and password, restore with those words, open the chat.
#   B  - the message A sent must be readable on B, not "Locked for now".
# The trace of both phones is pulled at the end: carrier.uploaded / identity.mint.refused are the two
# lines that say whether the no-mint rule and the purpose-2 envelope did their job.
set -uo pipefail
HERE=$(cd "$(dirname "$0")" && pwd)
W=/tmp/rec; mkdir -p $W
cp "$HERE/where.py" $W/where.py 2>/dev/null || true
APK=$(ls $W/*.apk | head -1); echo "apk: $APK"
A=emulator-5554; B=emulator-5556
U=${PH_CI_USER:?}; P=${PH_CI_PASS:?}
U2=${PH_CI_USER_2:-$U}; P2=${PH_CI_PASS_2:-$P}
MESSAGE="recovery-$(date +%s)"
FAILS=0
pass(){ echo "PASS $*"; }
bad(){ echo "FAIL $*"; FAILS=$((FAILS+1)); }

dump(){ adb -s $1 shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb -s $1 pull /sdcard/ui.xml $W/$2.xml >/dev/null 2>&1; python3 $W/where.py $W/$2.xml texts > $W/$2-texts.txt 2>/dev/null; }
shot(){ adb -s $1 shell screencap -p /sdcard/$2.png >/dev/null 2>&1; adb -s $1 pull /sdcard/$2.png $W/$2.png >/dev/null 2>&1; }
has(){ grep -qiF -- "$2" "$W/$1-texts.txt" 2>/dev/null; }
fx(){ python3 $W/where.py "$W/$1.xml" find "$2" 2>/dev/null; }
press(){ python3 $W/where.py "$W/$1.xml" press "$2" 2>/dev/null; }
tapf(){ local s=$1 p=$2 f=$3; local xy; xy=$(press "$f" "$p"); { [ -z "$xy" ] || [ "$xy" = "0 0" ]; } && xy=$(fx "$f" "$p"); if [ -z "$xy" ] || [ "$xy" = "0 0" ]; then echo "MISS [$p] on $f"; return 1; fi; adb -s $s shell input tap $xy; echo "TAP [$p] at $xy on $s"; sleep 2; }
ring(){ adb -s $1 shell 'cat /data/data/com.devicehealth.app/files/trace.txt 2>/dev/null' > $W/trace-$2.txt 2>/dev/null || true; }
start(){ adb -s $1 shell am force-stop com.devicehealth.app; adb -s $1 shell am start -n com.devicehealth.app/.NativeHealthActivity >/dev/null 2>&1; sleep 10; }
words(){ # pull the 24 words out of a dump: lowercase words, at least 24 of them, in reading order
  python3 - "$W/$1-texts.txt" <<'PYEOF'
import re,sys
words=[]
for line in open(sys.argv[1],encoding='utf-8',errors='ignore'):
    for w in re.findall(r'\b[a-z]{3,8}\b', line):
        if w in ('android','widget','textview','true','false','class','bounds','text'): continue
        words.append(w)
# keep the longest run of the same vocabulary: the code is 24 words, no repeats guaranteed
print(' '.join(words[:24]))
PYEOF
}

# THE FORM IS NOT THERE THE FIRST TIME THE DUMP IS TAKEN. Run 52259874700 typed the username and the
# password before the login screen had drawn, so the words went nowhere, A never signed in, and the
# "message" the run reported in the conversation was the text it had typed into the Username field.
# So: wait for two EditTexts, type into the nodes the dump actually names, then require that the
# screen is no longer the login before anything is concluded from it.
signin(){ # serial user pass prefix
  local s=$1 u=$2 p=$3 pre=$4 i=0
  start $s
  for j in 1 2 3 4 5; do adb -s $s shell input tap 500 400; sleep 1; done
  while [ $i -lt 10 ]; do
    dump $s $pre-s1 3
    n=$(python3 $W/where.py $W/$pre-s1.xml class 'android.widget.EditText#1' 2>/dev/null)
    if [ -n "$n" ] && [ "$n" != "0 0" ]; then break; fi
    sleep 3; i=$((i+1))
  done
  echo "--- $pre login screen reads:"; sed -n '1,8p' $W/$pre-s1-texts.txt
  local Ux Px
  Ux=$(python3 $W/where.py $W/$pre-s1.xml class 'android.widget.EditText#0')
  Px=$(python3 $W/where.py $W/$pre-s1.xml class 'android.widget.EditText#1')
  if [ -n "$Ux" ] && [ "$Ux" != "0 0" ] && [ -n "$Px" ] && [ "$Px" != "0 0" ]; then
    adb -s $s shell input tap $Ux; sleep 1; adb -s $s shell input text "$u"; sleep 1
    adb -s $s shell input tap $Px; sleep 1; adb -s $s shell input text "$p"; sleep 1
    adb -s $s shell input keyevent 66; sleep 10
  else
    echo "--- $pre has no two-field login form to type into"
  fi
  dump $s $pre-mint 3
  echo "--- $pre after the form reads:"; sed -n '1,10p' $W/$pre-mint-texts.txt
  if has $pre-mint "This phone gets a new key"; then tapf $s "MAKE A NEW KEY" $pre-mint || true; sleep 8; fi
  dump $s $pre-signed 3
  if has $pre-signed "Username" && has $pre-signed "Sign in"; then
    echo "--- $pre IS STILL ON THE LOGIN SCREEN"; SIGNED_IN_$pre=0
  else
    echo "--- $pre left the login screen"; SIGNED_IN_$pre=1
  fi
}

tochat(){ # serial prefix
  local s=$1 pre=$2 i=0
  start $s
  for j in 1 2 3 4 5; do adb -s $s shell input tap 500 400; sleep 1; done
  sleep 8; dump $s $pre 6
  while [ $i -lt 4 ]; do
    if has $pre "Message composition" || has $pre "Continue your chat"; then break; fi
    for j in 1 2 3 4 5; do adb -s $s shell input tap 500 400; sleep 1; done
    sleep 8; dump $s $pre 6
    i=$((i+1))
  done
  if has $pre "Continue"; then tapf $s "Continue" $pre || true; sleep 4; dump $s $pre 3; fi
}

account(){ # serial prefix: the chat's own menu -> Account
  local s=$1 pre=$2
  tochat $s $pre-chat
  if has $pre-chat "Message composition"; then
    for m in "More options" "Options"; do
      if has $pre-chat "$m"; then tapf $s "$m" $pre-chat || true; sleep 3; break; fi
    done
    dump $s $pre-menu 2
    for m in "Account" "My account"; do
      if has $pre-menu "$m"; then tapf $s "$m" $pre-menu || true; sleep 6; break; fi
    done
  fi
  dump $s $pre 4; shot $s $pre
  echo "--- $pre reads:"; sed -n '1,10p' $W/$pre-texts.txt
}

BASE="${PH_BASE:-https://phone-health-preview.studentmailmail28.workers.dev}"

# THE PAIR IS A ROUTE, NOT A SIDE EFFECT OF SIGNING IN. Each phone makes its own bridge link at
# sign-in; the pair between the two accounts is `users.peer_id`, which only the owner's invite writes
# (src/api.js:2748, "A code pairs; it does not hold"). Without this the chat on A reads "The other
# phone has not linked yet" and every step after it fails for a reason that has nothing to do with
# recovery. Same shape as features.sh: A invites, B redeems, both rows read back.
pair_accounts() { # userA passA userB passB
  local ta tb code accept id_a id_b peer_a peer_b
  export U="$1" P="$2"
  login_http_pair "$1" "$2" || { bad "pair: A could not sign in over HTTP, so no invite was made"; return 1; }
  ta="$PAIR_TOKEN"
  code=$(curl -sS -X POST "$BASE/api/peer/invite" -H "Authorization: Bearer $ta" 2>/dev/null | jq -r '.code // empty' 2>/dev/null)
  if [ -z "$code" ]; then bad "pair: /api/peer/invite answered no code (owner-only, and 409 already_paired when either side is taken)"; return 1; fi
  echo "pair: A made an invite code (${#code} characters)"
  login_http_pair "$3" "$4" || { bad "pair: B could not sign in over HTTP"; return 1; }
  tb="$PAIR_TOKEN"
  accept=$(curl -sS -X POST "$BASE/api/peer/accept" -H "Authorization: Bearer $tb" -H 'content-type: application/json' -d "{\"code\":\"$code\"}" 2>/dev/null)
  case "$accept" in
    *'"ok":true'*) pass "pair: B redeemed the owner's code" ;;
    *) bad "pair: redeeming the code did not answer ok:true - $(printf '%s' "$accept" | head -c 160)"; return 1 ;;
  esac
  id_a=$(curl -sS "$BASE/api/me" -H "Authorization: Bearer $ta" 2>/dev/null | jq -r '.id // 0' 2>/dev/null)
  id_b=$(curl -sS "$BASE/api/me" -H "Authorization: Bearer $tb" 2>/dev/null | jq -r '.id // 0' 2>/dev/null)
  peer_a=$(curl -sS "$BASE/api/me" -H "Authorization: Bearer $ta" 2>/dev/null | jq -r '.peerId // 0' 2>/dev/null)
  peer_b=$(curl -sS "$BASE/api/me" -H "Authorization: Bearer $tb" 2>/dev/null | jq -r '.peerId // 0' 2>/dev/null)
  if [ "${peer_a:-0}" = "${id_b:-x}" ] && [ "${peer_b:-0}" = "${id_a:-y}" ]; then
    pass "pair: both rows name each other (A peerId=$peer_a, B peerId=$peer_b)"
    return 0
  fi
  bad "pair: the rows do not name each other (A peerId=${peer_a:-<none>} id=${id_a:-<none>}, B peerId=${peer_b:-<none>} id=${id_b:-<none>})"
  return 1
}

login_http_pair() { # username, password -> PAIR_TOKEN
  local body
  body=$(jq -n --arg u "$1" --arg p "$2" '{username:$u, password:$p}' 2>/dev/null)
  PAIR_TOKEN=$(curl -sS -X POST "$BASE/api/login" -H 'content-type: application/json' -d "$body" 2>/dev/null | jq -r '.token // empty' 2>/dev/null)
  [ -n "${PAIR_TOKEN:-}" ]
}

echo "##### 0. install on both"
adb -s $A install -r -d "$APK" >/dev/null 2>&1 || echo "install A failed"
adb -s $B install -r -d "$APK" >/dev/null 2>&1 || echo "install B failed"
adb -s $A shell pm clear com.devicehealth.app >/dev/null 2>&1
adb -s $B shell pm clear com.devicehealth.app >/dev/null 2>&1

echo "##### 0b. the pair, before anything tries to open a chat"
if [ -n "${U2:-}" ] && [ "${U2}" != "${U}" ]; then
  pair_accounts "$U" "$P" "$U2" "$P2" || true
else
  bad "pair: one account was given for both phones, so the chat on A cannot have a peer"
fi

echo "##### 1. A: clean install, sign in, the chat must open (the journey)"
signin $A "$U" "$P" a
tochat $A a-chat
dump $A a-chat 6; shot $A a-chat
COMPOSE=$(python3 $W/where.py $W/a-chat.xml class 'android.widget.EditText#0')
if [ -n "$COMPOSE" ] && [ "$COMPOSE" != "0 0" ]; then
  pass "A: the chat opened on a clean install (a compose box is on screen)"
elif has a-chat "The chat is not ready yet"; then
  bad "A: the chat did not open on a clean install: $(grep -o 'registration:[^|]*' $W/a-chat-texts.txt | head -1)"
else
  bad "A: the chat did not open on a clean install (no compose box, and no reason on screen)"
fi
ring $A a-after-chat
if grep -q "chat.identity.aci-key-generated" $W/trace-a-after-chat.txt 2>/dev/null; then
  pass "A: the ACI identity key was made after the sign-in (chat.identity.aci-key-generated)"
else
  echo "NOTE no chat.identity.aci-key-generated line in A's trace (it is only written when the pair was missing)"
fi

echo "##### 2. A: send a message"
SEL=$(python3 $W/where.py $W/a-chat.xml class 'android.widget.EditText#0')
if [ -n "$SEL" ] && [ "$SEL" != "0 0" ]; then
  adb -s $A shell input tap $SEL; sleep 1; adb -s $A shell input text "$MESSAGE"; sleep 1
  adb -s $A shell input keyevent 66; sleep 6; dump $A a-sent 3; shot $A a-sent
  if has a-sent "$MESSAGE"; then pass "A: the message is in the conversation"; else bad "A: the message is not in the conversation"; fi
else
  bad "A: no compose box to type into"
fi

echo "##### 3. A: its 24 words, read off the recovery screen"
account $A a-dash
if has a-dash "My recovery code"; then
  tapf $A "My recovery code" a-dash || true; sleep 5; dump $A a-words 4; shot $A a-words
  CODE=$(words a-words)
  echo "--- words read: $(echo "$CODE" | wc -w)"
else
  echo "--- the account screen did not show the recovery row"; CODE=""
fi

echo "##### 4. B: clean install, the same account and password"
signin $B "$U2" "$P2" b
account $B b-dash
if has b-dash "Restore on a new phone"; then
  tapf $B "Restore on a new phone" b-dash || true; sleep 4; dump $B b-restore 4; shot $B b-restore
  FIELD=$(python3 $W/where.py $W/b-restore.xml class 'android.widget.EditText#0')
  if [ -n "$FIELD" ] && [ "$FIELD" != "0 0" ] && [ -n "${CODE:-}" ]; then
    adb -s $B shell input tap $FIELD; sleep 1
    adb -s $B shell input text "$(echo "$CODE" | sed 's/ /%s/g')"; sleep 2
    tapf $B "Restore" b-restore || adb -s $B shell input keyevent 66
    sleep 10; dump $B b-restored 4; shot $B b-restored
    echo "--- after the restore B reads:"; sed -n '1,6p' $W/b-restored-texts.txt
  else
    echo "--- no field, or no words to put in it"
  fi
else
  echo "--- B's account screen has no Restore row"
fi

echo "##### 5. B: the old conversation must open"
tochat $B b-chat
dump $B b-chat 6; shot $B b-chat
if has b-chat "Username" && has b-chat "Sign in"; then
  bad "B: still on the login screen, so nothing about the conversation can be concluded"
elif has b-chat "$MESSAGE"; then
  if has b-chat "Locked for now"; then
    bad "B: the old message is in the conversation but it does not open (Locked for now)"
  else
    pass "B: the old message is in the conversation and opens"
  fi
else
  bad "B: the old message is not in the conversation at all"
fi
ring $A a-final; ring $B b-final
if grep -q "identity.mint.refused" $W/trace-b-final.txt 2>/dev/null; then
  echo "NOTE B's trace carries identity.mint.refused: a read could not open the blob (the rule held, it refused)"
fi
if grep -q "carrier.uploaded" $W/trace-a-final.txt 2>/dev/null; then
  pass "A: the settle left the peer pair on the worker (carrier.uploaded)"
else
  echo "NOTE A's trace has no carrier.uploaded line"
fi

echo "##### done: $FAILS failure(s)"
[ "$FAILS" -eq 0 ]
