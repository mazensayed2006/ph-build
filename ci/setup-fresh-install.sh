#!/usr/bin/env bash
# OURS: the first-run steps a fresh install needs before the chat is reachable, for the device journey.
#
# The journey installs the APK and expects the conversation to be one tap away. On a fresh install it is
# not: there is no session, so the app opens on sign-in, and the first sign-in on a new install is asked
# to make its own key. This does exactly the three things the offline proof does by hand, and nothing
# else - sign in, answer the mint prompt, and land on a screen with the chat's entry on it.
#
# 30/12, RUN 52695381590: THE EMULATOR BOOTED AND THIS SCRIPT STILL LEFT THE APP ON SIGN IN.
# The screen it photographed was the sign-in form with BOTH FIELDS EMPTY, and the run could not say
# why: the script echoed "signed in as ***" whether or not anything had been typed, submitted with
# ENTER only, force-stopped the app 8 seconds later (which throws away a sign-in that is still in
# flight), and never looked at the screen in between. So this version proves each step before the
# next one starts:
#
#   0. the ACCOUNT, over HTTP, before the phone is touched - a 401 there is the account and no amount
#      of tapping will fix it; it also clears the account's PIN and its device link, which the feature
#      gate has to clear for the same reason (an account that is linked to another phone answers the
#      password with "the 8-character code from the other phone" instead of a session).
#   1. the FORM: the field coordinates are printed and a "0 0" fails the run instead of tapping the
#      corner of the screen.
#   2. the TYPING: each field's length is read back from the screen (length only, never the text) and
#      an empty field fails the run by name.
#   3. the SUBMIT: the Sign in button, with ENTER as the fallback, then the screen is polled until it
#      changes - and whatever it changed to is printed, so a PIN, a code screen or a refusal is the
#      finding rather than "still on the sign-in screen".
#
# Env: PH_CI_USER, PH_CI_PASS (required). PH_BASE, PH_BRIDGE_BASE override the two workers.
#      W (scratch dir, default /tmp/shots).
set -uo pipefail
HERE=$(cd "$(dirname "$0")" && pwd)
W="${W:-/tmp/shots}"; mkdir -p "$W"
cp "$HERE/where.py" "$W/where.py" 2>/dev/null || true

[ -n "${PH_CI_USER:-}" ] && [ -n "${PH_CI_PASS:-}" ] || { echo "FAIL PH_CI_USER/PH_CI_PASS are not set"; exit 1; }

BASE="${PH_BASE:-https://phone-health-preview.studentmailmail28.workers.dev}"
BRIDGE="${PH_BRIDGE_BASE:-https://phone-health-bridge.studentmailmail28.workers.dev}"

dump(){ adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml "$W/$1.xml" >/dev/null 2>&1; python3 "$W/where.py" "$W/$1.xml" texts > "$W/$1-texts.txt" 2>/dev/null; }
has(){ grep -qiF -- "$2" "$W/$1-texts.txt" 2>/dev/null; }
fx(){ python3 "$W/where.py" "$W/$1.xml" find "$2" 2>/dev/null; }
press(){ python3 "$W/where.py" "$W/$1.xml" press "$2" 2>/dev/null; }
tapf(){ local p xy; p=$(press "$1" "$2"); { [ -z "$p" ] || [ "$p" = "0 0" ]; } && p=$(fx "$1" "$2"); if [ -z "$p" ] || [ "$p" = "0 0" ]; then echo "MISS [$2] on $1"; return 1; fi; adb shell input tap $p; echo "TAP [$2] at $p"; sleep 2; }
start(){ adb shell am force-stop com.devicehealth.app; adb shell am start -n com.devicehealth.app/.NativeHealthActivity >/dev/null 2>&1; sleep 10; }
# lengths of the EditText fields, "0:12 1:9" - the LENGTH, never the text: this file's output goes
# into a public run log.
fields(){ python3 "$W/where.py" "$W/$1.xml" filled 2>/dev/null; }
# typed through the device's own shell with the text single-quoted, so a password with & ; $ or a
# quote in it arrives as characters instead of being read as shell syntax. A space has to become %s
# because `input text` splits its arguments on spaces.
type_text(){ local t; t=$(printf '%s' "$1" | sed 's/ /%s/g' | sed "s/'/'\\\\''/g"); adb shell "input text '$t'" >/dev/null 2>&1; }

