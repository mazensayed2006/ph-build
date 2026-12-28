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
    has "$1" "Type a message" || has "$1" "Name not verified"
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

# ===================================================================================================
# READ DIAGNOSTIC - THE READ STEP ONLY (Main, 28/12 17:32). His internet is flaky and he asked us to
# reproduce it, so this run asks one question on two emulators and nothing else: does a message that
# is on the other phone's screen turn into a read receipt, and if not, which row says so.
#
# No PIN steps, no restore step, no safety numbers, no key change. If the chat does not open, the
# screen dump and the last 200 logcat lines are printed and the run stops - that is the answer.
#
# The trace comes off the device, not out of the upload: the uploaded ring keeps the last 8,000
# characters and can miss the moment the chat opened (Main, 28/12 16:12).
# ===================================================================================================
echo "##### prepare both phones"
prep $A
prep $B

echo "##### A: sign in, NOT NOW on the mint dialog, open the chat"
to_chat $A "$PH_CI_USER" "$PH_CI_PASS" a || { echo "##### A DID NOT REACH THE CHAT - the screen and the last 200 logcat lines:"; head -20 "$W/a-state-texts.txt" 2>/dev/null; tail -200 "$W/a-logcat.txt" 2>/dev/null; exit 1; }
echo "##### B: sign in, NOT NOW on the mint dialog, open the chat"
to_chat $B "$PH_CI_USER_2" "$PH_CI_PASS_2" b || { echo "##### B DID NOT REACH THE CHAT - the screen and the last 200 logcat lines:"; head -20 "$W/b-state-texts.txt" 2>/dev/null; tail -200 "$W/b-logcat.txt" 2>/dev/null; exit 1; }

STAMP="readdiag$(date +%H%M%S)"
FAIL=0

read_way() { # sender serial, sender prefix, reader serial, reader prefix, text, label
  local ss=$1 sp=$2 rs=$3 rp=$4 t=$5 l=$6
  echo "##### $l: $ss sends [$t]; $rs is in the chat so it is on screen and read"
  sendtext "$ss" "$sp" "$t" || { fail "read $l: nothing was sent"; return; }
  if ! expect "$rs" "$rp" "$t" 90; then fail "read $l: the message never arrived on the reading phone"; return; fi
  sleep 10
  shot "$rs" "$rp-read"
  adb -s "$rs" logcat -d -v time -t 6000 > "$W/$rp-live.txt" 2>/dev/null || true
  adb -s "$ss" logcat -d -v time -t 6000 > "$W/$sp-live.txt" 2>/dev/null || true
  adb -s "$rs" shell run-as com.devicehealth.app cat files/errors.log > "$W/$rp-livefile.txt" 2>/dev/null || true
  adb -s "$ss" shell run-as com.devicehealth.app cat files/errors.log > "$W/$sp-livefile.txt" 2>/dev/null || true
  applog "$rs" "$rp-read"; applog "$ss" "$sp-read"
  dump "$ss" "$sp-read"; shot "$ss" "$sp-read"
  echo "--- reading phone ($rs) rows, verbatim:"
  { grep -h -E 'read\.|mark\.|restore\.|sync\.error' "$W/$rp-live.txt" "$W/$rp-livefile.txt" "$W/$rp-read-errors.log" "$W/$rp-read-logcat.txt" 2>/dev/null; } | tail -40 | sed 's/^/    /'
  echo "--- sending phone ($ss) rows, verbatim:"
  { grep -h -E 'read\.|mark\.|restore\.|sync\.error' "$W/$sp-live.txt" "$W/$sp-livefile.txt" "$W/$sp-read-errors.log" "$W/$sp-read-logcat.txt" 2>/dev/null; } | tail -40 | sed 's/^/    /'
  local post
  post=$( { grep -h -E 'read\.post|read\.tally' "$W/$rp-live.txt" "$W/$rp-livefile.txt" "$W/$rp-read-errors.log" 2>/dev/null; } | tail -1 )
  echo "READ $l: post=[$post]"
  if [ -z "$post" ]; then
    fail "read $l: the reading phone wrote no read.post row at all"
  elif printf '%s' "$post" | grep -q 'frozen=true'; then
    fail "read $l: read.post came back frozen [$post]"
  elif printf '%s' "$post" | grep -q 'ok=true'; then
    say "PASS read $l: the reading phone posted the receipt [$post]"
  else
    fail "read $l: no read.post ok=true [$post]"
  fi
}

read_way $A a $B b "$STAMP-a2b" "A->B"
read_way $B b $A a "$STAMP-b2a" "B->A"

echo
echo "================ read diagnostic ================"
printf '%s\n' "${REPORT[@]}"
if [ "$FAIL" = "0" ]; then echo "RESULT: PASS - the receipt was posted in both directions"; else echo "RESULT: FAIL"; fi
ls "$W"
exit "$FAIL"
