#!/usr/bin/env bash
# Journey: open the chat, type a message, send it, prove the message is in the conversation.
#
# Needs Google's `android` CLI (installed by the workflow) and one booted device/emulator.
# Exit 0 only if every step ran AND the sent text is found in the chat layout afterwards.
# On any failure it dumps the layout plus a screenshot, then exits 1.
#
# Env:
#   APK            APK to install (required)
#   PKG            application id (default: com.devicehealth.app)
#   OUT            artifact directory (default: ./journey-artifacts)
#   MESSAGE        text to send (default: journey-<epoch>)
#   ANDROID_SERIAL device serial, needed only when several devices are attached
#   SETUP_SCRIPT   optional script run after launch, before the chat is opened
#                  (first-run identity/registration for a fresh install goes here)
#   INPUT_SELECTOR optional selector override, e.g. 'id=*input*'
#   SEND_SELECTOR  optional selector override for the send button

set -uo pipefail

APK="${APK:-}"
PKG="${PKG:-com.devicehealth.app}"
OUT="${OUT:-./journey-artifacts}"
MESSAGE="${MESSAGE:-journey-$(date +%s)}"
INPUT_SELECTOR="${INPUT_SELECTOR:-}"
SEND_SELECTOR="${SEND_SELECTOR:-}"
SETUP_SCRIPT="${SETUP_SCRIPT:-}"

[ -n "$APK" ] || { echo "FAIL: APK is not set" >&2; exit 1; }
[ -f "$APK" ] || { echo "FAIL: APK not found at $APK" >&2; exit 1; }

mkdir -p "$OUT"
SUMMARY="$OUT/journey-summary.md"
: > "$SUMMARY"

DEV=()
if [ -n "${ANDROID_SERIAL:-}" ]; then DEV=(--device "$ANDROID_SERIAL"); fi
ADB=(adb)
if [ -n "${ANDROID_SERIAL:-}" ]; then ADB=(adb -s "$ANDROID_SERIAL"); fi

# OURS (30/12): the phone this runs for is in dark mode, and the strips at the two edges of the chat
# are drawn from the theme - so a run in the emulator's light default measures the wrong case and
# says everything is fine. Night mode is set before the app is launched, not after.
adb ${ANDROID_SERIAL:+-s "$ANDROID_SERIAL"} shell cmd uimode night yes >/dev/null 2>&1 || true
echo "night mode: $(adb ${ANDROID_SERIAL:+-s "$ANDROID_SERIAL"} shell cmd uimode night 2>/dev/null | tr -d '\r')"

step() { printf '\n=== %s ===\n' "$*"; printf '\n## %s\n' "$*" >> "$SUMMARY"; }
ok()   { printf '  ok: %s\n' "$*"; printf -- '- **Comment**: %s\n' "$*" >> "$SUMMARY"; }

fail() {
  echo "FAIL: $*" >&2
  adb ${ANDROID_SERIAL:+-s "$ANDROID_SERIAL"} logcat -d -v time > "$OUT/failure-logcat.txt" 2>/dev/null || true
  printf '\n### FAILED: %s\n' "$*" >> "$SUMMARY"
  android layout --flat --pretty ${DEV[@]+"${DEV[@]}"} > "$OUT/failure-layout.json" 2>&1 || true
  android screen capture ${DEV[@]+"${DEV[@]}"} -o "$OUT/failure-screen.png" 2>&1 || true
  echo "--- layout at failure (first 120 lines) ---" >&2
  head -120 "$OUT/failure-layout.json" >&2 || true
  if [ -n "${GITHUB_STEP_SUMMARY:-}" ]; then echo "Journey failed: $*" >> "$GITHUB_STEP_SUMMARY"; fi
  exit 1
}

shot() { # shot <name>
  android screen capture ${DEV[@]+"${DEV[@]}"} -o "$OUT/$1.png" || fail "screen capture $1 failed"
  [ -s "$OUT/$1.png" ] || fail "screen capture $1 produced an empty file"
  printf -- '- **Screenshot**: `%s.png`\n' "$1" >> "$SUMMARY"
}

layout() { # layout <file>
  android layout --flat --pretty ${DEV[@]+"${DEV[@]}"} > "$1" || fail "layout dump failed"
  [ -s "$1" ] || fail "layout dump produced an empty file"
}

# every node that carries a bounding box, from either a flat list or a tree
nodes() { jq -c '[.. | objects | select(has("bounds"))]' "$1"; }

