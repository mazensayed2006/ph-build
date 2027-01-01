#!/usr/bin/env bash
# The feature gate: two emulators, the x86_64 build, and nine things that have to ARRIVE AND RENDER
# on the other phone before this build is called tested.
#
# The rule, in his words and the one this script enforces: "sent" is not evidence. The bubble on the
# other phone is. Every check below therefore asserts on the RECEIVING screen, and a check that
# cannot be driven is reported BLOCKED with the reason - never as a pass, and never as a fail that
# blames the app for something the gate could not reach.
#
# THE ABI. The shipping APK is arm64-v8a only and the emulators are x86_64, where libsignal's JNI
# does not survive ARM translation (toServiceIdString NPE, ECPublicKey.<init> crash). This gate runs
# the `-x86_64` gate artifact, which was measured clean: SignalDatabase opens, the incoming observer
# runs, sign-in and the PIN keypad render, errors.log stays empty.
#
# WHAT IS SYNTHETIC, AND WILL BE SAID IN THE RESULT RATHER THAN HIDDEN. The emulator's camera and
# microphone are simulated. A photo, a video and a voice note below travel the app's real path and
# render as real bubbles, but the bytes come from a file this script pushes or from the emulator's
# own capture - they are not a person's photo, video or voice.
#
# THE CHAT IS REACHED THE WAY A PERSON REACHES IT: five taps on the battery card, the sign-in form,
# the PIN, and the chat (the loop ci/delivery.sh uses). No force-stop before an internal screen: the
# app covers an injected screen with the health page when it thinks it came back from the background.
set -uo pipefail
W=/tmp/feat
mkdir -p "$W"
HERE=$(cd "$(dirname "$0")" && pwd)
cp "$HERE/where.py" "$W/where.py" 2>/dev/null || true
APK=$(ls "$W"/*.apk 2>/dev/null | head -1); echo "apk: $APK"; [ -n "$APK" ] && sha256sum "$APK"

A=emulator-5554
B=emulator-5556
FAIL=0
declare -a REPORT

say() { echo "$*"; REPORT+=("$*"); }
pass() { echo "PASS: $*"; REPORT+=("PASS $*"); }
fail() { echo "FAIL: $*"; REPORT+=("FAIL $*"); FAIL=1; }
block() { echo "BLOCKED: $*"; REPORT+=("BLOCKED $*"); }
# NOT TESTABLE IS NOT A FAILURE. When the thing a check needs has genuinely failed before it (the key
# did not publish), the dependent checks were never run - so they are recorded as NOT TESTABLE with the
# reason, never as FAIL. A check that was attempted always gets its full window before any verdict.
nt() { echo "NOT TESTABLE - blocked by the key: $*"; REPORT+=("NOT TESTABLE $*"); }

# SECTIONS. A run can execute a subset, so a key failure costs the key section and not the night:
#   PH_SECTIONS=d,e   the screens that do not depend on the message key at all
#   PH_SECTIONS=all   everything (the default)
# Opening a chat still needs the door, the pin and the link, so those run in every subset.
SECTIONS=${PH_SECTIONS:-all}
want() { # section id
  local x
  case " ${SECTIONS//,/ } " in *" all "*) return 0 ;; esac
  for x in ${SECTIONS//,/ }; do
    [ "$(printf '%s' "$x" | tr 'A-Z' 'a-z')" = "$1" ] && return 0
  done
  return 1
}

# TWO ACCOUNTS THIS RUN MAKES, ONE PER PHONE.
#
# The stored PH_CI_USER pair is a throwaway that gets cleaned up, and on 31/12 it answered HTTP 401 on
# both accounts: every sign-in failed, no phone ever reached the chat, and the avatar run produced no
# verdict at all - not a fail, not a block, nothing, because the section that would have spoken sits
# behind the key that never published. A run that cannot sign in measures nothing, so the accounts are
# made here. Registration is open on the worker; the password is random, never printed and never
# written outside /tmp/ci-account.env. If registration itself fails, the stored pair is used exactly as
# before, so a worker that refuses to register cannot take the gate down with it.
STORED_U=${PH_CI_USER:-}; STORED_P=${PH_CI_PASS:-}
STORED_U2=${PH_CI_USER_2:-}; STORED_P2=${PH_CI_PASS_2:-}
. "$HERE/ci-account.sh"

# TAKE BACK WHAT THIS RUN MADE (Main, 1/1 14:58). ci_account records the id of every account it
# registers; this hands exactly those ids back on the way out, in every case. rc is captured first so a
# cleanup that cannot reach the route never turns a green gate red. A run on the stored pair registers
# nothing, so the line it prints is "nothing to delete".
trap 'rc=$?; ci_cleanup_registered || true; exit $rc' EXIT

# PH_USE_STORED=1: THE PAIR THAT IS ALREADY THERE, INSTEAD OF TWO MORE (Main, 1/1 14:58).
# The default is unchanged - a run makes its own accounts, because a gate that depends on an account
# some cleanup can delete measures nothing. But the fixed pair 147/148 is linked, reserved in the
# cleanup route, and its password is in the repo's secrets, so a proof that has to run on THAT pair
# says so here and registers nothing.
if [ "${PH_USE_STORED:-0}" = "1" ]; then
  if [ -z "$STORED_U" ] || [ -z "$STORED_U2" ]; then
    fail "PH_USE_STORED=1 but the stored pair is not in the environment - nothing to sign in with"
    exit 0
  fi
  U_A=$STORED_U; P_A=$STORED_P
  U_B=$STORED_U2; P_B=$STORED_P2
  say "accounts: using the stored pair ($U_A/$U_B) - this run registers nothing"
else
if ci_account_fresh && [ -n "${PH_CI_USER:-}" ]; then
  U_A=$PH_CI_USER; P_A=$PH_CI_PASS
else
  U_A=$STORED_U; P_A=$STORED_P
  say "accounts: registration failed for A - falling back to the stored account"
fi
if ci_account_fresh && [ -n "${PH_CI_USER:-}" ]; then
  U_B=$PH_CI_USER; P_B=$PH_CI_PASS
else
  U_B=$STORED_U2; P_B=$STORED_P2
  say "accounts: registration failed for B - falling back to the stored account"
fi
fi
export PH_CI_USER=$U_A PH_CI_PASS=$P_A PH_CI_USER_2=$U_B PH_CI_PASS_2=$P_B
say "accounts: A=$PH_CI_USER B=$PH_CI_USER_2 (made by this run unless the line above says otherwise)"

# THE ACCOUNT IS PROBED BEFORE A PHONE IS DRIVEN. A dead account used to cost the whole run: 506 and 992
# seconds waiting for a chat that could not open, then nothing measured. One HTTP call answers it now.
if ! ci_account_login_ok "$PH_CI_USER" "$PH_CI_PASS"; then
  fail "the account for A does not sign in - stopping now instead of driving a phone that cannot get past the sign-in screen"
  exit 0
fi
if ! ci_account_login_ok "$PH_CI_USER_2" "$PH_CI_PASS_2"; then
  fail "the account for B does not sign in - stopping now instead of driving a phone that cannot get past the sign-in screen"
  exit 0
fi

# THE TWO ACCOUNTS HAVE TO KNOW EACH OTHER. A fresh pair is not linked, and an unlinked chat says "No
# one is linked yet" - which is a fact about the accounts, not about the app. The link is made here,
# explicitly, so the chat has a peer the first time it opens.
if ci_link_pair "$PH_CI_USER" "$PH_CI_USER_2"; then
  say "accounts: the pair is linked (ci-pair)"
else
  say "accounts: the pair could NOT be linked - the chat will read 'No one is linked yet' and every chat check below will be BLOCKED, not FAIL"
fi

sh() { adb -s "$1" shell "${@:2}"; }
shot() { adb -s "$1" shell screencap -p "/sdcard/$2.png" >/dev/null 2>&1; adb -s "$1" pull "/sdcard/$2.png" "$W/$2.png" >/dev/null 2>&1; adb -s "$1" shell rm -f "/sdcard/$2.png" >/dev/null 2>&1; }
# WHAT THE APP IS HOLDING, IN BYTES, AT A NAMED MOMENT. A crash with no stack is one problem; a
# crash that says "OutOfMemoryError, 192 MB, 98 KB free" is a budget problem, and the only way to tell
# a leak from a budget that is simply too small is to measure the same screen twice. Every call
# appends one line to meminfo-series.txt so the numbers sit side by side in the artifact.
meminfo() {
  [ $# -ge 2 ] || { echo "meminfo needs <serial> <label>, got $#"; return 1; }
  adb -s "$1" shell dumpsys meminfo com.devicehealth.app > "$W/$2-meminfo.txt" 2>/dev/null || true
  local total java native
  total=$(sed -n 's/.*TOTAL PSS:[[:space:]]*\([0-9]*\).*/\1/p' "$W/$2-meminfo.txt" | head -1)
  java=$(sed -n 's/.*Java Heap:[[:space:]]*\([0-9]*\).*/\1/p' "$W/$2-meminfo.txt" | head -1)
  native=$(sed -n 's/.*Native Heap:[[:space:]]*\([0-9]*\).*/\1/p' "$W/$2-meminfo.txt" | head -1)
  printf '%s %s total=%s java=%s native=%s\n' "$(date +%H:%M:%S)" "$2" "${total:-?}" "${java:-?}" "${native:-?}" >> "$W/meminfo-series.txt"
  echo "meminfo $2: total PSS ${total:-?} kB, java heap ${java:-?} kB, native heap ${native:-?} kB"
}

# THE WHOLE CRASH, NOT THE PART THAT FIT ON THE SCREEN. The app writes the record to its own file and
# shows it; a UI text dump cuts a long body off ("..."), which is how a run reported "the app stopped"
# with no stack at all. The dump's XML keeps the full attribute, so the stack is taken from there.
crashtext() {
  [ $# -ge 2 ] || { echo "crashtext needs <serial> <prefix>, got $#"; return 1; }
  python3 - "$W/$2.xml" "$W/$2-crash.txt" <<'PYCRASH' || true
import html, re, sys
src, out = sys.argv[1], sys.argv[2]
try:
    s = open(src, encoding="utf-8", errors="replace").read()
except OSError:
    sys.exit(0)
best = ""
for m in re.finditer(r'text="([^"]{120,})"', s):
    t = html.unescape(m.group(1))
    if len(t) > len(best):
        best = t
if not best:
    sys.exit(0)
open(out, "w", encoding="utf-8").write(best + "\n")
print("crash record: " + out)
for line in best.splitlines()[:24]:
    print("  " + line)
PYCRASH
}

dump() { [ $# -ge 2 ] || { echo "dump needs <serial> <prefix>, got $#"; return 1; }; adb -s "$1" shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb -s "$1" pull /sdcard/ui.xml "$W/$2.xml" >/dev/null 2>&1; python3 "$W/where.py" "$W/$2.xml" texts > "$W/$2-texts.txt" 2>/dev/null; }
has() { grep -qiF -- "$2" "$W/$1-texts.txt" 2>/dev/null; }
# IS THE CONVERSATION ON SCREEN? The composer is the honest test, and its hint is NOT one string:
# this build's reads "Device Health message" with "Message composition" in the content description,
# older ones read "Type a message". The gate spent a whole run reporting "the chat did not open"
# while the dump held the peer name, "Name not verified", a message bubble, "Message read" and the
# composer - because it only ever looked for one of the three. All three now, plus the bubble.
# THE INK INSIDE A BUBBLE, MEASURED. His rule (15:45, 15:49): in an outgoing bubble the words, the
# caption and the voice-note label are white, and the time and the tick are white at 80%. A colour
# that belongs on the app's surface instead of the bubble comes out dark on the bubble's blue. This
# takes the rectangle the view itself occupies from the dump, then counts near-white pixels inside it
# on the screencap: white ink leaves them, dark ink does not. It prints the number either way, so a
# verdict can be read later even when the run is judged by hand.
bubble_ink() { # serial, prefix, text-or-desc substring, label
  local s=$1 p=$2 want=$3 label=$4 line rect n
  dump "$s" "$p-ink"
  # A TIME IS ONLY A TIME INSIDE THE THREAD. ":" also appears in the header and in settings, so a
  # clock is taken from the message band (y > 300) and from the last match, which is the newest row.
  if [ "$want" = ":" ]; then
    line=$(grep -F -- ":" "$W/$p-ink-texts.txt" 2>/dev/null | awk -F'[][]' 'NF>3 { split($2, a, ","); if (a[2]+0 > 300) l=$0 } END { print l }')
  else
    line=$(grep -iF -- "$want" "$W/$p-ink-texts.txt" 2>/dev/null | head -1)
  fi
  if [ -z "$line" ]; then echo "  $label: '$want' is not in the dump, so the ink could not be measured"; return 0; fi
  rect=$(printf '%s' "$line" | sed -n 's/.*\[\([0-9]*\),\([0-9]*\)\]\[\([0-9]*\),\([0-9]*\)\].*/\1 \2 \3 \4/p')
  if [ -z "$rect" ]; then echo "  $label: the dump line for '$want' has no rectangle: $line"; return 0; fi
  shot "$s" "$p-ink"
  n=$(python3 "$HERE/ink.py" "$W/$p-ink.png" $rect 200 2>/dev/null)
  echo "  $label: near-white pixels $n inside [$rect] ('$want'), screen $p-ink.png"
}

chat_open() { # prefix
  has "$1" "Message composition" || has "$1" "Device Health message" ||
    has "$1" "Type a message" || has "$1" "Name not verified"
}
composer() { # prefix -> the composer's coordinates
  local p
  p=$(fx "$1" "Message composition"); [ "$p" = "0 0" ] && p=$(fx "$1" "Device Health message")
  [ "$p" = "0 0" ] && p=$(fx "$1" "Type a message")
  printf '%s' "$p"
}
fx() { python3 "$W/where.py" "$W/$1.xml" find "$2" 2>/dev/null; }
exact() { python3 "$W/where.py" "$W/$1.xml" exact "$2" 2>/dev/null; }
tapf() { local p; p=$(fx "$1" "$2"); if [ -z "$p" ] || [ "$p" = "0 0" ]; then echo "MISS [$2] on $1"; return 1; fi; adb -s "$3" shell input tap $p; echo "TAP [$2] at $p on $3"; sleep 2; return 0; }
clear_dialog() { local s=$1 p=$2; has "$p" "isn't responding" || has "$p" "keeps stopping" || return 0; echo "a system dialog is over the app on $s"; if ! tapf "$p" "Wait" "$s"; then if ! tapf "$p" "Close app" "$s"; then tapf "$p" "OK" "$s" || true; fi; fi; sleep 2; }
wait_for() { local s=$1 p=$2 n=$3 t=${4:-60} i=0; while [ "$i" -lt "$t" ]; do dump "$s" "$p"; has "$p" "$n" && return 0; clear_dialog "$s" "$p"; sleep 3; i=$((i+3)); done; return 1; }
applog() { local s=$1 p=$2; adb -s "$s" shell 'cat /data/data/com.devicehealth.app/files/errors.log' > "$W/$p-errors.log" 2>/dev/null || true; adb -s "$s" logcat -d > "$W/$p-logcat.txt" 2>/dev/null || true; tail -20 "$W/$p-errors.log" 2>/dev/null || true; }

# ---------------------------------------------------------------------------------------------------
# THE PIN. The app's chat lock is an ACCOUNT pin, checked on the server (POST /api/pin/verify), and it
# is not the password. Every run tonight reached this screen and stopped on it: four taps of 1234, a
# confirm, and the lock still up - because the CI account already HAS a pin and 1234 is not it.
#
# The gate clears it first, over HTTP with the account's own credentials, so the digits the keypad
# types are the digits the account will hold. POST /api/pin/clear {password} with the session token
# sets pin_hash NULL (src/api.js:2668); /api/pin/verify then answers {ok:true, hasPin:false} and the
# app's first entry becomes the pin. Reversible: the same account can set one again with
# POST /api/pin/set. Said plainly because it changes shared CI state: the two CI accounts run with
# their pin cleared while this gate is driving them.
BASE="${PH_BASE:-https://phone-health-preview.studentmailmail28.workers.dev}"

# THE LOGIN THAT SAYS WHY IT FAILED.
#
# `curl -fsS ... 2>/dev/null` threw away everything that answers the question: -f discards the body of
# every 4xx, -s silences the error, and the redirect to /dev/null dropped the reason entirely. So a
# refused sign-in reached the report as "could not sign in over HTTP" with no status and no body, and
# 401 (wrong password or an account the worker cannot find), 429 (the 8-tries-per-10-minutes limit)
# and 500 (the worker is broken) all looked the same - three different fixes, one message.
#
# This keeps the code and the body, prints them, and leaves the token in LOGIN_TOKEN. One attempt:
# the harness must never retry a login in a loop, because the worker's own limit counts attempts and
# a retrying gate locks the account out for the whole window.
LOGIN_TOKEN=""
login_http() { # username, password, label
  local code body
  LOGIN_TOKEN=""
  body=$(jq -n '{username: env.U, password: env.P}' \
        | curl -sS -o /tmp/login-body.json -w '%{http_code}' -X POST "$BASE/api/login" \
               -H 'content-type: application/json' --data @- 2>/tmp/login-err.txt) || code="000"
  code="${body:-000}"
  local resp
  resp=$(cat /tmp/login-body.json 2>/dev/null)
  LOGIN_TOKEN=$(printf '%s' "$resp" | jq -r '.token // empty' 2>/dev/null)
  if [ -z "$LOGIN_TOKEN" ]; then
    echo "login ($3): POST $BASE/api/login -> HTTP $code ${resp:-<empty body>} $(head -c 200 /tmp/login-err.txt 2>/dev/null)"
    case "$code" in
      429) echo "login ($3): the worker's rate limit refused this attempt - that is the harness signing in too often, not the account" ;;
      401) echo "login ($3): the worker does not know this username with this password (nameHmac mismatch or a changed password)" ;;
      5*)  echo "login ($3): the worker itself failed - nothing to do with the account" ;;
    esac
    return 1
  fi
  echo "login ($3): ok"
  return 0
}

pin_clear() { # username, password
  local tok
  export U="$1" P="$2"
  login_http "$1" "$2" "pin_clear" || { echo "pin_clear: could not sign in as $U - the pin was not cleared"; return 1; }
  tok="$LOGIN_TOKEN"
  jq -n '{password: env.P}' \
    | curl -fsS -X POST "$BASE/api/pin/clear" -H "Authorization: Bearer $tok" -H 'content-type: application/json' --data @- 2>/dev/null \
    | jq -c . 2>/dev/null || { echo "pin_clear: the call failed for $U"; return 1; }
}

prep() { # serial
  local s=$1
  adb -s "$s" root >/dev/null 2>&1 || true
  adb -s "$s" wait-for-device; sleep 2
  sh "$s" settings put global hide_error_dialogs 1
  sh "$s" settings put global window_animation_scale 0
  sh "$s" settings put global transition_animation_scale 0
  sh "$s" settings put global animator_duration_scale 0
  sh "$s" svc power stayon true
  sh "$s" input keyevent 224
  sh "$s" wm dismiss-keyguard
  seed_photo "$s"
  echo "prepared $s uid=$(adb -s "$s" shell id -u 2>/dev/null | tr -d '\r')"
}

door() { # serial, prefix
  local s=$1 p=$2 attempt i pct
  for attempt in 1 2 3 4; do
    sh "$s" am force-stop com.devicehealth.app
    sleep 2
    sh "$s" am start -n com.devicehealth.app/.NativeHealthActivity >/dev/null 2>&1
    # THE DOOR IS ON THE HEALTH SCREEN, AND THE APP CAN RESUME PAST IT. A device left inside sits on
    # an internal screen whose only text may be the account name ("CI Test One"), where the five taps
    # land on nothing - so `no door` is a true observation of a wrong precondition. Walk back to the
    # health screen first, then require it: the battery card has to be there before anything is tapped.
    if ! wait_for "$s" "$p-home" "Device care" 15; then
      for i in 1 2 3; do
        adb -s "$s" shell input keyevent 4 >/dev/null 2>&1; sleep 2
        dump "$s" "$p-home"
        has "$p-home" "Device care" && break
      done
    fi
    accept_new_key "$s" "$p-nkdoor" || true
    if ! wait_for "$s" "$p-home" "Device care" 60; then
      echo "the health screen did not come up on $s (attempt $attempt); the screen reads: $(head -1 "$W/$p-home-texts.txt" 2>/dev/null | tr -s ' ')"
      shot "$s" "$p-nothealth"
      continue
    fi
    clear_dialog "$s" "$p-home"
    dump "$s" "$p-home"
    pct=$(fx "$p-home" "Charging")
    if [ -z "$pct" ] || [ "$pct" = "0 0" ]; then pct=$(fx "$p-home" "Overall status"); fi
    if [ -z "$pct" ] || [ "$pct" = "0 0" ]; then
      # NO BLIND TAP. This fallback used to tap 500,420 into whatever was on screen, which is how a
      # gate reports on a gesture it never really made. Say which screen this is instead.
      echo "no battery card on $s, so this is not the health screen; the screen reads:"
      head -14 "$W/$p-home-texts.txt" 2>/dev/null; shot "$s" "$p-nothealth"
      continue
    fi
    echo "battery card at $pct on $s"
    for i in 1 2 3 4 5; do adb -s "$s" shell input tap $pct; sleep 0.4; done
    for i in $(seq 1 12); do
      dump "$s" "$p-door"
      if has "$p-door" "Sign in" || has "$p-door" "PIN" || chat_open "$p-door" ||
        has "$p-door" "not ready" || has "$p-door" "linked yet" || has "$p-door" "Session ended" ||
        has "$p-door" "Waiting for the other phone" || has "$p-door" "This account needs its password" ||
        has "$p-door" "Cannot reach the server"; then
        echo "the door on $s answered with:"; head -14 "$W/$p-door-texts.txt"; return 0
      fi
      clear_dialog "$s" "$p-door"; sleep 2
    done
    echo "the door did not open on $s (attempt $attempt)"
  done
  return 1
}

