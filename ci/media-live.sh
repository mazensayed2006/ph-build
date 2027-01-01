#!/usr/bin/env bash
# OURS: the media overview, on a picture that came through the worker like any message.
#
# Main, 1/1 14:31: (a) reading the database secret off the phone and opening the store with SQLCipher
# is refused - it leans on internals and it writes rows the app did not write, so it proves the list
# with data from outside the path. (c) leaving the screen to his phone is refused - he has waited
# since 24/12. So (b): a real pair, a real picture sent over the worker's own API by the other account,
# and the app on the emulator receiving it, storing it and drawing it.
#
# WHAT THIS PROVES, AND WHAT IT DOES NOT. It proves RECEIVE + STORE + LIST: the picture arrives as a
# message, the app writes it into its own store, and MediaOverviewActivity draws it. It does NOT prove
# the composer's attach path - picking a picture and uploading it from the chat screen - which stays
# unproven until 1.4.38 (167) runs on his phone. The lines below say exactly that, and the log is not
# allowed to say more.
#
# WHY THE OLD SEEDER IS NOT USED: ci/seed-media.sh writes the four rows into the store with sqlite3.
# The store is SQLCipher (android/app/build.gradle: net.zetetic:sqlcipher-android, and
# android/java/com/devicehealth/app/StoreInit.kt opens it with DatabaseSecretProvider), so on 1/1 it
# pulled four .db files that plain sqlite3 could not open and stopped at SEED=no-rows. It stays in the
# tree with that reason in it.
#
# Env: PH_CI_USER/PH_CI_PASS (the sender, A), PH_CI_USER_2/PH_CI_PASS_2 (the receiver, B, which signs
#      in on the emulator), ADMIN_KEY (the pair), APK, OUT (default media-live-artifacts), PH_BASE.
set -uo pipefail
HERE=$(cd "$(dirname "$0")" && pwd)
W="${OUT:-media-live-artifacts}"; mkdir -p "$W"
PKG=com.devicehealth.app
MEDIA_ACT="$PKG/org.thoughtcrime.securesms.mediaoverview.MediaOverviewActivity"
BASE="${PH_BASE:-https://phone-health-preview.studentmailmail28.workers.dev}"
APK=${APK:-}
step(){ echo; echo "== $*"; }
dump(){ adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml "$W/$1.xml" >/dev/null 2>&1; python3 "$HERE/ui.py" texts "$W/$1.xml" > "$W/$1-texts.txt" 2>/dev/null; echo "--- $1"; head -25 "$W/$1-texts.txt"; }
has(){ grep -qiF -- "$2" "$W/$1-texts.txt" 2>/dev/null; }
shot(){ adb exec-out screencap -p > "$W/$1.png" 2>/dev/null; echo "shot: $W/$1.png ($(wc -c < "$W/$1.png") bytes)"; }

# shellcheck source=ci-account.sh
. "$HERE/ci-account.sh"

# THE ACCOUNTS THIS RUN MADE GO BACK, WHATEVER HAPPENS (Main, 1/1 13:56). rc first, so a cleanup that
# cannot reach the route never turns a green proof red.
trap 'rc=$?; ci_cleanup_registered || true; exit $rc' EXIT

echo "READ PATH ONLY: the media overview's query over real rows, drawn by the real screen."
echo "NOT PROVEN HERE: the composer's attach path (pick a picture in the chat and upload it), which stays unproven until 1.4.38 (167) runs on his phone."

step "0. emulator, or nothing"
QEMU=$(adb shell getprop ro.kernel.qemu 2>/dev/null | tr -d '\r')
if [ "$QEMU" != "1" ]; then
  echo "FAIL ro.kernel.qemu='$QEMU' - this proof drives an emulator and writes nothing on a real phone"
  exit 1
fi
echo "emulator: $(adb shell getprop ro.product.model 2>/dev/null | tr -d '\r')"

step "1. the two accounts, and the link between them"
[ -n "${PH_CI_USER:-}" ] && [ -n "${PH_CI_USER_2:-}" ] || { echo "FAIL both accounts are needed: A sends, B is on the phone"; exit 1; }
# THE LINK IS THE POINT OF (b). Two accounts are not a conversation: without the link the chat says
# "No one is linked yet" and nothing can arrive. The route refuses a row that is not a CI account, and
# says which side and which id - so a refusal here is the finding, not a step to work around.
if ! ci_link_pair "$PH_CI_USER" "$PH_CI_USER_2"; then
  echo "FAIL the pair is not linked, so no message can travel and the screen below would be empty for the wrong reason"
  head -c 300 /tmp/ci-pair.json 2>/dev/null; echo
  exit 1
fi
head -c 300 /tmp/ci-pair.json 2>/dev/null; echo