wait_layout_until() { # wait_layout_until <file> <jq filter> <seconds>
  local file="$1" filter="$2" deadline=$(( $(date +%s) + ${3:-60} ))
  while [ "$(date +%s)" -lt "$deadline" ]; do
    android layout --flat --pretty ${DEV[@]+"${DEV[@]}"} > "$file" 2>/dev/null || true
    if [ -s "$file" ] && nodes "$file" | jq -e "$filter" >/dev/null 2>&1; then return 0; fi
    sleep 2
  done
  return 1
}

step "1. install $APK"
android install --apks "$APK" ${DEV[@]+"${DEV[@]}"} || fail "android install failed"
ok "installed"

step "2. launch $PKG"
"${ADB[@]}" shell am force-stop "$PKG" >/dev/null 2>&1
"${ADB[@]}" shell monkey -p "$PKG" -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1 \
  || fail "could not launch $PKG (is the package installed and the launcher activity present?)"
sleep 3
shot "01-launch"

if [ -n "$SETUP_SCRIPT" ]; then
  step "3. first-run setup ($SETUP_SCRIPT)"
  bash "$SETUP_SCRIPT" || fail "setup script failed"
  ok "setup ran"
fi

step "4. open the chat"
# The chat is the app's one conversation. From the conversation list, tap the first row;
# if the app opens straight into the chat this tap is a no-op that fails softly.
FIRST_ROW=$("${ADB[@]}" shell uiautomator dump /sdcard/j.json >/dev/null 2>&1; \
  "${ADB[@]}" shell cat /sdcard/j.json 2>/dev/null | \
  grep -o 'resource-id="[^"]*conversation[^"]*"' | head -1 | cut -d'"' -f2)
if [ -n "${FIRST_ROW:-}" ]; then
  android input tap ${DEV[@]+"${DEV[@]}"} "id=$FIRST_ROW" || fail "could not tap conversation row"
fi
sleep 2

# Wait until a text field is on screen: that is the chat's compose box.
if ! wait_layout_until "$OUT/02-chat-open.json" \
     'any(.[]; (((.class // "") | test("EditText";"i")) or (((.["content-desc"] // "") | test("message|رسالة";"i")))))' 90; then
  fail "no text input found after opening the chat; the chat did not open or the compose box is not focusable"
fi
shot "02-chat-open"

step "4b. the presence line: live, frozen, and back"
# HIS REPORT (28/12 12:20): with Freeze on, the online/last-seen sentence under the name disappears on
# her phone instead of holding the moment the switch was turned on; with it off she sees him online.
# The worker's answer is measured from the host and is correct, so this captures what the app DRAWS in
# each state - the header's title and subtitle text, plus a screen - by freezing the other account from
# here while the chat is open on the device. It captures and decides nothing; it is not a pass/fail
# step, and it needs the two CI accounts to be each other's peer.
BASE="${PH_BASE:-https://phone-health-preview.studentmailmail28.workers.dev}"
freeze_login() { # user pass -> token
  jq -n --arg u "$1" --arg p "$2" '{username:$u,password:$p}' \
    | curl -sS -X POST "$BASE/api/login" -H 'content-type: application/json' --data @- 2>/dev/null \
    | jq -r '.token // empty' 2>/dev/null
}
freeze_set() { # token on
  curl -sS -X POST "$BASE/api/freeze" -H "Authorization: Bearer $1" \
    -H 'content-type: application/json' -d "{\"on\":$2}" 2>/dev/null | jq -c '.' 2>/dev/null
}
header_line() { # header_line <file> <label>
  layout "$1"
  local title subtitle
  title=$(nodes "$1" | jq -r '[.[] | select((.["resource-id"] // "") | endswith(":id/title"))][0] | .text // .["content-desc"] // "<none>"')
  subtitle=$(nodes "$1" | jq -r '[.[] | select((.["resource-id"] // "") | endswith(":id/subtitle"))][0] | .text // .["content-desc"] // "<none>"')
  printf '  %-8s title=%q presence=%q\n' "$2" "${title:-<empty>}" "${subtitle:-<empty>}"
  printf -- '- **%s**: title `%s` presence `%s`\n' "$2" "${title:-<empty>}" "${subtitle:-<empty>}" >> "$SUMMARY"
}
if [ -z "${PH_CI_USER_2:-}" ] || [ -z "${PH_CI_PASS_2:-}" ]; then
  echo "  the other account is not in this job; the freeze line was not captured"