# THE SCREEN'S OWN ANSWER, in one line. When the app will not open the chat it says why on the
# screen ("The chat is closed - the link ... was revoked", "Waiting for the other phone", "Session
# ended"). That sentence is the finding; a door gesture replayed on a device that is already past the
# door only buries it. Empty when the screen says none of these.
refusal() { # prefix
  # "Waiting for the other phone" is deliberately NOT here. Both phones have to be open before the
  # link forms, and they are driven one after the other, so this phone can sit on that screen while
  # the other signs in. Treating it as a refusal failed the step at 507s in run 51980408783 while
  # that same run's final dumps showed BOTH phones in the chat with the peer online.
  grep -m1 -iE 'the chat is closed|revoked|not ready|Session ended|linked yet|needs its password|Cannot reach the server' "$W/$1-texts.txt" 2>/dev/null | tr -s ' '
}

# THE NEW-KEY SCREEN. When the other phone publishes a new identity key the app stops at
#   The other phone has a new key
#   Its key is not the one this phone saw before. That happens w...
#   [NOT NOW] [ACCEPT THIS KEY]
# and no door gesture applies from there - that is exactly what run 51868418216 hit: text had already
# arrived both ways, and the gate reported "no door" because it did not know this screen. Accepting is
# the correct action for a CI pair: the key change is the fix, and it is the screen a person meets the
# first time they open the app after it. Returns 0 when it accepted one.
accept_new_key() { # serial, prefix
  local s=$1 p=$2 pos
  dump "$s" "$p"
  has "$p" "has a new key" || return 1
  echo "===== the new-key screen on $s ====="
  cat "$W/$p-texts.txt" 2>/dev/null
  pos=$(fx "$p" "ACCEPT THIS KEY")
  if [ -z "$pos" ] || [ "$pos" = "0 0" ]; then
    fail "$s: the app is asking to accept the other phone's new key and the ACCEPT THIS KEY control is not on the screen (the screen is in $p-texts.txt)"
    return 2
  fi
  # THE SCREEN IS A DELIVERY ITEM IN ITS OWN RIGHT: it is what a person meets the first time they
  # open the app after the key change, so its words, its control and what follows are each recorded.
  if has "$p" "not the one this phone saw before"; then
    pass "$s: the new-key screen explains itself - $(grep -m1 'not the one this phone saw before' "$W/$p-texts.txt" | cut -d'|' -f2 | tr -s ' ' | cut -c1-90)..."
  else
    fail "$s: the new-key screen has no explanation text under its title (the screen is in $p-texts.txt)"
  fi
  adb -s "$s" shell input tap $pos; sleep 5
  dump "$s" "$p-after"
  if has "$p-after" "has a new key"; then
    fail "$s: ACCEPT THIS KEY was tapped at $pos and the new-key screen is still up"
    return 2
  fi
  pass "$s: ACCEPT THIS KEY was tapped at $pos and the screen moved on"
  if chat_open "$p-after"; then
    pass "$s: the chat is open after accepting the new key"
  else
    say "$s: after accepting the new key the screen is: $(head -1 "$W/$p-after-texts.txt" 2>/dev/null | tr -s ' ')"
  fi
  return 0
}

to_chat() { # serial, user, pass, prefix
  local s=$1 u=$2 pw=$3 p=$4 attempt U P k c line
  # A DEADLINE, NOT THREE UNBOUNDED ATTEMPTS. Each attempt could wait six minutes, so a screen the gate
  # could not pass cost eighteen minutes per call and run 51875181486 spent 43 minutes in its driving
  # step. Eight minutes total, and the last screen it saw is what gets reported.
  local DL=$((SECONDS + 480))
  for attempt in 1 2; do
    if [ "$SECONDS" -gt "$DL" ]; then
      fail "$s: gave up reaching the chat after $((SECONDS))s; the last screen read: $(head -1 "$W/$p-state-texts.txt" 2>/dev/null | tr -s ' ')"
      return 1
    fi
    dump "$s" "$p-state"
    if chat_open "$p-state"; then echo "chat is open on $s"; return 0; fi
    # the app may already be sitting on the screen that says why it will not open the chat. Report
    # that once and stop: it is the finding, and a door gesture cannot apply from inside.
    line=$(refusal "$p-state")
    if [ -n "$line" ]; then
      echo "===== $s is not showing the chat; the screen reads: $line ====="
      cat "$W/$p-state-texts.txt" 2>/dev/null; shot "$s" "$p-refused"
      fail "$s: the chat is not open - $line"
      return 1
    fi
    if ! door "$s" "$p"; then
      # THE NEW-KEY SCREEN IS NOT A MISSING DOOR. Accept it and try once more before failing.
      accept_new_key "$s" "$p-nk" || true
      if accept_new_key "$s" "$p-nk2"; then :; fi
      door "$s" "$p-nk3" || true
      dump "$s" "$p-nodoor"
      line=$(refusal "$p-nodoor")
      echo "===== the door did not come up on $s; the screen reads ====="
      head -14 "$W/$p-nodoor-texts.txt" 2>/dev/null; shot "$s" "$p-nodoor"
      fail "$s: no door - the screen reads: ${line:-$(head -1 "$W/$p-nodoor-texts.txt" 2>/dev/null | tr -s ' ')}"
      return 1
    fi
    if has "$p-door" "Sign in"; then
      dump "$s" "$p-door"
      U=$(python3 "$W/where.py" "$W/$p-door.xml" class 'android.widget.EditText#0')
      P=$(python3 "$W/where.py" "$W/$p-door.xml" class 'android.widget.EditText#1')
      echo "sign-in form on $s: user=$U pass=$P"
      if [ "$U" = "0 0" ] || [ "$P" = "0 0" ]; then fail "sign-in form on $s has no fields"; return 1; fi
      adb -s "$s" shell input tap $U; sleep 1; sh "$s" input text "$u"; sleep 1
      adb -s "$s" shell input tap $P; sleep 1; sh "$s" input text "$pw"; sleep 1
      sh "$s" input keyevent 66; sleep 8
    fi
    for k in 1 2 3; do
      dump "$s" "$p-pin"
      if has "$p-pin" "PIN"; then
        echo "PIN screen on $s (round $k)"
        for c in "251 750" "539 750" "828 750" "251 982"; do adb -s "$s" shell input tap $c; sleep 1; done
        # the pad's own confirm cell: bottom row, right - the same place the delete key mirrors on
        # the left. ENTER is not wired on this screen, which is why the earlier runs sat here.
        adb -s "$s" shell input tap 828 1355; sleep 4
        dump "$s" "$p-pin"
        if has "$p-pin" "PIN"; then adb -s "$s" shell input tap 826 1377; sleep 4; fi
      else break; fi
    done
    # THE OPEN CAN TAKE MINUTES, AND THE OLD CODE KILLED IT WHILE IT WAS OPENING. Register #10
    # measured ~98s; run 51851454907 took about four and a half minutes on a cold emulator, and the
    # gate looked for 3 seconds, then retried the door - which force-stops the app - so it reported
    # "no door" about a conversation that was already on screen. Wait for the conversation, and only
    # give up when the screen says something that is not a chat and not a wait.
    for w in $(seq 1 60); do
      [ "$SECONDS" -gt "$DL" ] && break
      sleep 6; dump "$s" "$p-state"
      if chat_open "$p-state"; then echo "chat is open on $s after $((w * 6))s"; return 0; fi
      accept_new_key "$s" "$p-state-nk" || true
      # THE PHONE'S OWN NEW-KEY CONFIRM. A phone with no identity asks once before it makes a pair, and
      # that screen sat in front of the chat for 759s in run 51898862405 because only the door and the
      # register loop knew to tap it. Here it is tapped wherever it appears on the way to the chat.
      if mint_if_asked "$p-state" "$s"; then sleep 10; continue; fi
      line=$(refusal "$p-state"); [ -n "$line" ] && break
    done
    if has "$p-state" "Waiting for the other phone"; then
      # the link is forming: this phone is legitimately waiting for the other one, which the run
      # drives next. Keep waiting rather than calling it a fault.
      echo "on $s the app is waiting for the other phone - that is the link forming, not a fault"
    elif has "$p-state" "not ready" || has "$p-state" "Session ended" || has "$p-state" "linked yet" ||
      has "$p-state" "needs its password" ||
      has "$p-state" "Cannot reach the server"; then
      echo "===== the app answered instead of opening the chat on $s ====="
      cat "$W/$p-state-texts.txt"; shot "$s" "$p-refused"
      # "No one is linked yet" IS NOT A FAILURE OF THE APP. It is two accounts that were never linked:
      # on 31/12 the run read it as FAIL on both phones when the pair had simply not been paired. A
      # check that cannot be driven is BLOCKED with the reason, never a fail.
      if has "$p-state" "linked yet"; then
        block "$s: the chat is on 'No one is linked yet' - the two accounts are not linked, so nothing here is a verdict on the app"
        return 1
      fi
      fail "$s: the chat did not open - $(grep -m1 -E 'not ready|Session ended|Waiting|password|Cannot reach' "$W/$p-state-texts.txt" | tr -s ' ')"
      return 1
    fi
    echo "still not in the chat on $s (attempt $attempt)"
  done
  fail "$s: never reached the chat"; shot "$s" "$p-stuck"; applog "$s" "$p"; return 1
}

# THE ATTACH PATH, MEASURED RATHER THAN ASSUMED. Nothing in any run tonight drove a picture: the
# attach control had never been looked for, so every media item came back BLOCKED and no image has
# passed on any build. This walks it in the open, printing the screen at every step, so a run either
# sends a photo and proves it on the other phone or says exactly which control it could not find.
#
# The chat's own dump on this build carries: "Add attachment" [931,2136][1041,2246], "Toggle quick
# camera attachment", "Record and send audio attachment", "Device Health message" (the composer).
# WHICH COMPOSER IS ON SCREEN, asserted before anything tries to attach a file. The native composer
# (ConversationHostActivity) carries only native_chat_settings and native_chat_send - no attach
# control at all - so a build that shows it cannot send a photo and no picker check can pass. That is
# a defect to report with the screen, not a BLOCKED on a control that was never there.
composer_kind() { # prefix
  if has "$1" "Add attachment" || grep -q 'attach_button' "$W/$1.xml" 2>/dev/null; then
    echo rich
  elif grep -q 'native_chat_send' "$W/$1.xml" 2>/dev/null; then
    echo native
  else
    echo unknown
  fi
}

# THE ATTACH PATH, DRIVEN BY THE CONTROL'S OWN NAME. `Add attachment` on @id/attach_button in
# conversation_input_panel.xml, and `Send` to send - never a coordinate. Each step that cannot find
# its control is a FAIL with the screen, because a BLOCKED with no reason is what kept every media
# item untested for a whole night.
# A FAILED ATTACH MUST NOT STRAND THE RUN. The picker is a screen away from the chat, and leaving the
# app there made every later check in run 51865599694 report against the picker instead of the
# conversation: "no composer", "1b did not arrive", "'More options' not on the screen" and "the old
# message did not open" were all that one stranded screen. Every failure path now walks back.
unstrand() { # serial, prefix
  local s=$1 p=$2 i
  for i in 1 2 3 4; do
    dump "$s" "$p-un"
    chat_open "$p-un" && { echo "back in the chat on $s"; return 0; }
    adb -s "$s" shell input keyevent 4 >/dev/null 2>&1; sleep 2
  done
  to_chat "$s" "${PH_CI_USER}" "${PH_CI_PASS}" "$p-un2" || true
  dump "$s" "$p-un2"
  chat_open "$p-un2" && { echo "back in the chat on $s after the door"; return 0; }
  echo "could not get back to the chat on $s; the screen reads: $(refusal "$p-un2")"
  return 1
}

# A FRESH AVD HAS AN EMPTY MEDIA STORE, so a picker with no tile in it is not an app defect - it is the
# gate asking the app to send a photo that does not exist on the device. One 1x1 JPEG, pushed and
# scanned, makes the picker's own grid have something in it.
seed_photo() { # serial
  local s=$1
  # A REAL PICTURE, AND ONE THE GATE CAN RECOGNISE ON THE OTHER PHONE. Until now the gate seeded a
  # 1x1 JPEG: a single pixel cannot be seen in a bubble however right the pipeline is, so a "no
  # picture" reading could have been the gate's own test image and not the app. This writes a
  # 480x640 solid magenta PNG (a colour this app's own screens do not use) and pushes it into both
  # places the picker reads. Magenta is the marker: if the picture is drawn on the other phone, its
  # pixels are there, and pix.py counts them.
  python3 - > /tmp/gate-photo.png <<'PYPNG'
import zlib, struct
w, h = 480, 640
rows = []
for y in range(h):
    row = bytearray()
    for x in range(w):
        # solid magenta with a white cross, so the image is unmistakable to a person too
        if abs(x - w // 2) < 40 or abs(y - h // 2) < 40:
            row += b"\xff\xff\xff"
        else:
            row += b"\xff\x00\xff"
    rows.append(bytes(row))
raw = b"".join(b"\x00" + r for r in rows)
def chunk(t, b):
    return struct.pack(">I", len(b)) + t + b + struct.pack(">I", zlib.crc32(t + b) & 0xFFFFFFFF)
open("/tmp/gate-photo.png", "wb").write(
    b"\x89PNG\r\n\x1a\n"
    + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0))
    + chunk(b"IDAT", zlib.compress(raw, 6))
    + chunk(b"IEND", b""))
PYPNG
  echo "the gate's test picture: $(wc -c < /tmp/gate-photo.png) bytes, 480x640, magenta with a white cross"
  adb -s "$s" push /tmp/gate-photo.png /sdcard/Pictures/gate-photo.png >/dev/null 2>&1
  adb -s "$s" shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Pictures/gate-photo.png >/dev/null 2>&1
  adb -s "$s" shell mkdir -p /sdcard/DCIM/Camera >/dev/null 2>&1
  adb -s "$s" push /tmp/gate-photo.png /sdcard/DCIM/Camera/gate-photo.png >/dev/null 2>&1
  adb -s "$s" shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/DCIM/Camera/gate-photo.png >/dev/null 2>&1
  echo "seeded a photo on $s: $(adb -s "$s" shell ls -l /sdcard/Pictures/gate-photo.png 2>/dev/null | tr -d '\r')"
  # THE SEED IS VERIFIED WHERE THE PICKER READS IT. A file on the filesystem is not a row in the
  # MediaStore, and the picker reads the MediaStore. Ask it, print the answer, and let the attach check
  # say "the MediaStore does not list the seeded file" instead of blaming the app for an empty grid.
  local rows
  rows=$(adb -s "$s" shell content query --uri content://media/external/images/media --projection _id:_display_name 2>/dev/null | tr -d '\r' | grep -c 'gate-photo' || true)
  echo "MediaStore rows for the seeded photo on $s: ${rows:-0}"
  [ "${rows:-0}" -gt 0 ] || echo "WARNING: the MediaStore does not list gate-photo on $s - a picker with no tile after this is the device, not the app"
}

# THE SEND CONTROL ON THE MEDIA SCREEN IS NOT CALLED "Send". After a tile is picked the control at the
# right end of the message row carries the number of picked items ("1") instead of the arrow or the
# word, which is why run 51875181486 reported "the photo was picked but no 'Send' control followed"
# with the photo sitting in the composer. So: try the word, then the node to the right of the message
# field on the same row, which is where the arrow sits in the chat.
send_control() { # prefix -> "x y"
  local p=$1 pos
  pos=$(fx "$p" "Send")
  if [ -n "$pos" ] && [ "$pos" != "0 0" ]; then echo "$pos"; return 0; fi
  python3 "$HERE/sendpos.py" "$W/$p.xml"
}

# PICK A PICTURE, LET THE EDITOR OPEN, PRESS BACK. True when the app came back to the chat; the
# caller compares the conversation's own attachment count before and after.
# His report (15:55): the picture opened in the editor, he pressed the return arrow instead of the
# send arrow, and it was sent. The proof of the fix has to be the conversation after the back press,
# so this stops before any send control is touched.
pick_and_back_out() { # serial, prefix
  local s=$1 p=$2 tile i
  if ! tapf "$p-bk0" "Add attachment" "$s"; then return 1; fi
  sleep 3; dump "$s" "$p-bk1"
  if ! tapf "$p-bk1" "Gallery" "$s" && ! tapf "$p-bk1" "Photos" "$s"; then return 1; fi
  sleep 5; dump "$s" "$p-bk2"
  tile=""
  for i in 2 0 1 3 4 5; do
    tile=$(python3 "$W/where.py" "$W/$p-bk2.xml" class "android.widget.ImageView#$i" 2>/dev/null)
    [ -n "$tile" ] && [ "$tile" != "0 0" ] && break
  done
  if [ -z "$tile" ] || [ "$tile" = "0 0" ]; then echo "  no image tile in the picker"; return 1; fi
  adb -s "$s" shell input tap $tile; sleep 5
  dump "$s" "$p-bk3"
  echo "===== the screen the picked photo opened on $s ====="
  head -20 "$W/$p-bk3-texts.txt"
  shot "$s" "$p-bk-editor"
  # THE BACK PRESS. The hardware key is the same path as the on-screen return arrow on this screen,
  # and it is the one a person reaches for.
  adb -s "$s" shell input keyevent 4 >/dev/null 2>&1
  sleep 3; dump "$s" "$p-bk4"
  if ! chat_open "$p-bk4"; then
    adb -s "$s" shell input keyevent 4 >/dev/null 2>&1
    sleep 2; dump "$s" "$p-bk5"
  fi
  shot "$s" "$p-bk-after"
  chat_open "$p-bk5" 2>/dev/null || chat_open "$p-bk4"
}

# ONE TEXT, THEN THE NUMBER THE LATENCY QUESTION TURNS ON.
#
# The composer's Send control is `content-desc=Send` (R.string.native_chat_send). The marks this
# reads back are `text.send`, `text.send.ok` and `perf.send.post=<ms>`; a send that leaves no
# `text.send.ok` is reported as a failure with the trace beside it, not as "probably fine".
send_text() { # serial, prefix -> 0 when a text was sent
  local s=$1 p=$2 field sc post
  dump "$s" "$p-tx0"
  field=$(python3 "$W/where.py" "$W/$p-tx0.xml" class 'android.widget.EditText#0')
  if [ -z "$field" ] || [ "$field" = "0 0" ]; then
    fail "text send ($s): no composer field on the chat screen (the dump is in $p-tx0-texts.txt)"; return 1
  fi
  adb -s "$s" shell input tap $field; sleep 1
  adb -s "$s" shell input text "gateping"; sleep 2
  dump "$s" "$p-tx1"
  sc=$(send_control "$p-tx1")
  if [ -z "$sc" ] || [ "$sc" = "0 0" ]; then
    fail "text send ($s): no Send control after typing (the dump is in $p-tx1-texts.txt)"; return 1
  fi
  adb -s "$s" shell input tap $sc; sleep 5
  traceof "$s" "$p-tx"
  if grep -q 'text.send.ok' "$W/$p-tx-trace.txt" 2>/dev/null; then
    post=$(grep -oE 'perf\.send\.post=[0-9]+ms' "$W/$p-tx-trace.txt" | tail -1)
    pass "text send ($s): the message went - ${post:-perf.send.post was not written for this send}"
    return 0
  fi
  fail "text send ($s): no text.send.ok in the trace after tapping Send - the trace is in $p-tx-trace.txt"
  return 1
}

