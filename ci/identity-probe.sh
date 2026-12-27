#!/usr/bin/env bash
# THE IDENTITY PERSISTENCE EXPERIMENT, on ONE install in ONE run.
#
# The trace agent had been comparing self= across runs, which says nothing: every run gets a fresh
# AVD and a fresh install, so two runs are two identities by construction. The question is whether
# ONE install keeps its identity across a process death - the app derives its conversation key from
# its own identity key, and if that identity is re-minted on every launch then every file sealed
# before the launch is unreadable after it, which would explain the whole media lock.
#
# The experiment: launch, make the app derive its key (a send does it), read the row; kill the
# process; launch again; make it derive again; read the row again. Two fingerprints, side by side.
# Nothing here is a key: `self=` is the fingerprint of this phone's own PUBLIC identity key, and
# `key=` is the fingerprint of the derived conversation key.
set -uo pipefail
HERE=$(cd "$(dirname "$0")" && pwd)
W=/tmp/shots; mkdir -p $W
cp "$HERE/where.py" $W/where.py 2>/dev/null || true
APK=$(ls $W/*.apk | head -1); echo "apk: $APK"; sha256sum "$APK"
adb wait-for-device
for i in $(seq 1 40); do b=$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r'); echo "boot=$b ($i)"; [ "$b" = "1" ] && break; sleep 5; done
sleep 12
adb root >/dev/null 2>&1; sleep 4; adb wait-for-device; sleep 4
adb shell settings put global window_animation_scale 0.0 || true
adb shell settings put global transition_animation_scale 0.0 || true
adb install -r -g "$APK"
shot(){ adb shell screencap -p /sdcard/$1.png >/dev/null 2>&1; adb pull /sdcard/$1.png $W/$1.png >/dev/null 2>&1; adb shell rm -f /sdcard/$1.png >/dev/null 2>&1; }
dump(){ adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml $W/$1.xml >/dev/null 2>&1; python3 $W/where.py $W/$1.xml texts > $W/$1-texts.txt 2>/dev/null; }
has(){ grep -qiF -- "$2" "$W/$1-texts.txt" 2>/dev/null; }
fx(){ python3 $W/where.py "$W/$1.xml" find "$2" 2>/dev/null; }
press(){ python3 $W/where.py "$W/$1.xml" press "$2" 2>/dev/null; }
tapf(){ p=$(press "$1" "$2"); [ -z "$p" ] || [ "$p" = "0 0" ] && p=$(fx "$1" "$2"); if [ -z "$p" ] || [ "$p" = "0 0" ]; then echo "MISS [$2] on $1"; return 1; fi; adb shell input tap $p; echo "TAP [$2] at $p"; sleep 2; }
start(){ adb shell am force-stop com.devicehealth.app; adb shell am start -n com.devicehealth.app/.NativeHealthActivity >/dev/null 2>&1; sleep 10; }
ring(){ adb shell 'cat /data/data/com.devicehealth.app/files/trace.txt 2>/dev/null' > $W/trace-$1.txt 2>/dev/null || true; }
# the launcher does give up on this machine: a dialog over the app is not an app screen
settle(){ local n=$1 i=0; while [ $i -lt 3 ]; do dump "$n"; if grep -qi "responding" "$W/$n-texts.txt" 2>/dev/null; then adb shell input tap 540 1359; sleep 6; start; for j in 1 2 3 4 5; do adb shell input tap 500 400; sleep 1; done; sleep 10; i=$((i+1)); else return 0; fi; done; dump "$n"; }

signin(){ # user pass
  local u=$1 p=$2
  start
  for i in 1 2 3 4 5; do adb shell input tap 500 400; sleep 1; done
  sleep 8; dump s1
  if has s1 "Username" || has s1 "Sign in"; then
    local U P
    U=$(python3 $W/where.py $W/s1.xml class 'android.widget.EditText#0')
    P=$(python3 $W/where.py $W/s1.xml class 'android.widget.EditText#1')
    adb shell input tap $U; sleep 1; adb shell input text "$u"; sleep 1
    adb shell input tap $P; sleep 1; adb shell input text "$p"; sleep 1
    adb shell input keyevent 66; sleep 8
  fi
  dump s-mint 3
  if has s-mint "This phone gets a new key"; then
    local xy; xy=$(press s-mint "MAKE A NEW KEY"); [ -z "$xy" ] || [ "$xy" = "0 0" ] && xy=$(fx s-mint "MAKE A NEW KEY")
    [ -n "$xy" ] && [ "$xy" != "0 0" ] && { adb shell input tap $xy; echo "TAP [MAKE A NEW KEY] at $xy"; sleep 8; }
  fi
}

openchat(){
  start
  for i in 1 2 3 4 5; do adb shell input tap 500 400; sleep 1; done
  sleep 10; dump chat
  if has chat "Opening the chat"; then sleep 10; dump chat; fi
  if has chat "Review requests carefully" || has chat "Continue your chat"; then
    tapf chat "Continue" || true; sleep 4; dump conf
    if has conf "Accept"; then tapf conf "Accept" || true; sleep 4; fi
  fi
  settle chat
}

send(){ sendmsg chat "$1"; }

selfrow(){ # label
  local l=$1 line
  ring $l
  line=$(grep -h "media.key.fp" $W/trace-$l.txt 2>/dev/null | tail -1)
  echo "== $l: ${line:-no media.key.fp row}"
}


# A SEND THAT IS VERIFIED, NOT ASSUMED. `input keyevent 66` was accepted by the composer as a newline
# in one run: the text stayed in the EditText, the "message is on the screen" check found it there and
# passed, and the offline path was never exercised. So the send is done twice over - Enter, then the
# send control if the words are still in the field - and the check is that they LEFT the field.
sendmsg(){ # dump-prefix text
  local p=$1 msg=$2 ct xy
  ct=$(python3 $W/where.py $W/$p.xml class 'android.widget.EditText#0')
  [ -z "$ct" ] || [ "$ct" = "0 0" ] && ct=$(fx $p "Message composition")
  if [ -z "$ct" ] || [ "$ct" = "0 0" ]; then echo "FAIL no composer on $p"; return 1; fi
  adb shell input tap $ct; sleep 1
  adb shell input text "$(printf '%s' "$msg" | sed 's/ /%s/g')"; sleep 2
  adb shell input keyevent 66; sleep 4
  dump $p-sent
  if grep -qF -- "$msg" $W/$p-sent-texts.txt 2>/dev/null && grep -q "EditText.*$msg" $W/$p-sent-texts.txt 2>/dev/null; then
    xy=$(press $p-sent "Send"); [ -z "$xy" ] || [ "$xy" = "0 0" ] && xy=$(fx $p-sent "Send")
    if [ -n "$xy" ] && [ "$xy" != "0 0" ]; then adb shell input tap $xy; echo "TAP [Send] at $xy"; else
      xy=$(python3 $W/where.py $W/$p-sent.xml rightbutton 2>/dev/null)
      [ -n "$xy" ] && [ "$xy" != "0 0" ] && { adb shell input tap $xy; echo "TAP [composer right control] at $xy"; }
    fi
    sleep 5; dump $p-sent
  fi
  if grep -q "EditText.*$msg" $W/$p-sent-texts.txt 2>/dev/null; then
    echo "FAIL the words are still in the composer: [$msg]"
    return 1
  fi
  echo "PASS the words left the composer: [$msg]"
  return 0
}


# THE KEY-CHANGE DIALOG COVERS THE SCREEN. "The other phone has a new key ... ACCEPT THIS KEY" is the
# app doing its job: the peer's identity moved (every gate run mints one), and it asks before it
# trusts the new key. On these CI accounts the harness accepts it, then reads the screen again.
keydialog(){ # serial dump-prefix
  local s=$1 p=$2 xy
  if has $p "ACCEPT THIS KEY"; then
    xy=$(press $p "ACCEPT THIS KEY"); [ -z "$xy" ] || [ "$xy" = "0 0" ] && xy=$(fx $p "ACCEPT THIS KEY")
    if [ -n "$xy" ] && [ "$xy" != "0 0" ]; then adb -s $s shell input tap $xy; echo "TAP [ACCEPT THIS KEY] at $xy on $s"; sleep 4; dump $s $p 3; fi
  fi
}

echo "##### 1. install, sign in, first launch"
signin "$PH_CI_USER" "$PH_CI_PASS"
openchat
send "identity probe 1 $(date +%s)"
selfrow one

echo "##### 2. the process dies, the install does not"
adb shell am force-stop com.devicehealth.app; sleep 3
adb shell 'ps -A | grep devicehealth' || true

echo "##### 3. launch again, same install"
openchat
send "identity probe 2 $(date +%s)"
selfrow two

echo "##### the answer"
S1=$(grep -h "media.key.fp" $W/trace-one.txt 2>/dev/null | tail -1 | sed -n 's/.*self=\([^ ]*\).*/\1/p')
K1=$(grep -h "media.key.fp" $W/trace-one.txt 2>/dev/null | tail -1 | sed -n 's/.*key=\([^ ]*\).*/\1/p')
S2=$(grep -h "media.key.fp" $W/trace-two.txt 2>/dev/null | tail -1 | sed -n 's/.*self=\([^ ]*\).*/\1/p')
K2=$(grep -h "media.key.fp" $W/trace-two.txt 2>/dev/null | tail -1 | sed -n 's/.*key=\([^ ]*\).*/\1/p')
echo "self  before the kill: ${S1:-none}"
echo "self  after  the kill: ${S2:-none}"
echo "key   before the kill: ${K1:-none}"
echo "key   after  the kill: ${K2:-none}"
if [ -z "${S1:-}" ] || [ -z "${S2:-}" ]; then
  echo "INCONCLUSIVE the app did not write a key row on one of the two launches"
elif [ "$S1" = "$S2" ]; then
  echo "PASS the identity survived the process death: self= unchanged"
else
  echo "FAIL the identity changed across a process death on one install"
fi
[ "${K1:-}" = "${K2:-}" ] && [ -n "${K1:-}" ] && echo "PASS the conversation key survived too" || echo "NOTE the conversation key differs or is missing"

echo "##### 4. the identity file, as a fingerprint"
adb shell run-as com.devicehealth.app ls files > $W/files-list.txt 2>&1 || true
cat $W/files-list.txt
for f in identity.json ph_identity.txt identity.jwk; do
  adb shell run-as com.devicehealth.app cat files/$f > $W/file-$f 2>/dev/null || true
  [ -s $W/file-$f ] && echo "$f sha256=$(sha256sum $W/file-$f | cut -c1-16)" || true
done