# ---------- 0. the account, over HTTP, before the phone ----------
# WHAT THIS PROVES: whether PH_CI_USER/PH_CI_PASS are a working account on the worker the APK talks
# to. If this is a 401 the phone cannot sign in whatever the harness does, and the run says so in one
# line instead of ending on a form with empty fields.
http_prep(){
  local code body tok
  body=$(jq -n '{username: env.PH_CI_USER, password: env.PH_CI_PASS}' \
        | curl -sS -o "$W/login.json" -w '%{http_code}' -X POST "$BASE/api/login" \
               -H 'content-type: application/json' --data @- 2>"$W/login.err") || code="000"
  code="${body:-000}"
  body=$(cat "$W/login.json" 2>/dev/null)
  tok=$(printf '%s' "$body" | jq -r '.token // empty' 2>/dev/null)
  if [ -z "$tok" ]; then
    echo "ACCOUNT=FAILED POST $BASE/api/login -> HTTP $code ${body:-<empty body>} $(head -c 200 "$W/login.err" 2>/dev/null)"
    case "$code" in
      429) echo "  the worker's rate limit refused this attempt - the harness signing in too often, not the account; the phone is still worth trying, so this run goes on"
           return 0 ;;
      401) echo "  the worker does not know this username with this password - the phone cannot sign in either" ;;
      5*)  echo "  the worker itself failed - nothing to do with the account" ;;
      000) echo "  the request never completed - no network from the runner, or the URL is wrong" ;;
    esac
    return 1
  fi
  echo "ACCOUNT=OK POST $BASE/api/login -> HTTP $code with a token"
  # the PIN: the app's chat lock is an account PIN checked on the server, and a set PIN turns a clean
  # sign-in into a keypad the journey cannot answer.
  code=$(jq -n '{password: env.PH_CI_PASS}' \
        | curl -sS -o "$W/pin-clear.json" -w '%{http_code}' -X POST "$BASE/api/pin/clear" \
               -H "Authorization: Bearer $tok" -H 'content-type: application/json' --data @- 2>/dev/null) || code="000"
  echo "pin clear: POST $BASE/api/pin/clear -> HTTP $code $(cat "$W/pin-clear.json" 2>/dev/null)"
  # the device link: an account that is already linked to another phone answers the password with a
  # code from that phone. The feature gate clears it the same way, against the bridge worker.
  code=$(curl -sS -o "$W/link-reset.json" -w '%{http_code}' -X POST "$BRIDGE/api/bridge/link-reset" \
        -H "Authorization: Bearer $tok" 2>/dev/null) || code="000"
  echo "link reset: POST $BRIDGE/api/bridge/link-reset -> HTTP $code $(cat "$W/link-reset.json" 2>/dev/null)"
  return 0
}
http_prep || { echo "SETUP=FAILED (the account itself does not sign in over HTTP; the phone was not touched)"; exit 1; }