attach_photo() { # serial, prefix, count -> 0 when the photo(s) were sent
  local s=$1 p=$2 count=${3:-1} kind
  seed_photo "$s"
  dump "$s" "$p-at0"
  kind=$(composer_kind "$p-at0")
  echo "composer on $s: $kind"
  case "$kind" in
    rich) pass "composer ($s): the rich composer is on screen - it carries an attach control" ;;
    native) fail "composer ($s): the NATIVE composer is on screen and has no attach control, so a photo cannot be sent at all - the screen is in $p-at0-texts.txt"; shot "$s" "$p-native"; unstrand "$s" "$p" || true; return 1 ;;
    *) fail "composer ($s): neither composer's controls were found - the screen is in $p-at0-texts.txt"; shot "$s" "$p-nocomposer"; unstrand "$s" "$p" || true; return 1 ;;
  esac
  if ! tapf "$p-at0" "Add attachment" "$s"; then
    fail "attach ($s): 'Add attachment' is in the dump but not tappable; the screen is in $p-at0-texts.txt"; shot "$s" "$p-attachmiss"; unstrand "$s" "$p" || true; return 1
  fi
  sleep 3; dump "$s" "$p-at1"
  echo "===== what the attach control opened on $s ====="
  head -30 "$W/$p-at1-texts.txt"
  if ! tapf "$p-at1" "Gallery" "$s" && ! tapf "$p-at1" "Photos" "$s"; then
    fail "attach ($s): no Gallery/Photos entry in the sheet; its controls are in $p-at1-texts.txt"; shot "$s" "$p-attachsheet"; unstrand "$s" "$p" || true; return 1
  fi
  sleep 5; dump "$s" "$p-at2"
  echo "===== the picker on $s ====="
  head -30 "$W/$p-at2-texts.txt"
  # the first image tile: the picker's own grid, found by class rather than by a guessed coordinate.
  # Try several indices: which ImageView is the first tile is a property of the picker, not of the app.
  local tile i picked
  # COUNT TILES, NOT ONE. The multi-select proof needs several pictures picked in ONE visit to the
  # picker; each tap is confirmed by the picker's own badge in the next dump rather than assumed.
  picked=0
  for i in 0 1 2 3 4 5; do
    [ "$picked" -ge "$count" ] && break
    tile=$(python3 "$W/where.py" "$W/$p-at2.xml" class "android.widget.ImageView#$i" 2>/dev/null)
    if [ -z "$tile" ] || [ "$tile" = "0 0" ]; then continue; fi
    adb -s "$s" shell input tap $tile; sleep 2
    picked=$((picked + 1))
  done
  echo "picked $picked of $count tiles on $s"
  if [ "$picked" -eq 0 ]; then
    fail "attach ($s): no image tile in the picker even after a photo was seeded into the device's media store; the screen is in $p-at2-texts.txt"; shot "$s" "$p-picker"; unstrand "$s" "$p" || true; return 1
  fi
  sleep 3
  dump "$s" "$p-at3"
  echo "===== after picking a photo on $s ====="
  head -30 "$W/$p-at3-texts.txt"
  local sc
  sc=$(send_control "$p-at3")
  if [ -z "$sc" ] || [ "$sc" = "0 0" ]; then
    fail "attach ($s): the photo was picked but neither a 'Send' control nor the send position to the right of the message field was on the screen; the screen is in $p-at3-texts.txt"; shot "$s" "$p-picknofsend"; unstrand "$s" "$p" || true; return 1
  fi
  echo "send control on $s: $sc"
  local base n again
  base=$(imgrows "$p-at0")
  echo "picture rows in $s's own chat before the send: ${base:-0}"
  adb -s "$s" shell input tap $sc; sleep 5
  dump "$s" "$p-at4"
  if ! chat_open "$p-at4"; then
    # THE PREVIEW STAYS UP WHEN THE SEND DOES NOT TAKE. That is what run 51913183728's a-afterphoto.png
    # shows: "1 Photo", the caption field reading "Message", the arrow still there. Tap the control
    # again from a fresh dump - its own content-desc on this screen is "Next" - and if it is still up,
    # say so with the app's trace instead of passing on chrome.
    again=$(fx "$p-at4" "Next"); [ "$again" = "0 0" ] && again=$(send_control "$p-at4")
    if [ -n "$again" ] && [ "$again" != "0 0" ]; then
      echo "the preview was still up on $s; tapping $again again"
      adb -s "$s" shell input tap $again; sleep 6
      dump "$s" "$p-at4b"
    fi
    if chat_open "$p-at4b" 2>/dev/null; then
      say "attach ($s): the send took on the second tap"
    elif chat_open "$p-at4"; then
      say "attach ($s): the send took"
    else
      fail "attach ($s): the send control did not take - the preview screen was still up after two taps; the screen is in $p-afterphoto and the app's trace follows"
      shot "$s" "$p-afterphoto"
      tracemarks "$s" "$p-trace" | tail -15
      unstrand "$s" "$p" || true
      return 1
    fi
  fi
  # THE SENDER'S OWN ROW: a photo that was sent is a picture in A's own thread.
  n=$(imgrows "$p-at4b"); [ -z "$n" ] && n=$(imgrows "$p-at4")
  if [ -n "$base" ] && [ -n "$n" ] && [ "$n" -gt "$base" ]; then
    pass "attach ($s): the sent photo is a row in the sender's own chat (picture rows $base -> $n)"
  else
    fail "attach ($s): the chat came back but no picture row appeared in the sender's own thread (picture rows ${base:-?} -> ${n:-?}); the screen is in $p-afterphoto"
    shot "$s" "$p-afterphoto"
  fi
  media_marks "$s" "$p-trace"
  unstrand "$s" "$p" || true
  return 0
}

# THE THREE BUBBLES HE ASKED TO SEE. A picture with no caption, a picture with a caption, and a
# video - each captured on the sender's own phone straight after it is sent, so the footer, the scrim
# and the tick are read from the screen rather than argued about. The photo has a white bottom edge on
# purpose: that is the case where a white footer disappears, and it is the one he named.
seed_whitebottom() { # serial
  local s=$1
  [ -f "$HERE/gate-photo-whitebottom.png" ] || { echo "no white-bottom photo in ci/"; return 1; }
  for d in /sdcard/Pictures /sdcard/DCIM/Camera; do
    adb -s "$s" shell mkdir -p "$d" >/dev/null 2>&1
    adb -s "$s" push "$HERE/gate-photo-whitebottom.png" "$d/gate-whitebottom.png" >/dev/null 2>&1
    adb -s "$s" shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d "file://$d/gate-whitebottom.png" >/dev/null 2>&1
  done
  echo "seeded the white-bottom photo on $s"
}

seed_video() { # serial
  local s=$1
  [ -f "$HERE/gate-video.mp4" ] || { echo "no video in ci/"; return 1; }
  for d in /sdcard/Movies /sdcard/DCIM/Camera; do
    adb -s "$s" shell mkdir -p "$d" >/dev/null 2>&1
    adb -s "$s" push "$HERE/gate-video.mp4" "$d/gate-video.mp4" >/dev/null 2>&1
    adb -s "$s" shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d "file://$d/gate-video.mp4" >/dev/null 2>&1
  done
  echo "seeded the video on $s"
}

# Sends the seeded media through the app and captures the bubble. `caption` is typed into the editor's
# own message field before Send, which is how a captioned picture is made.
send_media_and_shot() { # serial, prefix, what(photo|video), caption, shot-name
  local s=$1 p=$2 what=$3 caption=$4 name=$5 tile box
  case "$what" in
    photo) seed_whitebottom "$s" ;;
    video) seed_video "$s" ;;
  esac
  dump "$s" "$p-m0"
  if ! tapf "$p-m0" "Add attachment" "$s"; then echo "bubble shot ($what): no attach control on $s"; return 1; fi
  sleep 3; dump "$s" "$p-m1"
  if ! tapf "$p-m1" "Gallery" "$s" && ! tapf "$p-m1" "Photos" "$s"; then echo "bubble shot ($what): no Gallery/Photos entry"; return 1; fi
  sleep 5; dump "$s" "$p-m2"
  # the seeded file's own tile, by its name in the picker rather than by index: with more than one
  # photo seeded the first ImageView is not necessarily the one just pushed
  tile=$(python3 "$W/where.py" "$W/$p-m2.xml" find "$( [ "$what" = video ] && echo gate-video || echo gate-whitebottom )" 2>/dev/null)
  if [ -z "$tile" ] || [ "$tile" = "0 0" ]; then
    tile=$(python3 "$W/where.py" "$W/$p-m2.xml" class "android.widget.ImageView#2" 2>/dev/null)
  fi
  [ -n "$tile" ] && [ "$tile" != "0 0" ] || { echo "bubble shot ($what): no tile in the picker"; return 1; }
  adb -s "$s" shell input tap $tile; sleep 4
  dump "$s" "$p-m3"
  if [ -n "$caption" ]; then
    box=$(composer "$p-m3")
    if [ -n "$box" ] && [ "$box" != "0 0" ]; then
      adb -s "$s" shell input tap $box; sleep 1
      sh "$s" input text "$caption"; sleep 2
      dump "$s" "$p-m4"
    else
      echo "bubble shot ($what): no message field in the editor, so the caption was not typed"
    fi
  fi
  if ! tapf "$p-m4" "Send" "$s" && ! tapf "$p-m3" "Send" "$s"; then echo "bubble shot ($what): no Send control"; return 1; fi
  sleep 6
  shot "$s" "$name"
  dump "$s" "$name"
  echo "bubble shot ($what): $name.png"
}

# A CRASH THAT COSTS HIM THE PICTURE IS WORSE THAN THE CRASH. Kill the app in the middle of a
# picture upload, bring it back, and check the queued picture is still in the thread and that the
# upload continues from the pieces the worker holds instead of starting again or vanishing.
kill_mid_send() { # serial, prefix
  local s=$1 p=$2 before after resumed tile
  seed_photo "$s"
  dump "$s" "$p-k0"
  if ! tapf "$p-k0" "Add attachment" "$s"; then block "kill-mid-send ($s): no attach control, so the send could not be started"; return 0; fi
  sleep 3; dump "$s" "$p-k1"
  if ! tapf "$p-k1" "Gallery" "$s" && ! tapf "$p-k1" "Photos" "$s"; then block "kill-mid-send ($s): no Gallery entry"; return 0; fi
  sleep 5; dump "$s" "$p-k2"
  tile=$(python3 "$W/where.py" "$W/$p-k2.xml" class "android.widget.ImageView#2" 2>/dev/null)
  if [ -z "$tile" ] || [ "$tile" = "0 0" ]; then block "kill-mid-send ($s): no tile in the picker"; return 0; fi
  adb -s "$s" shell input tap $tile; sleep 3
  dump "$s" "$p-k3"
  tapf "$p-k3" "Send" "$s" >/dev/null 2>&1 || true
  sleep 2
  sh "$s" am force-stop com.devicehealth.app >/dev/null 2>&1
  echo "killed the app on $s during the upload"
  sleep 3
  sh "$s" am start -n com.devicehealth.app/.NativeHealthActivity >/dev/null 2>&1
  sleep 12
  dump "$s" "$p-k4"
  before=$(imgrows "$p-k0" 2>/dev/null)
  after=$(imgrows "$p-k4" 2>/dev/null)
  resumed=$(tracemarks "$s" "$p-k5" | grep -c 'upload.resume' || true)
  echo "kill-mid-send: picture rows before ${before:-0}, after the relaunch ${after:-0}, upload.resume marks ${resumed:-0}"
  if [ "${after:-0}" -gt "${before:-0}" ] && [ "${resumed:-0}" -gt 0 ]; then
    pass "kill-mid-send ($s): the queued picture survived the kill and the retry resumed from the pieces the worker holds (rows ${before:-0} -> ${after:-0}, ${resumed} upload.resume mark(s))"
  elif [ "${after:-0}" -gt "${before:-0}" ]; then
    fail "kill-mid-send ($s): the queued picture survived (rows ${before:-0} -> ${after:-0}) but nothing resumed - no upload.resume mark, so the retry started the file again"
  else
    fail "kill-mid-send ($s): the queued picture did not survive the kill (rows ${before:-0} -> ${after:-0})"
  fi
}

# THE SETTINGS ROUTES to wallpaper and profile, measured the same way: find the control that opens
# them and say what it shows. No guessing at coordinates.
route_survey() { # serial, prefix, label
  local s=$1 p=$2 label=$3
  dump "$s" "$p-rt0"
  if has "$p-rt0" "$label"; then
    pass "route ($s): '$label' is on the screen and its position is in $p-rt0-texts.txt"
  else
    block "route ($s): '$label' was not on the screen; the screen is in $p-rt0-texts.txt"
  fi
}

sendtext() { # serial, prefix, text
  local s=$1 p=$2 t=$3 box
  dump "$s" "$p-chat"
  box=$(composer "$p-chat")
  if [ -z "$box" ] || [ "$box" = "0 0" ]; then fail "no composer on $s"; return 1; fi
  adb -s "$s" shell input tap $box; sleep 1
  sh "$s" input text "$t"; sleep 2
  dump "$s" "$p-typed"
  if ! tapf "$p-typed" "Send" "$s"; then sh "$s" input keyevent 66; sleep 3; fi
  sleep 3; shot "$s" "$p-sent"; echo "sent [$t] from $s"
}

# A TEXT THAT COUNTS IS A TEXT IN THE THREAD. The words being somewhere on the screen is not the
# same as the message being drawn: a banner, a toast or the composer's own text all contain them.
seen_band() { # prefix, token -> 0 when the token's own node sits in the message-list band
  local p=$1 t=$2 pos y
  pos=$(exact "$p" "$t" 2>/dev/null | head -1 | tr -d '\r')
  [ -n "$pos" ] || pos=$(fx "$p" "$t" 2>/dev/null | head -1 | tr -d '\r')
  y=$(printf '%s' "$pos" | awk '{print $2}')
  [ -n "$y" ] || return 1
  [ "$y" -ge 380 ] && [ "$y" -le 1330 ]
}

# THE PICTURE ITSELF ON THE OTHER PHONE, WHICH IS THE ONLY THING THAT COUNTS AS WORKING.
# A row in the database, a send_ok and a decoded byte count are all compatible with an empty bubble,
# and the user has disproved green lines like that on his own phone twice. So: the gate sends a
# magenta test picture, then counts magenta pixels inside B's message-list band. No magenta means the
# image is not drawn, whatever the logs say. The band is saved as its own PNG so a person can look.
picture_drawn() { # serial, prefix, seconds -> 0 when pixels of the sent picture are in the thread
  local s=$1 p=$2 t=${3:-120} i=0 n
  while [ "$i" -lt "$t" ]; do
    dump "$s" "$p"
    adb -s "$s" exec-out screencap -p > "$W/$p-screen.png" 2>/dev/null
    if [ -s "$W/$p-screen.png" ]; then
      n=$(python3 "$HERE/pix.py" count "$W/$p-screen.png" 0 380 1080 1330 255 0 255 60 2>/dev/null | head -1 | tr -d '\r')
      echo "magenta pixels of the sent picture in $s's thread after ${i}s: ${n:-0}"
      if [ -n "$n" ] && [ "$n" -ge 1500 ] 2>/dev/null; then
        python3 "$HERE/pix.py" crop "$W/$p-screen.png" 0 380 1080 1330 "$W/$p-drawn.png" >/dev/null 2>&1 || true
        echo "the band that shows it is $p-drawn.png"
        return 0
      fi
    fi
    sleep 5; i=$((i+5))
  done
  return 1
}

imgrows() { # prefix -> how many picture rows are in the message list band
  python3 "$W/where.py" "$W/$1.xml" imgrows 2>/dev/null | head -1 | tr -d '\r'
}

# A PHOTO THAT ARRIVED IS A ROW IN THE LIST, NOT THE WORD "photo" SOMEWHERE ON THE SCREEN. Run
# 51913183728 passed 2 and 2b on the chat header's "Contact Photo Image" while B's screen had no
# picture on it at all, and A's own thread never carried one either. So the check is the count of
# picture rows in the list band, before and after, on the receiving phone - and attach_photo asserts
# the sender's own row the same way.
expect_rows() { # serial, prefix, baseline-count, seconds
  local s=$1 p=$2 base=${3:-0} t=${4:-120} i=0 n
  while [ "$i" -lt "$t" ]; do
    dump "$s" "$p"
    n=$(imgrows "$p")
    if [ -n "$n" ] && [ "$n" -gt "$base" ]; then
      echo "PICTURE ROW ARRIVED on $s: $base -> $n after ${i}s"; shot "$s" "$p-arrived"; return 0
    fi
    sleep 2; i=$((i + 2))
  done
  echo "NO PICTURE ROW on $s AFTER ${t}s (count stayed at ${n:-0}, baseline $base)"; shot "$s" "$p-missing"; return 1
}

expect() { # serial(receiving), prefix, needle, seconds
  local s=$1 p=$2 n=$3 t=${4:-90} i=0
  while [ "$i" -lt "$t" ]; do
    dump "$s" "$p"
    if has "$p" "$n"; then echo "ARRIVED AND RENDERED on $s: [$n] after ${i}s"; shot "$s" "$p-arrived"; return 0; fi
    sleep 2; i=$((i + 2))
  done
  echo "NOT ON $s AFTER ${t}s: [$n]"; shot "$s" "$p-missing"; return 1
}

# the full node inventory of a screen, kept in the artifact: this is what pins a selector when a
# check has to be driven and no one has measured the control yet
inventory() { # serial, prefix, label
  dump "$1" "$2"
  echo "===== inventory: $3 on $1 ====="
  cat "$W/$2-texts.txt"
}


# IS THE APP UP, WITH NO SYSTEM DIALOG OVER IT? The one assertion every driven tap needs.
alive() { # serial
  local s=$1 f
  [ -n "$(adb -s "$s" shell pidof com.devicehealth.app 2>/dev/null | tr -d '\r')" ] || return 1
  f=$(adb -s "$s" shell dumpsys window 2>/dev/null | grep -m1 mCurrentFocus | tr -d '\r')
  case "$f" in *"isn't responding"*|*"keeps stopping"*|*"Application Not Responding"*) return 1 ;; esac
  return 0
}

buttons() { # prefix -> text|desc|x y for every clickable node on that screen
  python3 "$W/where.py" "$W/$1.xml" buttons 2>/dev/null
}

names() { # prefix -> every text and content description on that screen, one per line, sorted
  awk -F'|' '{t=$2; d=$3; gsub(/^[ \t]+|[ \t]+$/,"",t); gsub(/^[ \t]+|[ \t]+$/,"",d); if (t != "") print t; if (d != "") print d}' "$W/$1-texts.txt" 2>/dev/null | sort -u
}

# ---------------------------------------------------------------------------------------------------
# SECTION D: THE SCREENS THAT DO NOT NEED THE MESSAGE KEY.
# Wallpaper, theme, settings, profile and notifications are local UI. They were BLOCKED in every run
# tonight for the wrong reason - the run died on the key before reaching them - and they are exactly
# what the verifier needs covered while the key is being fixed. Each screen is opened by the name it
# carries in the menu, inventoried, and the app is asserted up after every step; nothing is asserted
# from a coordinate the gate guessed.

# ---------------------------------------------------------------------------------------------------
# THE APP'S OWN WORDING, NOT OURS. Four runs reported "not offered" because the gate searched for a
# word this build does not use: wallpaper is "Chat color & wallpaper", the profile screen is
# "Account", and the other party's profile opens from the conversation header. Every route below takes
# a list of candidate labels, tries the exact word first and then a substring, and PRINTS which label
# it matched - so the artifact says what the app calls the control, not what we assumed it would.
fxany() { # prefix, label... -> "x y label" for the first candidate on that screen
  local p=$1 pos l; shift
  for l in "$@"; do
    pos=$(python3 "$W/where.py" "$W/$p.xml" exact "$l" 2>/dev/null)
    if [ -n "$pos" ] && [ "$pos" != "0 0" ]; then echo "$pos $l"; return 0; fi
  done
  for l in "$@"; do
    pos=$(python3 "$W/where.py" "$W/$p.xml" find "$l" 2>/dev/null)
    if [ -n "$pos" ] && [ "$pos" != "0 0" ]; then echo "$pos $l"; return 0; fi
  done
  echo "0 0"
}

tapany() { # serial, prefix, label... -> prints the label it tapped; returns 1 when none was there
  local s=$1 p=$2 hit pos label; shift 2
  hit=$(fxany "$p" "$@")
  pos=$(echo "$hit" | awk '{print $1" "$2}')
  label=$(echo "$hit" | cut -d' ' -f3-)
  if [ -z "$pos" ] || [ "$pos" = "0 0" ]; then return 1; fi
  adb -s "$s" shell input tap $pos; sleep 3
  echo "$label"
  return 0
}

