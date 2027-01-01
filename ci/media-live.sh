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
# THE APP OPENS ON THE HEALTH SCREEN, NOT ON THE CHAT. Run 53139813994 opened and closed it eight times
# and photographed "Device care" every time. So the taps first (what ci/receive-proof.sh does), and if
# the dump is still not a chat, the chat's own words found with uiautomator (Main, 1/1 14:51).
open_chat(){ # open_chat <prefix>
  local p=$1 t
  adb shell am force-stop "$PKG" >/dev/null 2>&1
  adb shell am start -n "$PKG/.NativeHealthActivity" >/dev/null 2>&1
  sleep 8
  for t in 1 2 3 4 5; do adb shell input tap 500 400; sleep 1; done
  sleep 6
  dump "$p"
  if ! in_chat "$p"; then
    echo "$p: the dump is not a chat, looking for the chat's words"
    local pos
    pos=$(python3 "$HERE/ui.py" find "$W/$p.xml" 'Chat|المحادثة|الشات|Continue your chat|Open the chat' 2>/dev/null)
    if tap_xy "$pos"; then sleep 8; dump "$p"; fi
  fi
  # a key prompt or an "Opening the chat" splash can stand in front of it once; wait it out and look again
  if has "$p" "Opening the chat"; then sleep 10; dump "$p"; fi
}
ARRIVED=no
for i in $(seq 1 8); do
  open_chat arrive$i
  if has arrive$i "$BODY"; then ARRIVED=yes; echo "the picture's message is on the phone (pass $i)"; break; fi
  echo "pass $i: not on the screen yet"
done
if [ "$ARRIVED" != "yes" ]; then
  # NO PUSH IN THIS RUN: said out loud, because "it did not arrive" and "the poll never got a turn" are
  # different findings and only the log can tell them apart.
  echo "FAIL the message never reached the phone over 8 opens (no push in this run: the app's own poll is what carries it)"
  exit 1
fi

step "6. the media overview, through the app's own door"
# THE ACTIVITY IS NOT EXPORTED. android/AndroidManifest.xml:78 is android:exported="false", so
# `am start` prints the intent and leaves the app where it was - run 53141041032 asked for it and
# photographed Device care, with topResumedActivity still NativeHealthActivity. The one door is the
# conversation's menu: ConversationFragment.kt:5137 handleViewMedia(), whose item is "All media"
# (ported-res/values/strings.xml:1702). So the chat is opened, its menu is opened, and the entry is
# tapped - and if the entry is not in the menu this run says so and fails rather than doing anything
# else (Main, 1/1 14:58).
adb root >/dev/null 2>&1; sleep 2; adb wait-for-device
open_chat premedia
if ! in_chat premedia; then
  echo "FAIL the chat did not open, so its menu cannot be reached and the media page cannot be asked"
  exit 1
fi
MENU_BTN=$(python3 "$HERE/ui.py" find "$W/premedia.xml" 'Options|More options|⋮' 2>/dev/null)
tap_xy "$MENU_BTN" || { echo "FAIL the chat's menu button was not on the screen"; exit 1; }
sleep 3; dump menu
MEDIA_ITEM=$(python3 "$HERE/ui.py" find "$W/menu.xml" 'All media|الوسائط|View media' 2>/dev/null)
if ! tap_xy "$MEDIA_ITEM"; then
  echo "FAIL the media entry ('All media') is not in the chat's menu - the screens are $W/menu-texts.txt and $W/premedia-texts.txt"
  exit 1
fi
sleep 12
shot media-overview
dump media
adb shell dumpsys activity activities 2>/dev/null | grep -E "mResumedActivity|topResumedActivity" | head -3 | tee "$W/top.txt"

python3 - "$W/media.xml" "$W/top.txt" "${PEER_NAME:-ci fixed}" > "$W/screen.txt" 2>&1 <<'PYEOF'
import sys, xml.etree.ElementTree as ET
xml, top, peer = sys.argv[1], sys.argv[2], sys.argv[3]
nodes = 0
boxes = set()
texts = []
try:
    root = ET.parse(xml).getroot()
except Exception as e:
    print('rows=0'); print('nodes=0'); print('parse_failed=%s' % e); sys.exit(0)
for node in root.iter('node'):
    txt = (node.get('text') or '').strip()
    # uiautomator's attribute is content-desc, not desc: reading 'desc' counted zero of eight
    desc = (node.get('content-desc') or '').strip()
    if txt:
        texts.append(txt)
    # ONE TILE CAN BE SEVERAL NODES: the grid's cell repeats its description on the wrapper and on the
    # picture. The number that means "media messages on this screen" is the number of DISTINCT bounds,
    # and both numbers are printed so the gap is documented rather than explained later (Main, 1/1 15:12).
    if 'media message' in desc.lower():
        nodes += 1
        boxes.add(node.get('bounds', ''))
joined = ' | '.join(texts)
tabs = all(t in texts for t in ('Media', 'Files', 'Audio', 'Links'))
# THE TITLE IS THE CONVERSATION'S NAME IN THE TOOLBAR, next to the page's four tabs (Main, 1/1 15:12).
titled = 'yes' if (tabs and peer in texts) else 'no'
empty_line = 'yes' if 'Nothing here yet' in joined else 'no'
try:
    front = 'yes' if 'MediaOverviewActivity' in open(top, encoding='utf-8', errors='replace').read() else 'no'
except Exception:
    front = 'unknown'
print('rows=%d' % len(boxes))
print('nodes=%d' % nodes)
print('tabs=%s' % ('yes' if tabs else 'no'))
print('title=%s' % ('yes' if peer in texts else 'no'))
print('in_front=%s' % front)
print('titled=%s' % titled)
print('empty_line=%s' % empty_line)
print('texts=%s' % joined[:400])
PYEOF
cat "$W/screen.txt"
ROWS=$(sed -n 's/^rows=\([0-9]*\)$/\1/p' "$W/screen.txt" | head -1)
NODES=$(sed -n 's/^nodes=\([0-9]*\)$/\1/p' "$W/screen.txt" | head -1)
IN_FRONT=$(sed -n 's/^in_front=//p' "$W/screen.txt" | head -1)
TITLED=$(sed -n 's/^titled=//p' "$W/screen.txt" | head -1)
EMPTY=$(sed -n 's/^empty_line=//p' "$W/screen.txt" | head -1)
# BOTH NUMBERS, ALWAYS: nodes is what the dump holds, rows is how many media messages those are.
echo "nodes=${NODES:-0} distinct=${ROWS:-0}"
echo "in_front=$IN_FRONT titled=$TITLED empty_line=$EMPTY tiles=${ROWS:-0}"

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
