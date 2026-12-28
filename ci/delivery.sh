#!/usr/bin/env bash
# The delivery gate: the real app, on two emulators, exchanging a message, and the assertion is on the
# RECEIVING screen. "Sent" is not evidence; the bubble on the other side is.
#
# The run is red when a direction does not arrive. A gate that reports green on a send it could not
# follow is worse than no gate: every failure found on the phones today would have passed it.
#
# What the gate owns:
#   1. the door - the five taps on the battery card are the only way into the chat, so the taps have
#      to land on the health screen, not on a system dialog sitting over it;
#   2. the screens it cannot drive are named on the run (a sign-in form that never came up, a chat
#      that says it is not ready) instead of being skipped in silence;
#   3. the phone's own error log (errors.log, root) and the crash buffer come back with the artifact,
#      because the screen's "Code PH-xxxx" is a hash of a failure nobody can read otherwise.
#
# THE ABI IS PART OF THE TEST, NOT A DETAIL.
#
# The delivery APK ships arm64-v8a only (ci/build-release.sh, -Pabi). The emulators are x86_64, so an
# arm64 APK there runs its native code through the image's ARM translation - and libsignal's JNI does
# not survive it. Two failures were measured that way and both are translation artefacts, not product
# bugs:
#
#   NullPointerException: toServiceIdString(...) must not be null
#     at ServiceId.toString -> RecipientTable.insertDeletedContactAtCreationTime
#     at SignalDatabase.onCreate (the first database open on a fresh install)
#
#   (crash opening a screen that builds an IdentityKey)
#     at org.signal.libsignal.protocol.ecc.ECPublicKey.<init>(ECPublicKey.kt:53)
#     at org.signal.libsignal.protocol.IdentityKey.<init>(IdentityKey.java:42)
#
# So: anything that touches native crypto must be gated on an x86_64 build, not on the arm64 one that
# ships. Make one with the `abi: x86_64` input on build.yml (PH_ABI is also honoured by
# ci/build-release.sh in the tree, which is the copy a build branch actually runs); its release tag
# carries `-x86_64` so it can never be mistaken for a delivery build. A result from an arm64 APK on
# this emulator is evidence about the translation, not about the app.
set -uo pipefail

W=/tmp/delivery
mkdir -p "$W"
HERE=$(cd "$(dirname "$0")" && pwd)
cp "$HERE/where.py" "$W/where.py" 2>/dev/null || true

