#!/usr/bin/env bash
# THE SIXTY DIGITS, BOTH PHONES, AS SOON AS THEY EXIST.
#
# He asked for the screenshot before the rest of the pin sequence finished, so this is the shortest run
# that produces it: two phones, install, sign in each, open the chat, open the peer profile, tap "View
# safety number", screenshot, and stop. It asserts one thing only - that the two phones show the same
# sixty digits - and it uploads the two screens and both dumps so the number can be read from the
# picture rather than from a claim.
set -uo pipefail
HERE=$(cd "$(dirname "$0")" && pwd)
W=/tmp/pair; mkdir -p $W
cp "$HERE/where.py" "$W/where.py" 2>/dev/null || true
APK=$(ls $W/*.apk | head -1); echo "apk: $APK"
A=emulator-5554; B=emulator-5556
sh_() { adb -s "$1" shell "${@:2}"; }
dump() { adb -s "$1" shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb -s "$1" pull /sdcard/ui.xml "$W/$2.xml" >/dev/null 2>&1; python3 "$W/where.py" "$W/$2.xml" texts > "$W/$2-texts.txt" 2>/dev/null; }
shot() { adb -s "$1" shell screencap -p "/sdcard/$2.png" >/dev/null 2>&1; adb -s "$1" pull "/sdcard/$2.png" "$W/$2.png" >/dev/null 2>&1; }
fx() { python3 "$W/where.py" "$W/$1.xml" find "$2" 2>/dev/null; }
tapf() { local p; p=$(fx "$1" "$2"); if [ -z "$p" ] || [ "$p" = "0 0" ]; then echo "MISS [$2] on $1"; return 1; fi; adb -s "$3" shell input tap $p; echo "TAP [$2] at $p on $3"; sleep 2; }
tapres() { local p; p=$(python3 "$W/where.py" "$W/$1.xml" resid "$2" 2>/dev/null); if [ -z "$p" ] || [ "$p" = "0 0" ]; then echo "MISS [resid $2] on $1"; return 1; fi; adb -s "$3" shell input tap $p; echo "TAP [resid $2] at $p on $3"; sleep 2; }
has() { grep -qiF -- "$2" "$W/$1-texts.txt" 2>/dev/null; }
digits() { python3 - "$W/$1.xml" <<'PY'
import re, sys, xml.etree.ElementTree as ET
try: root = ET.parse(sys.argv[1]).getroot()
except Exception: raise SystemExit(0)
for n in root.iter("node"):
    d = re.sub(r"[^0-9]", "", (n.get("text") or ""))
    if len(d) >= 60: print(d[:60]); break
PY
}

install_and_signin() { # serial, user, pass, prefix
  local s=$1 u=$2 p=$3 pre=$4
  adb -s "$s" install -r -g "$APK" >/dev/null 2>&1
  adb -s "$s" shell pm clear com.devicehealth.app >/dev/null 2>&1
  # THE SCRIPT'S OWN CONTRACT, AND ITS OWN DEVICE. It reads PH_CI_USER/PH_CI_PASS and calls plain `adb`,
  # which with two emulators attached answers "more than one device" and does nothing at all - measured
  # on the first run of this script: both phones stayed on the launcher, every tap missed, and the dumps
  # were identical. ANDROID_SERIAL is what adb honours.
  ANDROID_SERIAL=$s PH_CI_USER=$u PH_CI_PASS=$p bash "$HERE/setup-fresh-install.sh" > "$W/$pre-setup.log" 2>&1 \
    || echo "setup on $s exited non-zero"
  # THE SETUP LOG IN THE RUN LOG, ALWAYS. Two runs in a row ended on the app's sign-in screen and the
  # reason was in a file on a runner that had already gone; a sign-in that the worker refused (429, the
  # 8-tries-per-10-minutes limit) looked exactly like a tap that missed.
  echo "--- setup log for $s ---"; tail -20 "$W/$pre-setup.log" 2>/dev/null
  # the chat is one tap from the health page
  for j in 1 2 3 4 5; do adb -s "$s" shell input tap 500 400; sleep 1; done
  sleep 8
}

safety() { # serial, prefix
  local s=$1 p=$2
  dump "$s" "$p-0"
  tapres "$p-0" "contact_photo_image" "$s" || tapf "$p-0" "Name not verified" "$s" || true
  sleep 3; dump "$s" "$p-profile"
  if tapf "$p-profile" "View safety number" "$s"; then
    sleep 4; dump "$s" "$p-safety"; shot "$s" "$p-safety"
    echo "$p safety: $(digits "$p-safety")"
  else
    shot "$s" "$p-noentry"; echo "$p: no 'View safety number' row"
  fi
}

install_and_signin $A "$PH_CI_USER" "$PH_CI_PASS" a
install_and_signin $B "$PH_CI_USER_2" "$PH_CI_PASS_2" b
safety $A a
safety $B b
NA=$(digits a-safety); NB=$(digits b-safety)
echo "A: ${NA:-<none>} (${#NA} digits)"
echo "B: ${NB:-<none>} (${#NB} digits)"
if [ -n "$NA" ] && [ "$NA" = "$NB" ]; then echo "RESULT: PASS - the two phones show the same sixty digits"; exit 0; fi
echo "RESULT: FAIL - the numbers differ or are missing"
exit 1