step "2. install"
[ -n "$APK" ] || { echo "FAIL no APK was given"; exit 1; }
adb install -r "$APK" || { echo "FAIL the APK did not install"; exit 1; }
adb shell pm list packages | grep -q "$PKG" && echo "installed: $PKG"

step "3. B signs in on the phone - the receiving side"
PH_CI_USER="$PH_CI_USER_2" PH_CI_PASS="$PH_CI_PASS_2" W="$W/setup" bash "$HERE/setup-fresh-install.sh" > "$W/setup.txt" 2>&1
SETUP=$?; echo "setup exit $SETUP"; tail -12 "$W/setup.txt"
if [ "$SETUP" -ne 0 ]; then echo "FAIL the phone did not reach a signed-in screen"; exit 1; fi
if ! ci_account_login_ok "$PH_CI_USER_2" "$PH_CI_PASS_2"; then echo "FAIL B does not sign in over HTTP either"; exit 1; fi

step "4. A sends one picture, over the worker's own API"
python3 - "$W/seed.png" <<'PY'
import sys, zlib, struct
w = h = 240
rows = b''
for y in range(h):
    line = bytearray([0])
    for x in range(w):
        line += bytes([(x * 255) // w, (y * 255) // h, 200])
    rows += bytes(line)
def chunk(t, d):
    return struct.pack('>I', len(d)) + t + d + struct.pack('>I', zlib.crc32(t + d) & 0xffffffff)
png = (b'\x89PNG\r\n\x1a\n'
       + chunk(b'IHDR', struct.pack('>IIBBBBB', w, h, 8, 2, 0, 0, 0))
       + chunk(b'IDAT', zlib.compress(rows)) + chunk(b'IEND', b''))
open(sys.argv[1], 'wb').write(png)
print('seed.png %d bytes' % len(png))
PY

ATOK=$(PH_AU="$PH_CI_USER" PH_AP="$PH_CI_PASS" python3 -c 'import json,os;print(json.dumps({"username":os.environ["PH_AU"],"password":os.environ["PH_AP"]}))' \
  | curl -sS -X POST -H 'content-type: application/json' --data @- "$BASE/api/login" 2>/dev/null | jq -r '.token // empty')
[ -n "$ATOK" ] || { echo "FAIL A does not sign in, so nothing can be sent"; exit 1; }
echo "sender: A signed in"

UP=$(curl -sS -X POST -H "Authorization: Bearer $ATOK" -H 'content-type: image/png' \
  --data-binary @"$W/seed.png" "$BASE/api/upload" 2>/dev/null)
KEY=$(printf '%s' "$UP" | jq -r '.key // empty'); SIZE=$(printf '%s' "$UP" | jq -r '.size // empty'); TYPE=$(printf '%s' "$UP" | jq -r '.type // "image/png"')
echo "upload: $(printf '%s' "$UP" | head -c 200)"
[ -n "$KEY" ] || { echo "FAIL the picture did not upload"; exit 1; }

STAMP=$(date +%s); BODY="seed picture $STAMP"
SEND=$(jq -n --arg k "$KEY" --arg t "$TYPE" --argjson s "${SIZE:-0}" --arg b "$BODY" --arg c "media-live-$STAMP" \
  '{kind:"image", body:$b, mediaKey:$k, mediaType:$t, mediaSize:$s, clientId:$c}' \
  | curl -sS -X POST -H "Authorization: Bearer $ATOK" -H 'content-type: application/json' --data @- "$BASE/api/send" 2>/dev/null)
echo "send: $(printf '%s' "$SEND" | head -c 300)"
MID=$(printf '%s' "$SEND" | jq -r '.message.id // empty')
[ -n "$MID" ] || { echo "FAIL the worker refused the send, so there is no row to receive"; exit 1; }
echo "SENT=id $MID mediaKey=$KEY"

step "5. B receives it - the app polls, so the phone is opened until the row is there"
# THE APP OPENS ON THE HEALTH SCREEN, NOT ON THE CHAT. The first run of this script (53139813994) opened
# and closed the app eight times and photographed "Device care" every time: the message was sent
# (SENT=id 2979) and the screen it was looked for on was the wrong one. So each pass does what
# ci/receive-proof.sh does - the taps - and then, if the dump is still not a chat, finds the chat's own
# words with uiautomator and taps those. Coordinates alone are not trusted, and the text alone is not
# the only way in either (Main, 1/1 14:51).
in_chat(){ grep -q 'android.widget.EditText' "$W/$1.xml" 2>/dev/null || has "$1" "Opening the chat"; }
tap_xy(){ case "$1" in ''|'0 0'|MISS*) echo "MISS - nothing tapped"; return 1;; esac; adb shell input tap $1; echo "TAP at $1"; return 0; }
ARRIVED=no
for i in $(seq 1 8); do
  adb shell am force-stop "$PKG" >/dev/null 2>&1
  adb shell am start -n "$PKG/.NativeHealthActivity" >/dev/null 2>&1
  sleep 8
  for t in 1 2 3 4 5; do adb shell input tap 500 400; sleep 1; done
  sleep 6
  dump arrive$i
  if ! in_chat arrive$i; then
    echo "pass $i: the dump is not a chat, looking for the chat's words"
    P=$(python3 "$HERE/ui.py" find "$W/arrive$i.xml" 'Chat|المحادثة|الشات|Continue your chat|Open the chat' 2>/dev/null)
    if tap_xy "$P"; then sleep 8; dump arrive$i; fi
  fi
  # a sign-in or a key prompt can stand in front of the chat once; answer it and look again
  if has arrive$i "Opening the chat"; then sleep 10; dump arrive$i; fi
  if has arrive$i "$BODY"; then ARRIVED=yes; echo "the picture's message is on the phone (pass $i)"; break; fi
  echo "pass $i: not on the screen yet"
done
if [ "$ARRIVED" != "yes" ]; then
  # NO PUSH IN THIS RUN: said out loud, because "it did not arrive" and "the poll never got a turn" are
  # different findings and only the log can tell them apart.
  echo "FAIL the message never reached the phone over 8 opens (no push in this run: the app's own poll is what carries it)"
  exit 1
fi

step "6. the media overview"
adb root >/dev/null 2>&1; sleep 2; adb wait-for-device
adb shell am force-stop "$PKG" >/dev/null 2>&1; sleep 1
adb shell am start -n "$MEDIA_ACT" 2>&1 | tee "$W/start.txt"
sleep 12
shot media-overview
dump media
adb shell dumpsys activity activities 2>/dev/null | grep -E "mResumedActivity|topResumedActivity" | head -3 | tee "$W/top.txt"

python3 - "$W/media.xml" "$W/top.txt" > "$W/screen.txt" 2>&1 <<'PY'
import sys, xml.etree.ElementTree as ET
xml, top = sys.argv[1], sys.argv[2]
tiles = 0
texts = []
try:
    root = ET.parse(xml).getroot()
except Exception as e:
    print('rows=0'); print('parse_failed=%s' % e); sys.exit(0)
for node in root.iter('node'):
    cls = node.get('class', '')
    txt = (node.get('text') or '').strip()
    if txt:
        texts.append(txt)
    if cls.endswith('ImageView'):
        b = node.get('bounds', '')
        try:
            l, t = b.split('][')[0].strip('[').split(',')
            r, bo = b.split('][')[1].strip(']').split(',')
            w, h = int(r) - int(l), int(bo) - int(t)
        except Exception:
            continue
        # a tile, not an icon: the media grid's cells are far bigger than the toolbar's glyphs
        if w > 120 and h > 120:
            tiles += 1
joined = ' | '.join(texts)
titled = 'yes' if 'All storage use' in joined else 'no'
empty_line = 'yes' if 'Nothing here yet' in joined else 'no'
try:
    front = 'yes' if 'MediaOverview' in open(top, encoding='utf-8', errors='replace').read() else 'no'
except Exception:
    front = 'unknown'
print('rows=%d' % tiles)
print('in_front=%s' % front)
print('titled=%s' % titled)
print('empty_line=%s' % empty_line)
print('texts=%s' % joined[:400])
PY
cat "$W/screen.txt"
ROWS=$(sed -n 's/^rows=\([0-9]*\)$/\1/p' "$W/screen.txt" | head -1)
IN_FRONT=$(sed -n 's/^in_front=//p' "$W/screen.txt" | head -1)
TITLED=$(sed -n 's/^titled=//p' "$W/screen.txt" | head -1)
EMPTY=$(sed -n 's/^empty_line=//p' "$W/screen.txt" | head -1)
echo "in_front=$IN_FRONT titled=$TITLED empty_line=$EMPTY tiles=$ROWS"

# THE ANSWER IS THE SCREEN, ALL FOUR AT ONCE: the page in front, its title on it, the empty line gone,
# and rows above zero. Any one of them missing is red, and the line says which.
if [ "${ROWS:-0}" -gt 0 ] && [ "$IN_FRONT" = "yes" ] && [ "$TITLED" = "yes" ] && [ "$EMPTY" = "no" ]; then
  echo "SCREEN=listing rows=$ROWS"
  echo "SEED=received"
  exit 0
fi
echo "SCREEN=not-listing rows=${ROWS:-0} in_front=${IN_FRONT:-unknown} titled=${TITLED:-unknown} empty_line=${EMPTY:-unknown}"
echo "SEED=received"
exit 1
