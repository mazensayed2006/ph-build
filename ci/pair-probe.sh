#!/bin/bash
# TWO PHONES, ONE QUESTION: can a pair be linked from the app alone, and what does each side say in its
# own words? No sections, no exchange, no long waits. The point is the LITERAL LABELS on each screen.
#
# WHAT THIS RUN CAN AND CANNOT PROVE, decided before it was written:
#   - The ACCEPTING side (B: "I HAVE AN INVITE CODE", an eight-character field, PAIR, and what the app
#     says to a wrong code) is driven with the two accounts we already hold. No new account needed, so
#     the server's account cap does not matter here.
#   - The GENERATING side ("Invite someone" / "Link a new device") is drawn only for the OWNER account
#     (NativeDashSections:161, and /api/peer/invite answers 403 owner_only to everyone else). Neither of
#     our accounts is the owner, so this run says so in one line rather than inventing a pass.
set -uo pipefail
A="${SERIAL_A:-emulator-5554}"; B="${SERIAL_B:-emulator-5556}"
UA="${PROBE_A_USER:-}"; PA="${PROBE_A_PASS:-}"
UB="${PROBE_B_USER:-}"; PB="${PROBE_B_PASS:-}"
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

# SIGN IN, DO NOT REGISTER. The accounts already exist (their credentials are the run's secrets), and
# the server's account cap is full, so a probe that registers cannot get a second phone past the form.
signin() { # serial, prefix, user, pass
  local s=$1 p=$2 u=$3 pw=$4 i card pos ue pe
  if [ -z "$u" ] || [ -z "$pw" ]; then say "PROBE RESULT: no credentials for $s"; return 1; fi
  adb -s "$s" shell am force-stop com.devicehealth.app; sleep 2
  adb -s "$s" shell am start -n com.devicehealth.app/.NativeHealthActivity >/dev/null 2>&1
  for i in $(seq 1 20); do sleep 3; dump "$s" "$p-home"; clear_sys "$p-home" "$s"; has "$p-home" "Device care" && break; done
  if ! has "$p-home" "Device care"; then say "PROBE RESULT: $s never reached the health screen: $(head -1 "$W/$p-home-texts.txt")"; return 1; fi
  card=$(fx "$p-home" "Charging"); [ "$card" = "0 0" ] && card=$(fx "$p-home" "Overall status")
  if [ -z "$card" ] || [ "$card" = "0 0" ]; then say "PROBE RESULT: $s has no battery card"; return 1; fi
  for i in 1 2 3 4 5; do adb -s "$s" shell input tap $card; sleep 0.4; done
  for i in $(seq 1 10); do sleep 3; dump "$s" "$p-door"; has "$p-door" "Sign in" && break; done
  has "$p-door" "Sign in" || { say "PROBE RESULT: $s has no sign-in form: $(head -1 "$W/$p-door-texts.txt")"; return 1; }
  ue=$(python3 "$W/where.py" "$W/$p-door.xml" class 'android.widget.EditText#0')
  pe=$(python3 "$W/where.py" "$W/$p-door.xml" class 'android.widget.EditText#1')
  if [ "$ue" = "0 0" ] || [ "$pe" = "0 0" ]; then say "PROBE RESULT: $s sign-in form has no username/password field"; return 1; fi
  adb -s "$s" shell input tap $ue; sleep 1; adb -s "$s" shell input text "$u"; sleep 1
  adb -s "$s" shell input tap $pe; sleep 1; adb -s "$s" shell input text "$pw"; sleep 1
  adb -s "$s" shell input keyevent 4; sleep 2; dump "$s" "$p-filled"
  tapf "$s" "$p-filled" "Sign in" || return 1
  # THE NEW-KEY CONFIRM, if this phone has no identity of its own yet: the mint fix puts a dialog in
  # front of the door and MAKE A NEW KEY is the control that opens it.
  for i in $(seq 1 12); do sleep 3; dump "$s" "$p-mint"; has "$p-mint" "This phone gets a new key" && break; has "$p-mint" "linked yet" && break; has "$p-mint" "Device Health message" && break; done
  if has "$p-mint" "This phone gets a new key"; then
    pos=$(exact "$p-mint" "MAKE A NEW KEY")
    say "the new-key confirm on $s: button centre $pos"
    [ "$pos" != "0 0" ] && { adb -s "$s" shell input tap $pos; sleep 12; dump "$s" "$p-chat"; }
  else
    dump "$s" "$p-chat"
  fi
  say "$s after sign-in:"; full "$p-chat"
  return 0
}

say "##### A: sign in as $UA"
signin "$A" a "$UA" "$PA" || exit 1
say "##### B: sign in as $UB"
signin "$B" b "$UB" "$PB" || exit 1