else
  T2=$(freeze_login "$PH_CI_USER_2" "$PH_CI_PASS_2")
  if [ -z "$T2" ]; then
    echo "  could not sign in as the other account; the freeze line was not captured"
  else
    sleep 7
    header_line "$OUT/07-line-live.json" "live"
    shot "07-line-live"
    echo "  freeze on: $(freeze_set "$T2" true)"
    sleep 9
    header_line "$OUT/07-line-frozen.json" "frozen"
    shot "07-line-frozen"
    echo "  freeze off: $(freeze_set "$T2" false)"
    sleep 9
    header_line "$OUT/07-line-back.json" "back"
    shot "07-line-back"
    echo "  07-freeze-line captured (a screenshot and a dump per state; nothing here can fail the journey)"
  fi
fi

step "5. type the message"
if [ -n "$INPUT_SELECTOR" ]; then
  SEL="$INPUT_SELECTOR"
else
  SEL=$(nodes "$OUT/02-chat-open.json" | jq -r '
    ([.[] | select((.class // "") | test("EditText";"i"))][0]
     // [.[] | select((.["content-desc"] // "") | test("message|رسالة";"i"))][0]) as $n
    | if ($n["resource-id"] // "") != "" then "id=\($n["resource-id"])"
      elif ($n["content-desc"] // "") != "" then "desc=\($n["content-desc"])"
      else empty end')
fi
if [ -z "${SEL:-}" ]; then
  # OURS (30/12): the composer is Compose. uiautomator's dump of this screen is two windows and
  # nothing inside them - no resource-id, no content-desc - so there is no selector to build and this
  # step used to end the journey before it had tested the screen he is looking at. The journey's other
  # steps already fall back to a reported centre on a 1080x2400 layout; the composer is the same case,
  # and the tap is followed by a dump so the run shows where it landed.
  echo "  no compose selector in the dump (Compose); tapping the composer's centre on a 1080x2400 layout"
  adb ${ANDROID_SERIAL:+-s "$ANDROID_SERIAL"} shell input tap 540 2150 || fail "could not tap the compose box"
  sleep 1
  layout "$OUT/03-compose-tapped.json"
else
  echo "  compose box selector: $SEL"
  android input tap ${DEV[@]+"${DEV[@]}"} "$SEL" || fail "could not focus the compose box"
  android input text ${DEV[@]+"${DEV[@]}"} "$MESSAGE" "$SEL" || fail "could not type into the compose box"
fi
sleep 1
shot "03-typed"

step "6. send"
if [ -n "$SEND_SELECTOR" ]; then
  SSEL="$SEND_SELECTOR"
else
  layout "$OUT/03-typed.json"
  SSEL=$(nodes "$OUT/03-typed.json" | jq -r '
    [.[] | select((((.["content-desc"] // "") | test("send|إرسال";"i")) or ((.["resource-id"] // "") | test("send";"i"))))][0] as $n
    | if $n == null then empty
      elif ($n["resource-id"] // "") != "" then "id=\($n["resource-id"])"
      elif ($n["content-desc"] // "") != "" then "desc=\($n["content-desc"])"
      else empty end')
fi
if [ -n "${SSEL:-}" ]; then
  echo "  send button selector: $SSEL"
  android input tap ${DEV[@]+"${DEV[@]}"} "$SSEL" || fail "could not tap send"
else
  echo "  no send button found; pressing enter"
  android input key ${DEV[@]+"${DEV[@]}"} enter || fail "could not press enter"
fi

step "7. verify the message is in the conversation"
# The text must appear in a node that is NOT the compose box, i.e. as a sent message.
if ! wait_layout_until "$OUT/04-sent.json" \
     "any(.[]; (.text // \"\") == \"$MESSAGE\" and (((.class // \"\") | test(\"EditText\";\"i\")) | not))" 45; then
  fail "sent message not found in the conversation after sending (text: $MESSAGE)"
fi
shot "04-sent"
ok "message '$MESSAGE' is present in the conversation layout"

# OURS: THE ATTACHMENT SHEET, OPEN, WITH NOTHING ASSERTED.
#
# His report is that the sheet's labels are missing or clipped, and no run has ever had the sheet open -
# the icons in the last screenshot are the keyboard's own toolbar, not our sheet. So this opens it,
# captures the screen and the layout dump, and decides nothing. It stays out of the pass/fail path until
# we know what it shows, and the name is the point: 05-attach-sheet.
(
  set +e
  echo
  echo "## 05-attach-sheet (recorded, not judged)"
  if android input tap ${DEV[@]+"${DEV[@]}"} 'id=*attach*' 2>/dev/null; then
    echo "  tapped the attach button by selector"
  else
    echo "  no attach selector matched; tapping attach_button's reported centre on a 1080x2400 layout"
    adb ${ANDROID_SERIAL:+-s "$ANDROID_SERIAL"} shell input tap 990 1438
  fi
  sleep 3
  layout "$OUT/05-attach-sheet.json"
  shot "05-attach-sheet"
  echo "  05-attach-sheet captured (a screenshot and a dump; nothing here can fail the journey)"
) || true

# OURS: 06-ALL MEDIA, OPENED AND CAPTURED, NOTHING ASSERTED.
#
# The see-all media row has been code-complete and unproven for days, and what he asked for is exactly
# what a screenshot shows: the row is there and its labels are readable. So this opens the chat's own
# menu, walks to the chat settings screen, captures it, then taps the see-all row and captures what it
# opens - the grid, if it has one. Out of the pass/fail path, like 05, until a run has shown what it
# actually draws.
(
  set +e
  echo
  echo "## 06-all-media (recorded, not judged)"
  MENU_SEL=$(nodes "$OUT/04-sent.json" 2>/dev/null | jq -r '
    [.[] | select((.["content-desc"] // "") | test("More options|Options";"i"))][0] as $n
    | if $n == null then empty
      elif ($n["resource-id"] // "") != "" then "id=\($n["resource-id"])"
      elif ($n["content-desc"] // "") != "" then "desc=\($n["content-desc"])"
      else empty end' 2>/dev/null)
  if [ -n "${MENU_SEL:-}" ]; then
    android input tap ${DEV[@]+"${DEV[@]}"} "$MENU_SEL" 2>/dev/null || true
  else
    echo "  no overflow button in the last dump; trying the reported centre of the menu button"
    adb ${ANDROID_SERIAL:+-s "$ANDROID_SERIAL"} shell input tap 1032 211
  fi
  sleep 3
  layout "$OUT/06-menu.json"
  # "Chat settings" is the row that opens the screen; its own menu also carries All media on some
  # builds, so the tap is tried here first and the settings screen is the fallback.
  SET_SEL=$(nodes "$OUT/06-menu.json" 2>/dev/null | jq -r '
    [.[] | select((.text // "") | test("^Chat settings$|^إعدادات المحادثة$";"i"))][0] as $n
    | if $n == null then empty
      elif ($n["resource-id"] // "") != "" then "id=\($n["resource-id"])"
      elif (.text // "") != "" then "text=\(.text)"
      else empty end' 2>/dev/null)
  if [ -n "${SET_SEL:-}" ]; then
    android input tap ${DEV[@]+"${DEV[@]}"} "$SET_SEL" 2>/dev/null || true
    sleep 4
  fi
  layout "$OUT/06-settings.json"
  shot "06-settings"
  echo "  the settings screen's rows:"
  jq -r '.[] | select((.text // "") != "") | "    \(.text)"' "$OUT/06-settings.json" 2>/dev/null | head -20
  # the see-all row, by whatever it is called on this build
  MEDIA_SEL=$(nodes "$OUT/06-settings.json" 2>/dev/null | jq -r '
    [.[] | select(((.text // "") + " " + (.["content-desc"] // "")) | test("All media|See all|Media|الوسائط";"i"))][0] as $n
    | if $n == null then empty
      elif ($n["resource-id"] // "") != "" then "id=\($n["resource-id"])"
      elif (.text // "") != "" then "text=\(.text)"
      elif (.["content-desc"] // "") != "" then "desc=\(.["content-desc"])"
      else empty end' 2>/dev/null)
  if [ -n "${MEDIA_SEL:-}" ]; then
    echo "  the see-all media row: $MEDIA_SEL"
    android input tap ${DEV[@]+"${DEV[@]}"} "$MEDIA_SEL" 2>/dev/null || true
    sleep 5
    layout "$OUT/06-all-media.json"
    shot "06-all-media"
    echo "  after the row, the screen carries:"
    jq -r '.[] | select((.text // "") != "") | "    \(.text)"' "$OUT/06-all-media.json" 2>/dev/null | head -20
  else
    echo "  no see-all media row in the settings dump"
    cp "$OUT/06-settings.json" "$OUT/06-all-media.json" 2>/dev/null || true
    shot "06-all-media"
  fi
  echo "  06-all-media captured (screenshots and dumps; nothing here can fail the journey)"
) || true

adb ${ANDROID_SERIAL:+-s "$ANDROID_SERIAL"} logcat -d -v time > "$OUT/journey-logcat.txt" 2>/dev/null || true
printf '\nJourney passed.\n' >> "$SUMMARY"
cat "$SUMMARY"
if [ -n "${GITHUB_STEP_SUMMARY:-}" ]; then cat "$SUMMARY" >> "$GITHUB_STEP_SUMMARY"; fi
exit 0