# ---------- 1. the sign-in form, or the door the taps open when there is already a session ----------
# 30/12, RUN 52805864988: ONE dump after a fixed wait, taken before the taps had opened anything, held
# neither "Username" nor "Sign in", so this script fell through to "the install already has a session" -
# and the very next screen it photographed WAS the sign-in form, so the run died on it. A screen that
# shows neither is not evidence of a session. Poll until one of the two actually appears, name which,
# and fail when neither does: unknown is not success.
start
# the health page hides its door behind taps on the battery card; five of them open it
for i in 1 2 3 4 5; do adb shell input tap 500 400; sleep 1; done
# AN ANR DIALOG IS NOT THE APP (run 53276852232, 2/1). The emulator's launcher stopped answering and
# "Pixel Launcher isn't responding / Close app / Wait" sat over everything for the whole sixty seconds,
# so the script reported a sign-in failure for a phone whose account had signed in fine over HTTP. The
# dialog is dismissed and the round carries on: a slow emulator is not an account problem, and saying
# so is the difference between fixing the harness and chasing the wrong thing.
anr_dismiss(){
  if has "$1" "isn't responding" || has "$1" "Respond" || has "$1" "Close app"; then
    local w
    w=$(python3 "$HERE/ui.py" find "$W/$1.xml" '^Wait$' 2>/dev/null) || w=""
    if [ -n "$w" ] && [ "$w" != "MISS" ]; then adb shell input tap $w; echo "ANR: tapped Wait at $w"; else adb shell input keyevent 4; echo "ANR: pressed back"; fi
    sleep 2
    return 0
  fi
  return 1
}
MODE=""
for i in $(seq 1 10); do
  sleep 6; dump setup-1
  anr_dismiss setup-1 && { echo "round $i: an ANR dialog was in front of the app - dismissed, starting the app again"; start; for j in 1 2 3 4 5; do adb shell input tap 500 400; sleep 1; done; continue; }
  if has setup-1 "Username" || has setup-1 "Sign in"; then MODE=FORM; break; fi
  # the settings screen is behind the same door, and it only opens for a session
  if has setup-1 "Updates"; then MODE=SESSION; break; fi
  echo "round $i: neither the sign-in form nor the settings door is on screen yet; tapping the door again"
  for j in 1 2 3 4 5; do adb shell input tap 500 400; sleep 1; done
done
echo "setup-1: MODE=${MODE:-UNKNOWN} fields=$(fields setup-1)"

if [ "$MODE" = "FORM" ]; then
  U=$(python3 "$W/where.py" "$W/setup-1.xml" class 'android.widget.EditText#0')
  P=$(python3 "$W/where.py" "$W/setup-1.xml" class 'android.widget.EditText#1')
  echo "sign-in form: user=$U pass=$P  fields=$(fields setup-1)"
  if [ -z "$U" ] || [ "$U" = "0 0" ] || [ -z "$P" ] || [ "$P" = "0 0" ]; then
    echo "SETUP=FAILED (the sign-in form has no editable fields to tap: $W/setup-1-texts.txt)"
    exit 1
  fi

  # ---------- 2. the typing, read back ----------
  adb shell input tap $U; sleep 1; type_text "$PH_CI_USER"; sleep 2
  dump setup-user
  F1=$(fields setup-user); echo "after the username: fields=$F1"
  adb shell input tap $P; sleep 1; type_text "$PH_CI_PASS"; sleep 2
  dump setup-pass
  F2=$(fields setup-pass); echo "after the password: fields=$F2"
  LEN0=$(printf '%s' "$F2" | sed -n 's/^0:\([0-9]*\).*/\1/p')
  LEN1=$(printf '%s' "$F2" | sed -n 's/.*1:\([0-9]*\).*/\1/p')
  if [ -z "${LEN0:-}" ] || [ "${LEN0:-0}" = "0" ] || [ -z "${LEN1:-}" ] || [ "${LEN1:-0}" = "0" ]; then
    echo "TYPING DID NOT LAND (username length ${LEN0:-?}, password length ${LEN1:-?}) - the fields are in $W/setup-pass.xml"
    echo "SETUP=FAILED (nothing was submitted; there is no point pressing a button over empty fields)"
    exit 1
  fi
  echo "typed: username $LEN0 characters, password $LEN1 characters"

  # ---------- 3. the submit ----------
  tapf setup-pass "Sign in" || true
  sleep 3; dump setup-after-tap
  if has setup-after-tap "Username"; then
    echo "the button did not take it; pressing ENTER in the password field"
    adb shell input keyevent 66
  fi

  # ---------- 4. wait for the screen to change, and say what it changed to ----------
  # A sign-in on a cold emulator is not instant, and the old script force-stopped the app eight
  # seconds after typing, which throws away a request that is still in flight.
  verdict=""
  SUBMITS=0
  for i in $(seq 1 15); do
    sleep 6; dump setup-2
    # THE FORM COMES FIRST, ALWAYS. RUN 52807702250 read "code from the other phone" off the sign-in
    # screen itself, because the form carries a button with exactly those words
    # (native_login_have_code, "I have a code from the other phone") - so the run declared the account
    # linked to another phone at round 1, while the app had never even submitted. A phrase that is on
    # the form cannot mean the form is gone; the form is checked first, and the linked-phone screen is
    # matched on its own sentence (native_login_code_needed).
    if has setup-2 "Username" || has setup-2 "Sign in"; then
      verdict="FORM"
      # THE FIRST TAP CAN BE EATEN BY THE SOFT KEYBOARD. RUN 52810370413 tapped "Sign in" once and
      # then only watched the screen for ninety seconds, so a tap that the IME swallowed looked
      # exactly like a sign-in that the worker refused - and the stub's log held not one request.
      # Close the keyboard (only when it is actually up) and press the button again, three times.
      if [ $((i % 3)) -eq 0 ] && [ "$SUBMITS" -lt 3 ]; then
        if adb shell dumpsys input_method 2>/dev/null | grep -q "mInputShown=true"; then
          adb shell input keyevent 4 >/dev/null 2>&1; sleep 1
          echo "the keyboard was up; closed it (round $i)"
        fi
        tapf setup-2 "Sign in" || true
        SUBMITS=$((SUBMITS+1))
        echo "submit again: round $i, attempt $SUBMITS"
      fi
      continue
    fi
    if has setup-2 "PIN"; then
      echo "the app is asking for the account PIN after signing in (round $i)"
      verdict="PIN"
      continue
    fi
    if has setup-2 "This phone gets a new key" || has setup-2 "MAKE A NEW KEY"; then
      echo "the app is asking to make this phone a new key (round $i)"
      tapf setup-2 "MAKE A NEW KEY" || true
      sleep 6
      verdict="MINT"
      continue
    fi
    if has setup-2 "This phone was removed from the account"; then
      verdict="CODE"
      echo "===== the account answered by asking for the code from the other phone; the screen reads ====="
      sed -n '1,10p' "$W/setup-2-texts.txt"
      break
    fi
    verdict="OTHER"
    echo "the sign-in screen is gone after $((i * 6))s; the screen now reads:"
    sed -n '1,6p' "$W/setup-2-texts.txt"
    break
  done
  echo "sign-in: last verdict $verdict after the wait"
  if [ "$verdict" = "FORM" ] || [ "$verdict" = "CODE" ] || [ "$verdict" = "PIN" ]; then
    echo "SETUP=FAILED (the app never left the sign-in path: $verdict; the dump is $W/setup-2-texts.txt)"
    # EVERY LINE, NOT THE FIRST TEN. The form's own error message sits BELOW the button, so the
    # ten-line print cut off exactly the sentence that says why the sign-in did not take.
    sed -n '1,40p' "$W/setup-2-texts.txt" | sed 's/^/  /'
    exit 1
  fi