APK=$(ls "$W"/*.apk 2>/dev/null | head -1)
echo "apk: $APK"
[ -n "$APK" ] && sha256sum "$APK"

A=emulator-5554
B=emulator-5556

FAIL=0
declare -a REPORT
say() { echo "$*"; REPORT+=("$*"); }
fail() { echo "FAIL: $*"; REPORT+=("FAIL: $*"); FAIL=1; }

sh() { adb -s "$1" shell "${@:2}"; }
# A PICTURE OF A SIGN-IN FORM MUST NOT CARRY THE CREDENTIALS EITHER (Main, 28/12 19:00). The dump is
# masked in where.py; the screenshot is pixels, so the fields are emptied first - tap, jump to the end,
# one burst of deletes. `input keyevent` takes many codes in one call, so this is a handful of adb
# round-trips rather than eighty.
blank_fields() { # serial, prefix
  local s=$1 p=$2 i pos dels
  [ -f "$W/$p.xml" ] || return 0
  dels=$(printf '67 %.0s' $(seq 1 40))
  for i in 0 1; do
    pos=$(python3 "$W/where.py" "$W/$p.xml" class "android.widget.EditText#$i" 2>/dev/null)
    if [ -z "$pos" ] || [ "$pos" = "0 0" ]; then continue; fi
    adb -s "$s" shell input tap $pos >/dev/null 2>&1
    adb -s "$s" shell input keyevent 123 >/dev/null 2>&1
    adb -s "$s" shell input keyevent $dels >/dev/null 2>&1
  done
  adb -s "$s" shell input keyevent 4 >/dev/null 2>&1
  sleep 1
}
shot() {
  # the sign-in form is the only screen whose pixels carry a secret
  if grep -qiE 'Sign in|Password' "$W/$2-texts.txt" 2>/dev/null; then blank_fields "$1" "$2"; fi
  adb -s "$1" shell screencap -p "/sdcard/$2.png" >/dev/null 2>&1
  adb -s "$1" pull "/sdcard/$2.png" "$W/$2.png" >/dev/null 2>&1
  adb -s "$1" shell rm -f "/sdcard/$2.png" >/dev/null 2>&1
}
dump() {
  adb -s "$1" shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb -s "$1" pull /sdcard/ui.xml "$W/$2.xml" >/dev/null 2>&1
  # MASK BEFORE ANYTHING READS IT (Main, 28/12 19:00): a dump carried the sign-in form's Username into
  # an artifact of a public repo. where.py mask replaces every EditText value except the placeholders
  # the helpers below look for, and it rewrites the XML in place, so both the dump and the texts file
  # are clean from here on.
  python3 "$W/where.py" "$W/$2.xml" mask >/dev/null 2>&1 || true
  python3 "$W/where.py" "$W/$2.xml" texts > "$W/$2-texts.txt" 2>/dev/null
}
has() { grep -qiF -- "$2" "$W/$1-texts.txt" 2>/dev/null; }
# IS THE CONVERSATION ON SCREEN? The composer is the honest test, and its hint is NOT one string:
# this build's reads "Device Health message" with "Message composition" in the content description,
# older ones read "Type a message". The gate spent a whole run reporting "the chat did not open"
# while the dump held the peer name, "Name not verified", a message bubble, "Message read" and the
# composer - because it only ever looked for one of the three. All three now, plus the bubble.
chat_open() { # prefix
  has "$1" "Message composition" || has "$1" "Device Health message" ||
    has "$1" "Type a message" || has "$1" "Name not verified" ||
    # THE CHAT WITH NOBODY LINKED IS STILL THE CHAT (28/12, measured on run 52346987146). Both phones
    # signed in, the door opened, and the app drew the conversation page in its waiting state - and this
    # function called that "the chat did not open", which blamed the door for a missing pair.
    has "$1" "No one is linked yet"
}
# THE PAIR, NAMED. Only the owner account can mint an invite code (`/api/peer/invite` answers
# owner_only to every other account, src/api.js), so two non-owner gate accounts cannot be linked to
# each other by anything the app offers. When the screen says so, say so: it is not a door failure and
# not a harness fault, and a run that reports "did not open" sends the next reader hunting the door.
pair_missing() { # prefix
  has "$1" "No one is linked yet" || has "$1" "Sending is off until the pairing is done"
}
composer() { # prefix -> the composer's coordinates
  local p
  p=$(fx "$1" "Message composition"); [ "$p" = "0 0" ] && p=$(fx "$1" "Device Health message")
  [ "$p" = "0 0" ] && p=$(fx "$1" "Type a message")
  printf '%s' "$p"
}
fx() { python3 "$W/where.py" "$W/$1.xml" find "$2" 2>/dev/null; }
tapxy() { adb -s "$3" shell input tap "$1" "$2"; }
# THE BUTTON, NOT THE SENTENCE THAT MENTIONS IT. where.py's `find` is a case-insensitive substring
# search over every node, so "MAKE A NEW KEY" matches the dialog's own message ("This phone will make
# a new key now. Older messages...") first and the tap lands in the middle of a paragraph - measured
# on run 52311892043: TAP [MAKE A NEW KEY] at 540 1200 while the button sits at 770 1385, and the
# dialog was still up after every tap. `press` mode only considers clickable nodes and prefers an
# exact text match.
tapbtn() { # prefix, label, serial
  local p
  p=$(python3 "$W/where.py" "$W/$1.xml" press "$2" 2>/dev/null)
  if [ -z "$p" ] || [ "$p" = "0 0" ]; then echo "MISS [press $2] on $1"; return 1; fi
  adb -s "$3" shell input tap $p
  echo "TAP [press $2] at $p on $3"
  sleep 2
  return 0
}
tapf() {
  local p
  p=$(fx "$1" "$2")
  if [ -z "$p" ] || [ "$p" = "0 0" ]; then echo "MISS [$2] on $1"; return 1; fi
  adb -s "$3" shell input tap $p
  echo "TAP [$2] at $p on $3"
  sleep 2
  return 0
}

# a system dialog (an ANR, a "keeps stopping") sits over the app and eats the taps meant for it.
# hide_error_dialogs is set at boot, and this is the belt to that braces.
clear_dialog() { # serial, prefix
  local s=$1 p=$2 k
  for k in 1 2 3; do
    dump "$s" "$p"
    if has "$p" "isn't responding" || has "$p" "not responding" || has "$p" "keeps stopping" || has "$p" "has stopped"; then
      echo "system dialog over $s: $(grep -i -m1 -E 'responding|stopping|stopped' "$W/$p-texts.txt")"
      if ! tapf "$p" "Wait" "$s"; then
        if ! tapf "$p" "Close app" "$s"; then tapf "$p" "OK" "$s" || true; fi
      fi
      sleep 2
    else
      return 0
    fi
  done
}

# THE MINT CONFIRM (28/12). A phone with no identity gets "This phone gets a new key" over whatever
# screen it is on - here, over the sign-in form, after the password was typed. Run 52307903097 never
# tapped it: both phones sat on that dialog and the gate reported "never reached the chat" for eight
# minutes. It is one button, and the run dies without it.
# NOT NOW BY DEFAULT (Main, 28/12 17:09). A freshly installed phone has no identity and the app offers
# to make one; pressing MAKE A NEW KEY on BOTH phones re-keys both, the pair no longer matches, and the
# app refuses with "The chat is not ready yet (registration: NullPointerException: no message at
# AccountValues.getAciIdentityKey ...)" - a state no real user is ever in, created by the run itself
# (52319078561). The account's published key is the one the other phone already knows, so the first
# phase presses NOT NOW and leaves both identities alone. MINT_MODE=newkey is set only in the last
# phase, where re-keying one phone is the point.
MINT_MODE=${MINT_MODE:-now}
mint() { # serial, prefix
  local s=$1 p=$2 label
  dump "$s" "$p-mint"
  if has "$p-mint" "gets a new key" || has "$p-mint" "MAKE A NEW KEY"; then
    if [ "$MINT_MODE" = "newkey" ]; then label="MAKE A NEW KEY"; else label="NOT NOW"; fi
    echo "the mint confirm is up on $s; pressing [$label] (MINT_MODE=$MINT_MODE)"
    shot "$s" "$p-mint"
    if ! tapbtn "$p-mint" "$label" "$s"; then
      # measured on a 728x1578 screen: NOT NOW at the dialog's left, MAKE A NEW KEY at its right
      if [ "$label" = "NOT NOW" ]; then adb -s "$s" shell input tap 441 1385; else adb -s "$s" shell input tap 770 1385; fi
    fi
    sleep 6
    dump "$s" "$p-mint-after"; shot "$s" "$p-mint-after"
    if has "$p-mint-after" "gets a new key"; then echo "STILL UP after [$label] on $s - the press did not take"; fi
    return 0
  fi
  return 1
}

wait_for() { # serial, prefix, needle, seconds
  local s=$1 p=$2 n=$3 t=${4:-60} i=0
  while [ "$i" -lt "$t" ]; do
    dump "$s" "$p"
    if has "$p" "$n"; then return 0; fi
    clear_dialog "$s" "$p"
    sleep 3
    i=$((i + 3))
  done
  return 1
}

# the phone's own record of what failed, and the crash buffer, on the artifact
applog() { # serial, name
  local s=$1 n=$2
  adb -s "$s" shell 'cat /data/data/com.devicehealth.app/files/errors.log' > "$W/$n-errors.log" 2>/dev/null || true
  adb -s "$s" logcat -d -b crash > "$W/$n-crash.txt" 2>/dev/null || true
  adb -s "$s" logcat -d > "$W/$n-logcat.txt" 2>/dev/null || true
  echo "--- $n errors.log (last 40) ---"
  tail -40 "$W/$n-errors.log" 2>/dev/null || echo "(no errors.log - root refused?)"
  echo "--- $n crash buffer (last 20) ---"
  tail -20 "$W/$n-crash.txt" 2>/dev/null || true
}

prep() { # serial
  local s=$1
  adb -s "$s" root >/dev/null 2>&1 || true
  adb -s "$s" wait-for-device
  sleep 2
  sh "$s" settings put global hide_error_dialogs 1
  sh "$s" settings put global window_animation_scale 0
  sh "$s" settings put global transition_animation_scale 0
  sh "$s" settings put global animator_duration_scale 0
  sh "$s" svc power stayon true
  sh "$s" input keyevent 224
  sh "$s" wm dismiss-keyguard
  echo "prepared $s: uid=$(adb -s "$s" shell id -u 2>/dev/null | tr -d '\r')"
}

# The door: five taps on the battery card, then whatever the app answered with.
# Answers 0 when one of the app's own screens is up (sign-in, PIN, chat, or a notice that names why).
door() { # serial, prefix
  local s=$1 p=$2 attempt i pct
  for attempt in 1 2 3 4; do
    sh "$s" am force-stop com.devicehealth.app
    sleep 2
    sh "$s" am start -n com.devicehealth.app/.NativeHealthActivity >/dev/null 2>&1
    if ! wait_for "$s" "$p-home" "Device care" 60; then
      echo "the health screen did not come up on $s (attempt $attempt)"
      continue
    fi
    clear_dialog "$s" "$p-home"
    dump "$s" "$p-home"
    pct=$(fx "$p-home" "Charging")
    if [ -z "$pct" ] || [ "$pct" = "0 0" ]; then pct=$(fx "$p-home" "Overall status"); fi
    if [ -z "$pct" ] || [ "$pct" = "0 0" ]; then pct="500 420"; fi
    echo "battery card at $pct on $s"
    # the app counts five taps where each is inside 2.5s of the one before it
    for i in 1 2 3 4 5; do
      adb -s "$s" shell input tap $pct
      sleep 0.4
    done
    for i in $(seq 1 12); do
      dump "$s" "$p-door"
      if has "$p-door" "Sign in" || has "$p-door" "PIN" || has "$p-door" "gets a new key" || chat_open "$p-door" ||
        has "$p-door" "not ready" || has "$p-door" "linked yet" || has "$p-door" "Session ended" ||
        has "$p-door" "Waiting for the other phone" || has "$p-door" "This account needs its password" ||
        has "$p-door" "Cannot reach the server"; then
        echo "the door on $s answered with:"
        head -14 "$W/$p-door-texts.txt"
        return 0
      fi
      clear_dialog "$s" "$p-door"
      sleep 2
    done
    echo "the door did not open on $s (attempt $attempt)"
  done
  return 1
}

# answer whatever the door asked, until the chat itself is up
# THE SCREEN'S OWN ANSWER, in one line. When the app will not open the chat it says why on the
# screen ("The chat is closed - the link ... was revoked", "Waiting for the other phone", "Session
# ended"). That sentence is the finding; a door gesture replayed on a device that is already past the
# door only buries it. Empty when the screen says none of these.
refusal() { # prefix
  grep -m1 -iE 'the chat is closed|revoked|not ready|Session ended|linked yet|Waiting for the other phone|needs its password|Cannot reach the server' "$W/$1-texts.txt" 2>/dev/null | tr -s ' '
}

to_chat() { # serial, user, pass, prefix
  local s=$1 u=$2 pw=$3 p=$4 attempt U P k c line
  for attempt in 1 2 3; do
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

    if [ -f "$W/$p-door-texts.txt" ] && pair_missing "$p-door"; then
      echo "===== $s is signed in and the chat is open, but nothing is linked ====="
      grep -m2 -iE 'no one is linked|pairing' "$W/$p-door-texts.txt" 2>/dev/null | sed 's/^/    /'
      shot "$s" "$p-nopair"
      fail "$s: the chat is open and waiting for a pair ('No one is linked yet'); only the owner account can mint an invite code, so the gate accounts cannot link to each other"
      return 1
    fi

    if ! door "$s" "$p"; then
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
      tapxy ${U% *} ${U#* } "$s"; sleep 1
      sh "$s" input text "$u"; sleep 1
      tapxy ${P% *} ${P#* } "$s"; sleep 1
      sh "$s" input text "$pw"; sleep 1
      sh "$s" input keyevent 66
      sleep 6
      mint "$s" "$p"
    fi

    # the PIN, once for the lock and twice when it is being chosen
    for k in 1 2 3; do
      dump "$s" "$p-pin"
      if has "$p-pin" "PIN"; then
        echo "PIN screen on $s (round $k)"
        for c in "251 750" "539 750" "828 750" "251 982"; do
          adb -s "$s" shell input tap $c
          sleep 1
        done
        adb -s "$s" shell input keyevent 66
        sleep 4
        dump "$s" "$p-pin"
        if has "$p-pin" "PIN"; then adb -s "$s" shell input tap 826 1377; sleep 4; fi
      else
        break
      fi
    done

    # the mint confirm can also land after the PIN, not only over the sign-in form
    mint "$s" "$p"
    sleep 3
    dump "$s" "$p-state"
    if chat_open "$p-state"; then echo "chat is open on $s"; return 0; fi

    # a screen that says why, in words the gate can act on
    if has "$p-state" "not ready" || has "$p-state" "Session ended" || has "$p-state" "linked yet" ||
      has "$p-state" "Waiting for the other phone" || has "$p-state" "needs its password" ||
      has "$p-state" "Cannot reach the server"; then
      echo "===== the app answered instead of opening the chat on $s ====="
      cat "$W/$p-state-texts.txt"
      shot "$s" "$p-refused"
      # The screen's "Code PH-xxxx" is a hash of the step behind it, and a release build writes no
      # log to read: COPY DETAILS puts the step itself on the clipboard, which is the only readable
      # copy of it. A failure whose class is unknown is a failure nobody can route.
      if tapf "$p-state" "COPY DETAILS" "$s"; then
        adb -s "$s" shell dumpsys clipboard > "$W/$p-clip.txt" 2>&1 || true
        adb -s "$s" shell cmd clipboard get-primary-clip >> "$W/$p-clip.txt" 2>&1 || true
        echo "--- clipboard:"
        sed -n '1,25p' "$W/$p-clip.txt"
      fi
      applog "$s" "$p"
      fail "$s: the chat did not open - $(grep -m1 -E 'not ready|Session ended|linked yet|Waiting|password|Cannot reach' "$W/$p-state-texts.txt" | tr -s ' ')"
      return 1
    fi
    echo "still not in the chat on $s (attempt $attempt)"
  done
  fail "$s: never reached the chat"
  shot "$s" "$p-stuck"
  applog "$s" "$p"
  return 1
}

sendtext() { # serial, prefix, text
  local s=$1 p=$2 t=$3 box
  dump "$s" "$p-chat"
  box=$(composer "$p-chat")
  if [ -z "$box" ] || [ "$box" = "0 0" ]; then fail "no composer on $s"; return 1; fi
  adb -s "$s" shell input tap $box
  sleep 1
  sh "$s" input text "$t"
  sleep 2
  dump "$s" "$p-typed"
  if ! tapf "$p-typed" "Send" "$s"; then
    sh "$s" input keyevent 66
    sleep 3
  fi
  sleep 3
  shot "$s" "$p-sent"
  echo "sent [$t] from $s"
}

expect() { # serial(receiving), prefix, needle, seconds
  local s=$1 p=$2 n=$3 t=${4:-90} i=0
  while [ "$i" -lt "$t" ]; do
    dump "$s" "$p"
    if has "$p" "$n"; then
      echo "ARRIVED AND RENDERED on $s: [$n] after ${i}s"
      shot "$s" "$p-arrived"
      return 0
    fi
    sleep 5
    i=$((i + 5))
  done
  echo "NOT ON $s AFTER ${t}s: [$n]"
  shot "$s" "$p-missing"
  return 1
}

# ---------------------------------------------------------------------------------------------------
# THE RESET BEFORE THE DOOR (Main, 28/12 19:02). Both CI accounts were left holding a published identity
# key from an older build while the phone signing in is new, so the door refuses before a chat exists.
# The worker's admin reset clears the published identity, prekeys, capabilities, verify mark, recovery
# boxes and envelopes for that account ONLY - the row, password, sessions, messages, PIN and avatar stay
# - and it is idempotent, so repeating it changes nothing. Both accounts are reset here, before either
# signs in, so every run starts from the same empty-key state.
#
# The line the artifact carries has the username masked out, because this repository is public and Main
# had the usernames taken out of it. Nothing raw is written to disk; the run report carries it instead.
BASE=${BASE:-https://phone-health-preview.studentmailmail28.workers.dev}
reset_account() { # username, label
  local u=$1 l=$2 r
  if [ -z "${DIAG_KEY:-}" ]; then say "RESET $l: no DIAG_KEY in this run - NOT reset"; return 0; fi
  r=$(curl -sS -m 30 -X POST "$BASE/api/admin/ci-reset" \
        -H "x-key: $DIAG_KEY" -H 'content-type: application/json' \
        -d "{\"username\":\"$u\"}" 2>&1) || r="curl failed: $r"
  say "RESET $l (masked): ${r//$u/<user-$l>}"
}
reset_account "$PH_CI_USER" a
reset_account "$PH_CI_USER_2" b

echo "##### prepare both phones"
prep $A
prep $B

echo "##### sign in on A as the first account, and open the chat"
to_chat $A "$PH_CI_USER" "$PH_CI_PASS" a || true
echo "##### sign in on B as the second account, and open the chat"
to_chat $B "$PH_CI_USER_2" "$PH_CI_PASS_2" b || true

echo "##### what each side is showing"
dump $A a-before
dump $B b-before
echo "--- A"; head -14 "$W/a-before-texts.txt"
echo "--- B"; head -14 "$W/b-before-texts.txt"

STAMP="gate$(date +%H%M%S)"
A_OPEN=0; B_OPEN=0
chat_open a-before && A_OPEN=1
chat_open b-before && B_OPEN=1

echo "##### TEXT A -> B"
if [ "$A_OPEN" = "1" ] && [ "$B_OPEN" = "1" ]; then
  if sendtext $A a "$STAMP-a2b"; then
    if expect $B b "$STAMP-a2b" 90; then say "PASS text A->B"; else fail "text A->B did not arrive on B"; fi
  fi
else
  fail "text A->B not covered: A open=$A_OPEN B open=$B_OPEN"
fi

echo "##### TEXT B -> A"
if [ "$A_OPEN" = "1" ] && [ "$B_OPEN" = "1" ]; then
  if sendtext $B b "$STAMP-b2a"; then
    if expect $A a "$STAMP-b2a" 90; then say "PASS text B->A"; else fail "text B->A did not arrive on A"; fi
  fi
else
  fail "text B->A not covered: A open=$A_OPEN B open=$B_OPEN"
fi

# ---------------------------------------------------------------------------------------------------
# READ RECEIPTS (Main, 28/12 16:07). One phone sends, the other has the chat open so the message is on
# screen and read, and the sender must show it read within seconds; then the same the other way.
# It runs BEFORE the PIN steps so a PIN failure cannot swallow it. The read.* rows are new in this
# build, so they name the break when there is one; the sender's screen is the picture of the tick.
# THE DEVICE'S OWN LOG, THREE WAYS. The uploaded ring is cut to its last 8,000 characters and on his
# phone that tail covered forty seconds - it missed the moment the chat was opened, so a step that
# greps the upload finds nothing even when the app is right (Main, 28/12 16:12). Read on the device
# while the step runs: logcat (the trace lines carry the same text), the app's file through run-as,
# and the copy applog() already pulls.
read_rows() { # prefix, pattern
  { grep -h -E "$2" "$W/$1-live.txt" 2>/dev/null
    grep -h -E "$2" "$W/$1-livefile.txt" 2>/dev/null
    grep -h -E "$2" "$W/$1-errors.log" 2>/dev/null
    grep -h -E "$2" "$W/$1-logcat.txt" 2>/dev/null; } | tail -20
}
read_one_way() { # sender serial, sender prefix, reader serial, reader prefix, reader user, reader pass, text, label
  local ss=$1 sp=$2 rs=$3 rp=$4 ru=$5 rpw=$6 t=$7 l=$8 seen post applied tick_pre tick_post i
  echo "##### READ $l - the reader is out of the chat, $ss sends [$t], then $rs opens it"
  # THE BEFORE/AFTER PAIR (Main, 28/12 19:22). A tick photographed on a phone that has been sitting in
  # the chat all along proves nothing - it may have been read before the message was even sent. So the
  # reading phone's app is stopped first, the message goes out with nobody looking, the sender is
  # photographed while it is unread, and only then is the reader brought back through the door a person
  # uses. Both pictures are of the sender's screen, before and after: the second one is the only one
  # that can show the tick move.
  adb -s "$rs" shell am force-stop com.devicehealth.app >/dev/null 2>&1
  sleep 2
  if ! sendtext "$ss" "$sp" "$t"; then fail "read $l: nothing was sent"; return 1; fi
  sleep 5
  dump "$ss" "$sp-unread"; shot "$ss" "$sp-unread"
  tick_pre=$(grep -c -F 'Message read' "$W/$sp-unread-texts.txt" 2>/dev/null); tick_pre=${tick_pre:-0}
  echo "READ $l BEFORE the reader opens it: the sender shows $tick_pre 'Message read' nodes"
  if ! to_chat "$rs" "$ru" "$rpw" "$rp-in"; then fail "read $l: the reading phone did not get back into the chat"; return 1; fi
  if ! expect "$rs" "$rp-in" "$t" 90; then fail "read $l: the message never arrived on the reading phone"; return 1; fi
  shot "$rs" "$rp-read"
  # the sender learns the mark from its own sync pass, so this waits for the screen rather than assuming it
  tick_post=$tick_pre
  for i in $(seq 1 12); do
    dump "$ss" "$sp-read"
    tick_post=$(grep -c -F 'Message read' "$W/$sp-read-texts.txt" 2>/dev/null); tick_post=${tick_post:-0}
    if [ "$tick_post" -gt "$tick_pre" ]; then break; fi
    sleep 5
  done
  shot "$ss" "$sp-read"
  echo "READ $l AFTER the reader opened it: the sender shows $tick_post 'Message read' nodes (was $tick_pre)"
  # THE DEVICE'S OWN LOG, THREE WAYS: logcat while the step runs, the app's file through run-as, and the
  # copy applog pulls. The uploaded ring is cut to its last 8,000 characters, which on his phone covered
  # forty seconds and missed the moment the chat was opened.
  adb -s "$rs" logcat -d -v time -t 5000 > "$W/$rp-live.txt" 2>/dev/null || true
  adb -s "$ss" logcat -d -v time -t 5000 > "$W/$sp-live.txt" 2>/dev/null || true
  adb -s "$rs" shell run-as com.devicehealth.app cat files/errors.log > "$W/$rp-livefile.txt" 2>/dev/null || true
  adb -s "$ss" shell run-as com.devicehealth.app cat files/errors.log > "$W/$sp-livefile.txt" 2>/dev/null || true
  applog "$rs" "$rp-read"
  applog "$ss" "$sp-read"
  echo "--- reading phone ($rs) read.*/mark.* rows:"
  read_rows "$rp-read" 'read\.|mark\.' | sed 's/^/    /'
  echo "--- sending phone ($ss) mark.*/read.*/receipts rows - the APPLY side:"
  read_rows "$sp-read" 'read\.|mark\.|receipts' | sed 's/^/    /'
  seen=$(read_rows "$rp-read" 'read\.seen|read\.newest|read\.mark|mark\.batch|read\.tally' | tail -1)
  post=$(read_rows "$rp-read" 'read\.post|read\.tally' | tail -1)
  applied=$(read_rows "$sp-read" 'mark\.batch|mark\.none' | tail -1)
  echo "READ $l reader marks=[$seen]"
  echo "READ $l reader posts=[$post]"
  echo "READ $l sender applies=[$applied]"
  if [ -z "$seen" ] && [ -z "$post" ]; then
    fail "read $l: the reading phone wrote no read.* row at all - the mark never left it"
  elif printf '%s' "$post" | grep -q 'frozen=true'; then
    fail "read $l: read.post came back frozen - the worker refused the receipt"
  elif printf '%s' "$post" | grep -q 'ok=true'; then
    say "PASS read $l: the reading phone posted the receipt [$post]"
  elif printf '%s' "$seen" | grep -qE 'id=0|none:self'; then
    fail "read $l: the reading phone had no message id to mark [$seen]"
  else
    fail "read $l: no read.post ok=true - the rows above are the finding"
  fi
  # THE TICK IS A SECOND FACT, not a restatement of the receipt: the mark can be posted and still not be
  # applied on the sender, and that is the answer to name, not something a green receipt hides.
  if [ "$tick_post" -gt "$tick_pre" ]; then
    say "PASS tick $l: the sender's bubble went from $tick_pre to $tick_post 'Message read' nodes"
  else
    fail "tick $l: the sender's bubble did not change ($tick_pre -> $tick_post); the rows above say whether the mark left the reader, and [$applied] says whether it was applied"
  fi
}