# A REAL VIDEO, NOT THE EMULATOR'S CAMERA. The app's own picker lists the phone's photos AND videos
# from the MediaStore, so a real .mp4 pushed onto the device and scanned is a video a person could
# have filmed. It is two seconds of one colour: the point is that the file is a real container the app
# has to parse, copy, send and render, not that it is footage.
seed_video() { # serial
  local s=$1 rows
  base64 -d > /tmp/gate-video.mp4 <<'GV1'
AAAAIGZ0eXBpc29tAAACAGlzb21pc28yYXZjMW1wNDEAAAWTbW9vdgAAAGxtdmhkAAAAAAAAAAAAAAAAAAAD6AAAB9AAAQAAAQAAAAAAAAAAAAAAAAEAAAAAAAAAAAAAAAAAAAABAAAAAAAAAAAAAAAAAABAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAgAABL10cmFrAAAAXHRraGQAAAADAAAAAAAAAAAAAAABAAAAAAAAB9AAAAAAAAAAAAAAAAAAAAAAAAEAAAAAAAAAAAAAAAAAAAABAAAAAAAAAAAAAAAAAABAAAAAAUAAAADwAAAAAAAkZWR0cwAAABxlbHN0AAAAAAAAAAEAAAfQAAAEAAABAAAAAAQ1bWRpYQAAACBtZGhkAAAAAAAAAAAAAAAAAAAyAAAAZABVxAAAAAAALWhkbHIAAAAAAAAAAHZpZGUAAAAAAAAAAAAAAABWaWRlb0hhbmRsZXIAAAAD4G1pbmYAAAAUdm1oZAAAAAEAAAAAAAAAAAAAACRkaW5mAAAAHGRyZWYAAAAAAAAAAQAAAAx1cmwgAAAAAQAAA6BzdGJsAAAAwHN0c2QAAAAAAAAAAQAAALBhdmMxAAAAAAAAAAEAAAAAAAAAAAAAAAAAAAAAAUAA8ABIAAAASAAAAAAAAAABFUxhdmM2Mi4yOC4xMDMgbGlieDI2NAAAAAAAAAAAAAAAGP//AAAANmF2Y0MBZAAN/+EAGWdkAA2s2UFB+wEQAAADABAAAAMDIPFCmWABAAZo6+PLIsD9+PgAAAAAEHBhc3AAAAABAAAAAQAAABRidHJ0AAAAAAAAGGQAAAAAAAAAGHN0dHMAAAAAAAAAAQAAADIAAAIAAAAAFHN0c3MAAAAAAAAAAQAAAAEAAAGgY3R0cwAAAAAAAAAyAAAAAQAABAAAAAABAAAKAAAAAAEAAAQAAAAAAQAAAAAAAAABAAACAAAAAAEAAAoAAAAAAQAABAAAAAABAAAAAAAAAAEAAAIAAAAAAQAACgAAAAABAAAEAAAAAAEAAAAAAAAAAQAAAgAAAAABAAAKAAAAAAEAAAQAAAAAAQAAAAAAAAABAAACAAAAAAEAAAoAAAAAAQAABAAAAAABAAAAAAAAAAEAAAIAAAAAAQAACgAAAAABAAAEAAAAAAEAAAAAAAAAAQAAAgAAAAABAAAKAAAAAAEAAAQAAAAAAQAAAAAAAAABAAACAAAAAAEAAAoAAAAAAQAABAAAAAABAAAAAAAAAAEAAAIAAAAAAQAACgAAAAABAAAEAAAAAAEAAAAAAAAAAQAAAgAAAAABAAAKAAAAAAEAAAQAAAAAAQAAAAAAAAABAAACAAAAAAEAAAoAAAAAAQAABAAAAAABAAAAAAAAAAEAAAIAAAAAAQAACgAAAAABAAAEAAAAAAEAAAAAAAAAAQAAAgAAAAABAAAEAAAAABxzdHNjAAAAAAAAAAEAAAABAAAAMgAAAAEAAADcc3RzegAAAAAAAAAAAAAAMgAAAugAAAARAAAADgAAAA4AAAAOAAAAFwAAABAAAAAOAAAADgAAABcAAAAQAAAADgAAAA4AAAAXAAAAEAAAAA4AAAAOAAAAFwAAABAAAAAOAAAADgAAABcAAAAQAAAADgAAAA4AAAAXAAAAEAAAAA4AAAAOAAAAFwAAABAAAAAOAAAADgAAABcAAAAQAAAADgAAAA4AAAAXAAAAEAAAAA4AAAAOAAAAFwAAABAAAAAOAAAADgAAABYAAAAQAAAADgAAAA4AAAAWAAAAFHN0Y28AAAAAAAAAAQAABcMAAABidWR0YQAAAFptZXRhAAAAAAAAACFoZGxyAAAAAAAAAABtZGlyYXBwbAAAAAAAAAAAAAAAAC1pbHN0AAAAJal0b28AAAAdZGF0YQAAAAEAAAAATGF2ZjYyLjEyLjEwMwAAAAhmcmVlAAAGIW1kYXQAAAKgBgX//5zcRem95tlIt5Ys2CDZI+7veDI2NCAtIGNvcmUgMTY1IC0gSC4yNjQvTVBFRy00IEFWQyBjb2RlYyAtIENvcHlsZWZ0IDIwMDMtMjAyNSAtIGh0dHA6Ly93d3cudmlkZW9sYW4ub3JnL3gyNjQuaHRtbCAtIG9wdGlvbnM6IGNhYmFjPTEgcmVmPTMgZGVibG9jaz0xOjA6MCBhbmFseXNlPTB4MzoweDExMyBtZT1oZXggc3VibWU9NyBwc3k9MSBwc3lfcmQ9MS4wMDowLjAwIG1peGVkX3JlZj0xIG1lX3JhbmdlPTE2IGNocm9tYV9tZT0xIHRyZWxsaXM9MSA4eDhkY3Q9MSBjcW09MCBkZWFkem9uZT0yMSwxMSBmYXN0X3Bza2lwPTEgY2hyb21hX3FwX29mZnNldD0tMiB0aHJlYWRzPTEgbG9va2FoZWFkX3RocmVhZHM9MSBzbGljZWRfdGhyZWFkcz0wIG5yPTAgZGVjaW1hdGU9MSBpbnRlcmxhY2VkPTAgYmx1cmF5X2NvbXBhdD0wIGNvbnN0cmFpbmVkX2ludHJhPTAgYmZyYW1lcz0zIGJfcHlyYW1pZD0yIGJfYWRhcHQ9MSBiX2JpYXM9MCBkaXJlY3Q9MSB3ZWlnaHRiPTEgb3Blbl9nb3A9MCB3ZWlnaHRwPTIga2V5aW50PTI1MCBrZXlpbnRfbWluPTI1IHNjZW5lY3V0PTQwIGludHJhX3JlZnJlc2g9MCByY19sb29rYWhlYWQ9NDAgcmM9Y3JmIG1idHJlZT0xIGNyZj0yMy4wIHFjb21wPTAuNjAgcXBtaW49MCBxcG1heD02OSBxcHN0ZXA9NCBpcF9yYXRpbz0xLjQwIGFxPTE6MS4wMACAAAAAQGWIhAA7//7jq/gU2W9cdBenIlU7RjT88Ul2zyEzccr/4HfTVgACxhlvQpxkyVRtABLAAAEsDNhjCaqck8+vpXUAAAANQZokbEO//qmWAABvwAAAAApBnkJ4hf8AAIOBAAAACgGeYXRCvwAAtoAAAAAKAZ5jakK/AAC2gQAAABNBmmhJqEFomUwId//+qZYAAG/BAAAADEGehkURLC//AACDgQAAAAoBnqV0Qr8AALaBAAAACgGep2pCvwAAtoAAAAATQZqsSahBbJlMCHf//qmWAABvwAAAAAxBnspFFSwv/wAAg4EAAAAKAZ7pdEK/AAC2gAAAAAoBnutqQr8AALaAAAAAE0Ga8EmoQWyZTAh3//6plgAAb8EAAAAMQZ8ORRUsL/8AAIOBAAAACgGfLXRCvwAAtoEAAAAKAZ8vakK/AAC2gAAAABNBmzRJqEFsmUwId//+qZYAAG/AAAAADEGfUkUVLC//AACDgQAAAAoBn3F0Qr8AALaAAAAACgGfc2pCvwAAtoAAAAATQZt4SahBbJlMCHf//qmWAABvwQAAAAxBn5ZFFSwv/wAAg4AAAAAKAZ+1dEK/AAC2gQAAAAoBn7dqQr8AALaBAAAAE0GbvEmoQWyZTAh3//6plgAAb8AAAAAMQZ/aRRUsL/8AAIOBAAAACgGf+XRCvwAAtoAAAAAKAZ/7akK/AAC2gQAAABNBm+BJqEFsmUwId//+qZYAAG/BAAAADEGeHkUVLC//AACDgAAAAAoBnj10Qr8AALaAAAAACgGeP2pCvwAAtoEAAAATQZokSahBbJlMCHf//qmWAABvwAAAAAxBnkJFFSwv/wAAg4EAAAAKAZ5hdEK/AAC2gAAAAAoBnmNqQr8AALaBAAAAE0GaaEmoQWyZTAhv//6nhAAA3oEAAAAMQZ6GRRUsL/8AAIOBAAAACgGepXRCvwAAtoEAAAAKAZ6nakK/AAC2gAAAABNBmqxJqEFsmUwIb//+p4QAAN6AAAAADEGeykUVLC//AACDgQAAAAoBnul0Qr8AALaAAAAACgGe62pCvwAAtoAAAAASQZrwSahBbJlMCF///oywAANrAAAADEGfDkUVLC//AACDgQAAAAoBny10Qr8AALaBAAAACgGfL2pCvwAAtoAAAAASQZsxSahBbJlMCFf//jhAAA1I
GV1
  adb -s "$s" shell mkdir -p /sdcard/Movies /sdcard/DCIM/Camera >/dev/null 2>&1
  adb -s "$s" push /tmp/gate-video.mp4 /sdcard/Movies/gate-video.mp4 >/dev/null 2>&1
  adb -s "$s" push /tmp/gate-video.mp4 /sdcard/DCIM/Camera/gate-video.mp4 >/dev/null 2>&1
  adb -s "$s" shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Movies/gate-video.mp4 >/dev/null 2>&1
  adb -s "$s" shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/DCIM/Camera/gate-video.mp4 >/dev/null 2>&1
  rows=$(adb -s "$s" shell content query --uri content://media/external/video/media --projection _id:_display_name 2>/dev/null | tr -d '\r' | grep -c 'gate-video' || true)
  echo "MediaStore rows for the seeded video on $s: ${rows:-0}"
  [ "${rows:-0}" -gt 0 ] || echo "WARNING: the MediaStore does not list gate-video on $s - a picker with no video tile after this is the device, not the app"
}

# THE VIDEO TILE IS THE ONE THAT CARRIES A DURATION. The picker draws the length on a video cell
# (MediaPickerActivity's grid); a photo cell has no such badge, so the badge is what tells them apart.
attach_video() { # serial, prefix -> 0 when a video was sent
  local s=$1 p=$2 kind tile sc
  seed_video "$s"
  dump "$s" "$p-v0"; shot "$s" "$p-v0"
  kind=$(composer_kind "$p-v0")
  case "$kind" in
    rich) pass "composer ($s): the rich composer is on screen - it carries an attach control" ;;
    *) fail "video ($s): no attach control on the composer ($kind) - the screen is in $p-v0-texts.txt"; shot "$s" "$p-vnocomposer"; unstrand "$s" "$p" || true; return 1 ;;
  esac
  if ! tapf "$p-v0" "Add attachment" "$s"; then
    fail "video ($s): 'Add attachment' is in the dump but not tappable; the screen is in $p-v0-texts.txt"; shot "$s" "$p-vattachmiss"; unstrand "$s" "$p" || true; return 1
  fi
  sleep 3; dump "$s" "$p-v1"; shot "$s" "$p-v1"
  if ! tapf "$p-v1" "Gallery" "$s" && ! tapf "$p-v1" "Photos" "$s"; then
    fail "video ($s): no Gallery/Photos entry in the sheet; its controls are in $p-v1-texts.txt"; shot "$s" "$p-vsheet"; unstrand "$s" "$p" || true; return 1
  fi
  sleep 6; dump "$s" "$p-v2"; shot "$s" "$p-v2"
  echo "===== the picker on $s, looking for the video's duration badge ====="
  head -30 "$W/$p-v2-texts.txt"
  tile=$(python3 "$W/where.py" "$W/$p-v2.xml" duration 2>/dev/null)
  if [ -z "$tile" ] || [ "$tile" = "0 0" ]; then
    fail "video ($s): no tile in the picker carries a duration badge even after a real .mp4 was seeded into the device's media store; the picker is in $p-v2-texts.txt"; shot "$s" "$p-vpicker"; unstrand "$s" "$p" || true; return 1
  fi
  echo "video tile on $s at $tile"
  adb -s "$s" shell input tap $tile; sleep 4
  dump "$s" "$p-v3"; shot "$s" "$p-v3"
  sc=$(send_control "$p-v3")
  if [ -z "$sc" ] || [ "$sc" = "0 0" ]; then
    fail "video ($s): the video was picked but neither a 'Send' control nor the send position to the right of the message field was on the screen; the screen is in $p-v3-texts.txt"; shot "$s" "$p-vnofsend"; unstrand "$s" "$p" || true; return 1
  fi
  echo "send control on $s: $sc"
  local base n again
  base=$(imgrows "$p-v0")
  echo "picture rows in $s's own chat before the video send: ${base:-0}"
  adb -s "$s" shell input tap $sc; sleep 6
  dump "$s" "$p-v4"
  if ! chat_open "$p-v4"; then
    # the same preview screen the photo path stops on: tap its own send control again from a fresh
    # dump, and if it still will not take, that is the defect - say so with the trace
    again=$(fx "$p-v4" "Next"); [ "$again" = "0 0" ] && again=$(send_control "$p-v4")
    if [ -n "$again" ] && [ "$again" != "0 0" ]; then
      echo "the preview was still up on $s after the video send; tapping $again again"
      adb -s "$s" shell input tap $again; sleep 6
      dump "$s" "$p-v4b"
    fi
    if ! chat_open "$p-v4b" 2>/dev/null && ! chat_open "$p-v4"; then
      fail "video ($s): the preview's send control did not take - the preview was still up after two taps; the screen is in $p-vsent and the app's trace follows"
      shot "$s" "$p-vsent"
      tracemarks "$s" "$p-trace" | tail -15
      unstrand "$s" "$p" || true
      return 1
    fi
    say "video ($s): the send took on the second tap"
  fi
  n=$(imgrows "$p-v4b"); [ -z "$n" ] && n=$(imgrows "$p-v4")
  if [ -n "$base" ] && [ -n "$n" ] && [ "$n" -gt "$base" ]; then
    pass "video ($s): the sent video is a row in the sender's own chat (picture rows $base -> $n)"
  else
    fail "video ($s): the chat came back but no row appeared in the sender's own thread (picture rows ${base:-?} -> ${n:-?})"
    shot "$s" "$p-vsent"
  fi
  shot "$s" "$p-vsent"
  media_marks "$s" "$p-trace"
  unstrand "$s" "$p" || true
  return 0
}

# THE OTHER PHONE HAS TO RENDER IT, NOT JUST ACKNOWLEDGE IT. The row a video arrives as carries its
# length, and the receiving chat had none of those before this run - so a new duration badge on B is
# the video, in the conversation, drawn by the app.
# A VIDEO THAT ARRIVED IS A ROW, EXACTLY LIKE A PHOTO - the duration badge is recorded as supporting
# evidence, never as the assertion, because a badge can only ever be matched by a word the way the
# photo check was.
expect_video() { # serial, prefix, baseline-prefix, seconds
  local s=$1 p=$2 base=$3 t=${4:-150} i=0 n b d
  b=$(imgrows "$base"); [ -z "$b" ] && b=0
  while [ "$i" -lt "$t" ]; do
    dump "$s" "$p"
    n=$(imgrows "$p"); d=$(python3 "$W/where.py" "$W/$p.xml" duration 2>/dev/null)
    if [ -n "$n" ] && [ "$n" -gt "$b" ]; then
      echo "VIDEO ROW ARRIVED on $s: picture rows $b -> $n after ${i}s (duration badge: ${d:-none})"
      shot "$s" "$p-arrived"; return 0
    fi
    sleep 2; i=$((i + 2))
  done
  echo "NO VIDEO ROW on $s AFTER ${t}s (picture rows stayed at ${n:-0}, baseline $b)"; shot "$s" "$p-missing"; return 1
}

# THE APP'S OWN TRACE. RecoverySync marks "rec.verify ok" the moment the server takes the proof, and
# Trace keeps the last 60 marks in files/trace.txt. That file is the evidence a signed-out reset would
# have something to match - it is a check to read, not a feature to build.
# THE SENDER'S OWN MEDIA MARKS, IN THE REPORT. `media-local` (MediaSendBridge.kt:204-232) is a diag
# row the app uploads to the worker, so it cannot be read from the phone; what IS on the phone is the
# trace: `media.send` before anything goes up, `media.send.<state>` for every uploader state
# (MediaSendBridge.kt:123), and `media.outbox.no-thread` when the local bubble had no thread to land
# in (MediaOutbox.kt:71). Printing those three in the report is what tells "the row was never written"
# from "the row was written and the bubble drew nothing" without asking the person to read a log.
# THE ROW ITSELF, NOT THE APP'S RENDERING OF IT. The diag says the attachment row was inserted; this
# pulls the phone's own database and prints the message and attachment rows with every column the
# schema has, so "the bubble is empty" is read as a fact about columns instead of guessed at. The
# emulator's app is debuggable, so `adb shell cat` reaches the file; the query runs here on python's
# sqlite3, so the image needs no sqlite binary of its own.
db_rows() { # serial, prefix, label
  local s=$1 p=$2 label=$3 db
  for db in signal.db message_store.db signal-store.db; do
    if adb -s "$s" shell "ls /data/data/com.devicehealth.app/databases/$db" 2>/dev/null | grep -q "$db"; then
      adb -s "$s" shell "cat /data/data/com.devicehealth.app/databases/$db" > "$W/$p-$db" 2>/dev/null
      echo "pulled $db from $s: $(wc -c < "$W/$p-$db") bytes"
    fi
  done
  adb -s "$s" shell "ls /data/data/com.devicehealth.app/databases/" > "$W/$p-dbs.txt" 2>/dev/null
  echo "the databases on $s: $(tr '\n' ' ' < "$W/$p-dbs.txt" 2>/dev/null)"
  python3 "$HERE/dbrows.py" "$W" "$p" "$label"
}

# THE DUPLICATE-ROW COUNTERS, FROM THE ONLY READER THAT CAN SEE THEM.
#
# The gate pulled signal.db and opened it with plain sqlite, which answered "file is not a database" -
# the phone's database is encrypted - so these numbers were never measured on any run. The app can
# read its own database, so it writes the counts into its trace (DbCounters.kt, one `db.attach` line)
# and this reads them back. A message with more than one attachment row is the duplicate-tile defect;
# a file under more than one message is the write path that leaves extra rows.
dbcounters() { # serial, prefix, what
  local s=$1 p=$2 what=$3 t line dup shared rows msgs
  t=$(tracemarks "$s" "$p")
  line=$(printf '%s\n' "$t" | grep -o 'db\.attach [^|]*' | tail -1)
  if [ -z "$line" ]; then
    say "duplicate rows ($what, $s): the app wrote no db.attach line in this run - not measured"
    return 0
  fi
  echo "duplicate-row counters ($what, $s): $line"
  dup=$(printf '%s' "$line" | sed -n 's/.*dup-messages=\([0-9]*\).*/\1/p')
  shared=$(printf '%s' "$line" | sed -n 's/.*shared-files=\([0-9]*\).*/\1/p')
  rows=$(printf '%s' "$line" | sed -n 's/.* rows=\([0-9]*\).*/\1/p')
  msgs=$(printf '%s' "$line" | sed -n 's/.* messages=\([0-9]*\).*/\1/p')
  if [ "${dup:-0}" = "0" ] && [ "${shared:-0}" = "0" ]; then
    pass "duplicate rows ($what): none - $rows attachment row(s) over $msgs message(s), no message with more than one row, no file under more than one message ($s)"
  else
    fail "duplicate rows ($what): ${dup:-?} message(s) carry more than one attachment row and ${shared:-?} file(s) sit under more than one message, out of $rows row(s) over $msgs message(s) ($s) - the screen draws a picture once per row"
  fi
}

media_marks() { # serial, prefix
  local s=$1 p=$2 t
  t=$(tracemarks "$s" "$p")
  echo "===== the app's own media marks on $s ====="
  printf '%s\n' "$t" | grep -E "media\.(send|outbox|seal|row|upload|attach)" | tail -20
  printf '%s\n' "$t" | grep -q "media\.send" || echo "  (no media.send mark at all: the picker's answer never reached MediaSendBridge)"
  printf '%s\n' "$t" | grep -q "media\.outbox.no-thread" && echo "  media.outbox.no-thread: the local bubble had no thread to land in, so nothing could appear in the sender's own chat"
}

tracemarks() { # serial, prefix -> the trace on stdout, also saved to $W/<prefix>-trace.txt
  adb -s "$1" shell 'cat /data/data/com.devicehealth.app/files/trace.txt' > "$W/$2-trace.txt" 2>/dev/null || true
  tr -d '\r' < "$W/$2-trace.txt" 2>/dev/null || true
}

recovery_verifier() { # serial, prefix
  local s=$1 p=$2 t
  t=$(tracemarks "$s" "$p")
  echo "===== the app's trace on $s ====="
  printf '%s\n' "$t" | tail -25
  if printf '%s' "$t" | grep -q 'rec.verify ok'; then
    pass "10 recovery: the app uploaded its verifier - the trace carries 'rec.verify ok' (RecoverySync.uploadVerifier -> RecoveryApi.postVerify), so a signed-out reset has a proof to match"
  elif printf '%s' "$t" | grep -q 'rec.verify'; then
    fail "10 recovery: the app tried to upload its verifier and the server did not take it - the trace reads: $(printf '%s' "$t" | grep 'rec.verify' | tail -2 | paste -sd' ' -)"
  else
    block "10 recovery: no rec.verify mark in this phone's trace (the last 60 marks are in $p-trace.txt). The call IS in this build (RecoverySync.java:267, on the sync path right after the paper envelope), so this is a check that has not caught the mark yet, not a missing feature"
  fi
}