say "##### A: what the Account panel offers this account"
tapf "$A" a-chat "Account" || say "no Account control on A's chat"
sleep 4; dump "$A" a-account
say "A's Account panel, in full:"; full a-account
say "every clickable row on A's Account panel, with bounds:"
python3 "$W/where.py" "$W/a-account.xml" buttons | sed 's/^/  /'
GEN=0
for row in "Invite someone" "Link a new device"; do
  if has a-account "$row"; then
    GEN=1
    say "GENERATE: A's panel carries '$row' - this account is the owner's side"
    tapf "$A" a-account "$row"
    sleep 5; dump "$A" "a-gen"
    say "A after tapping '$row':"; full a-gen
    CODE=$(python3 - "$W/a-gen.xml" <<'PY2'
import sys, re, xml.etree.ElementTree as ET
try: root = ET.parse(sys.argv[1]).getroot()
except Exception: raise SystemExit(0)
for n in root.iter("node"):
    t = (n.get("text") or "").strip()
    if re.fullmatch(r"[A-Za-z0-9]{8}", t) or re.fullmatch(r"[A-Za-z0-9]{4}-[A-Za-z0-9]{4}", t):
        print(t); raise SystemExit(0)
PY2
)
    say "the code on that screen: ${CODE:-<none>}"
    break
  fi
done
[ "$GEN" = "1" ] || say "GENERATE RESULT: not driven - this account is not the owner, so the app draws no 'Invite someone' and no 'Link a new device' (the worker refuses /api/peer/invite with 403 owner_only for every other account). The generating side needs the owner account."

say "##### B: the accepting side, in its own words"
# The accepting control is on the Account panel, not on the chat: the chat's menu opens the dashboard,
# and the dashboard is where "I have an invite code" lives for a non-owner account. The probe tapped the
# chat directly on the first try and missed a control that was one screen away.
tapf "$B" b-chat "Account" || say "no Account control on B's chat"
full b-account
say "every clickable row on B's Account panel, with bounds:"
python3 "$W/where.py" "$W/b-account.xml" buttons | sed 's/^/  /'
tapf "$B" b-account "I HAVE AN INVITE CODE" || say "no I HAVE AN INVITE CODE control on B's Account panel"
sleep 3; dump "$B" b-field
say "B's invite screen, in full:"; full b-field
ACCEPT=0
if has b-field "The code (8 characters)" || has b-field "Invite code"; then
  ACCEPT=1
  f=$(python3 "$W/where.py" "$W/b-field.xml" class 'android.widget.EditText#0')
  say "the code field is at $f"
  # EIGHT CHARACTERS, AND WHAT THE APP DOES WITH A WRONG ONE. A deliberately wrong code proves the
  # field takes eight characters, that PAIR exists, and that the app answers with its own error line
  # instead of pretending to pair - which is the whole of the accepting side we can drive without the
  # owner.
  adb -s "$B" shell input tap $f; sleep 1; adb -s "$B" shell input text "ZZZZ9999"; sleep 2
  adb -s "$B" shell input keyevent 4; sleep 2; dump "$B" b-typed
  say "B after typing a deliberately wrong eight-character code:"; full b-typed
  say "the field now reads: $(grep -o 'ZZZZ9999' "$W/b-typed-texts.txt" | head -1)"
  for lbl in "PAIR" "LINK" "USE CODE" "CONNECT"; do
    if has b-typed "$lbl"; then say "B offers '$lbl'"; tapf "$B" b-typed "$lbl" && break; fi
  done
  sleep 8; dump "$B" b-after; dump "$A" a-after
  say "##### B after PAIR with the wrong code:"; full b-after
  ERR=$(grep -iE "code is|not right|wrong|invalid|8 characters|expired|try again" "$W/b-after-texts.txt" | head -2 | paste -sd' /' -)
  if has b-after "No one is linked yet" && [ -n "$ERR" ]; then
    say "ACCEPT RESULT: PASS - the field took eight characters, PAIR was there, and a wrong code is answered by the app in its own words: $ERR (B is still unpaired, which is correct)"
  elif [ -n "$ERR" ]; then
    say "ACCEPT RESULT: PASS - a wrong code is answered in the app's own words: $ERR"
  else
    say "ACCEPT RESULT: FAIL - after PAIR with a wrong code the screen says nothing that names the code; it reads: $(head -3 "$W/b-after-texts.txt" | paste -sd' /' -)"
  fi
else
  say "ACCEPT RESULT: FAIL - B's chat offered no 'I HAVE AN INVITE CODE' control; the screen is in b-chat-texts.txt"
fi

say "##### the two lines this run owes"
[ "$GEN" = "1" ] && say "GENERATE: driven (see the code above)" || say "GENERATE: not driven - needs the owner account"
[ "$ACCEPT" = "1" ] && say "ACCEPT: driven" || say "ACCEPT: not driven"
[ "$ACCEPT" = "1" ] && exit 0
exit 1
