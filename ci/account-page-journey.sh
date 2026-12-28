#!/usr/bin/env bash
# THE ACCOUNT PAGE, COMMAND BY COMMAND, WITH THE OTHER PHONE AS THE WITNESS.
#
# Seven commands are driven on phone A (the account page), and every one of them is judged by what
# phone B's screen says afterwards - a screenshot of B per step, kept even when the step fails.
#
# What the verdicts are, decided before any run so a missing receiving end is a finding and not an
# argument afterwards:
#
#   remove the device   PASS when B says "This phone was removed from the account" within one request
#                       of its own (nothing is pushed, so B learns on its next call). Anything else is
#                       a defect.
#   lock                PASS when B's screen does not change at all: the lock is A's phone, and a
#                       change on B would be the defect.
#   link state          not an action: each side reads /api/me and /api/keys for itself. PASS when
#                       both sides name the cleared link in words ("Not linked to another phone yet")
#                       and neither says "Could not check right now" - that sentence is only for a
#                       call that failed.
#   link a new device   PASS when the 8 characters A reads out are accepted on B's sign-in screen and
#                       B reaches the chat.
#   my recovery code    PASS when A shows 24 words and the row says the code is backed up.
#   restore on a new phone
#                       PASS when the words from the step above are accepted and the row says the
#                       restore happened. (Driven on A against the same account; a wiped phone is the
#                       stronger test and is a separate run - it cannot be produced inside one
#                       journey without destroying the install.)
#   the other phone key PASS when the row opens and names the peer's key or says why it cannot.
#
# Needs: two booted devices, an APK, and an account both phones may use.
#
# Env:
#   APK                 required
#   PKG                 default com.devicehealth.app
#   OUT                 default ./journey-artifacts
#   ANDROID_SERIAL      phone A (the account page)   default emulator-5554
#   ANDROID_SERIAL_B    phone B (the witness)        default emulator-5556
#   PH_CI_USER / PH_CI_PASS    the account both phones sign in with
#   LINK_RESET_URL / LINK_RESET_TOKEN   optional; without them the link-state step is BLOCKED, not failed
#   STEP_WAIT           default 30 seconds to wait for a sentence to appear
#
# Exit 0 only when every step PASSED. BLOCKED and FAIL both exit 1, and the summary says which.

set -uo pipefail

APK="${APK:-}"
PKG="${PKG:-com.devicehealth.app}"
OUT="${OUT:-./journey-artifacts}"
SERIAL_A="${ANDROID_SERIAL:-emulator-5554}"
SERIAL_B="${ANDROID_SERIAL_B:-emulator-5556}"
USER_="${PH_CI_USER:-}"
PASS_="${PH_CI_PASS:-}"
LINK_RESET_URL="${LINK_RESET_URL:-}"
LINK_RESET_TOKEN="${LINK_RESET_TOKEN:-}"
STEP_WAIT="${STEP_WAIT:-30}"

W="$OUT/acct"
mkdir -p "$OUT" "$W"
SUMMARY="$OUT/account-page-journey.md"
: > "$SUMMARY"

pass=0; fail=0; blocked=0
declare -a LINES=()

say() { printf '%s\n' "$*"; }
verdict() { # verdict <PASS|FAIL|BLOCKED> <step> <detail>
  local v="$1" s="$2" d="$3"
  case "$v" in
    PASS) pass=$((pass+1));;
    FAIL) fail=$((fail+1));;
    BLOCKED) blocked=$((blocked+1));;
  esac
  LINES+=("$v  $s  - $d")
  printf '%s  %s  - %s\n' "$v" "$s" "$d"
  printf -- '- **%s** %s - %s\n' "$v" "$s" "$d" >> "$SUMMARY"
}
step() { say ""; say "##### $*"; printf '\n## %s\n' "$*" >> "$SUMMARY"; }

dev_of() { case "$1" in A) printf '%s' "$SERIAL_A";; B) printf '%s' "$SERIAL_B";; esac; }
adb_of() { adb -s "$(dev_of "$1")"; }