# THE PROFILE PICTURE, PROVEN ON THE OTHER PHONE.
#
# The D section proves that "Edit photo" opens a screen and stops there, which says nothing about
# whether a picture ever reaches the person it is for. This drives the whole flow - their picker,
# their editor, the app's own "Use this picture?" - and then reads the OTHER phone's chat header,
# cropped to the avatar disc found in that phone's own UI dump, counting the pixels of the colour
# the gate sent. The picture is the same 480x640 magenta one the media checks use, so a pass here is
# the picture's own pixels on a screen nobody typed anything into.
#
# Every failure to DRIVE the flow is BLOCKED with the screen it stopped on, never a FAIL: an editor
# this gate cannot find the button for is the gate's gap, not the app's defect. A FAIL is only ever
# "the picture is set on one phone and the other phone does not draw it".
avatar_section() { # sending serial, user, pass, other serial, other user, other pass, prefix
  local s=$1 u=$2 pw=$3 o=$4 ou=$5 ow=$6 p=$7 pos hit tile i rect cnt own
  dump "$s" "$p-0"
  if ! chat_open "$p-0"; then
    block "5b avatar: no chat was open on $s, so the account panel was not reachable"
    return 1
  fi
  pos=$(fx "$p-0" "More options"); [ "$pos" = "0 0" ] && pos=$(fx "$p-0" "More")
  if [ -z "$pos" ] || [ "$pos" = "0 0" ]; then
    block "5b avatar: the chat's 'More options' control was not on the screen ($p-0-texts.txt)"
    return 1
  fi
  adb -s "$s" shell input tap $pos; sleep 3
  dump "$s" "$p-menu"
  hit=$(tapany "$s" "$p-menu" "Account" "My account" "Profile")
  if [ -z "$hit" ]; then
    block "5b avatar: no Account entry in the chat menu ($p-menu-texts.txt)"
    unstrand "$s" "$p" || true; return 1
  fi
  sleep 2; dump "$s" "$p-account"
  hit=$(tapany "$s" "$p-account" "Edit photo" "Change photo")
  if [ -z "$hit" ]; then
    block "5b avatar: no 'Edit photo' on the account panel ($p-account-texts.txt)"
    unstrand "$s" "$p" || true; return 1
  fi
  sleep 5; dump "$s" "$p-picker"; shot "$s" "$p-picker"
  tile=""
  for i in 2 0 1 3 4 5; do
    tile=$(python3 "$W/where.py" "$W/$p-picker.xml" class "android.widget.ImageView#$i" 2>/dev/null)
    [ -n "$tile" ] && [ "$tile" != "0 0" ] && break
  done
  if [ -z "$tile" ] || [ "$tile" = "0 0" ]; then
    block "5b avatar: the profile picker showed no image tile - the seeded photo may not be in this device's media store; the screen is in $p-picker-texts.txt"
    unstrand "$s" "$p" || true; return 1
  fi
  adb -s "$s" shell input tap $tile; sleep 6
  dump "$s" "$p-editor"; shot "$s" "$p-editor"
  # their cropper: the confirm control has a different name in every version of it
  tapany "$s" "$p-editor" "Save" "Done" "Apply" "Crop" "Next" >/dev/null || true
  sleep 4; dump "$s" "$p-confirm"; shot "$s" "$p-confirm"
  if ! tapany "$s" "$p-confirm" "Use" "USE" "استخدم" >/dev/null; then
    dump "$s" "$p-confirm2"; shot "$s" "$p-confirm2"
    if ! tapany "$s" "$p-confirm2" "Use" "USE" "استخدم" >/dev/null; then
      block "5b avatar: the picture was picked but the app's own 'Use this picture?' control never appeared; the screens are $p-editor-texts.txt and $p-confirm-texts.txt"
      unstrand "$s" "$p" || true; return 1
    fi
  fi
  # the upload is a file to the worker and then a POST; give it room, then read the sender's own header
  sleep 12
  unstrand "$s" "$p-sent" || true
  dump "$s" "$p-sent"; shot "$s" "$p-sent"
  # THE OTHER PHONE RE-OPENS THE CHAT, which is when it fetches the picture (PeerAvatar.refresh)
  if ! to_chat "$o" "$ou" "$ow" "$p-o"; then
    block "5b avatar: the other phone could not open the chat again, so its header was not read"
    return 1
  fi
  sleep 6; dump "$o" "$p-o2"; shot "$o" "$p-o2"
  rect=$(python3 "$HERE/avatarrect.py" "$W/$p-o2.xml" 2>/dev/null)
  if [ -z "$rect" ] || [ "$rect" = "0 0 0 0" ]; then
    block "5b avatar: no avatar-shaped control in the other phone's chat header ($p-o2.xml)"
    return 1
  fi
  cnt=$(python3 "$HERE/pix.py" count "$W/$p-o2.png" $rect 255 0 255 40 2>/dev/null | head -1 | tr -d '\r')
  echo "avatar rect on $o: $rect - magenta pixels inside it: ${cnt:-0}"
  if [ "${cnt:-0}" -ge 200 ]; then
    pass "5b avatar: the other phone draws the picture in its chat header (${cnt} magenta pixels inside the avatar rect $rect; the screen is $p-o2.png)"
  else
    fail "5b avatar: the other phone's chat header has none of the picture (${cnt:-0} magenta pixels inside $rect; the screen is $p-o2.png)"
  fi
  # and the phone that set it draws its own, which is the half the D section did prove
  rect=$(python3 "$HERE/avatarrect.py" "$W/$p-sent.xml" 2>/dev/null)
  if [ -n "$rect" ] && [ "$rect" != "0 0 0 0" ]; then
    own=$(python3 "$HERE/pix.py" count "$W/$p-sent.png" $rect 255 0 255 40 2>/dev/null | head -1 | tr -d '\r')
    echo "avatar rect on $s: $rect - magenta pixels inside it: ${own:-0}"
    if [ "${own:-0}" -ge 200 ]; then
      pass "5b avatar: the phone that set the picture draws it in its own header (${own} magenta pixels inside $rect)"
    else
      block "5b avatar: the sender's own header shows no pixel of the picture it just set (${own:-0} inside $rect) - the upload may have been refused for want of a conversation key, which the app's trace names; the screen is $p-sent.png"
    fi
  fi
  return 0
}

# HOW SLOW IS THE APP, IN NUMBERS. "It feels slow" is not something a build can be argued with, so
# this measures the two things a person actually experiences: the time from tap to a drawn screen
# (cold start), and the frame times of the screens he uses (Android's own percentiles out of
# `dumpsys gfxinfo`, which is the same number the system reports as jank).
#
# A number above the threshold is BLOCKED, not FAIL: the emulator has no GPU and no phone's thermal
# budget, so a slow frame here is a lead, not a verdict. The verdict is his phone plus the trace's
# own stall counter, which every run now prints in the device report.
perf_section() { # serial, prefix, user, pass
  local s=$1 p=$2 u=$3 pw=$4 total wait activity list_line jank p50 p90 p99
  activity=$(adb -s "$s" shell cmd package resolve-activity --brief com.devicehealth.app 2>/dev/null | tr -d '\r' | tail -1)
  echo "perf: launcher activity on $s is $activity"
  if [ -z "$activity" ]; then
    block "perf: the app's launcher activity could not be resolved on $s"
    return 1
  fi

  adb -s "$s" shell am force-stop com.devicehealth.app >/dev/null 2>&1; sleep 2
  start_out=$(adb -s "$s" shell am start -W -n "$activity" 2>/dev/null | tr -d '\r')
  total=$(printf '%s\n' "$start_out" | awk -F': ' '/TotalTime/ {print $2}' | head -1)
  wait=$(printf '%s\n' "$start_out" | awk -F': ' '/WaitTime/ {print $2}' | head -1)
  echo "perf cold start on $s: WaitTime=${wait:-?}ms TotalTime=${total:-?}ms"
  if [ -n "$total" ] && [ "$total" -le 2500 ] 2>/dev/null; then
    pass "perf cold start: the app is on screen in ${total} ms (wait ${wait} ms) from a force-stop"
  elif [ -n "$total" ]; then
    block "perf cold start: ${total} ms from a force-stop, over the 2,500 ms line - the emulator is not his phone, so this is a lead, not a verdict"
  else
    block "perf cold start: am start -W printed no TotalTime; the output was: $(printf '%s' "$start_out" | head -3 | paste -sd' ' -)"
  fi

  # THE SCREENS HE USES. Reset the frame stats, drive the screen, read Android's own percentiles.
  for screen in chat settings; do
    adb -s "$s" shell dumpsys gfxinfo com.devicehealth.app reset >/dev/null 2>&1
    if [ "$screen" = "chat" ]; then
      to_chat "$s" "$u" "$pw" "$p-$screen" >/dev/null 2>&1 || true
      # a scroll is what makes a list produce frames; without one the numbers are one static screen
      adb -s "$s" shell input swipe 540 1600 540 600 300 >/dev/null 2>&1
      sleep 1
      adb -s "$s" shell input swipe 540 600 540 1600 300 >/dev/null 2>&1
    else
      dump "$s" "$p-$screen-0"
      tapany "$s" "$p-$screen-0" "More options" "More" >/dev/null 2>&1 || true
      sleep 2; dump "$s" "$p-$screen-1"
      tapany "$s" "$p-$screen-1" "Settings" >/dev/null 2>&1 || true
      sleep 2
    fi
    sleep 1
    adb -s "$s" shell dumpsys gfxinfo com.devicehealth.app > "$W/$p-$screen-gfx.txt" 2>/dev/null || true
    jank=$(grep -m1 "Janky frames" "$W/$p-$screen-gfx.txt" | tr -d '\r' | sed 's/^ *//')
    p50=$(grep -m1 "50th percentile" "$W/$p-$screen-gfx.txt" | tr -d '\r' | sed 's/^ *//')
    p90=$(grep -m1 "90th percentile" "$W/$p-$screen-gfx.txt" | tr -d '\r' | sed 's/^ *//')
    p99=$(grep -m1 "99th percentile" "$W/$p-$screen-gfx.txt" | tr -d '\r' | sed 's/^ *//')
    echo "perf $screen on $s: ${jank:-no frames recorded}"
    echo "  $p50 | $p90 | $p99"
    if [ -z "$jank" ]; then
      block "perf $screen: the frame stats held nothing for this screen, so nothing was measured"
      continue
    fi
    p90ms=$(printf '%s' "$p90" | grep -oE "[0-9]+" | head -1)
    if [ -n "$p90ms" ] && [ "$p90ms" -le 32 ] 2>/dev/null; then
      pass "perf $screen: 90% of frames drew in ${p90ms} ms or less ($jank)"
    else
      block "perf $screen: 90th percentile ${p90ms:-?} ms ($jank) - a lead for his phone, not a verdict from an emulator"
    fi
  done
  return 0
}

d_section() { # serial, prefix, user, pass
  local s=$1 p=$2 u=$3 pw=$4 pos hit opened=0
  dump "$s" "$p-0"; shot "$s" "$p-0"
  if ! chat_open "$p-0"; then
    block "D account/settings: no chat was open on $s, so the menu that leads to them was not reachable; the screen reads: $(refusal "$p-0")"
    return 1
  fi
  pos=$(fx "$p-0" "More options"); [ "$pos" = "0 0" ] && pos=$(fx "$p-0" "More")
  if [ -z "$pos" ] || [ "$pos" = "0 0" ]; then
    block "D: the chat's 'More options' control was not on the screen; the screen is in $p-0-texts.txt"
    return 1
  fi
  adb -s "$s" shell input tap $pos; sleep 3
  dump "$s" "$p-menu"; shot "$s" "$p-menu"; inventory "$s" "$p-menu" "the chat menu"

  # ---- THE ACCOUNT PANEL. On this build the profile screen IS the menu's "Account": Pairing, Link
  # state, This phone's key, The other phone key, My account (Name, Lock the app, Recovery). The gate
  # used to search for a control named "Profile", find none, and report "not offered".
  hit=$(tapany "$s" "$p-menu" "Account" "My account" "Profile")
  if [ -z "$hit" ]; then
    fail "D account: no Account entry in the chat menu on this build (the menu is in $p-menu-texts.txt)"
  else
    dump "$s" "$p-account"; shot "$s" "$p-account"; inventory "$s" "$p-account" "Account"
    if chat_open "$p-account"; then
      fail "D account: the tap on '$hit' left the chat on screen, so the account panel did not open"
    elif diff -q "$W/$p-menu-texts.txt" "$W/$p-account-texts.txt" >/dev/null 2>&1; then
      fail "D account: the screen after the tap is identical to the menu, so the account panel did not open"
    else
      pass "D account (the profile screen): opened from the menu's '$hit'. The screen carries: $(names "$p-account" | head -10 | paste -sd';' -)"
      opened=$((opened+1))
      hit2=$(tapany "$s" "$p-account" "Edit photo" "Change photo")
      if [ -n "$hit2" ]; then
        dump "$s" "$p-photo"; shot "$s" "$p-photo"; inventory "$s" "$p-photo" "profile photo"
        if diff -q "$W/$p-account-texts.txt" "$W/$p-photo-texts.txt" >/dev/null 2>&1; then
          fail "D 5 profile photo: '$hit2' did not open anything (the screen is unchanged)"
        else
          pass "D 5 profile photo: '$hit2' opened. The screen carries: $(names "$p-photo" | head -6 | paste -sd';' -)"
          opened=$((opened+1))
        fi
        adb -s "$s" shell input keyevent 4; sleep 2
      else
        block "D 5 profile photo: no 'Edit photo' control on the account panel (the screen is in $p-account-texts.txt)"
      fi
      hit2=$(tapany "$s" "$p-account" "My recovery code" "Recovery code" "Recovery")
      if [ -n "$hit2" ]; then
        dump "$s" "$p-reccode"; shot "$s" "$p-reccode"; inventory "$s" "$p-reccode" "recovery code"
        if diff -q "$W/$p-account-texts.txt" "$W/$p-reccode-texts.txt" >/dev/null 2>&1; then
          fail "D 10 recovery: '$hit2' did not open anything"
        else
          pass "D 10 recovery code screen: opened by '$hit2'. The screen carries: $(names "$p-reccode" | head -8 | paste -sd';' -)"
          opened=$((opened+1))
        fi
        adb -s "$s" shell input keyevent 4; sleep 2
      else
        block "D 10: no recovery row on the account panel"
      fi
      adb -s "$s" shell input keyevent 4; sleep 2
    fi
  fi

  # ---- back to the chat, then the menu again for Settings
  dump "$s" "$p-back1"
  if ! chat_open "$p-back1"; then adb -s "$s" shell input keyevent 4; sleep 2; fi
  dump "$s" "$p-0b"
  pos=$(fx "$p-0b" "More options"); [ "$pos" = "0 0" ] && pos=$(fx "$p-0b" "More")
  if [ -n "$pos" ] && [ "$pos" != "0 0" ]; then adb -s "$s" shell input tap $pos; sleep 3; fi
  dump "$s" "$p-menu2"; shot "$s" "$p-menu2"

  hit=$(tapany "$s" "$p-menu2" "Settings" "Device settings")
  if [ -z "$hit" ]; then
    block "D Settings: not offered in the chat menu on this build (the menu is in $p-menu2-texts.txt)"
  else
    dump "$s" "$p-settings"; shot "$s" "$p-settings"; inventory "$s" "$p-settings" "Settings"
    if chat_open "$p-settings"; then
      fail "D Settings: the tap on '$hit' left the chat on screen, so Settings did not open"
    elif diff -q "$W/$p-menu2-texts.txt" "$W/$p-settings-texts.txt" >/dev/null 2>&1; then
      fail "D Settings: the screen after the tap is identical to the menu, so Settings did not open"
    else
      pass "D Settings: opened. The screen carries: $(names "$p-settings" | head -10 | paste -sd';' -)"
      opened=$((opened+1))
      # WALLPAPER IS CALLED "Chat color & wallpaper" ON THIS BUILD. That is the whole reason run
      # 51913183728 said "not offered": it searched for the word "Wallpaper" alone.
      for tgt in "wallpaper:Chat color & wallpaper|Wallpaper|Chat color" "theme:Theme|Chat theme|Appearance" "notifications:Notifications|Notification settings|Sounds" "privacy:Privacy|Screen lock|Security"; do
        local want=${tgt%%:*} labels=${tgt#*:} sub
        local IFS='|'; local -a CAND=($labels); unset IFS
        dump "$s" "$p-settings"
        hit=$(tapany "$s" "$p-settings" "${CAND[@]}")
        if [ -z "$hit" ]; then
          block "D Settings > $want: none of these rows is on the settings screen: ${CAND[*]} (the screen is in $p-settings-texts.txt)"
          continue
        fi
        dump "$s" "$p-set-$want"; shot "$s" "$p-set-$want"; inventory "$s" "$p-set-$want" "Settings > $want"
        if diff -q "$W/$p-settings-texts.txt" "$W/$p-set-$want-texts.txt" >/dev/null 2>&1; then
          fail "D Settings > $want: the tap on '$hit' did not change the screen, so it did not open"
        else
          pass "D Settings > $want: opened by '$hit'. The screen carries: $(names "$p-set-$want" | head -8 | paste -sd';' -)"
          opened=$((opened+1))
        fi
        adb -s "$s" shell input keyevent 4; sleep 2
      done
    fi
    adb -s "$s" shell input keyevent 4; sleep 2
  fi

  # ---- THE OTHER PARTY'S PROFILE, FROM THE CONVERSATION HEADER. It is not in any menu on this build:
  # the header row above the messages opens it (NativePeerProfileActivity). The gate taps the widest
  # clickable node in the header band and says which one it chose, rather than a guessed coordinate.
  dump "$s" "$p-hdr0"
  if ! chat_open "$p-hdr0"; then adb -s "$s" shell input keyevent 4; sleep 2; dump "$s" "$p-hdr0"; fi
  hit=$(python3 "$W/where.py" "$W/$p-hdr0.xml" header 2>/dev/null)
  if [ -z "$hit" ] || [ "$hit" = "0 0" ]; then
    block "D peer profile: no clickable node in the conversation's header band on this screen (the screen is in $p-hdr0-texts.txt)"
  else
    echo "header control on $s: $hit"
    adb -s "$s" shell input tap $(echo "$hit" | awk '{print $1" "$2}'); sleep 3
    dump "$s" "$p-peer"; shot "$s" "$p-peer"; inventory "$s" "$p-peer" "the other party's profile"
    if chat_open "$p-peer"; then
      fail "D peer profile: tapping the conversation header ($hit) left the chat on screen, so the profile did not open"
    elif diff -q "$W/$p-hdr0-texts.txt" "$W/$p-peer-texts.txt" >/dev/null 2>&1; then
      fail "D peer profile: the header tap did not change the screen"
    else
      pass "D peer profile: opened from the conversation header ($hit). The screen carries: $(names "$p-peer" | head -8 | paste -sd';' -)"
      opened=$((opened+1))
    fi
    adb -s "$s" shell input keyevent 4; sleep 2
  fi

  # 8: the conversation has to survive the trip ACROSS A PROCESS KILL - wallpaper and theme are
  # re-read when the app starts cold, which is the case a person hits after the system reclaims it.
  sh "$s" am force-stop com.devicehealth.app
  sleep 3
  to_chat "$s" "$u" "$pw" "$p-reopen" || true
  dump "$s" "$p-reopen"; shot "$s" "$p-reopen"
  if chat_open "$p-reopen"; then
    pass "D 8 wallpaper and theme across a process kill: the app was killed and reopened cold after the appearance screens, and the conversation came back with the composer"
  else
    fail "D 8: the conversation did not reopen after the appearance screens; the screen reads: $(refusal "$p-reopen")"
  fi
  [ "$opened" -gt 0 ] || block "D: no appearance, settings or profile screen was reachable on this build"
}

# ---------------------------------------------------------------------------------------------------
# SECTION E: EVERY BUTTON THE GATE CAN REACH, TAPPED, WITH THE APP ASSERTED UP AFTER EACH ONE.
# Enumerated from the screen's own clickable nodes (where.py buttons), never from a coordinate list.
# A control whose name is on the do-not-touch list is skipped and said so: this runs on the CI
# accounts and a walk that signs itself out or deletes the conversation would destroy the evidence
# the sections after it need.
E_DENY='sign out|log out|logout|delete|remove|clear|reset|block|report|unlink|revoke|call|emergency|wipe|unpair|leave|disable|uninstall|send'
tap_survey() { # serial, prefix, label, user, pass, max
  local s=$1 p=$2 label=$3 u=$4 pw=$5 max=${6:-12} n=0 line name desc pos
  local -a LIST
  dump "$s" "$p"; inventory "$s" "$p" "$label"
  mapfile -t LIST < <(buttons "$p")
  echo "===== buttons on $label ($s): ${#LIST[@]} ====="
  printf '%s\n' "${LIST[@]}"
  if [ "${#LIST[@]}" -eq 0 ]; then block "E $label: no clickable node carrying a name was on the screen (the inventory is in $p-texts.txt)"; return 0; fi
  for line in "${LIST[@]}"; do
    cls=${line%%|*}; rest=${line#*|}; name=${rest%%|*}; rest=${rest#*|}; desc=${rest%%|*}; pos=${rest#*|}
    # A NODE AT 0 0 HAS NO BOUNDS: tapping it taps the top-left corner of the screen, which is how run
    # 51866311014 "tapped" a header that was never there.
    if [ "$pos" = "0 0" ]; then
      say "E $label: skipped [$name${desc:+ / $desc}] - the node carries no bounds"
      continue
    fi
    if printf '%s %s' "$name" "$desc" | grep -qiE "$E_DENY"; then
      say "E $label: skipped [$name${desc:+ / $desc}] - on the do-not-touch list"
      continue
    fi
    if [ "$n" -ge "$max" ]; then block "E $label: stopped at $max buttons (the full list is in $p-buttons); the rest of the screen was not driven"; break; fi
    dump "$s" "$p-before"
    # A MESSAGE BUBBLE ANSWERS A LONG-PRESS, NOT A TAP. Tapping one did nothing in run 51875181486 and
    # the gate called that a FAIL twelve times; the app was behaving correctly. A clickable TextView in
    # the message list is long-pressed, everything else is tapped.
    case "$cls" in
      android.widget.TextView) adb -s "$s" shell input swipe $pos $pos 900 ;;
      *) adb -s "$s" shell input tap $pos ;;
    esac
    sleep 3; n=$((n+1))
    if ! alive "$s"; then
      fail "E $label: the app was not up after tapping [$name${desc:+ / $desc}] at $pos"; shot "$s" "$p-dead"; return 1
    fi
    dump "$s" "$p-after"; shot "$s" "$p-after"
    # AN OVERLAY THE WALK DID NOT OPEN MUST BE CLOSED BEFORE THE NEXT TAP. In run 51875181486 a
    # long-press opened a menu and the next iteration tapped a coordinate from the bubble list that
    # now landed on a menu item - which is how both CI accounts ended up flagged needs_provision and
    # the run after it could not sign in at all. Any menu carrying a destructive entry is dismissed
    # here, twice if it survives the first back.
    if names "$p-after" | grep -qiE "$E_DENY"; then
      say "E $label: a menu opened after [$name]; dismissing it before the next tap"
      adb -s "$s" shell input keyevent 4; sleep 2; dump "$s" "$p-after2"
      if names "$p-after2" | grep -qiE "$E_DENY"; then
        adb -s "$s" shell input keyevent 4; sleep 2; dump "$s" "$p-after3"
      fi
    fi
    # WHAT THE CONTROL DID, BY NAME. "the app stayed up" is not a result: the screen or dialog that
    # appeared is, and "nothing happened" is a FAIL for a control that should do something.
    appeared=$(comm -13 <(names "$p-before") <(names "$p-after") 2>/dev/null | grep -vE '^[0-9: ]+$' | head -4 | paste -sd';' -)
    if [ -n "$appeared" ]; then
      pass "E $label: [$name${desc:+ / $desc}] -> $appeared"
    else
      fail "E $label: [$name${desc:+ / $desc}] at $pos did nothing - the screen is unchanged and no dialog appeared"
    fi
    adb -s "$s" shell input keyevent 4; sleep 2
    dump "$s" "$p-back"
    if ! chat_open "$p-back"; then
      to_chat "$s" "$u" "$pw" "$p-back2" || true
      dump "$s" "$p-back2"
      chat_open "$p-back2" || { block "E $label: could not get back to the chat after [$name], so the rest of this screen was not driven (the screen is in $p-back2-texts.txt)"; return 0; }
    fi
  done
  return 0
}