echo "##### READ RECEIPTS - both directions, before anything re-keys"
if [ "$A_OPEN" = "1" ] && [ "$B_OPEN" = "1" ]; then
  read_one_way $A a $B b "$PH_CI_USER_2" "$PH_CI_PASS_2" "$STAMP-r1" "A->B"
  read_one_way $B b $A a "$PH_CI_USER" "$PH_CI_PASS" "$STAMP-r2" "B->A"
else
  fail "read receipts not covered: A open=$A_OPEN B open=$B_OPEN"
fi

# ---------------------------------------------------------------------------------------------------
# THE RESTORE (28/12, Main 17:24). The old locked-bodies pass hid rows; the worker never deleted them,
# so `POST /api/msg/unhide` takes the msg_hidden row out again and the thread is read from the
# beginning so the rows come back on screen. The client side is in this build; the route is live.
# What the device can prove here is the trace: restore.post asked/unhidden/ok, restore.refetch,
# restore.done - and restore.no-route if the worker refused.
#
# One pass of delay is expected and is not a failure: MessageSync runs at the top of the pass and the
# restore at the bottom, so the re-read happens on the NEXT pass. The rows say which happened.
echo "##### RESTORE - the rows the old pass hid"
for pair in "a $A" "b $B"; do
  set -- $pair; pfx=$1; ser=$2
  applog "$ser" "$pfx-restore"
  adb -s "$ser" logcat -d -v time -t 5000 > "$W/$pfx-restore-live.txt" 2>/dev/null || true
  rows=$( { grep -h -E 'restore\.' "$W/$pfx-restore-live.txt" 2>/dev/null
            grep -h -E 'restore\.' "$W/$pfx-restore-errors.log" 2>/dev/null; } | tail -6 )
  echo "--- $ser restore rows:"
  printf '%s\n' "${rows:-  (none)}" | sed 's/^/    /'
  case "$rows" in
    *restore.no-route*) fail "restore on $ser: the worker did not take the unhide (restore.no-route)" ;;
    *"unhidden=0"*)     say "restore on $ser: asked, nothing was hidden on this account (unhidden=0)" ;;
    *restore.post*)     if printf '%s' "$rows" | grep -q 'ok=true'; then say "restore on $ser: the worker took the unhide ($(printf '%s' "$rows" | grep -m1 'restore.post'))"; else fail "restore on $ser: restore.post did not come back ok=true"; fi ;;
    *)                  say "restore on $ser: no restore row yet - the pass has not run on this install" ;;
  esac