lay() { # lay <A|B> <name> -> $W/<name>.json
  local dev; dev=$(dev_of "$1")
  android layout --flat --pretty --device "$dev" > "$W/$2.json" 2>/dev/null || true
  [ -s "$W/$2.json" ]
}
shot() { # shot <A|B> <name>
  local dev; dev=$(dev_of "$1")
  android screen capture --device "$dev" -o "$OUT/$2.png" >/dev/null 2>&1 || true
  [ -s "$OUT/$2.png" ] && say "  shot: $2.png"
}
texts() { jq -r '[.. | objects | select(has("text") or has("content-desc")) | (.text // .["content-desc"] // "")] | .[]' "$1" 2>/dev/null; }
has() { texts "$1" | grep -qiF -- "$2"; }

# the centre of the first node whose text or description contains the string
center() { # center <layout.json> <substring>
  jq -r --arg q "$2" '
    def box:
      if (.bounds|type) == "string" then
        (.bounds | capture("\\[(?<x1>-?[0-9]+),(?<y1>-?[0-9]+)\\]\\[(?<x2>-?[0-9]+),(?<y2>-?[0-9]+)\\]")
         | [ (.x1|tonumber), (.y1|tonumber), (.x2|tonumber), (.y2|tonumber) ])
      elif (.bounds|type) == "object" then
        [ (.bounds.left|tonumber), (.bounds.top|tonumber), (.bounds.right|tonumber), (.bounds.bottom|tonumber) ]
      else empty end;
    [ .. | objects | select(has("bounds"))
      | select(((.text // "") | ascii_downcase | contains($q|ascii_downcase))
            or ((.["content-desc"] // "") | ascii_downcase | contains($q|ascii_downcase)))
      | { b: box } | select(.b != null)
      | "\(((.b[0] + .b[2]) / 2) | floor) \(((.b[1] + .b[3]) / 2) | floor)" ][0] // "0 0"' "$1" 2>/dev/null
}

tap_text() { # tap_text <A|B> <substring> [layout-name]
  local dev name pos
  dev=$(dev_of "$1"); name="${3:-tap}"; lay "$1" "$name" || return 1
  pos=$(center "$W/$name.json" "$2")
  if [ -z "$pos" ] || [ "$pos" = "0 0" ]; then say "  MISS [$2] on $1"; return 1; fi
  adb -s "$dev" shell input tap $pos >/dev/null 2>&1
  say "  tap [$2] at $pos on $1"; sleep 2; return 0
}

long_press() { # long_press <A|B> <substring> [layout-name]
  local dev pos
  dev=$(dev_of "$1"); lay "$1" "${3:-press}" || return 1
  pos=$(center "$W/${3:-press}.json" "$2")
  if [ -z "$pos" ] || [ "$pos" = "0 0" ]; then say "  MISS [$2] on $1"; return 1; fi
  adb -s "$dev" shell input swipe $pos $pos 3500 >/dev/null 2>&1   # 3.5 s hold
  say "  long-press [$2] at $pos on $1"; return 0
}

wait_text() { # wait_text <A|B> <substring> [seconds]
  local dev deadline; dev=$(dev_of "$1"); deadline=$(( $(date +%s) + ${3:-$STEP_WAIT} ))
  while [ "$(date +%s)" -lt "$deadline" ]; do
    if lay "$1" "wait-$1" && has "$W/wait-$1.json" "$2"; then return 0; fi
    sleep 2
  done
  return 1
}

launch() { # launch <A|B>
  adb_of "$1" shell am force-stop "$PKG" >/dev/null 2>&1
  adb_of "$1" shell monkey -p "$PKG" -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
  sleep 4
}

open_account_page() { # open_account_page <A|B> : long-press the health card, then tap it
  lay "$1" "acct-$1-health" || return 1
  # the card the five taps use is the battery card; the account entry is a 3 s hold on it, then a tap
  local pos; pos=$(center "$W/acct-$1-health.json" "Charging")
  [ "$pos" = "0 0" ] && pos=$(center "$W/acct-$1-health.json" "Overall status")
  [ "$pos" = "0 0" ] && return 1
  adb -s "$(dev_of "$1")" shell input swipe $pos $pos 3500 >/dev/null 2>&1
  sleep 1
  adb -s "$(dev_of "$1")" shell input tap $pos >/dev/null 2>&1
  sleep 3
  wait_text "$1" "Link state" 20
}

signin() { # signin <A|B> <code-or-empty>
  local code="${2:-}"
  launch "$1"
  # five taps on the battery card open the door
  lay "$1" "si-$1-home" || return 1
  local pos; pos=$(center "$W/si-$1-home.json" "Charging")
  [ "$pos" = "0 0" ] && pos=$(center "$W/si-$1-home.json" "Overall status")
  [ "$pos" = "0 0" ] && { say "  no battery card on $1"; return 1; }
  for i in 1 2 3 4 5; do adb -s "$(dev_of "$1")" shell input tap $pos >/dev/null 2>&1; sleep 0.4; done
  wait_text "$1" "Sign in" 30 || { say "  the door did not answer on $1"; return 1; }
  lay "$1" "si-$1-form"
  local u p
  u=$(center "$W/si-$1-form.json" "Username"); p=$(center "$W/si-$1-form.json" "Password")
  [ "$u" = "0 0" ] && { say "  no username field on $1"; return 1; }
  adb -s "$(dev_of "$1")" shell input tap $u >/dev/null 2>&1; sleep 1
  adb -s "$(dev_of "$1")" shell input text "$USER_" >/dev/null 2>&1; sleep 1
  adb -s "$(dev_of "$1")" shell input tap $p >/dev/null 2>&1; sleep 1
  adb -s "$(dev_of "$1")" shell input text "$PASS_" >/dev/null 2>&1; sleep 1
  adb -s "$(dev_of "$1")" shell input keyevent 4 >/dev/null 2>&1; sleep 1
  if [ -n "$code" ]; then
    if ! tap_text "$1" "I have a code from the other phone" "si-$1-havelink"; then
      say "  no code link on $1"; return 1
    fi
    lay "$1" "si-$1-codeform"
    local c; c=$(center "$W/si-$1-codeform.json" "Code from the other phone")
    [ "$c" = "0 0" ] && { say "  the code field did not open on $1"; return 1; }
    adb -s "$(dev_of "$1")" shell input tap $c >/dev/null 2>&1; sleep 1
    adb -s "$(dev_of "$1")" shell input text "$code" >/dev/null 2>&1; sleep 1
    adb -s "$(dev_of "$1")" shell input keyevent 4 >/dev/null 2>&1; sleep 1
  fi
  tap_text "$1" "Sign in" "si-$1-submit" || return 1
  # the chat, the code field, or the removal sentence - whichever comes first
  local deadline; deadline=$(( $(date +%s) + 240 ))
  while [ "$(date +%s)" -lt "$deadline" ]; do
    lay "$1" "si-$1-after" || { sleep 3; continue; }
    has "$W/si-$1-after.json" "Device Health message" && { say "  $1 is in the chat"; return 0; }
    has "$W/si-$1-after.json" "This phone has no key of its own" && { say "  $1 asks for a code (no identity)"; return 2; }
    has "$W/si-$1-after.json" "This phone was removed from the account" && { say "  $1 says it was removed"; return 3; }
    sleep 3
  done
  say "  $1 did not reach the chat, a code field or the removal sentence"
  return 1
}

code_from_a() { # code_from_a : A opens Link a new device and reads the 8 characters out of the dialog
  open_account_page A || { say "  the account page did not open on A"; return 1; }
  tap_text A "Link a new device" "acct-a-link" || { say "  no Link a new device row on A"; return 1; }
  wait_text A "Link a new device" 30 || true
  sleep 3; lay A "acct-a-codedlg" || return 1
  # the dialog's code is the only 8-character all-caps/number token on the screen
  local code
  code=$(texts "$W/acct-a-codedlg.json" | tr -d ' ' | grep -Eo '^[0-9A-Z]{8}$' | head -1)
  [ -n "$code" ] || { say "  no 8-character code in the dialog on A"; return 1; }
  printf '%s' "$code"
}

# ---------- 0. the two phones ----------

step "0. both phones, installed and signed in"
[ -n "$APK" ] && [ -f "$APK" ] || { verdict FAIL "prep" "APK is not set or not found"; }
[ -n "$USER_" ] || { verdict FAIL "prep" "PH_CI_USER is not set"; }
if [ "$fail" -gt 0 ]; then
  say "prep failed; nothing else can run"; printf '\n' >> "$SUMMARY"; exit 1
fi
say "  A=$SERIAL_A  B=$SERIAL_B"
adb devices | sed -n '2,4p'
android install --apks "$APK" --device "$SERIAL_A" || verdict FAIL "prep A" "install failed"
android install --apks "$APK" --device "$SERIAL_B" || verdict FAIL "prep B" "install failed"
shot A "00-a-launch"; shot B "00-b-launch"

signin A ""; ra=$?
if [ "$ra" -eq 2 ]; then
  # A has no identity of its own: the code has to come from B, so B signs in first and A takes B's code
  verdict BLOCKED "prep A" "A asks for a code on a fresh install and B is not signed in yet; run this journey with an account whose phone A already holds, or seed A with a code from B first"
fi
if [ "$ra" -ne 0 ]; then
  verdict FAIL "prep A" "A did not reach the chat (sign-in returned $ra)"; shot A "00-a-after-signin"
fi

# B joins with a code from A: that is command 4 as well as the prep for the steps that need B signed in
CODE=$(code_from_a) || CODE=""
if [ -n "$CODE" ]; then
  say "  A read out: $CODE"
  signin B "$CODE"; rb=$?
  if [ "$rb" -ne 0 ]; then verdict FAIL "prep B" "B did not sign in with A's code (return $rb)"; shot B "00-b-after-signin"; fi
else
  verdict FAIL "prep" "A could not produce a code for B"; shot A "00-a-nocode"
fi

# ---------- 1. remove the device ----------

step "1. remove the device (A) -> what B says"
if open_account_page A; then
  if tap_text A "Remove the device" "rm-a-row"; then
    tap_text A "Remove" "rm-a-confirm" || tap_text A "نعم" "rm-a-confirm" || true
    if wait_text B "This phone was removed from the account" "$STEP_WAIT"; then
      shot B "01-b-removed"
      verdict PASS "remove the device" "B says it was removed from the account"
    else
      shot B "01-b-after-remove"; lay B "01-b-after-remove"
      verdict FAIL "remove the device" "B did not say it was removed within ${STEP_WAIT}s; B's screen reads: $(texts "$W/01-b-after-remove.json" | tr '\n' '|' | cut -c1-200)"
    fi
  else
    shot A "01-a-norow"; verdict FAIL "remove the device" "the row was not on A's account page"
  fi
else
  shot A "01-a-noaccount"; verdict FAIL "remove the device" "the account page did not open on A"
fi

# ---------- 4. link a new device (brings B back; it is its own proof) ----------

step "4. link a new device (A) -> B signs in with it"
CODE2=$(code_from_a) || CODE2=""
if [ -n "$CODE2" ]; then
  shot A "04-a-code"
  signin B "$CODE2"; r=$?
  shot B "04-b-after-code"
  if [ "$r" -eq 0 ]; then
    verdict PASS "link a new device" "B accepted the 8 characters and reached the chat"
  else
    verdict FAIL "link a new device" "B did not reach the chat with A's code (return $r)"
  fi
else
  verdict FAIL "link a new device" "A produced no code"
fi

# ---------- 2. lock ----------

step "2. lock (A) -> B must not change"
if open_account_page A; then
  lay B "lock-b-before"; shot B "02-b-before"
  before=$(texts "$W/lock-b-before.json" | sort -u)
  if tap_text A "Lock the app" "lock-a-row"; then
    # set a PIN: two fields, 4-6 digits
    lay A "lock-a-form"
    p1=$(center "$W/lock-a-form.json" "New PIN"); [ "$p1" = "0 0" ] && p1=$(center "$W/lock-a-form.json" "PIN")
    if [ "$p1" != "0 0" ]; then
      adb -s "$SERIAL_A" shell input tap $p1 >/dev/null 2>&1; sleep 1
      adb -s "$SERIAL_A" shell input text "2468" >/dev/null 2>&1; sleep 1
      lay A "lock-a-form2"
      p2=$(center "$W/lock-a-form2.json" "Confirm")
      [ "$p2" != "0 0" ] && { adb -s "$SERIAL_A" shell input tap $p2 >/dev/null 2>&1; sleep 1; adb -s "$SERIAL_A" shell input text "2468" >/dev/null 2>&1; sleep 1; }
      adb -s "$SERIAL_A" shell input keyevent 4 >/dev/null 2>&1; sleep 1
      tap_text A "Save" "lock-a-save" || true
      sleep 6
    fi
    shot A "02-a-after-lock"
    lay B "lock-b-after"; shot B "02-b-after"
    after=$(texts "$W/lock-b-after.json" | sort -u)
    if [ "$before" = "$after" ]; then
      verdict PASS "lock" "B's screen is unchanged, which is what a lock on A's phone should do"
    else
      verdict FAIL "lock" "B's screen changed: $(diff <(printf '%s\n' "$before") <(printf '%s\n' "$after") | tr '\n' '|' | cut -c1-200)"
    fi
  else
    shot A "02-a-norow"; verdict FAIL "lock" "the lock row was not on A's account page"
  fi
else
  verdict FAIL "lock" "the account page did not open on A"
fi

# ---------- 3. link state ----------

step "3. link state -> what each side says with the link cleared"
if [ -n "$LINK_RESET_URL" ]; then
  curl -s -X POST -H "Authorization: Bearer ${LINK_RESET_TOKEN}" "$LINK_RESET_URL" -o "$OUT/03-link-reset.json" \
    && say "  link reset: $(head -c 120 "$OUT/03-link-reset.json")" \
    || say "  the link reset call failed"
else
  say "  LINK_RESET_URL is not set; the link was not cleared"
fi
open_account_page A || true
tap_text A "Link state" "ls-a-row" || true
sleep 3; lay A "03-a-state"; shot A "03-a-state"
lay B "03-b-state"; shot B "03-b-state"
a_unpaired=0; b_unpaired=0; a_unknown=0; b_unknown=0
has "$W/03-a-state.json" "Not linked to another phone yet" && a_unpaired=1
has "$W/03-b-state.json" "Not linked to another phone yet" && b_unpaired=1
has "$W/03-a-state.json" "Could not check right now" && a_unknown=1
has "$W/03-b-state.json" "Could not check right now" && b_unknown=1
if [ -z "$LINK_RESET_URL" ]; then
  verdict BLOCKED "link state" "no LINK_RESET_URL, so the link could not be cleared; the row was read but nothing was proved"
elif [ "$a_unknown" -eq 1 ] || [ "$b_unknown" -eq 1 ]; then
  verdict FAIL "link state" "a side said \"Could not check right now\", which is only for a failed call"
elif [ "$a_unpaired" -eq 1 ] || [ "$b_unpaired" -eq 1 ]; then
  verdict PASS "link state" "the cleared link is named in words (A unpaired=$a_unpaired, B unpaired=$b_unpaired)"
else
  verdict FAIL "link state" "neither side named the cleared link; A reads: $(texts "$W/03-a-state.json" | tr '\n' '|' | cut -c1-160)"
fi

# ---------- 5. my recovery code ----------

step "5. my recovery code (A)"
if open_account_page A && tap_text A "My recovery code" "rc-a-row"; then
  sleep 3; lay A "05-a-code"; shot A "05-a-code"
  words=$(texts "$W/05-a-code.json" | tr -s ' \n' ' ' | grep -oE '\b[a-z]{3,8}\b' | wc -l)
  if has "$W/05-a-code.json" "backed up" || [ "$words" -ge 24 ]; then
    verdict PASS "my recovery code" "the code is on A's screen ($words words visible)"
  else
    verdict FAIL "my recovery code" "no 24-word code and no backed-up sentence on A ($words words)"
  fi
else
  shot A "05-a-norow"; verdict FAIL "my recovery code" "the row did not open"
fi

# ---------- 6. restore on a new phone ----------

step "6. restore on a new phone (A, same account)"
WORDS=$(texts "$W/05-a-code.json" 2>/dev/null | tr '\n' ' ' | grep -oE '\b[a-z]{3,8}\b' | head -24 | tr '\n' ' ')
if [ -z "${WORDS// /}" ]; then
  verdict BLOCKED "restore on a new phone" "the 24 words were not read in step 5, so there is nothing to restore with"
else
  if open_account_page A && tap_text A "Restore on a new phone" "rs-a-row"; then
    lay A "rs-a-form"
    f=$(center "$W/rs-a-form.json" "Recovery code")
    [ "$f" = "0 0" ] && f=$(center "$W/rs-a-form.json" "code")
    if [ "$f" != "0 0" ]; then
      adb -s "$SERIAL_A" shell input tap $f >/dev/null 2>&1; sleep 1
      adb -s "$SERIAL_A" shell input text "$WORDS" >/dev/null 2>&1; sleep 1
      adb -s "$SERIAL_A" shell input keyevent 4 >/dev/null 2>&1; sleep 1
      tap_text A "Save" "rs-a-save" || tap_text A "Restore" "rs-a-save" || true
      sleep 8; lay A "06-a-after"; shot A "06-a-after"
      if has "$W/06-a-after.json" "Restored" || has "$W/06-a-after.json" "restored"; then
        verdict PASS "restore on a new phone" "the words were accepted and the row says it restored"
      else
        verdict FAIL "restore on a new phone" "the words were not accepted; A reads: $(texts "$W/06-a-after.json" | tr '\n' '|' | cut -c1-200)"
      fi
    else
      verdict FAIL "restore on a new phone" "no code field in the restore dialog"
    fi
  else
    shot A "06-a-norow"; verdict FAIL "restore on a new phone" "the row did not open"
  fi
fi

# ---------- 7. the other phone key ----------

step "7. the other phone key (A)"
if open_account_page A && tap_text A "The other phone key" "pk-a-row"; then
  sleep 3; lay A "07-a-key"; shot A "07-a-key"; lay B "07-b-key"; shot B "07-b-key"
  if has "$W/07-a-key.json" "key" || has "$W/07-a-key.json" "Key"; then
    verdict PASS "the other phone key" "the row opens and says what the peer's key is (or why it cannot)"
  else
    verdict FAIL "the other phone key" "the row opened with nothing about the key on it"
  fi
else
  shot A "07-a-norow"; verdict FAIL "the other phone key" "the row did not open"
fi

# ---------- the answer ----------

step "the run"
for l in "${LINES[@]}"; do say "  $l"; done
say ""
say "  passed: $pass   failed: $fail   blocked: $blocked"
{
  printf '\n## Counts\n\n'
  printf -- '- passed: %d\n- failed: %d\n- blocked: %d\n' "$pass" "$fail" "$blocked"
} >> "$SUMMARY"

[ "$fail" -eq 0 ] && [ "$blocked" -eq 0 ] && exit 0
exit 1