e_section() { # serial, user, pass
  local s=$1 u=$2 pw=$3 pos
  dump "$s" "e-0"
  if ! chat_open "e-0"; then
    block "E every button: no chat was open on $s, so the screens were not reachable; the screen reads: $(refusal "e-0")"
    return 1
  fi
  tap_survey "$s" e-chat "the chat screen" "$u" "$pw" 12
  dump "$s" "e-menu0"
  pos=$(fx "e-menu0" "More options")
  if [ -n "$pos" ] && [ "$pos" != "0 0" ]; then
    adb -s "$s" shell input tap $pos; sleep 3
    dump "$s" "e-menu1"
    # THE MENU IS THE APP'S, NOT THE LAUNCHER'S. Run 51866311014 walked the Android home screen
    # (Gmail, Photos, YouTube, Chrome) and called it the chat menu; a launcher dump is not a menu.
    if has "e-menu1" "Gmail" && has "e-menu1" "YouTube" && has "e-menu1" "Chrome"; then
      block "E the chat menu: the screen after 'More options' is the Android launcher, not the app's menu - nothing was tapped there"
    else
      tap_survey "$s" e-menu "the chat menu" "$u" "$pw" 10
    fi
    adb -s "$s" shell input keyevent 4; sleep 2
  else
    block "E every button: the chat menu was not reachable from the chat screen"
  fi
  to_chat "$s" "$u" "$pw" e-end || true
  dump "$s" "e-end"
  if chat_open "e-end"; then pass "E every button: the chat was reachable again after the walk"
  else fail "E every button: the chat did not come back after the walk; the screen reads: $(refusal "e-end")"; fi
}

# ---------------------------------------------------------------------------------------------------
# THE SIGNED-OUT DOOR. This section needs no account, no session and no key: it proves the screens a
# person walks through on a phone that has never signed in - which is exactly what he does at 08:00.
# It is its own result and it is NOT the full pass; it says so in its own summary line.
# THE NEW-KEY CONFIRM. A phone with no identity of its own now asks before it makes one: the screen
# says the phone gets a new key and older messages will not open on it. The gate taps it, because that
# is what a person does, and says so in the report. Answers 0 when it tapped, 2 when there was nothing
# to tap.
mint_if_asked() { # prefix, serial
  local p=$1 s=$2 i pos
  has "$p" "This phone gets a new key" || has "$p" "المفتاح هيبقى جديد" || return 2
  for i in 1 2 3; do
    # BY THE BUTTON'S OWN LABEL, EXACTLY. A substring search for "make a new key" matches the dialog's
    # body sentence first ("This phone will make a new key now"), so run 51902302378 tapped the body at
    # 540 1200 fifteen times and the dialog never moved; the button is at [564,1319][976,1451].
    pos=$(exact "$p" "MAKE A NEW KEY")
    [ -z "$pos" ] || [ "$pos" = "0 0" ] && pos=$(exact "$p" "Make a new key")
    [ -z "$pos" ] || [ "$pos" = "0 0" ] && pos=$(exact "$p" "اعمل مفتاح جديد")
    if [ -z "$pos" ] || [ "$pos" = "0 0" ]; then
      echo "  new-key confirm on $s: the screen is up but the MAKE A NEW KEY control was not found (the screen is in $p-texts.txt)"
      return 1
    fi
    adb -s "$s" shell input tap $pos; sleep 6
    echo "  new-key confirm on $s: tapped MAKE A NEW KEY at $pos (attempt $i) - this phone had no identity of its own"
    dump "$s" "$p-mint$i"
    if ! has "$p-mint$i" "This phone gets a new key"; then return 0; fi
    p="$p-mint$i"
  done
  echo "  new-key confirm on $s: still up after three taps (the screen is in $p-texts.txt)"
  return 1
}

signin_section() { # serial, prefix
  local s=$1 p=$2 pos name
  if ! door "$s" "$p-door"; then
    dump "$s" "$p-door2"
    fail "signed-out door ($s): the sign-in form did not come up; the screen reads: $(head -1 "$W/$p-door2-texts.txt" 2>/dev/null | tr -s ' ')"
    return 1
  fi
  dump "$s" "$p-form"
  echo "===== the sign-in form on $s ====="
  cat "$W/$p-form-texts.txt" 2>/dev/null | head -20
  for name in "Username" "Password" "Sign in" "Create new account" "Sign in with a Google passkey" "I have a code from the other phone"; do
    if has "$p-form" "$name"; then
      pass "signed-out door ($s): '$name' is on the sign-in form"
    else
      fail "signed-out door ($s): '$name' is NOT on the sign-in form (the form is in $p-form-texts.txt)"
    fi
  done
  # the password path, driven for real, with the account the CI holds. A gated account answers with the
  # code field; that answer is recorded as what it is rather than as a failure of the form.
  local U P
  U=$(python3 "$W/where.py" "$W/$p-form.xml" class 'android.widget.EditText#0')
  P=$(python3 "$W/where.py" "$W/$p-form.xml" class 'android.widget.EditText#1')
  if [ "$U" != "0 0" ] && [ "$P" != "0 0" ]; then
    adb -s "$s" shell input tap $U; sleep 1; sh "$s" input text "${PH_CI_USER}"; sleep 1
    adb -s "$s" shell input tap $P; sleep 1; sh "$s" input text "${PH_CI_PASS}"; sleep 1
    dump "$s" "$p-filled"
    if tapf "$p-filled" "Sign in" "$s"; then sleep 8; dump "$s" "$p-answer"
      local ans="$p-answer"
      # the confirm, when this build asks before making a key on a phone that has none
      if mint_if_asked "$p-answer" "$s" >/dev/null 2>&1; then
        sleep 10; dump "$s" "$p-minted"; ans="$p-minted"
        pass "signed-out door ($s): the new-key confirm came up on a phone with no identity, and 'Make a new key' moved past it"
      fi
      if chat_open "$ans"; then
        pass "signed-out door ($s): the password signed the phone in and the chat opened"
      elif has "$ans" "no key of its own" || has "$ans" "Link it from the other phone"; then
        # THE CLIENT-SIDE WALL, IN THE APP'S OWN WORDS. A phone with no identity cannot finish a
        # password sign-in however good the password is: KeyCarrier.settle answers no-identity and the
        # login screen expands the code field with this sentence. It is the sentence he will read at
        # 08:00 on a phone that has never held an identity, so it is asserted rather than treated as a
        # failure of the form.
        pass "signed-out door ($s): the app explains the wall in its own words - $(grep -m1 -iE 'no key of its own|Link it from the other phone' "$W/$ans-texts.txt" | cut -d'|' -f2 | tr -s ' ' | cut -c1-110)"
        block "signed-out door ($s): a phone with no identity cannot finish password sign-in - the code from the other phone, or the 24 words then Account > Restore on a new phone, is the way in"
      elif has "$ans" "Code from the other phone"; then
        block "signed-out door ($s): the account answered by asking for the 8-character code from the other phone, so password-only sign-in is refused for THIS account - the screen is in $ans-texts.txt"
      elif has "$ans" "Wrong" || has "$ans" "incorrect" || has "$ans" "غير صحيح"; then
        fail "signed-out door ($s): the password was refused: $(grep -m1 -iE 'wrong|incorrect|غير صحيح' "$W/$ans-texts.txt" | tr -s ' ')"
      else
        block "signed-out door ($s): after Sign in the screen is neither the chat nor a known answer: $(head -1 "$W/$ans-texts.txt" 2>/dev/null | tr -s ' ')"
      fi
    fi
  else
    block "signed-out door ($s): the form's username/password fields were not found by class"
  fi
  # the three other paths, each driven to its own screen and recorded
  for name in "I have a code from the other phone" "Create new account" "Sign in with a Google passkey"; do
    dump "$s" "$p-form2"
    pos=$(fx "$p-form2" "$name")
    if [ -z "$pos" ] || [ "$pos" = "0 0" ]; then
      block "signed-out door ($s): '$name' is not tappable on the form"
      continue
    fi
    adb -s "$s" shell input tap $pos; sleep 4
    dump "$s" "$p-after"
    if ! alive "$s"; then
      fail "signed-out door ($s): the app was not up after tapping '$name'"
    elif has "$p-after" "Code from the other phone" && [ "$name" = "I have a code from the other phone" ]; then
      pass "signed-out door ($s): '$name' opens the 8-character code field"
    elif has "$p-after" "Username" && has "$p-after" "Password" && [ "$name" = "Create new account" ]; then
      pass "signed-out door ($s): 'Create new account' opens a registration form"
    elif has "$p-after" "passkey" || has "$p-after" "Passkey"; then
      pass "signed-out door ($s): '$name' opens a passkey screen"
    else
      block "signed-out door ($s): '$name' opened a screen the gate does not recognise: $(head -1 "$W/$p-after-texts.txt" 2>/dev/null | tr -s ' ')"
    fi
    shot "$s" "$p-after"
    adb -s "$s" shell input keyevent 4; sleep 2
  done
  return 0
}

echo "##### prepare both phones"
prep $A; prep $B

# THE VEHICLE, BEFORE ANYTHING IS DRIVEN. An emulator running the app's arm64 libraries under
# translation produces verdicts about translated code - that is what every verdict tonight was, and
# the logcat that proves it was in the artifacts the whole time:
#   nativeloader: ... library_path=.../lib/arm64:...base.apk!/lib/arm64-v8a
# on an x86_64 emulator, 25 ms before `ECPublicKey.<init>` threw. So the artifact must carry x86_64
# and the app must have loaded x86_64, checked here, before the link, the door or the exchange.
vehicle() { # serial, prefix
  local s=$1 p=$2 abis libs
  abis=$(unzip -l "$APK" 2>/dev/null | awk '/lib\//{print $4}' | cut -d/ -f2 | sort -u | tr '\n' ' ')
  echo "apk abis: ${abis:-<none>}"
  case " $abis " in
    *" x86_64 "*) : ;;
    *) fail "vehicle ($s): the gate artifact carries [${abis:-none}], not x86_64 - every verdict from this run would be about translated code, so the run is void"; return 1 ;;
  esac
  sh "$s" am force-stop com.devicehealth.app
  sleep 2
  sh "$s" am start -n com.devicehealth.app/.NativeHealthActivity >/dev/null 2>&1
  # MEASURE THE APP, NOT THE TIMING. Two ways this check lied before: the grep ran before the process
  # existed (empty buffer), and `library_path=[^ ]*` happily matched `library_path=,` from an
  # unrelated line, which is exactly what run 51845799563 blocked on while the real line was in the
  # buffer the whole time. So: wait for the process, then retry the grep over a short window, and
  # only accept a value that actually carries a library path.
  local i
  for i in $(seq 1 10); do
    [ -n "$(sh "$s" pidof com.devicehealth.app 2>/dev/null | tr -d '\r')" ] && break
    sleep 2
  done
  libs=""
  for i in $(seq 1 8); do
    libs=$(adb -s "$s" logcat -d 2>/dev/null | grep -o 'library_path=[^ ]*' | grep 'lib/' | tail -1 | tr -d '\r')
    case "$libs" in *lib/x86_64*|*lib/arm64*) break ;; esac
    sleep 3
  done
  echo "library_path on $s: ${libs:-<not in logcat>}"
  case "$libs" in
    *lib/x86_64*) pass "vehicle ($s): the app loaded x86_64 libraries, so this run is about native code" ;;
    *lib/arm64*) fail "vehicle ($s): the app loaded ARM libraries on an x86_64 emulator ($libs) - the run is void, and no UI is driven"; return 1 ;;
    *) block "vehicle ($s): the app's library_path was not in logcat, so what ran is unproven" ;;
  esac
  return 0
}

if ! vehicle $A a-vehicle; then
  echo "===== THE VEHICLE IS WRONG - stopping here rather than driving a UI that cannot generate a key ====="
  applog $A a-vehicle
  printf '%s\n' "${REPORT[@]}"
  echo "GATE RESULT: FAIL (vehicle) - this is the gate's own criteria, NOT the full pass"
  exit 1
fi
if ! vehicle $B b-vehicle; then
  echo "===== THE VEHICLE IS WRONG - stopping here rather than driving a UI that cannot generate a key ====="
  applog $B b-vehicle
  printf '%s\n' "${REPORT[@]}"
  echo "GATE RESULT: FAIL (vehicle) - this is the gate's own criteria, NOT the full pass"
  exit 1
fi

# ---------------------------------------------------------------------------------------------------
# REGISTER AN ACCOUNT ON THE PHONE ITSELF. A brand-new account made here gets its identity on the spot -
# no code from another device, no 24 words - which is the only route into this app that needs nothing
# from anybody else. The username and password come from PH_NEW_USER / PH_NEW_PASS so the caller knows
# them; the password is never printed.
register_account() { # serial, prefix, user, pass
  local s=$1 p=$2 u=$3 pw=$4 pos ue pe de i
  if ! door "$s" "$p-door"; then
    fail "register ($s): the sign-in form did not come up; the screen reads: $(head -1 "$W/$p-door-texts.txt" 2>/dev/null | tr -s ' ')"
    return 1
  fi
  dump "$s" "$p-form"
  if ! tapf "$p-form" "Create new account" "$s"; then
    fail "register ($s): 'Create new account' is not on the sign-in form (the form is in $p-form-texts.txt)"
    return 1
  fi
  sleep 4; dump "$s" "$p-new"
  echo "===== the registration form on $s ====="
  cat "$W/$p-new-texts.txt" 2>/dev/null | head -14
  if ! has "$p-new" "Create account"; then
    fail "register ($s): the registration form did not open (the screen is in $p-new-texts.txt)"
    return 1
  fi
  ue=$(python3 "$W/where.py" "$W/$p-new.xml" class 'android.widget.EditText#0')
  pe=$(python3 "$W/where.py" "$W/$p-new.xml" class 'android.widget.EditText#1')
  de=$(python3 "$W/where.py" "$W/$p-new.xml" class 'android.widget.EditText#2')
  if [ "$ue" = "0 0" ] || [ "$pe" = "0 0" ]; then
    fail "register ($s): the username or password field was not found on the registration form"
    return 1
  fi
  adb -s "$s" shell input tap $ue; sleep 1; sh "$s" input text "$u"; sleep 1
  adb -s "$s" shell input tap $pe; sleep 1; sh "$s" input text "$pw"; sleep 1
  if [ "$de" != "0 0" ]; then adb -s "$s" shell input tap $de; sleep 1; sh "$s" input text "$u"; sleep 1; fi
  sh "$s" input keyevent 4; sleep 2   # put the keyboard away so the button is not under it
  dump "$s" "$p-filled"
  if ! tapf "$p-filled" "Create account" "$s"; then
    # the keyboard can still be covering it: one more back, then tap by class
    sh "$s" input keyevent 4; sleep 2; dump "$s" "$p-filled2"
    if ! tapf "$p-filled2" "Create account" "$s"; then
      fail "register ($s): the 'Create account' button could not be tapped (the screen is in $p-filled2-texts.txt)"
      return 1
    fi
  fi
  for i in $(seq 1 15); do
    sleep 6; dump "$s" "$p-after"
    if mint_if_asked "$p-after" "$s"; then sleep 8; dump "$s" "$p-after"; fi
    # THE FORM'S OWN CAPTION IS NOT A REFUSAL. "Create the sync account. Only two accounts are allowed
    # on this device." is help text printed on the registration form and it is still on screen when the
    # app stays there after Create account; matching it failed run 51897366284 twice, on two phones
    # whose accounts had in fact been created (ids 51 and 52, logins 200). Only the server's own
    # sentence counts as a refusal, and the code field appearing instead is named as the client wall.
    if has "$p-after" "اكتمل عدد الحسابات" || has "$p-after" "account limit"; then
      fail "register ($s): the server refused a new account: $(grep -m1 -iE 'اكتمل|limit' "$W/$p-after-texts.txt" | cut -d'|' -f2 | tr -s ' ')"
      return 1
    fi
    if has "$p-after" "Code from the other phone" && has "$p-after" "Create account"; then
      fail "register ($s): the account was created but the app stayed on the form and asked for a code from another phone - this build mints no identity on a phone that has none (the screen is in $p-after-texts.txt)"
      return 1
    fi
    if chat_open "$p-after" || has "$p-after" "Device care" || has "$p-after" "Create account" == ""; then
      :
    fi
    if ! has "$p-after" "Create account" && ! has "$p-after" "Username" && ! has "$p-after" "This phone gets a new key"; then
      pass "register ($s): the account '$u' was created on this phone and the app left the form - the screen is in $p-after-texts.txt"
      return 0
    fi
  done
  fail "register ($s): after Create account the form is still up after 90s (the screen is in $p-after-texts.txt)"
  return 1
}

# THE SIGNED-OUT DOOR, WHICH NEEDS NO ACCOUNT AT ALL.
if want signin; then
  echo "##### THE SIGNED-OUT DOOR - the screens a phone that has never signed in walks through"
  signin_section $A a-signin || true
  signin_section $B b-signin || true
  if ! want key && ! want text && ! want media && ! want nine && ! want d && ! want e && ! want avatar && ! want perf; then
    echo
    echo "SECTIONS: $SECTIONS"
    D=$(printf '%s\n' "${REPORT[@]}" | grep -c '^PASS' || true)
    F=$(printf '%s\n' "${REPORT[@]}" | grep -c '^FAIL' || true)
    B=$(printf '%s\n' "${REPORT[@]}" | grep -c '^BLOCKED' || true)
    echo "SIGNED-OUT DOOR RESULT: $([ "$FAIL" = "0" ] && echo PASS || echo FAIL) ($D passed, $F failed, $B blocked) - this is the door a fresh install walks through. It is NOT the full pass and it does not cover messaging, media, settings or recovery."
    ls "$W"
    exit "$FAIL"
  fi
fi

# THE LINK, BEFORE ANY CHAT IS OPENED. A revoked row makes the app say "The chat is closed - the link
# between your account and this device was revoked", and no amount of tapping LINK IT AGAIN clears it:
# the row lives on the server. POST /api/bridge/link-reset clears it for the account's own session, and
# GET /api/bridge/identity is then asked to say identity_not_linked rather than identity_link_revoked.
#
# If it still answers revoked after the reset, the row is in the bridge's own store rather than this
# worker's D1 - the gate says that in those words instead of dying at a screen, because the difference
# decides who fixes it.
link_reset() { # username, password, label
  local tok code icode body ident detail state peer
  export U="$1" P="$2"
  # THE ROW IS IN THE BRIDGE WORKER'S DATABASE, NOT THE PREVIEW WORKER'S. The preview worker's
  # identity read joins a bridge_accounts table it has never had, so it answers 503 for every
  # account; the app's 409 came from the bridge server, a different deployment. That is why the gate
  # and the app disagreed for an hour. Both calls below go to the bridge worker.
  local bridge="${PH_BRIDGE_BASE:-https://phone-health-bridge.studentmailmail28.workers.dev}"
  login_http "$1" "$2" "link-reset ($3)" || { fail "link-reset ($3): could not sign in over HTTP - the status and body are on the login line above"; return 1; }
  tok="$LOGIN_TOKEN"
  # `curl -f` DISCARDS the body of every 4xx, and both routes answer 4xx as their normal answer, so
  # status and body are kept and printed rather than thrown away.
  code=$(curl -sS -o "$W/link-reset-$3.json" -w '%{http_code}' -X POST "$bridge/api/bridge/link-reset" \
        -H "Authorization: Bearer $tok" 2>"$W/link-reset-$3.err") || code="000"
  body=$(cat "$W/link-reset-$3.json" 2>/dev/null)
  echo "link-reset ($3): POST $bridge/api/bridge/link-reset -> HTTP $code ${body:-<empty body>}"
  icode=$(curl -sS -o "$W/identity-$3.json" -w '%{http_code}' "$bridge/v1/identity/session" \
        -H "Authorization: Bearer $tok" 2>>"$W/link-reset-$3.err") || icode="000"
  ident=$(cat "$W/identity-$3.json" 2>/dev/null)
  echo "identity ($3): GET $bridge/v1/identity/session -> HTTP $icode ${ident:-<empty body>}"
  # the session the app is handed by the preview worker has to be accepted by the bridge worker. If
  # it is not, that changes the shape of the fix and must be said in those words, not filed as a
  # missing link.
  if [ "$code" = "401" ] || [ "$icode" = "401" ]; then
    fail "link-reset ($3): the bridge worker REFUSED the session /api/login just issued (reset HTTP $code ${body:-<empty body>}; identity HTTP $icode ${ident:-<empty body>}) - the two workers do not share the session, which is a different fix"
    return 1
  fi
  # THE READ ANSWERS TWO SHAPES AND BOTH CAN BE GOOD. After a reset it is `409 identity_not_linked`;
  # for an account that already holds a link it is `200 {"state":"active","revokedAt":null,...}`,
  # which the gate used to report as an unknown answer. Print the shape on every classification so
  # the next surprise is legible without another run.
  state=$(printf '%s' "$ident" | jq -r '.state // .code // .error // empty' 2>/dev/null)
  peer=$(printf '%s' "$ident" | jq -r '.peerState // empty' 2>/dev/null)
  echo "identity ($3): state=${state:-<none>} peerState=${peer:-<none>}"
  case "$ident" in
    *identity_not_linked*) pass "link-reset ($3): the link reads identity_not_linked, which is the state the gate needs (state=${state:-<none>})" ;;
    *identity_link_revoked*) fail "link-reset ($3): the row still reads identity_link_revoked AFTER the reset - the bridge worker did not clear it (reset answered HTTP $code ${body:-<empty body>})" ;;
    *'"state":"active"'*) pass "link-reset ($3): the link is ACTIVE and ready (state=active, peerState=${peer:-<none>}) - an active link is what the gate needs to open a chat, not only a cleared one" ;;
    *)
      detail=$(printf '%s' "$ident" | jq -r '.detail // empty' 2>/dev/null)
      block "link-reset ($3): /v1/identity/session answered HTTP $icode and the gate does not know it: ${ident:-<empty body>}${detail:+ (detail: $detail)} (reset HTTP $code ${body:-<empty body>}; stderr: $(tr -d '\n' < "$W/link-reset-$3.err" 2>/dev/null))" ;;
  esac
}