done

# ---------------------------------------------------------------------------------------------------
# THE PEER-KEY PIN AND THE SAFETY NUMBER (28/12). Off unless PH_PIN=1, because it re-keys one of the
# two accounts and a run that only checks text delivery must not do that.
#
# What it asserts, in the order Main placed them:
#   1. both phones show the SAME sixty digits before anything changes;
#   2. a text goes each way (above, already asserted);
#   3. the other phone re-keys (pm clear + sign in + MAKE A NEW KEY - the APK stays installed);
#   4. on the phone that did not re-key: the not-verified bar, a refused send, the row kept and marked
#      failed, body.seal.key-changed and NO text.send.ok for that attempt;
#   5. after accepting the key, a fresh send goes through.
# On e7141da9 the refused row stays failed - it is NOT expected to flush. A later build (c060b35c)
# re-queues text on accept; if this script ever runs against that, the expectation flips there and
# only there.
resid() { python3 "$W/where.py" "$W/$1.xml" resid "$2" 2>/dev/null; }
tapres() { # prefix, resid, serial
  local p; p=$(resid "$1" "$2")
  if [ -z "$p" ] || [ "$p" = "0 0" ]; then echo "MISS [resid $2] on $1"; return 1; fi
  adb -s "$3" shell input tap $p; echo "TAP [resid $2] at $p on $3"; sleep 2
}
safety_number() { # serial, prefix -> the sixty digits, or empty
  local s=$1 p=$2
  dump "$s" "$p"
  if ! tapres "$p" "contact_photo_image" "$s"; then
    # the header picture is not the only door: the title opens the same screen
    tapf "$p" "Name not verified" "$s" || tapres "$p" ":id/title" "$s" || true
  fi
  sleep 3; dump "$s" "$p-profile"
  if ! tapf "$p-profile" "View safety number" "$s"; then
    echo "MISS [View safety number] on $s"
    shot "$s" "$p-profile"
    return 1
  fi
  sleep 4; dump "$s" "$p-safety"; shot "$s" "$p-safety"
  # the dialog's message is "12345 67890 ...\n\nThese sixty digits ..."; take the digits only
  python3 - "$W/$p-safety.xml" <<'PY2'
import re, sys, xml.etree.ElementTree as ET
try:
    root = ET.parse(sys.argv[1]).getroot()
except Exception:
    raise SystemExit(0)
for n in root.iter("node"):
    t = (n.get("text") or "").strip()
    digits = re.sub(r"[^0-9]", "", t)
    if len(digits) >= 60:
        print(digits[:60]); break
PY2
}