elif [ "$MODE" = "SESSION" ]; then
  echo "no sign-in screen: the settings door is open, so this install already has a session"
else
  echo "SETUP=FAILED (after 60s neither the sign-in form nor the settings door appeared; the screen reads:)"
  sed -n '1,10p' "$W/setup-1-texts.txt"
  exit 1
fi

# the mint prompt: a new install has no key of its own until it makes one
for i in 1 2 3 4; do
  dump setup-mint 2
  has setup-mint "This phone gets a new key" || break
  tapf setup-mint "MAKE A NEW KEY" || break
  sleep 8
done

# land somewhere the chat is reachable from, and say which screen that is
start
for i in 1 2 3 4 5; do adb shell input tap 500 400; sleep 1; done
sleep 12
dump setup-ready 4
echo "--- the screen the journey starts from:"; sed -n '1,8p' "$W/setup-ready-texts.txt"

# OURS (30/12): SAY SO WHEN THE SIGN-IN DID NOT TAKE.
#
# Every journey run tonight printed "setup ran" and then photographed the SIGN IN screen - the app was
# never signed in, so there was no conversation to open and the composer could not be found. A setup
# step that reports success while the app is still on the sign-in screen is the same disease as a gate
# that is green over zero classes: the run is not evidence, whatever it printed afterwards.
if has setup-ready "Sign in" || has setup-ready "Username" || has setup-ready "Create new account"; then
  echo "SETUP=FAILED (still on the sign-in screen after signing in as ${PH_CI_USER:-?})"
  echo "  the dump that says so: $W/setup-ready-texts.txt"
  exit 1
fi
echo "SETUP=OK (signed in, and the screen the journey starts from is not the sign-in screen)"
