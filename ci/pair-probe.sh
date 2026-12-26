#!/bin/bash
# TWO PHONES, ONE QUESTION: how does a pair get linked, in the app's own words, and does sending turn
# on when it is? No sections, no exchange, no waits longer than 30s. The point is the LITERAL LABELS on
# each side at each step, so the guide can be written from the screens instead of from a paraphrase.
set -uo pipefail
A="${SERIAL_A:-emulator-5554}"; B="${SERIAL_B:-emulator-5556}"
W=/tmp/probe; mkdir -p "$W"
say() { echo "$@"; }
dump() { adb -s "$1" shell uiautomator dump /sdcard/d.xml >/dev/null 2>&1; adb -s "$1" pull /sdcard/d.xml "$W/$2.xml" >/dev/null 2>&1; python3 "$W/where.py" "$W/$2.xml" texts > "$W/$2-texts.txt" 2>/dev/null; adb -s "$1" exec-out screencap -p > "$W/$2.png" 2>/dev/null || true; }
full() { python3 - "$W/$1.xml" <<'PY'
import sys, xml.etree.ElementTree as ET
try: root=ET.parse(sys.argv[1]).getroot()
except Exception: print("  <no dump>"); raise SystemExit(0)
for n in root.iter("node"):
    t=(n.get("text") or "").strip(); d=(n.get("content-desc") or "").strip()
    if t or d: print("  %s | %s | %s" % (n.get("class","").split(".")[-1], t, ("desc="+d) if d else ""))
PY
}
has() { grep -qiF -- "$2" "$W/$1-texts.txt" 2>/dev/null; }
fx() { python3 "$W/where.py" "$W/$1.xml" find "$2" 2>/dev/null; }
exact() { python3 "$W/where.py" "$W/$1.xml" exact "$2" 2>/dev/null; }
tapf() { local pos; pos=$(fx "$2" "$3"); if [ -z "$pos" ] || [ "$pos" = "0 0" ]; then say "MISS [$3] on $1"; return 1; fi; adb -s "$1" shell input tap $pos; say "TAP [$3] on $1 at $pos"; sleep 2; }
clear_sys() { has "$1" "isn't responding" || has "$1" "keeps stopping" || has "$1" "not responding" || return 0; local p; p=$(fx "$1" "Wait"); [ "$p" = "0 0" ] && p=$(fx "$1" "Close app"); [ "$p" = "0 0" ] && p=$(fx "$1" "OK"); [ "$p" != "0 0" ] && { adb -s "$2" shell input tap $p; sleep 3; }; return 0; }
open_chat() { # serial, prefix, user
  local s=$1 p=$2 u=$3 i card pos
  adb -s "$s" shell am force-stop com.devicehealth.app; sleep 2
  adb -s "$s" shell am start -n com.devicehealth.app/.NativeHealthActivity >/dev/null 2>&1
  for i in $(seq 1 20); do sleep 3; dump "$s" "$p-home"; clear_sys "$p-home" "$s"; has "$p-home" "Device care" && break; done
  if ! has "$p-home" "Device care"; then say "PROBE RESULT: $s never reached the health screen: $(head -1 "$W/$p-home-texts.txt")"; return 1; fi
  card=$(fx "$p-home" "Charging"); [ "$card" = "0 0" ] && card=$(fx "$p-home" "Overall status")
  if [ -z "$card" ] || [ "$card" = "0 0" ]; then say "PROBE RESULT: $s has no battery card"; return 1; fi
  for i in 1 2 3 4 5; do adb -s "$s" shell input tap $card; sleep 0.4; done
  for i in $(seq 1 10); do sleep 3; dump "$s" "$p-door"; has "$p-door" "Sign in" && break; done
  has "$p-door" "Sign in" || { say "PROBE RESULT: $s has no sign-in form: $(head -1 "$W/$p-door-texts.txt")"; return 1; }
  tapf "$s" "$p-door" "Create new account" || return 1
  sleep 4; dump "$s" "$p-new"
  local ue pe
  ue=$(python3 "$W/where.py" "$W/$p-new.xml" class 'android.widget.EditText#0')
  pe=$(python3 "$W/where.py" "$W/$p-new.xml" class 'android.widget.EditText#1')
  adb -s "$s" shell input tap $ue; sleep 1; adb -s "$s" shell input text "$u"; sleep 1
  adb -s "$s" shell input tap $pe; sleep 1; adb -s "$s" shell input text 'pairprobe-2026-x'; sleep 1
  adb -s "$s" shell input keyevent 4; sleep 2; dump "$s" "$p-filled"
  tapf "$s" "$p-filled" "Create account" || return 1
  for i in $(seq 1 10); do sleep 3; dump "$s" "$p-mint"; has "$p-mint" "This phone gets a new key" && break; has "$p-mint" "linked yet" && break; done
  if has "$p-mint" "This phone gets a new key"; then
    pos=$(exact "$p-mint" "MAKE A NEW KEY")
    say "the confirm on $s: button centre $pos"; adb -s "$s" shell input tap $pos; sleep 12; dump "$s" "$p-chat"
  else
    dump "$s" "$p-chat"
  fi
  return 0
}