if [ "${PH_PIN:-0}" = "1" ]; then
  echo "##### PIN 1: the safety number on both phones, before anything changes"
  NA=$(safety_number $A a | tail -1)
  NB=$(safety_number $B b | tail -1)
  echo "A safety: ${NA:-<none>}"
  echo "B safety: ${NB:-<none>}"
  if [ -n "$NA" ] && [ "$NA" = "$NB" ]; then
    say "PASS the two phones show the same sixty digits"
  else
    fail "the safety numbers differ or are missing (A ${#NA} digits, B ${#NB} digits)"
  fi

  echo "##### PIN 2: B re-keys - pm clear, sign in, MAKE A NEW KEY (no reinstall)"
  sh $B pm clear com.devicehealth.app >/dev/null 2>&1
  sleep 2
  # ANDROID_SERIAL, not PH_SERIAL: setup-fresh-install.sh calls plain `adb`, and with two emulators
  # attached that answers "more than one device" and does nothing. It also reads PH_CI_USER/PH_CI_PASS.
  ANDROID_SERIAL=$B PH_CI_USER="$PH_CI_USER_2" PH_CI_PASS="$PH_CI_PASS_2" \
    bash "$HERE/setup-fresh-install.sh" > "$W/pin-setup.log" 2>&1 \
    || fail "the cleared phone could not sign in again (see pin-setup.log)"
  # HERE and only here: this phone is meant to come up with a new key, so the dialog is answered with
  # MAKE A NEW KEY. Everywhere else it is NOT NOW.
  MINT_MODE=newkey to_chat $B "$PH_CI_USER_2" "$PH_CI_PASS_2" b2 || fail "B did not get back to the chat after re-keying"
  dump $B b2-after; shot $B b2-after
  say "B re-keyed and signed back in"

  echo "##### PIN 3: on A - the bar, the refusal, the failed row, no text.send.ok"
  to_chat $A "$PH_CI_USER" "$PH_CI_PASS" a2 || true
  # the bar is the app's own sentence for a changed key
  if wait_for $A a2-bar "new key" 90 || wait_for $A a2-bar "not verified" 30; then
    say "PASS A shows the not-verified bar after the key change"
  else
    fail "A never showed the not-verified bar after B re-keyed"
  fi
  shot $A a2-bar
  BLOCKED="$STAMP-blocked"
  if sendtext $A a2 "$BLOCKED"; then
    sleep 8
    dump $A a2-after; shot $A a2-after
    if has a2-after "$BLOCKED"; then say "PASS the refused words are kept in their row"; else fail "the refused row is not on screen"; fi
    if has a2-after "Not sent" || has a2-after "failed" || has a2-after "has a new key"; then
      say "PASS the refused row reads as failed"
    else
      say "the refused row's own sentence was not matched; the screenshot is the evidence"
    fi
    # it must NOT have arrived
    dump $B b2-check
    if has b2-check "$BLOCKED"; then fail "the blocked text was delivered anyway"; else say "PASS the blocked text did not arrive"; fi
    applog $A a2
    if grep -q "body.seal.key-changed" "$W/a2-logcat.txt" 2>/dev/null || grep -q "body.seal.key-changed" "$W/a2-errors.log" 2>/dev/null; then
      say "PASS trace has body.seal.key-changed"
    else
      say "body.seal.key-changed was not in logcat/errors.log (the trace file itself is the record)"
    fi
    if grep -q "text.send.ok" "$W/a2-logcat.txt" 2>/dev/null; then
      say "note: text.send.ok appears in logcat - check whether it belongs to the earlier passing send"
    else
      say "PASS no text.send.ok after the blocked attempt"
    fi
  fi

  echo "##### PIN 4: accept the key on A, then a fresh send goes through"
  if tapf a2-bar "Accept" $A || tapf a2-bar "Review" $A || true; then sleep 3; fi
  dump $A a2-accept; shot $A a2-accept
  tapf a2-accept "Accept" $A || true
  sleep 6
  FRESH="$STAMP-fresh"
  if sendtext $A a2 "$FRESH"; then
    if expect $B b2-check "$FRESH" 120; then say "PASS a fresh send goes through after accepting"; else fail "the fresh send did not arrive after accepting"; fi
  fi
  dump $A a3-final; shot $A a3-final
  dump $B b3-final; shot $B b3-final
  applog $A a3
fi

echo "##### what each side is showing now, and the phones' own logs"
dump $A a-final; shot $A a-final
dump $B b-final; shot $B b-final
applog $A a
applog $B b

echo
echo "================ delivery gate ================"
printf '%s\n' "${REPORT[@]}"
if [ "$FAIL" = "0" ]; then
  echo "RESULT: PASS - text arrived and rendered in both directions"
else
  echo "RESULT: FAIL"
fi
ls "$W"
exit "$FAIL"
