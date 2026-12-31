#!/usr/bin/env bash
# PROOF for the hand-over: the identity moves from one phone to another with six digits, and a body
# sealed BEFORE the move still opens after it.
#
# The last assertion is the one that decides whether this ships: adopting an identity changes the
# conversation key (the pair becomes the same key twice), so every message already on the phone was
# sealed under a key that can no longer be derived. The ring is what keeps them readable, and this
# run is what proves the ring was written before the switch.
set -uo pipefail
HERE=$(cd "$(dirname "$0")" && pwd)
W=/tmp/pair; mkdir -p $W
cp "$HERE/where.py" $W/where.py 2>/dev/null || true
APK=$(ls $W/*.apk | head -1); echo "apk: $APK"
A=emulator-5554; B=emulator-5556
# TWO ACCOUNTS THIS RUN MADE. The hand-over moves an identity between two phones, so both need an
# account that nothing else is signed into - otherwise two runs disturb each other and a failure
# points at the wrong phone.
. "$HERE/ci-account.sh"
ci_account_fresh || { echo "FAIL no account could be registered for A"; exit 1; }
PH_CI_USER_A=$PH_CI_USER; PH_CI_PASS_A=$PH_CI_PASS
ci_account_fresh || { echo "FAIL no second account could be registered for B"; exit 1; }
PH_CI_USER_2=$PH_CI_USER; PH_CI_PASS_2=$PH_CI_PASS
PH_CI_USER=$PH_CI_USER_A; PH_CI_PASS=$PH_CI_PASS_A
export PH_CI_USER PH_CI_PASS PH_CI_USER_2 PH_CI_PASS_2
echo "accounts: two made by this run (A=$PH_CI_USER, B=$PH_CI_USER_2)"
# linked first, for the reason written in CI-ACCOUNTS.md: two fresh accounts are not owners and
# cannot pair themselves, and a hand-over between two phones that are not linked measures nothing.
if ci_link_pair "$PH_CI_USER" "$PH_CI_USER_2"; then
  echo "link: the pair is linked (ci-pair)"
else
  echo "link: the pair could NOT be linked - nothing below is a verdict on the app"
fi
dump(){ adb -s $1 shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb -s $1 pull /sdcard/ui.xml $W/$2.xml >/dev/null 2>&1; python3 $W/where.py $W/$2.xml texts > $W/$2-texts.txt 2>/dev/null; }
shot(){ adb -s $1 shell screencap -p /sdcard/$2.png >/dev/null 2>&1; adb -s $1 pull /sdcard/$2.png $W/$2.png >/dev/null 2>&1; }
has(){ grep -qiF -- "$2" "$W/$1-texts.txt" 2>/dev/null; }
fx(){ python3 $W/where.py "$W/$1.xml" find "$2" 2>/dev/null; }
press(){ python3 $W/where.py "$W/$1.xml" press "$2" 2>/dev/null; }
tapf(){ local s=$1 p=$2 f=$3; local xy; xy=$(press "$f" "$p"); [ -z "$xy" ] || [ "$xy" = "0 0" ] && xy=$(fx "$f" "$p"); if [ -z "$xy" ] || [ "$xy" = "0 0" ]; then echo "MISS [$p] on $f"; return 1; fi; adb -s $s shell input tap $xy; echo "TAP [$p] at $xy on $s"; sleep 2; }
ring(){ adb -s $1 shell 'cat /data/data/com.devicehealth.app/files/trace.txt 2>/dev/null' > $W/ring-$2.txt 2>/dev/null || true; }
start(){ adb -s $1 shell am force-stop com.devicehealth.app; adb -s $1 shell am start -n com.devicehealth.app/.NativeHealthActivity >/dev/null 2>&1; sleep 10; }

signin(){ # serial user pass prefix
  local s=$1 u=$2 p=$3 pre=$4
  start $s
  for i in 1 2 3 4 5; do adb -s $s shell input tap 500 400; sleep 1; done
  dump $s $pre-s1 8
  if has $pre-s1 "Username" || has $pre-s1 "Sign in"; then
    local U P
    U=$(python3 $W/where.py $W/$pre-s1.xml class 'android.widget.EditText#0')
    P=$(python3 $W/where.py $W/$pre-s1.xml class 'android.widget.EditText#1')
    adb -s $s shell input tap $U; sleep 1; adb -s $s shell input text "$u"; sleep 1
    adb -s $s shell input tap $P; sleep 1; adb -s $s shell input text "$p"; sleep 1
    adb -s $s shell input keyevent 66; sleep 8
  fi
  dump $s $pre-mint 3
  if has $pre-mint "This phone gets a new key"; then tapf $s "MAKE A NEW KEY" $pre-mint || true; sleep 8; fi
}

# GET TO THE CHAT, AND STAY THERE. The app opens on the health page; a tap on it opens the chat; the
# peer's key-change dialog then covers the chat and, when accepted, drops back to the health page. So
# "open the chat" is a loop with the dialog handled inside it, not one tap and a hope.
tochat(){ # serial prefix
  local s=$1 pre=$2 i=0
  start $s
  for j in 1 2 3 4 5; do adb -s $s shell input tap 500 400; sleep 1; done
  sleep 8; dump $s $pre 6
  keydialog $s $pre
  while [ $i -lt 4 ]; do
    if has $pre "Message composition" || has $pre "Review requests" || has $pre "Continue your chat"; then break; fi
    for j in 1 2 3 4 5; do adb -s $s shell input tap 500 400; sleep 1; done
    sleep 8; dump $s $pre 6
    keydialog $s $pre
    i=$((i+1))
  done
  if has $pre "Opening the chat"; then sleep 10; dump $s $pre 6; keydialog $s $pre; fi
  if has $pre "Review requests carefully" || has $pre "Continue your chat"; then
    tapf $s "Continue" $pre || true; sleep 4; dump $s $pre-conf 2
    if has $pre-conf "Accept"; then tapf $s "Accept" $pre-conf || true; sleep 4; fi
    dump $s $pre 4
  fi
}

account(){ # serial prefix
  local s=$1 pre=$2 hit
  # A FRESH START LANDS ON THE HEALTH PAGE, and its own Options menu opens the account screen. The
  # dashboard activity cannot be started directly: it reads /api/me and, started outside the app's
  # normal startup, it answers "Cannot reach the server" with no session. Back from the chat reaches
  # the launcher, so there is nothing to press back to.
  adb -s $s shell am force-stop com.devicehealth.app
  adb -s $s shell am start -n com.devicehealth.app/.NativeHealthActivity >/dev/null 2>&1
  sleep 10; dump $s $pre-hp 4
  echo "--- the health page reads:"; sed -n '1,6p' $W/$pre-hp-texts.txt

  # THE CHAT'S OWN MENU IS THE ENTRY THE APP DOCUMENTS (NativeDash: "opened from the chat's own menu"),
  # and unlike the health page's gesture it does not need two views at opposite ends of a scroll. The
  # chat is opened first; then its overflow is dumped and read, because the label of the row that opens
  # the account screen is what this has to learn before it can tap it.
  tochat $s $pre-chat
  if has $pre-chat "Message composition"; then
    for m in "More options" "Options" "Chat settings"; do
      if has $pre-chat "$m"; then tapf $s "$m" $pre-chat || true; sleep 3; break; fi
    done
    dump $s $pre-menu 2
    echo "--- the chat's own menu reads:"; sed -n '1,14p' $W/$pre-menu-texts.txt
    for m in "Account" "My account" "Settings"; do
      if has $pre-menu "$m"; then tapf $s "$m" $pre-menu || true; sleep 6; break; fi
    done
    dump $s $pre 2
    echo "--- after the menu row:"; sed -n '1,8p' $W/$pre-texts.txt
  fi
  if ! has $pre "Pairing" && ! has $pre "Sign out"; then

  # THE ACCOUNT SCREEN IS ALSO BEHIND A GESTURE (NativeHealthActivity.wireHiddenAccountEntry):
  # a press held on the battery percentage for three seconds arms the entry, and a tap on the device
  # scan row inside the next five seconds opens the account screen. The Options menu was the wrong
  # door - it opens Settings, which has no account row (his decision, 12:17) - and that is where the
  # hand-over proof stopped with "the new phone shows no six digits".
  # THE LINE THE GESTURE LISTENS ON IS ABSENT UNTIL A SCAN HAS RUN. The dump after a cold start has no
  # "Last scan" and no "Not scanned yet" at all, so the second half of the gesture has nothing to tap -
  # which is why five runs never opened the account screen. A scan writes that line, so one is run
  # first and Back returns to the health page.
  # THE TWO VIEWS THE GESTURE NEEDS ARE AT OPPOSITE ENDS OF THE PAGE. The press that arms the entry is
  # on the battery number at the very top; the tap that completes it is on the last-scan line, which
  # sits under the "Device scan" row at the very bottom. Scrolling to one hides the other, which is why
  # both earlier attempts failed in opposite directions. So: read the bottom coordinates once, come
  # back to the top, arm the press, then scroll down and tap in the five seconds the arm stays alive.
  local bp bx by sp sx sy cand hit=0
  adb -s $s shell input swipe 540 1800 540 600 300; sleep 2
  adb -s $s shell input swipe 540 1800 540 600 300; sleep 3
  dump $s $pre-hp 1
  echo "--- the health page at the bottom reads:"; tail -4 $W/$pre-hp-texts.txt
  for cand in "Last scan" "Not scanned yet"; do
    sp=$(press "$pre-hp" "$cand"); { [ -z "$sp" ] || [ "$sp" = "0 0" ]; } && sp=$(fx "$pre-hp" "$cand")
    [ -n "$sp" ] && [ "$sp" != "0 0" ] && { echo "--- [$cand] is at $sp when the page is at the bottom"; set -- $sp; sx=$1; sy=$2; break; }
  done
  # back to the top, where the battery number is
  adb -s $s shell input swipe 540 700 540 1900 300; sleep 1
  adb -s $s shell input swipe 540 700 540 1900 300; sleep 2
  dump $s $pre-hp 1
  bp=$(press "$pre-hp" "100"); { [ -z "$bp" ] || [ "$bp" = "0 0" ]; } && bp=$(fx "$pre-hp" "100")
  echo "--- the battery number is at: ${bp:-none} (the last-scan tap point: ${sx:-none} ${sy:-none})"
  if [ -n "$bp" ] && [ "$bp" != "0 0" ] && [ -n "$sx" ]; then
    set -- $bp; bx=$1; by=$2
    # ONE SHELL, ONE SEQUENCE. Every separate adb call costs a process start on the host, and the
    # arm only lives five seconds - so the press, the scroll and the tap run inside one adb session
    # where the only latency is the device's own.
    adb -s $s shell "input swipe $bx $by $bx $by 3600; input swipe 540 1800 540 600 300; input swipe 540 1800 540 600 300; input tap $sx $sy"
    echo "--- pressed the battery number at $bx $by, scrolled down, tapped $sx $sy"
    sleep 8; dump $s $pre-menu 1
    if has $pre-menu "Pairing" || has $pre-menu "Sign out"; then
      echo "--- the account screen opened"; hit=1
    else
      echo "--- the account screen did not open; the screen reads:"; sed -n '1,3p' $W/$pre-menu-texts.txt
    fi
  else
    echo "--- one of the two views was not found, so the gesture was not attempted"
  fi
  dump $s $pre-menu 2
  fi
  # the gesture is the door; if it did not open, the old path is still tried so a change on the health
  # screen cannot leave this proof with no way in at all
  if ! has $pre "Pairing" && ! has $pre "Sign out" && ! has $pre-menu "Pairing"; then
    echo "--- the gesture did not open the account screen, trying the Options menu"
    if has $pre-hp "Options"; then
      tapf $s "Options" $pre-hp || true; sleep 3; dump $s $pre-menu 3
      if has $pre-menu "Account"; then tapf $s "Account" $pre-menu || true; sleep 9; fi
    fi
  fi
  dump $s $pre 4; shot $s $pre
  echo "--- the account screen reads:"; sed -n '1,12p' $W/$pre-texts.txt
}




# THE KEY-CHANGE DIALOG COVERS THE SCREEN. "The other phone has a new key ... ACCEPT THIS KEY" is the
# app doing its job: the peer's identity moved (every gate run mints one), and it asks before it
# trusts the new key. On these CI accounts the harness accepts it, then reads the screen again.
keydialog(){ # serial dump-prefix
  local s=$1 p=$2 xy
  if has $p "ACCEPT THIS KEY"; then
    xy=$(press $p "ACCEPT THIS KEY"); [ -z "$xy" ] || [ "$xy" = "0 0" ] && xy=$(fx $p "ACCEPT THIS KEY")
    if [ -n "$xy" ] && [ "$xy" != "0 0" ]; then adb -s $s shell input tap $xy; echo "TAP [ACCEPT THIS KEY] at $xy on $s"; sleep 4; dump $s $p 3; fi
  fi
}

echo "##### 0. install on both, sign in A and B"
adb -s $A install -r -g "$APK" >/dev/null; adb -s $B install -r -g "$APK" >/dev/null
signin $A "$PH_CI_USER" "$PH_CI_PASS" a
signin $B "$PH_CI_USER_2" "$PH_CI_PASS_2" b
tochat $A a-chat
tochat $B b-chat

echo "##### 1. a message that will be sealed under the PRE-switch key"
STAMP=$(date +%s); MSG="before handover $STAMP"
CT=$(python3 $W/where.py $W/a-chat.xml class 'android.widget.EditText#0')
[ -z "$CT" ] || [ "$CT" = "0 0" ] && CT=$(fx a-chat "Message composition")
if [ -z "$CT" ] || [ "$CT" = "0 0" ]; then echo "FAIL no composer on A, so no pre-switch message exists"; else
  adb -s $A shell input tap $CT; sleep 1
  adb -s $A shell input text "$(printf '%s' "$MSG" | sed 's/ /%s/g')"; sleep 2
  adb -s $A shell input keyevent 66; sleep 8
  for w in 1 2 3; do
    dump $B b-pre 6
    has b-pre "$MSG" && break
  done
  if has b-pre "$MSG"; then echo "PASS B holds the pre-switch body: [$MSG]"; else echo "NOTE B does not show the pre-switch body yet: [$MSG]"; fi
fi

echo "##### 2. A is the NEW phone: the hand-over activity, opened the way its row opens it"
# THE ROW IS OWNER-ONLY, AND BOTH CI ACCOUNTS ARE NOT THE OWNER.
# `NativeDashSections.build()` returns early for a non-owner account, so the "Link a new phone" row
# (pair_row) is added only in the owner's branch: on these two phones it is not there to tap, and a
# dump of the account screen shows a "Pairing / Paired" status row instead. Ten runs were spent
# looking for a row that this account never gets.
# What is not owner-only is the hand-over itself: the activity, the six digits, the adopt and the
# ring. So this starts the activity with the same intent the row starts it with
# (`PairActivity.intent(host, MODE_NEW)`, extra `pair_mode`), and the rest of the run is untouched.
adb -s $A shell am start -n com.devicehealth.app/.pair.PairActivity --es pair_mode new 2>&1 | tail -3
sleep 5; dump $A a-code 4; shot $A a-code
CODE=$(grep -oE '\b[0-9]{6}\b' $W/a-code-texts.txt | head -1)
echo "the six digits on A: ${CODE:-none}"
[ -n "${CODE:-}" ] || echo "FAIL the new phone shows no six digits"

echo "##### 3. B is the OLD phone: take the code"
adb -s $B shell am start -n com.devicehealth.app/.pair.PairActivity --es pair_mode old 2>&1 | tail -3
sleep 5; dump $B b-enter 4; shot $B b-enter
if [ -n "${CODE:-}" ]; then
  F=$(python3 $W/where.py $W/b-enter.xml class 'android.widget.EditText#0')
  adb -s $B shell input tap $F; sleep 1; adb -s $B shell input text "$CODE"; sleep 1
  tapf $B "Move the key" b-enter || tapf $B "انقل المفتاح" b-enter || true
  sleep 8; dump $B b-sent 3; shot $B b-sent
fi

echo "##### 4. A adopts, and the ring must hold the pre-switch key"
for i in $(seq 1 12); do sleep 5; ring $A adopt; if grep -qs "pair.done\|pair.refused" $W/ring-adopt.txt; then break; fi; done
grep -a "pair\." $W/ring-adopt.txt | tail -8
if grep -qs "pair.done" $W/ring-adopt.txt; then echo "PASS the new phone adopted the identity"; else echo "FAIL the new phone did not adopt (see the pair.* rows above)"; fi
grep -qs "handover.ring.written" $W/ring-adopt.txt && echo "PASS the ring was written and read back before the switch" || echo "FAIL no handover.ring.written in A's ring"

echo "##### 4b. the ring, as fingerprints: what it holds now that the identity moved"
# never a key: each line is a sha256 of it, first eight characters. A ring of one before the move and
# a ring of two after is the whole point - the pre-switch key has to survive the adoption.
ringdump(){ # serial label
  local s=$1 l=$2
  adb -s $s shell run-as com.devicehealth.app cat files/ph_conv_keys.txt > $W/keys-$l.txt 2>/dev/null || true
  adb -s $s shell run-as com.devicehealth.app cat files/ph_conv_key.txt > $W/current-$l.txt 2>/dev/null || true
  local n; n=$(grep -c . $W/keys-$l.txt 2>/dev/null || echo 0)
  echo "ring on $s after the move: $n key(s)"
  python3 - "$W/keys-$l.txt" "$l" <<'PYR'
import sys, hashlib, base64
path, label = sys.argv[1], sys.argv[2]
try:
    lines = [l.split() for l in open(path).read().splitlines() if l.strip()]
except Exception:
    lines = []
for parts in lines:
    if len(parts) != 2: continue
    try:
        k = base64.b64decode(parts[1])
        print("  %s fp=%s at=%s" % (label, hashlib.sha256(k).hexdigest()[:12], parts[0]))
    except Exception:
        print("  %s unreadable line" % label)
PYR
}
ringdump $A adopt
ringdump $B adopt

echo "##### 5. the old body on B must still open after the switch"
tochat $B b-chat2
sleep 6; dump $B b-after 6; shot $B b-after
ring $B after
if has b-after "$MSG"; then echo "PASS the pre-switch message still opens on B after the hand-over: [$MSG]"; else echo "FAIL the pre-switch message did not open on B after the hand-over"; fi
if grep -qs "body.open.failed" $W/ring-after.txt; then echo "FAIL B's ring carries body.open.failed after the switch"; else echo "PASS no body.open.failed in B's ring after the switch"; fi
ls $W
exit 0