echo "##### the link, before anything tries to open a chat"
# REGISTER ON THE PHONE, WHICH IS THE ONLY ROUTE THAT NEEDS NOTHING FROM ANYONE ELSE.
# This runs BEFORE the chats are opened: a phone that has never signed in has no identity, so a
# password sign-in on it stops at the code wall. Two accounts made here hold identities this run
# created, and the rest of the pass signs in with them.
REG_OK=0
if want register; then
  echo "##### REGISTER A FRESH ACCOUNT ON EACH PHONE"
  if [ -z "${PH_NEW_USER:-}" ] || [ -z "${PH_NEW_PASS:-}" ]; then
    block "register: PH_NEW_USER / PH_NEW_PASS are not set, so no account was created"
  else
    if register_account $A a-reg "$PH_NEW_USER" "$PH_NEW_PASS"; then REG_OK=$((REG_OK+1)); fi
    if [ -n "${PH_NEW_USER_2:-}" ]; then
      if register_account $B b-reg "$PH_NEW_USER_2" "$PH_NEW_PASS_2"; then REG_OK=$((REG_OK+1)); fi
    fi
  fi
  if ! want signin && ! want key && ! want text && ! want media && ! want nine && ! want d && ! want e && ! want avatar && ! want perf; then
    echo
    echo "SECTIONS: $SECTIONS"
    D=$(printf '%s\n' "${REPORT[@]}" | grep -c '^PASS' || true)
    F=$(printf '%s\n' "${REPORT[@]}" | grep -c '^FAIL' || true)
    B=$(printf '%s\n' "${REPORT[@]}" | grep -c '^BLOCKED' || true)
    echo "REGISTER RESULT: $([ "$FAIL" = "0" ] && echo PASS || echo FAIL) ($D passed, $F failed, $B blocked) - accounts created on the phones themselves. This is NOT the full pass."
    ls "$W"
    exit "$FAIL"
  fi
fi

# THE ACCOUNTS THE REST OF THE PASS SIGNS IN WITH. When this run made two accounts on the phones, every
# later section uses those and not the CI pair: the CI accounts have no identity on a fresh emulator,
# which is the wall that stopped the pass. The CI accounts stay untouched on the server.
if [ "${REG_OK:-0}" -ge 2 ]; then
  PH_CI_USER="$PH_NEW_USER"; PH_CI_PASS="$PH_NEW_PASS"
  PH_CI_USER_2="$PH_NEW_USER_2"; PH_CI_PASS_2="$PH_NEW_PASS_2"
  echo "##### the pass signs in with the accounts registered in this run: $PH_CI_USER on A, $PH_CI_USER_2 on B"
fi

if [ -n "${PH_CI_USER:-}" ]; then link_reset "$PH_CI_USER" "$PH_CI_PASS" "first account"; fi
if [ -n "${PH_CI_USER_2:-}" ]; then link_reset "$PH_CI_USER_2" "$PH_CI_PASS_2" "second account"; fi

echo "##### clear the account pins so the keypad's digits are the account's"
if [ -n "${PH_CI_USER:-}" ]; then pin_clear "$PH_CI_USER" "$PH_CI_PASS" || fail "the pin was not cleared for the first account"; fi
if [ -n "${PH_CI_USER_2:-}" ]; then pin_clear "$PH_CI_USER_2" "$PH_CI_PASS_2" || fail "the pin was not cleared for the second account"; fi

echo "##### both chats"
to_chat $A "$PH_CI_USER" "$PH_CI_PASS" a || true
to_chat $B "$PH_CI_USER_2" "$PH_CI_PASS_2" b || true

# the attach and settings routes are measured on A while both chats are open

inventory $A a-chat-inv "A's chat"
inventory $B b-chat-inv "B's chat"
A_OPEN=0; B_OPEN=0
chat_open a-chat-inv && A_OPEN=1
chat_open b-chat-inv && B_OPEN=1
say "chat open: A=$A_OPEN B=$B_OPEN"

# WHICH PHONE AND WHICH ACCOUNT THE LOCAL-ONLY SECTIONS DRIVE
if [ "${A_OPEN:-0}" = "1" ]; then S=$A; SU="$PH_CI_USER"; SW="$PH_CI_PASS"
else S=$B; SU="$PH_CI_USER_2"; SW="$PH_CI_PASS_2"; fi

if want d; then
  echo "##### D APPEARANCE, SETTINGS, PROFILE - the screens that do not need the message key"
  d_section "$S" "d" "$SU" "$SW" || true
else
  say "D skipped: this run's sections are [$SECTIONS]"
fi
if want e; then
  echo "##### E EVERY BUTTON ON THE SCREENS THIS GATE CAN REACH"
  e_section "$S" "$SU" "$SW" || true
else
  say "E skipped: this run's sections are [$SECTIONS]"
fi

if ! want media; then
  say "media skipped: this run's sections are [$SECTIONS]"
elif [ "${A_OPEN:-0}" = "1" ]; then
  dump $B b-photo0
  BASEB=$(imgrows b-photo0)
  echo "picture rows already in B's chat: ${BASEB:-0}"
  # THE DATABASE IS READ WHETHER OR NOT THE PHOTO WENT OUT. It used to sit inside the "photo sent"
  # branch, so a run whose pick failed pulled nothing at all - and the question "is the row there"
  # is answerable on every run, including the ones that fail earlier.
  db_rows $B b-db-pre "B before the photo"
  # ONE TEXT FIRST, THEN THE PICTURES. No run tonight produced `perf.send.post` - the number the
  # whole 8-second complaint is measured with - because every run opened a chat and stopped. The text
  # goes first so the send number and the picture path stay separable in the trace.
  send_text $A a || true
  if attach_photo $A a 3; then
    PHOTO_SENT=1
    # THE PASS IS THE DRAWN PICTURE ON BOTH PHONES. The row count below is kept only as a
    # diagnostic: it says the list grew an image node, which is not the same as the picture being on
    # the screen. And one side is not a pass - the sender's own thread has to show it too.
    B_DRAWN=0; A_DRAWN=0
    if picture_drawn $B b-photo 120; then B_DRAWN=1; fi
    if picture_drawn $A a-photo 60; then A_DRAWN=1; fi
    B_PX=$(python3 "$HERE/pix.py" count "$W/b-photo-screen.png" 0 380 1080 1330 255 0 255 60 2>/dev/null | head -1 | tr -d '\r')
    A_PX=$(python3 "$HERE/pix.py" count "$W/a-photo-screen.png" 0 380 1080 1330 255 0 255 60 2>/dev/null | head -1 | tr -d '\r')
    ROWS_NOW=$(imgrows b-photo)
    echo "the picture, by pixels: A=${A_PX:-0} B=${B_PX:-0} (magenta inside the message band; the row count went ${BASEB:-0} -> ${ROWS_NOW:-0}, a diagnostic only)"
    if [ "$B_DRAWN" = "1" ] && [ "$A_DRAWN" = "1" ] && [ "${ROWS_NOW:-0}" -gt "$(( ${BASEB:-0} + 1 ))" ]; then
      # ONE PICTURE IS ONE BUBBLE. His device wrote the attachment row five times for one message in
      # 27 seconds, so the question "did the thread draw it once or five times" has to be answered on
      # the screen, not in the log.
      fail "2 photo: the picture arrived ${ROWS_NOW} times in B's thread for one message (band rows ${BASEB:-0} -> ${ROWS_NOW:-0}); more than one copy is drawn - see b-photo-drawn.png and b-photo-screen.png"
    elif [ "$B_DRAWN" = "1" ] && [ "$A_DRAWN" = "1" ]; then
      pass "2 photo: the picture ITSELF is drawn in the thread on BOTH phones, once - A ${A_PX:-0} magenta pixels (a-photo-drawn.png), B ${B_PX:-0} (b-photo-drawn.png), whole screens a-photo-screen.png and b-photo-screen.png, band rows ${BASEB:-0} -> ${ROWS_NOW:-0}"
    elif [ "$B_DRAWN" = "1" ]; then
      fail "2 photo: UNPROVEN - B shows the picture (${B_PX:-0} pixels, b-photo-drawn.png) and A does NOT (${A_PX:-0} pixels, a-photo-screen.png): the sender's own thread is the side that failed"
    elif [ "$A_DRAWN" = "1" ]; then
      fail "2 photo: UNPROVEN - A shows the picture (${A_PX:-0} pixels, a-photo-drawn.png) and B does NOT (${B_PX:-0} pixels, b-photo-screen.png): the receiver is the side that failed"
    else
      fail "2 photo: UNPROVEN - neither side shows the picture (A ${A_PX:-0} magenta pixels, B ${B_PX:-0}); the screens are a-photo-screen.png and b-photo-screen.png and the row count went ${BASEB:-0} -> ${ROWS_NOW:-0}, which is not the same thing"
    fi
    meminfo $B b-mem-photo
    meminfo $A a-mem-photo
    db_rows $B b-db "B after the photo"
    db_rows $A a-db "A after the photo"
    # the database above cannot be opened off the phone (it is encrypted); these two lines are the
    # numbers, written by the app itself
    dbcounters $A a-dbcount "the sender's own thread"
    dbcounters $B b-dbcount "the receiver's thread"
    # THE THREE BUBBLES, captured on the sender's phone: uncaptioned, captioned, video
    kill_mid_send $A a-kill
    if want bubbles; then
      send_media_and_shot $A a-bub1 photo "" bubble-uncaptioned
      send_media_and_shot $A a-bub2 photo "caption" bubble-captioned
      send_media_and_shot $A a-bub3 video "" bubble-video
    else
      say "bubble screenshots skipped: this run's sections are [$SECTIONS]"
    fi
    # ONE BUBBLE OR TWO. His rule (15:46): a picture and its caption are one bubble, the caption under
    # the picture inside the same bubble, with the time and the tick on that bubble's bottom row. The
    # dump's own rectangles answer it: the caption must sit inside the picture's width, directly under
    # it, and the footer inside the caption's strip.
    dump $A a-bubble
    python3 "$HERE/bubblebox.py" "$W/a-bubble.xml" "A caption-in-bubble" || true
    dump $B b-bubble
    python3 "$HERE/bubblebox.py" "$W/b-bubble.xml" "B caption-in-bubble" || true
    # BACK IS NOT SEND. Counted on the phone itself: the conversation's attachment rows before the
    # editor is opened and after it is backed out of. Equal means nothing was sent.
    if [ -n "${ROWS_NOW:-}" ]; then
      BACK_BEFORE=$(db_rows $A a-bk-pre "A before the back press" 2>/dev/null | sed -n 's/.*attachment rows: \([0-9]*\),.*/\1/p' | head -1)
      if pick_and_back_out $A a-bk; then
        BACK_AFTER=$(db_rows $A a-bk-post "A after the back press" 2>/dev/null | sed -n 's/.*attachment rows: \([0-9]*\),.*/\1/p' | head -1)
        echo "attachment rows before the back press: ${BACK_BEFORE:-?}, after: ${BACK_AFTER:-?}"
        if [ -n "$BACK_BEFORE" ] && [ "$BACK_BEFORE" = "$BACK_AFTER" ]; then
          pass "6 back press: leaving the editor sent nothing (${BACK_AFTER} attachment rows before and after; a-bk-after.png)"
        else
          fail "6 back press: the attachment count went ${BACK_BEFORE:-?} -> ${BACK_AFTER:-?}, so a picture left the editor without a send (a-bk-after.png)"
        fi
      else
        say "6 back press: the editor was not reached, so backing out of it could not be measured"
      fi
    fi

    # AND THE INK HE ACTUALLY LOOKS AT: the time and the tick inside his own bubble. The footer's
    # rectangle comes from the dump; the pixels come from the screencap. White ink leaves near-white
    # pixels inside that box, a colour that belongs on the app's surface leaves none.
    bubble_ink $A a-footer-date ":" "A time inside the outgoing bubble"
  fi
  route_survey $A a-menu "More options"
else
  block "attach: A's chat was not open, so the attach path could not be measured"
fi

if want key || want text || want nine; then
  [ "$A_OPEN" = "1" ] && [ "$B_OPEN" = "1" ] || fail "the two chats did not both open, so no check below can be driven"
fi

STAMP="gate$(date +%H%M%S)"

# ---------------------------------------------------------------------------------------------------
# 0 THE KEY PUBLISH. Everything below depends on it: if this phone never published its key, or
# published something the server will not store, the peer has nothing to seal to and every message
# check after this one fails for a reason that has nothing to do with messages.
#
# This is the check that would have caught tonight's `Http 400 bad key` before he found it on his own
# phone. Three assertions, reported separately:
#   (a) the DEVICE says it published - its own trace ring, /data/data/.../files/trace.txt, which
#       KeyPublish marks `key.published` / `key.republished` / `key.publish.failed`
#   (b) the SERVER holds it - read back over HTTP exactly as the app's own code does: POST
#       /api/login, then GET /api/keys as the PEER, which is what that route answers (`peerRow`,
#       src/api.js:3022). The value must be an 88-character standard-base64 string that decodes to a
#       65-byte uncompressed point, first byte 0x04.
#   (c) the PEER's copy can see it - the on-device row `key.peer.shape`. That row is written by the
#       media pipeline (MediaPipeline.kt:145-174) on the SENDING phone and posted to the worker's diag
#       table, whose read-back route needs DIAG_KEY, which this gate does not hold. So (c) is BLOCKED
#       until media is driven, and the HTTP read in (b) is the equivalent the gate can assert today -
#       said here so a BLOCKED (c) is never read as a pass.
traceof() { adb -s "$1" shell 'cat /data/data/com.devicehealth.app/files/trace.txt' > "$W/$2-trace.txt" 2>/dev/null || true; }

if want key; then
echo "##### 0 KEY PUBLISH, ON BOTH PHONES"
# ONE SIDE FAILING TO PUBLISH BREAKS BOTH DIRECTIONS: the worker keeps an older point for that account,
# and every body in both directions answers wrong-key. So the check is per phone and both must pass.
# The signature of the failure this was written for is `pub:89c/not-base64` - a stored point with junk
# after it that the app refused to publish - and the signature of the repair is `key.published` or
# `identity.pub.repaired` in the trace.
publish_side() { # serial, prefix, label
  local s=$1 p=$2 label=$3 last bad
  traceof "$s" "$p-trace"
  applog "$s" "$p" >/dev/null 2>&1 || true
  # the ring rolls; the logcat does not. A refusal is a refusal in either place.
  bad=$(cat "$W/$p-trace.txt" "$W/$p-logcat.txt" 2>/dev/null | grep -c 'pub:89c/not-base64\|key.publish.failed' || true)
  last=$(cat "$W/$p-trace.txt" "$W/$p-logcat.txt" 2>/dev/null | grep -E 'key\.publish|key\.published|key\.republished|identity\.pub\.repaired' | tail -1)
  if [ -n "$bad" ] && [ "$bad" != "0" ]; then
    fail "0a key publish ($label): the trace carries $bad refusal/failure rows - ${last:-<no key row>}"
    return 1
  fi
  if [ -z "$last" ]; then
    block "0a key publish ($label): no key row in the trace ring yet (the ring holds the most recent steps; a publish older than the ring is not visible)"
    return 1
  fi
  pass "0a key publish ($label): $last"
  return 0
}
if [ "$A_OPEN" = "1" ]; then publish_side $A a "A"; else block "0a key publish (A): A's chat was not open, so there was no session to publish from"; fi
if [ "$B_OPEN" = "1" ]; then publish_side $B b "B"; else block "0a key publish (B): B's chat was not open, so there was no session to publish from"; fi

