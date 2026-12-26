#!/bin/bash
# ONE PHONE, ONE ACCOUNT, ONE PNG PER STEP - the pictures the first-day guide is built from.
#
# Not a gate: nothing is asserted, nothing is retried to a pass, and a step that cannot be reached is
# reported and skipped so the run still produces the steps it did reach. Every screenshot is taken on
# a screen that has settled (a dump first, then the PNG), and each one is named by the step it is.
#
# What it needs: an account the app will accept. MODE=register creates one (needs a free slot on the
# worker - the cap is 30 and it has been full); MODE=signin uses an existing account, and then the
# display name is set to CAP_NAME first so the panel does not read like a test rig.
set -uo pipefail
S="${SERIAL_A:-emulator-5554}"
W=/tmp/capture; mkdir -p "$W"
MODE="${MODE:-signin}"
USER_="${CAP_USER:-}"; PASS_="${CAP_PASS:-}"; NAME="${CAP_NAME:-Mazen}"
say() { echo "$@"; }
sh_() { adb -s "$S" shell "$@"; }
dump() { adb -s "$S" shell uiautomator dump /sdcard/c.xml >/dev/null 2>&1; adb -s "$S" pull /sdcard/c.xml "$W/$1.xml" >/dev/null 2>&1; python3 "$W/where.py" "$W/$1.xml" texts > "$W/$1-texts.txt" 2>/dev/null; }
shot() { adb -s "$S" exec-out screencap -p > "$W/$1.png" 2>/dev/null; say "shot: $1"; }
step() { dump "$1"; shot "$1"; }
has() { grep -qiF -- "$2" "$W/$1-texts.txt" 2>/dev/null; }
fx() { python3 "$W/where.py" "$W/$1.xml" find "$2" 2>/dev/null; }
exact() { python3 "$W/where.py" "$W/$1.xml" exact "$2" 2>/dev/null; }
tapf() { local pos; pos=$(fx "$2" "$3"); if [ -z "$pos" ] || [ "$pos" = "0 0" ]; then say "MISS [$3] on $2"; return 1; fi; adb -s "$S" shell input tap $pos; say "tap [$3] at $pos"; sleep 2; }
clear_sys() { has "$1" "isn't responding" || has "$1" "keeps stopping" || return 0; local p; p=$(fx "$1" "Wait"); [ "$p" = "0 0" ] && p=$(fx "$1" "Close app"); [ "$p" != "0 0" ] && { adb -s "$S" shell input tap $p; sleep 3; }; return 0; }

say "##### the app on the phone's own home screen"
sh_ am force-stop com.devicehealth.app; sleep 2
sh_ input keyevent 3; sleep 2
step 01-home-screen
tapf 01-home-screen "Device care" || tapf 01-home-screen "عناية بالجهاز" || true
for i in $(seq 1 15); do sleep 3; dump 02-health; clear_sys 02-health; has 02-health "Device care" && break; done
step 02-health

say "##### five taps on the battery card open the door"
card=$(fx 02-health "Charging"); [ "$card" = "0 0" ] && card=$(fx 02-health "Overall status")
for i in 1 2 3 4 5; do adb -s "$S" shell input tap $card; sleep 0.4; done
for i in $(seq 1 10); do sleep 3; dump 03-door; has 03-door "Sign in" && break; done
step 03-door

if [ "$MODE" = "register" ]; then
  say "##### create the account"
  tapf 03-door "Create new account" || say "no Create new account control"
  sleep 4; dump 04-form
  ue=$(python3 "$W/where.py" "$W/04-form.xml" class 'android.widget.EditText#0')
  pe=$(python3 "$W/where.py" "$W/04-form.xml" class 'android.widget.EditText#1')
  de=$(python3 "$W/where.py" "$W/04-form.xml" class 'android.widget.EditText#2')
  adb -s "$S" shell input tap $ue; sleep 1; sh_ input text "$USER_"; sleep 1
  adb -s "$S" shell input tap $pe; sleep 1; sh_ input text "$PASS_"; sleep 1
  [ "$de" != "0 0" ] && { adb -s "$S" shell input tap $de; sleep 1; sh_ input text "$NAME"; sleep 1; }
  sh_ input keyevent 4; sleep 2
  step 04-form-filled
  tapf 04-form-filled "Create account" || true
else
  say "##### sign in with an existing account"
  ue=$(python3 "$W/where.py" "$W/03-door.xml" class 'android.widget.EditText#0')
  pe=$(python3 "$W/where.py" "$W/03-door.xml" class 'android.widget.EditText#1')
  adb -s "$S" shell input tap $ue; sleep 1; sh_ input text "$USER_"; sleep 1
  adb -s "$S" shell input tap $pe; sleep 1; sh_ input text "$PASS_"; sleep 1
  sh_ input keyevent 4; sleep 2
  step 04-signin-filled
  tapf 04-signin-filled "Sign in" || true
fi

say "##### the new-key confirm, if this phone has no key of its own"
for i in $(seq 1 12); do sleep 3; dump 05-mint; has 05-mint "This phone gets a new key" && break; has 05-mint "Device Health message" && break; done
if has 05-mint "This phone gets a new key"; then
  step 05-new-key-confirm
  pos=$(exact 05-new-key-confirm "MAKE A NEW KEY")
  [ "$pos" != "0 0" ] && { adb -s "$S" shell input tap $pos; sleep 12; }
fi
step 06-conversation

say "##### a message, sent"
box=$(fx 06-conversation "Device Health message"); [ "$box" = "0 0" ] && box=$(python3 "$W/where.py" "$W/06-conversation.xml" class 'android.widget.EditText#0')
if [ "$box" != "0 0" ] && [ -n "$box" ]; then
  adb -s "$S" shell input tap $box; sleep 1
  sh_ input text "أهلا، أنا على التطبيق"; sleep 2
  step 07-typed
  send=$(fx 07-typed "Send"); [ "$send" = "0 0" ] && send=$(python3 "$W/sendpos.py" "$W/07-typed.xml")
  [ "$send" != "0 0" ] && { adb -s "$S" shell input tap $send; sleep 4; }
  step 08-sent
else
  say "no composer on 06-conversation; the send steps are skipped"
fi

say "##### the account panel, with an ordinary name"
tapf 06-conversation "Account" || say "no Account row on the chat"
sleep 4; step 09-account
if has 09-account "Name"; then
  tapf 09-account "Name" || true
  sleep 3; dump 10-name; step 10-name
  e=$(python3 "$W/where.py" "$W/10-name.xml" class 'android.widget.EditText#0')
  if [ "$e" != "0 0" ]; then
    adb -s "$S" shell input tap $e; sleep 1
    for i in $(seq 1 24); do sh_ input keyevent 67; done
    sh_ input text "$NAME"; sleep 2
    tapf 10-name "Save" || tapf 10-name "SAVE" || true
    sleep 4
  fi
  step 11-account-renamed
fi

say "##### settings that exist on this build, and the recovery screen"
if has 11-account-renamed "My recovery code"; then
  tapf 11-account-renamed "My recovery code" || true
  sleep 4; step 12-recovery
  adb -s "$S" shell input keyevent 4; sleep 2
fi
adb -s "$S" shell input keyevent 4; sleep 2
step 13-back-to-chat

say "##### what was captured"
ls -1 "$W"/*.png 2>/dev/null | sed 's/^/  /'
say "CAPTURE DONE - $MODE on $S"
