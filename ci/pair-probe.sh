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

say "##### A: what does this phone show to send an invite code"
# THE ⋮ MENU IS THE DEVICE-HEALTH SETTINGS (Device alerts, Auto optimisation, Appearance, Language,
# Background service, App lock). The pairing lives behind the "Account" header on the conversation, so
# that is what gets opened - run 51913294964 proved the ⋮ menu carries no invite at all.
tapf "$A" a-chat "Account" || say "no Account control on A's chat"
sleep 4; dump "$A" a-account
say "A's account panel, in full:"; full a-account
inv=$(grep -iE "invite|pair|link a device|show a code|send a code" "$W/a-account-texts.txt" | head -1)
say "A's invite-shaped line in the account panel: ${inv:-<none>}"
CODE=""
if [ -n "$inv" ]; then
  lbl=$(printf '%s' "$inv" | awk -F'|' '{print $2}' | sed 's/^ *//;s/ *$//')
  tapf "$A" a-account "$lbl" && { sleep 4; dump "$A" a-invite; say "A after tapping '$lbl':"; full a-invite; }
  CODE=$(grep -oE '[A-Za-z0-9][A-Za-z0-9-]{5,13}' "$W/a-invite-texts.txt" 2>/dev/null | grep -viE 'invite|code|account|settings|device|health|back|cancel|pair|link|send' | head -1)
  say "the code read off A: ${CODE:-<none found>}"
fi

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
  if has b-after "No one is linked yet"; then say "PAIR RESULT: FAIL - B still says 'No one is linked yet'"; exit 1; fi
  say "PAIR RESULT: PASS - B no longer says 'No one is linked yet'; the composer reads: $(grep -iE 'Sending|message' "$W/b-after-texts.txt" | head -1)"
  exit 0
fi
say "PAIR RESULT: PARTIAL - the invite screen and the code were not both found; the labels above are what the app shows"
exit 1