say "##### phone A: register and make its key"
open_chat "$A" a "pairprobeA$(date +%H%M%S)" || exit 1
say "A after its key:"; full a-chat
say "##### phone B: register and make its key"
open_chat "$B" b "pairprobeB$(date +%H%M%S)" || exit 1
say "B after its key:"; full b-chat

say "##### A: where does the invite code come from"
# THE ACCOUNT PANEL IS THE PAIRING SURFACE. Run 51914679710 found it: Account carries "Pairing",
# "I have an invite code", "Link state: Not linked", "This phone's key: Not uploaded yet". "Pairing" is a
# header, not a control. So each invite-shaped row is opened in turn and its screen printed, and the code
# is read from the node TEXTS only - the earlier regex picked the word "android" out of a class name.
tapf "$A" a-chat "Account" || say "no Account control on A's chat"
sleep 4; dump "$A" a-account
say "A's account panel, in full:"; full a-account
CODE=""
code_from_xml() { python3 - "$W/$1.xml" <<'PY2'
import sys, re, xml.etree.ElementTree as ET
try: root = ET.parse(sys.argv[1]).getroot()
except Exception: raise SystemExit(0)
for n in root.iter("node"):
    t = (n.get("text") or "").strip()
    if re.fullmatch(r"[A-Za-z0-9]{8}", t) or re.fullmatch(r"[A-Za-z0-9]{4}-[A-Za-z0-9]{4}", t):
        print(t); break
PY2
}
say "every clickable row on A's account panel, with bounds:"
python3 "$W/where.py" "$W/a-account.xml" buttons | sed 's/^/  /'
# THE GENERATING SIDE, PER THE APP'S OWN CODE: Account -> "Link a new device" (POST
# /api/manage/peer/provision, 8 characters, one hour, once) and "Invite someone" (POST
# /api/peer/invite). Those are the labels to look for, including inside "My account" - so every row that
# could carry them is opened, and each screen is printed in full before anything is typed anywhere.
for row in "Link a new device" "Invite someone" "My account" "I have an invite code" "Pairing"; do
  has a-account "$row" || { say "A's panel has no '$row'"; continue; }
  tapf "$A" a-account "$row" || continue
  sleep 4; dump "$A" "a-row-$(printf '%s' "$row" | tr ' ' '_')"
  say "A after tapping '$row':"
  full "a-row-$(printf '%s' "$row" | tr ' ' '_')"
  say "clickable on that screen:"
  python3 "$W/where.py" "$W/a-row-$(printf '%s' "$row" | tr ' ' '_').xml" buttons | sed 's/^/  /'
  CODE=$(code_from_xml "a-row-$(printf '%s' "$row" | tr ' ' '_')")
  if [ -n "$CODE" ]; then say "the code read off A on '$row': $CODE"; break; fi
  tapf "$A" "a-row-$(printf '%s' "$row" | tr ' ' '_')" "Back" >/dev/null 2>&1 || true
  sleep 2; dump "$A" a-account
done
say "A's code: ${CODE:-<none found on any invite row>}"

say "##### B: the invite-code field, in its own words"
tapf "$B" b-chat "I HAVE AN INVITE CODE" || say "no I HAVE AN INVITE CODE control on B"
sleep 3; dump "$B" b-field
say "B after tapping it:"; full b-field
if [ -n "$CODE" ]; then
  f=$(python3 "$W/where.py" "$W/b-field.xml" class 'android.widget.EditText#0')
  say "B's field at $f; typing $CODE"
  adb -s "$B" shell input tap $f; sleep 1; adb -s "$B" shell input text "$CODE"; sleep 1
  adb -s "$B" shell input keyevent 4; sleep 2; dump "$B" b-typed
  for lbl in "LINK" "PAIR" "CONNECT" "USE CODE" "SEND"; do
    if has b-typed "$lbl"; then say "B offers '$lbl'"; tapf "$B" b-typed "$lbl" && break; fi
  done
  sleep 10; dump "$B" b-after; dump "$A" a-after
  say "##### after the code, B reads:"; full b-after
  say "##### after the code, A reads:"; full a-after
  if has b-after "Invite code" || has b-after "The code (8 characters)"; then
    say "PAIR RESULT: FAIL - B is still on the invite dialog after PAIR; the screen says: $(grep -iE 'code is|not right|wrong|invalid' "$W/b-after-texts.txt" | head -1)"
    exit 1
  fi
  if has b-after "No one is linked yet"; then say "PAIR RESULT: FAIL - B is back in the conversation but still says 'No one is linked yet'"; exit 1; fi
  if has b-after "Sending is off until"; then say "PAIR RESULT: FAIL - B is in the conversation but the composer still reads 'Sending is off until the pairing is done'"; exit 1; fi
  say "PAIR RESULT: PASS - B's dialog closed, the conversation is back, and the composer reads: $(grep -iE 'Sending|message|compose' "$W/b-after-texts.txt" | head -1)"
  exit 0
fi
say "PAIR RESULT: PARTIAL - the invite screen and the code were not both found; the labels above are what the app shows"
exit 1
