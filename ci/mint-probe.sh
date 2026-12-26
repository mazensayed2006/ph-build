#!/bin/bash
# ONE QUESTION, ONE PHONE, EIGHT MINUTES: does tapping the button whose exact label is MAKE A NEW KEY
# get a phone that has no identity into the chat?
#
# Everything else is left out on purpose. No second device, no sections, no waits longer than 30s
# anywhere, and the job's own ceiling is eight minutes. A full pass that dies on a tap tells you
# nothing about the tap and costs forty minutes; this costs four and answers the question it asks.
set -uo pipefail
S="${SERIAL:-emulator-5554}"
W=/tmp/probe; mkdir -p "$W"
say() { echo "$@"; }

dump() { # prefix
  adb -s "$S" shell uiautomator dump /sdcard/d.xml >/dev/null 2>&1
  adb -s "$S" pull /sdcard/d.xml "$W/$1.xml" >/dev/null 2>&1
  python3 "$W/where.py" "$W/$1.xml" texts > "$W/$1-texts.txt" 2>/dev/null
  # THE SCREEN ITSELF, KEPT. The dumps are for the gate; the PNG is what a person reads, and the guide
  # is written from these. One file per step, named by the step.
  adb -s "$S" exec-out screencap -p > "$W/$1.png" 2>/dev/null || true
}
has() { grep -qiF -- "$2" "$W/$1-texts.txt" 2>/dev/null; }
fx() { python3 "$W/where.py" "$W/$1.xml" find "$2" 2>/dev/null; }
exact() { python3 "$W/where.py" "$W/$1.xml" exact "$2" 2>/dev/null; }
bounds_of() { grep -E "\| $2 \|" "$W/$1-texts.txt" 2>/dev/null | head -1 | sed 's/.*| \([^|]*\)$/\1/' | tr -d ' '; }
clear_sys() { # prefix
  has "$1" "isn't responding" || has "$1" "keeps stopping" || has "$1" "not responding" || return 0
  local pos; pos=$(fx "$1" "Wait"); [ "$pos" = "0 0" ] && pos=$(fx "$1" "Close app"); [ "$pos" = "0 0" ] && pos=$(fx "$1" "OK")
  if [ "$pos" != "0 0" ] && [ -n "$pos" ]; then adb -s "$S" shell input tap $pos; say "  cleared a system dialog at $pos"; sleep 3; fi
  return 0
}
# THE CONVERSATION IS THE CONVERSATION, LINKED OR NOT. A phone that has just made its key lands in the
# chat with "No one is linked yet" and a composer that reads "Sending is off until the pairing is done";
# run 51912281514 called that UNKNOWN even though the tap had worked.
chat_open() { has "$1" "Message composition" || has "$1" "Device Health message" || has "$1" "Type a message" || has "$1" "No one is linked yet" || has "$1" "Sending is off until" || has "$1" "I HAVE AN INVITE CODE"; }

say "##### the door"
adb -s "$S" shell am force-stop com.devicehealth.app
sleep 2
adb -s "$S" shell am start -n com.devicehealth.app/.NativeHealthActivity >/dev/null 2>&1
for i in $(seq 1 20); do sleep 3; dump home; clear_sys home; has home "Device care" && break; done
if ! has home "Device care"; then say "PROBE RESULT: no health screen - $(head -1 "$W/home-texts.txt")"; exit 1; fi
card=$(fx home "Charging"); [ -z "$card" ] || [ "$card" = "0 0" ] && card=$(fx home "Overall status")
if [ -z "$card" ] || [ "$card" = "0 0" ]; then say "PROBE RESULT: no battery card to tap - $(head -3 "$W/home-texts.txt" | tr '\n' ' ')"; exit 1; fi
say "battery card at $card; five taps"
for i in 1 2 3 4 5; do adb -s "$S" shell input tap $card; sleep 0.4; done
for i in $(seq 1 10); do sleep 3; dump door; has door "Sign in" && break; done
if ! has door "Sign in"; then say "PROBE RESULT: no sign-in form - $(head -1 "$W/door-texts.txt")"; exit 1; fi

say "##### create a throwaway account"
U="mintprobe$(date +%H%M%S)"
tapf() { local p; p=$(fx "$1" "$2"); if [ -z "$p" ] || [ "$p" = "0 0" ]; then say "MISS [$2]"; return 1; fi; adb -s "$S" shell input tap $p; say "TAP [$2] at $p"; sleep 2; }
tapf door "Create new account" || { say "PROBE RESULT: no Create new account control"; exit 1; }
sleep 4; dump new
if ! has new "Create account"; then say "PROBE RESULT: no registration form - $(head -1 "$W/new-texts.txt")"; exit 1; fi
ue=$(python3 "$W/where.py" "$W/new.xml" class 'android.widget.EditText#0')
pe=$(python3 "$W/where.py" "$W/new.xml" class 'android.widget.EditText#1')
adb -s "$S" shell input tap $ue; sleep 1; adb -s "$S" shell input text "$U"; sleep 1
adb -s "$S" shell input tap $pe; sleep 1; adb -s "$S" shell input text 'mintprobe-2026-x'; sleep 1
adb -s "$S" shell input keyevent 4; sleep 2; dump filled
tapf filled "Create account" || { say "PROBE RESULT: no Create account button"; exit 1; }

say "##### the confirm screen"
found=0
for i in $(seq 1 10); do
  sleep 3; dump after
  if has after "This phone gets a new key"; then found=1; break; fi
  chat_open after && break
done
if [ "$found" != "1" ]; then
  say "PROBE RESULT: the confirm screen did not appear; the screen after Create account reads:"
  head -12 "$W/after-texts.txt"; exit 1
fi
say "the confirm screen is up:"
grep -iE "This phone gets a new key|older messages|NOT NOW|MAKE A NEW KEY" "$W/after-texts.txt" | sed 's/^/  /'
bnd=$(bounds_of after "MAKE A NEW KEY")
pos=$(exact after "MAKE A NEW KEY")
say "MAKE A NEW KEY: bounds ${bnd:-<not found>} centre ${pos:-<not found>}"
if [ -z "$pos" ] || [ "$pos" = "0 0" ]; then say "PROBE RESULT: the button is on screen but its exact label did not resolve"; exit 1; fi
adb -s "$S" shell input tap $pos
say "TAP [MAKE A NEW KEY] at $pos - waiting 20s"
sleep 20; dump post
say "##### the screen after the tap"
head -20 "$W/post-texts.txt" | sed 's/^/  /'
if chat_open post; then
  say "PROBE RESULT: PASS - the chat opened after the tap on MAKE A NEW KEY (button bounds $bnd, tap $pos)"
  exit 0
fi
if has post "This phone gets a new key"; then
  say "PROBE RESULT: FAIL - the dialog is still up after a tap at $pos on the button whose bounds are $bnd. That is the app not minting, not the harness."
  exit 1
fi
say "PROBE RESULT: UNKNOWN - after the tap the screen is neither the chat nor the dialog: $(head -1 "$W/post-texts.txt")"
exit 1