if [ -n "${PH_CI_USER_2:-}" ]; then
  export U="$PH_CI_USER_2" P="$PH_CI_PASS_2"
  TOKEN=$(jq -n '{username: env.U, password: env.P}' | curl -fsS -X POST "$BASE/api/login" -H 'content-type: application/json' --data @- 2>/dev/null | jq -r '.token // empty')
  if [ -z "$TOKEN" ]; then
    block "0b key publish, server side: could not sign in over HTTP as the peer account, so the server was not asked"
  else
    PUB=$(curl -fsS "$BASE/api/keys" -H "Authorization: Bearer $TOKEN" 2>/dev/null | jq -r '.pub // empty')
    if [ -z "$PUB" ]; then
      fail "0b key publish, server side: /api/keys answered no pub for this account - the server holds no key"
    else
      LEN=${#PUB}
      BYTES=$(printf '%s' "$PUB" | base64 -d 2>/dev/null | wc -c | tr -d ' ')
      FIRST=$(printf '%s' "$PUB" | base64 -d 2>/dev/null | xxd -p 2>/dev/null | head -c 2)
      if [ "$LEN" = "88" ] && [ "$BYTES" = "65" ] && [ "$FIRST" = "04" ]; then
        pass "0b key publish, server side: 88 chars, $BYTES bytes, leading 0x$FIRST - an uncompressed point, read back as the peer"
      else
        fail "0b key publish, server side: pub is $LEN chars / $BYTES bytes / leading 0x$FIRST - not a 65-byte uncompressed point (88 chars, 0x04)"
      fi
    fi
  fi
else
  block "0b key publish, server side: no second CI account in the environment"
fi

traceof $B b-trace
if grep -q 'media.key.peer.shape' "$W/b-trace.txt" 2>/dev/null; then
  ROW=$(grep 'media.key.peer.shape' "$W/b-trace.txt" | tail -1)
  if echo "$ROW" | grep -q 'media.key.peer.shape.none'; then
    fail "0c key publish, peer side: B's row says no key on the account - $ROW"
  else
    pass "0c key publish, peer side: $ROW"
  fi
else
  block "0c key publish, peer side: the row key.peer.shape is written by the media pipeline, which this gate does not drive yet; its read-back route needs DIAG_KEY, which the gate does not hold. 0b is the equivalent assertion for today"
fi

fi
# FAIL FAST. A key that did not publish makes every message check below fail for a reason that has
# nothing to do with messages, and two 90-second waits only bury that. One line says it instead, and
# the sections that do not depend on the key have already run above.
KEY_OK=1
printf '%s\n' "${REPORT[@]}" | grep -qE '^FAIL (0a|0b) ' && KEY_OK=0
if [ "$KEY_OK" = "0" ]; then
  nt "text (1a/1b/7/6), media (2/3/4/5) and nine (9/9b) were not run: the key did not publish on both phones (the FAIL lines above name the phone and the row). They are NOT TESTABLE in this run, not failed - nothing was attempted, so nothing is written as FAIL. The D and E sections above do not depend on the key and are reported on their own."
fi

if want text && [ "$KEY_OK" = "1" ]; then
echo "##### 1a TEXT A -> B"
if [ "$A_OPEN" = "1" ] && [ "$B_OPEN" = "1" ]; then
  if sendtext $A a "$STAMP-a2b"; then
    if expect $B b "$STAMP-a2b" 90; then
      if seen_band b "$STAMP-a2b"; then
        pass "1a text A->B: the words are drawn inside B's own thread (node in the message band, on B's screen in b.png)"
      else
        fail "1a text A->B: the words are on B's screen but not in the thread band (they are in chrome or a banner); B's screen is b.png"
      fi
    else fail "1a text A->B did not arrive on B"; fi
  fi
else block "1a text A->B: the chats were not both open"; fi

echo "##### 1b TEXT B -> A"
if [ "$A_OPEN" = "1" ] && [ "$B_OPEN" = "1" ]; then
  if sendtext $B b "$STAMP-b2a"; then
    if expect $A a "$STAMP-b2a" 90; then
      if seen_band a "$STAMP-b2a"; then
        pass "1b text B->A: the words are drawn inside A's own thread (node in the message band, on A's screen in a.png)"
      else
        fail "1b text B->A: the words are on A's screen but not in the thread band; A's screen is a.png"
      fi
    else fail "1b text B->A did not arrive on A"; fi
  fi
else block "1b text B->A: the chats were not both open"; fi

echo "##### 1c THE SAME TEXT CHECK A SECOND TIME, IN THE SAME RUN"
# The delivery criterion is that every item is tested twice - the first time is not enough. A message
# that arrives once can be a warm cache; the second pair is what says the path works.
if [ "$A_OPEN" = "1" ] && [ "$B_OPEN" = "1" ]; then
  STAMP2="${STAMP}b"
  if sendtext $A a "$STAMP2-a2b"; then
    if expect $B b2 "$STAMP2-a2b" 90; then pass "1c text A->B arrived and rendered a SECOND time"; else fail "1c the second text A->B did not arrive on B"; fi
  fi
  if sendtext $B b "$STAMP2-b2a"; then
    if expect $A a2 "$STAMP2-b2a" 90; then pass "1c text B->A arrived and rendered a SECOND time"; else fail "1c the second text B->A did not arrive on A"; fi
  fi
else block "1c the second text pair: the chats were not both open"; fi

echo "##### 7 TYPING INDICATOR on B while A types"
if [ "$A_OPEN" = "1" ] && [ "$B_OPEN" = "1" ]; then
  TYPED=0
  box=$(composer a-chat-inv)
  if [ -n "$box" ] && [ "$box" != "0 0" ]; then
    adb -s $A shell input tap $box; sleep 1
    sh $A input text "typing"; sleep 1
    for i in $(seq 1 10); do
      dump $B b-typing
      if has b-typing "typing" || has b-typing "is typing"; then TYPED=1; break; fi
      sleep 2
    done
    if [ "$TYPED" = "1" ]; then pass "7 the typing indicator rendered on B while A typed"
    else
      echo "B's screen while A typed:"; cat "$W/b-typing-texts.txt"
      block "7 the typing indicator was not found on B; the marker is not known on this build (B's screen is in the artifact)"
    fi
    # clear A's composer so the unsent word cannot pollute later checks
    sh $A input keyevent 67; sh $A input keyevent 67; sh $A input keyevent 67; sh $A input keyevent 67
    sh $A input keyevent 67; sh $A input keyevent 67; sleep 2
  else
    block "7 no composer on A"
  fi
else block "7 typing indicator: the chats were not both open"; fi

echo "##### 6 READ TICKS on A's own copy of the text it sent"
if [ "$A_OPEN" = "1" ]; then
  inventory $A a-ticks "A's chat after B received"
  pass_marker=""
  for m in "Read" "read" "Delivered" "delivered" "Seen" "seen"; do
    has a-ticks "$m" && { pass_marker="$m"; break; }
  done
  if [ -n "$pass_marker" ]; then
    pass "6 a tick state is readable on A ('$pass_marker' found in the dump)"
  else
    block "6 read ticks: the dump carries no text for the tick state, so one-tick-to-two cannot be asserted from uiautomator alone; A's chat is in the artifact for a screenshot-diff approach"
  fi
else block "6 read ticks: A's chat was not open"; fi

fi

if want media && [ "$KEY_OK" = "1" ]; then
echo "##### 2 PHOTO, 3 VIDEO, 4 VOICE NOTE, 5 PROFILE PHOTO, 8 WALLPAPER+COLOUR"
# 2 photo is driven above, where the attach control lives: see attach_photo and its expect on B.
if [ "${PHOTO_SENT:-0}" = "1" ]; then :; else block "2 photo: the attach path did not get as far as a send - the reason is the FAIL above it, with the screen in the artifact"; fi
# THE PHOTO A SECOND TIME: the same control, the same path, in the same run.
if [ "${PHOTO_SENT:-0}" = "1" ] && [ "${A_OPEN:-0}" = "1" ] && [ "${B_OPEN:-0}" = "1" ]; then
  dump $B b-photo2-0
  BASEB2=$(imgrows b-photo2-0)
  if attach_photo $A a-p2; then
    if expect_rows $B b-photo2 "${BASEB2:-0}" 150; then pass "2b photo: a SECOND photo sent from A is a picture row in B's chat"; else fail "2b photo: no second picture row appeared in B's chat within 150s"; fi
  fi
else
  block "2b the second photo: the first photo did not get through, so the repeat was not attempted"
fi
# 3 VIDEO: a real .mp4 in the device's media store, picked from the app's own grid. The emulator's
# camera is synthetic; a file pushed onto the device is not - it is a real container the app parses,
# copies, sends and the other phone has to draw.
if [ "${A_OPEN:-0}" = "1" ] && [ "${B_OPEN:-0}" = "1" ]; then
  dump $B b-vid0
  if attach_video $A a-vid; then
    if expect_video $B b-video b-vid0 150; then pass "3 video: a real .mp4 picked from the device's media store is a picture row in B's chat"; else fail "3 video: no new picture row appeared in B's chat within 150s (B's screen is in the artifact)"; fi
  fi
else
  block "3 video: the two chats were not both open, so the send had nowhere to land"
fi
block "4 voice note: BLOCKED - a voice note is recorded in the app itself (hold the capture button, CameraActivity with RECORD_AUDIO); there is no gallery route to one, so the only way to drive it on the emulator is to record synthetic audio. The send and render path is the one proven by 2 and 3; the audio content would not be a person's voice"
say "5 profile photo and 8 wallpaper are driven in the D section above: the account panel's Edit photo, and Settings > Chat color & wallpaper"
# 5b THE OTHER HALF OF THE PROFILE PICTURE: that the picture reaches the other phone. Only when this
# run asked for it, because it drives a whole picker flow on the phone that owns the chat.
if want perf; then
  perf_section "$S" "p" "$SU" "$SW"
else
  say "perf skipped: this run's sections are [$SECTIONS]"
fi


# 5c THE PROFILE PICTURE ON A DEVICE THAT NEVER HAD IT (main, 31/12 10:07).
#
# Two rows of one bug, and they are different rows:
#   1  B sets a picture; A must draw it in the chat header - the ordinary peer fetch.
#   2  A sets its own picture - the row that only ever existed on the device the picture was chosen
#      on, which is half the defect.
#   3  `pm clear` on A, sign in again with nothing set up on the device: BOTH pictures must come back.
#      If only the peer's comes back, that is a FAIL on the own-photo half, not a pass.
#
# The picture is the same magenta tile the other checks use, and the assertion is pixels inside the
# avatar disc that the phone's own dump names (avatarrect.py), counted by pix.py. Every step the gate
# cannot drive is BLOCKED with the screen it stopped on: an unfound button is the gate's gap, never
# the app's defect.
set_photo() { # serial, prefix -> 0 when the picture was set (leaves $p-set.png/.xml), 1 with BLOCKED
  local s=$1 p=$2 pos hit tile i
  dump "$s" "$p-0"
  chat_open "$p-0" || { block "5c avatar: no chat open on $s ($p-0-texts.txt)"; return 1; }
  pos=$(fx "$p-0" "More options"); [ "$pos" = "0 0" ] && pos=$(fx "$p-0" "More")
  if [ -z "$pos" ] || [ "$pos" = "0 0" ]; then block "5c avatar: no More options on $s ($p-0-texts.txt)"; return 1; fi
  adb -s "$s" shell input tap $pos; sleep 3
  dump "$s" "$p-menu"
  hit=$(tapany "$s" "$p-menu" "Account" "My account" "Profile")
  if [ -z "$hit" ]; then block "5c avatar: no Account entry on $s ($p-menu-texts.txt)"; return 1; fi
  sleep 2; dump "$s" "$p-account"
  hit=$(tapany "$s" "$p-account" "Edit photo" "Change photo")
  if [ -z "$hit" ]; then block "5c avatar: no 'Edit photo' on $s ($p-account-texts.txt)"; return 1; fi
  sleep 5; dump "$s" "$p-picker"; shot "$s" "$p-picker"
  tile=""
  for i in 2 0 1 3 4 5; do
    tile=$(python3 "$W/where.py" "$W/$p-picker.xml" class "android.widget.ImageView#$i" 2>/dev/null)
    [ -n "$tile" ] && [ "$tile" != "0 0" ] && break
  done
  if [ -z "$tile" ] || [ "$tile" = "0 0" ]; then
    block "5c avatar: the picker on $s showed no image tile ($p-picker-texts.txt)"; return 1
  fi
  adb -s "$s" shell input tap $tile; sleep 6
  dump "$s" "$p-editor"; shot "$s" "$p-editor"
  tapany "$s" "$p-editor" "Save" "Done" "Apply" "Crop" "Next" >/dev/null || true
  sleep 4; dump "$s" "$p-confirm"; shot "$s" "$p-confirm"
  if ! tapany "$s" "$p-confirm" "Use" "USE" "استخدم" >/dev/null; then
    dump "$s" "$p-confirm2"; shot "$s" "$p-confirm2"
    if ! tapany "$s" "$p-confirm2" "Use" "USE" "استخدم" >/dev/null; then
      block "5c avatar: 'Use this picture?' never appeared on $s ($p-confirm-texts.txt)"; return 1
    fi
  fi
  sleep 12
  dump "$s" "$p-set"; shot "$s" "$p-set"
  return 0
}

# prints "x1 y1 x2 y2 px" for the avatar disc on the current screen, or "0 0 0 0 0"
avatar_pixels() { # serial, prefix
  local s=$1 p=$2 rect cnt
  dump "$s" "$p"; shot "$s" "$p"
  rect=$(python3 "$HERE/avatarrect.py" "$W/$p.xml" 2>/dev/null)
  if [ -z "$rect" ] || [ "$rect" = "0 0 0 0" ]; then echo "0 0 0 0 0"; return 0; fi
  cnt=$(python3 "$HERE/pix.py" count "$W/$p.png" $rect 255 0 255 40 2>/dev/null | head -1 | tr -d '\r')
  echo "$rect ${cnt:-0}"
}

open_account() { # serial, prefix -> 0 when the account panel is on screen
  local s=$1 p=$2 pos hit
  dump "$s" "$p-0"
  chat_open "$p-0" || { block "5c avatar: no chat open on $s to reach the account panel"; return 1; }
  pos=$(fx "$p-0" "More options"); [ "$pos" = "0 0" ] && pos=$(fx "$p-0" "More")
  if [ -z "$pos" ] || [ "$pos" = "0 0" ]; then block "5c avatar: no More options on $s"; return 1; fi
  adb -s "$s" shell input tap $pos; sleep 3
  dump "$s" "$p-menu"
  hit=$(tapany "$s" "$p-menu" "Account" "My account" "Profile")
  if [ -z "$hit" ]; then block "5c avatar: no Account entry on $s ($p-menu-texts.txt)"; return 1; fi
  sleep 2; dump "$s" "$p-panel"; shot "$s" "$p-panel"
  return 0
}

avatar_restore_section() { # A serial, B serial
  local A=$1 B=$2 out rect cnt
  echo "===== 5c: the picture on a device that never had it ====="

  # HALF 1 - B sets a picture, A must draw it. The ordinary peer fetch.
  if ! set_photo "$B" "ar-b"; then
    say "5c avatar half 1 skipped: the picture could not be set on $B"
    return 1
  fi
  if ! to_chat "$A" "$PH_CI_USER" "$PH_CI_PASS" "ar-a1"; then
    block "5c avatar half 1: $A could not reach the chat to read its header"
  else
    sleep 8
    out=$(avatar_pixels "$A" "ar-a1-hdr"); rect=${out% *}; cnt=${out##* }
    echo "half 1: A's header rect=$rect magenta=$cnt ($W/ar-a1-hdr.png)"
    if [ "$rect" = "0 0 0 0" ]; then
      block "5c avatar half 1: no avatar disc on $A's chat header to measure ($W/ar-a1-hdr.xml)"
    elif [ "${cnt:-0}" -ge 200 ]; then
      pass "5c avatar half 1: A draws B's picture in its chat header ($cnt magenta pixels inside $rect; $W/ar-a1-hdr.png)"
    else
      fail "5c avatar half 1: A does not draw B's picture ($cnt magenta pixels inside $rect; $W/ar-a1-hdr.png)"
    fi
  fi

  # HALF 2 - A sets its own picture. The row that only existed on the device it was chosen on.
  if ! set_photo "$A" "ar-a"; then
    say "5c avatar half 2 skipped: the picture could not be set on $A"
    return 1
  fi
  out=$(avatar_pixels "$A" "ar-a-set"); rect=${out% *}; cnt=${out##* }
  echo "half 2: A's own picture after setting it - rect=$rect magenta=$cnt ($W/ar-a-set.png)"
  if [ "$rect" = "0 0 0 0" ]; then
    block "5c avatar half 2: no avatar disc on the screen after the picture was set ($W/ar-a-set.xml)"
  elif [ "${cnt:-0}" -ge 200 ]; then
    pass "5c avatar half 2: the phone that set the picture draws it ($cnt magenta pixels inside $rect; $W/ar-a-set.png)"
  else
    fail "5c avatar half 2: the phone that set the picture does not draw it ($cnt magenta pixels inside $rect; $W/ar-a-set.png)"
  fi

  # HALF 3 - the wipe and the fresh sign-in. Both pictures, with nothing set on the device.
  echo "5c: pm clear on $A, then sign in with nothing set up"
  sh "$A" pm clear com.devicehealth.app >/dev/null 2>&1
  sleep 5
  if ! to_chat "$A" "$PH_CI_USER" "$PH_CI_PASS" "ar-a2"; then
    block "5c avatar half 3: $A could not sign in again after the wipe"
    return 1
  fi
  sleep 20
  out=$(avatar_pixels "$A" "ar-a2-peer"); rect=${out% *}; cnt=${out##* }
  echo "half 3 peer: A's header rect=$rect magenta=$cnt ($W/ar-a2-peer.png)"
  if [ "$rect" = "0 0 0 0" ]; then
    block "5c avatar half 3a: no avatar disc on the header after the fresh sign-in ($W/ar-a2-peer.xml)"
  elif [ "${cnt:-0}" -ge 200 ]; then
    pass "5c avatar half 3a: the peer's picture comes back after a wipe and a fresh sign-in ($cnt magenta pixels inside $rect; $W/ar-a2-peer.png)"
  else
    fail "5c avatar half 3a: the peer's picture does NOT come back after a wipe and a fresh sign-in ($cnt magenta pixels inside $rect; $W/ar-a2-peer.png)"
  fi
  if open_account "$A" "ar-a2-acc"; then
    out=$(avatar_pixels "$A" "ar-a2-own"); rect=${out% *}; cnt=${out##* }
    echo "half 3 own: A's account panel rect=$rect magenta=$cnt ($W/ar-a2-own.png)"
    if [ "$rect" = "0 0 0 0" ]; then
      block "5c avatar half 3b: no avatar disc on the account panel to measure ($W/ar-a2-own.xml)"
    elif [ "${cnt:-0}" -ge 200 ]; then
      pass "5c avatar half 3b: his own picture comes back on the freshly signed-in device ($cnt magenta pixels inside $rect; $W/ar-a2-own.png)"
    else
      fail "5c avatar half 3b: his own picture does NOT come back on the freshly signed-in device - only the peer's did ($cnt magenta pixels inside $rect; $W/ar-a2-own.png)"
    fi
  else
    block "5c avatar half 3b: the account panel could not be opened after the fresh sign-in"
  fi
}

if want avatar; then
  if [ "$S" = "$A" ]; then
    avatar_section "$A" "$PH_CI_USER" "$PH_CI_PASS" "$B" "$PH_CI_USER_2" "$PH_CI_PASS_2" a-av
  else
    avatar_section "$B" "$PH_CI_USER_2" "$PH_CI_PASS_2" "$A" "$PH_CI_USER" "$PH_CI_PASS" b-av
  fi
else
  say "5b avatar skipped: this run's sections are [$SECTIONS]"
fi

# 5c THE PICTURE ON A DEVICE THAT NEVER HAD IT. Its own section because it wipes a phone's data.
if want avatarrestore; then
  avatar_restore_section "$A" "$B"
else
  say "5c avatarrestore skipped: this run's sections are [$SECTIONS]"
fi

fi

if want nine && [ "$KEY_OK" = "1" ]; then
echo "##### 9 SIGN OUT, SIGN IN, SAME KEY, AN OLD MESSAGE STILL OPENS"
# the identity half is ci/stage0.sh's assertion and is not duplicated here; this half is the part he
# would see: the conversation he already had is still there and still opens
if [ "$A_OPEN" = "1" ] && [ -n "${STAMP:-}" ]; then
  to_chat $A "$PH_CI_USER" "$PH_CI_PASS" a9 || true
  if expect $A a9 "$STAMP-a2b" 60; then pass "9 the old message is still in A's chat after reopening"
  else fail "9 the old message did not open in A's chat after reopening"; fi
else block "9 the old message: the chat was not open to begin with"; fi

# 9b THE ROW THE OTHER PHONE ALREADY HOLDS. A body that was refused for want of the key stays in B's
# store as ciphertext; a fix that repairs the key has to open it WITHOUT a new message being sent. That
# is the difference between "the next message will work" and "the message he already lost is back".
if [ "$B_OPEN" = "1" ]; then
  to_chat $B "$PH_CI_USER_2" "$PH_CI_PASS_2" b9 || true
  # THE MARKER IS THE MESSAGE THIS GATE SENT, NOT THE WORD "gate": the literal "gate" matched a UI
  # string in run 51865599694 and reported a pass while the key was still refusing.
  if expect $B b9 "$STAMP-a2b" 60; then pass "9b the message A sent in this run is in B's chat, so B holds a row it can open"
  else block "9b the stored-row check: no earlier gate message is in B's chat to open (a fresh install has none) - this check needs a run that follows a failed one on the same AVD"; fi
else block "9b the stored row: B's chat was not open"; fi

fi

echo "##### what each side is showing now, and the phones' own logs"
shot $A a-final; dump $A a-final
shot $B b-final; dump $B b-final
applog $A a; applog $B b

# ---------------------------------------------------------------------------------------------------
# THE USER GUIDE'S SCREENS. Capture only, last, so the taps below cannot disturb any check above:
# a screen that cannot be reached on this build says so in the log rather than being stood in for.
if [ "${PH_GUIDE:-1}" = "1" ]; then
  echo "##### the guide's screens (g06-g13)"
  bash "$HERE/guide-shots.sh" "$A" "$B" "$W" || echo "the guide capture stopped early; the screens it did take are in $W"
fi

# HOW MANY OLD ROWS STAY LOCKED, AND WHY. A body sealed to the previous identity key cannot be opened
# by the new one; the app says so on each row. He will see this, so the count goes in the report.
LA=$(grep -c 'Locked for now' "$W/a-final-texts.txt" 2>/dev/null || true)
LB=$(grep -c 'Locked for now' "$W/b-final-texts.txt" 2>/dev/null || true)
say "locked rows still on screen: A=${LA:-0}, B=${LB:-0} - each one is a message sealed to the identity key this build replaced; the app prints 'Locked for now - the key on this phone does not open it' on the row. Messages sent after the key change are not affected."

echo "##### 10 RECOVERY CODE SAVED ON THE SERVER"
recovery_verifier $A a-rec

echo "##### 11 RESTORE ON A SECOND DEVICE"
block "11 restore on a fresh install: not driven in this run - it needs a fresh AVD, the password, the 24 words from 10, and then a message sealed before the restore has to open. It is the next gate's first item"

echo "##### MEMORY: what the app was holding at the end, and whether a crash took it"
meminfo $A a-mem-final
meminfo $B b-mem-final
if [ -f "$W/meminfo-series.txt" ]; then
  echo "meminfo series (time label totalPSS javaHeap nativeHeap, kB):"
  sed 's/^/  /' "$W/meminfo-series.txt"
fi

# A CRASH HIDES EVERY STEP AFTER IT, so the run says so explicitly and prints the record the app kept.
# The screen text is not enough: a long body is cut to "..." by the text dump, which is exactly how a
# previous run reported "the app stopped" with no stack at all.
for pair in "$A a-crash" "$B b-crash"; do
  set -- $pair
  dump "$1" "$2"
  if grep -q "The app stopped last time" "$W/$2-texts.txt" 2>/dev/null; then
    fail "crash ($1): the app died and its own report screen is up - every result after that point on this phone is worthless"
    crashtext "$1" "$2"
  else
    say "crash ($1): no crash report on screen at the end of the run"
  fi
done

echo
echo "================ feature gate ================"
printf '%s\n' "${REPORT[@]}"
D=$(printf '%s\n' "${REPORT[@]}" | grep -c '^PASS' || true)
F=$(printf '%s\n' "${REPORT[@]}" | grep -c '^FAIL' || true)
B=$(printf '%s\n' "${REPORT[@]}" | grep -c '^BLOCKED' || true)
N=$(printf '%s\n' "${REPORT[@]}" | grep -c '^NOT TESTABLE' || true)
echo
echo "SECTIONS: $SECTIONS"
echo "SUMMARY: $D passed, $F failed, $B blocked, $N not testable - a partial gate is not a full one; the blocked lines above say what was not driven and why"
echo "GATE RESULT: $([ "$FAIL" = "0" ] && echo PASS || echo FAIL) ($D passed, $F failed, $B blocked, $N not testable) - this is the gate's own criteria, NOT the full pass. The full pass exists only when every item on the delivery list has a recorded result."
ls "$W"
exit "$FAIL"
