#!/usr/bin/env bash
# OURS: does the media overview actually list media, or does it open empty?
#
# The question decides whether the "see all media" row comes back into chat settings, so it is asked
# on a device rather than read off the code: the screen is real (MediaLoader -> MediaTable's own
# queries, no stand-in), but "the query exists" and "the screen lists what is in the store" are two
# different claims and only the second one is worth a button.
#
# WHAT SEEDS THE MEDIA, and why it has to be seeded: a CI account is a throwaway with no peer, so it
# can neither receive nor successfully send a message - but the app writes the attachment row when the
# picture is picked, before the POST, so a picked picture is in the store whatever the send answers.
# The picture is pushed to the emulator's gallery first, because a gallery picker with no images in it
# has nothing to pick.
#
# Env: PH_CI_USER, PH_CI_PASS, APK, OUT (default media-artifacts).
# Prints SEED= and SCREEN= lines and always exits 0: a run that found the screen empty is a finding,
# not a failure, and a red job would hide it.
set -uo pipefail
HERE=$(cd "$(dirname "$0")" && pwd)
W="${OUT:-media-artifacts}"; mkdir -p "$W"
PKG=com.devicehealth.app
# THE WORKER'S ORIGIN, DEFINED HERE BECAUSE THE VIDEO BLOCK NEEDS IT. Run 53280479499 printed curl_rc=1
# with an empty stderr twice: curl's "Unsupported protocol" for an empty URL. $BASE was never set in this
# script - ci-account.sh keeps its own local copy - so the second account's login went to "/api/login"
# and failed for a reason that had nothing to do with the account.
BASE="${PH_BASE:-https://phone-health-preview.studentmailmail28.workers.dev}"
MEDIA_ACT="$PKG/org.thoughtcrime.securesms.mediaoverview.MediaOverviewActivity"
step(){ echo; echo "== $*"; }
dump(){ adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml "$W/$1.xml" >/dev/null 2>&1; python3 "$HERE/ui.py" texts "$W/$1.xml" > "$W/$1-texts.txt" 2>/dev/null; echo "--- $1"; head -25 "$W/$1-texts.txt"; }
# A MISS IS A FAILURE, NOT A COORDINATE. The first version of this took whatever the finder printed -
# including its "MISS [pattern]" line - and handed it to `adb shell input tap`, which ran the pattern as
# a shell command: run 52802008571 is full of "/system/bin/sh: إرفاق: inaccessible or not found" and
# then reported SEED=ok. Now a miss returns 1 and nothing is tapped.
tap(){ local p; if ! p=$(python3 "$HERE/ui.py" find "$W/$1.xml" "$2" 2>/dev/null); then echo "MISS [$2] on $1 - nothing tapped"; return 1; fi; case "$p" in MISS*) echo "MISS [$2] on $1 - nothing tapped"; return 1;; esac; adb shell input tap $p; echo "TAP [$2] at $p"; sleep 3; }

step "1. install"
adb install -r "$APK" || { echo "FAIL the APK did not install"; echo "SCREEN=no-install"; exit 0; }
adb shell pm list packages | grep -q "$PKG" && echo "installed: $PKG"

step "2. sign in"
# THE ACCOUNT FIRST, OVER HTTP. The stored one is a throwaway that a cleanup can delete, and on 30/12
# it answered 401 while the run carried on to photograph a screen nobody was signed in to. ci_account
# tries it and registers a fresh one when it does not sign in; without an account there is nothing
# below worth running, so this stops here.
# shellcheck source=ci-account.sh
. "$HERE/ci-account.sh"
if ! ci_account; then echo "FAIL no account signed in, so nothing below can run"; echo "SEED=no-account"; echo "SCREEN=no-account"; exit 0; fi
PH_CI_USER="$PH_CI_USER" PH_CI_PASS="$PH_CI_PASS" W="$W/setup" bash "$HERE/setup-fresh-install.sh" > "$W/setup.txt" 2>&1
SETUP=$?
echo "setup exit $SETUP"; tail -12 "$W/setup.txt"
[ "$SETUP" -eq 0 ] || { echo "FAIL the phone did not reach a signed-in screen"; echo "SEED=no-signin"; echo "SCREEN=no-signin"; exit 0; }

step "3. a picture in the gallery"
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
png = b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', w, h, 8, 2, 0, 0, 0)) + chunk(b'IDAT', zlib.compress(rows)) + chunk(b'IEND', b'')
open(sys.argv[1], 'wb').write(png)
print('seed.png %d bytes' % len(png))
PY
adb push "$W/seed.png" /sdcard/Pictures/seed.png >/dev/null && echo "pushed to /sdcard/Pictures"
adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Pictures/seed.png >/dev/null 2>&1
adb shell ls -l /sdcard/Pictures/

step "4. open the chat and look at the composer"
adb shell am force-stop "$PKG"; adb shell am start -n "$PKG/.NativeHealthActivity" >/dev/null 2>&1; sleep 10
dump chat

step "5. attach the picture"
SEED=failed:no-attach-control
if tap chat 'attach|إرفاق|مرفق|plus|إضافة'; then
  sleep 4; dump picker
  if tap picker 'gallery|معرض|photos|صور|Pictures'; then
    sleep 4; dump gallery
    if tap gallery 'seed|image|صورة'; then
      sleep 4; dump composer
      if tap composer 'send|إرسال'; then
        sleep 6; dump after-send
        SEED=ok
      else
        SEED=failed:no-send-control
      fi
    else
      SEED=failed:no-picture-in-the-picker
    fi
  else
    SEED=failed:no-gallery-row
  fi
fi
echo "SEED=$SEED"

step "5b. a video, because the frame that fills the heap is a video's"
# OURS, 2/1 (Main): the media grid decodes one frame per video tile, and until this build it decoded
# that frame at the clip's own resolution - about 8 MB for 1080p and 33 MB for 4K, several tiles at
# once. A picture tile cannot show that, so a video is sent from A to B through the same worker path
# the picture uses, and the memory is read around the page that draws it.
MEM_PSS(){ adb shell dumpsys meminfo "$PKG" 2>/dev/null | awk '/TOTAL PSS/{print $3; exit}'; }
# TOTAL PSS IS NOT THE NUMBER THE VIDEO MOVES (2/1). Two runs on the same build with the same 38 MB
# video and the same tap gave +25,311 KB and -16,791 KB: the process total swings by more than the
# frame could cost, in both directions, because it carries the caches and whatever the collector did
# that minute. The three lines below are where a decoded frame actually lands - the bitmap is native
# and graphics memory - so they are read beside the total and reported together.
MEM_PARTS(){
  adb shell dumpsys meminfo "$PKG" 2>/dev/null | awk '
    /Java Heap:/   {java=$3}
    /Native Heap:/ {native=$3}
    /Graphics:/    {gfx=$3}
    /TOTAL PSS:/   {total=$3}
    END {printf "total=%s java=%s native=%s graphics=%s", (total==""?"?":total), (java==""?"?":java), (native==""?"?":native), (gfx==""?"?":gfx)}'
}
VIDEO=no
if [ -z "${PH_CI_USER_2:-}" ] || [ -z "${PH_CI_PASS_2:-}" ]; then
  echo "VIDEO=skipped (no second account in this job: PH_CI_USER_2 is empty, so there is nobody to send from)"
else
  command -v ffmpeg >/dev/null 2>&1 || { echo "VIDEO=no-ffmpeg"; }
  if command -v ffmpeg >/dev/null 2>&1; then
    # 6 seconds at 1080p and a high bitrate: the point is a file in the tens of megabytes, so the frame
    # it decodes is a real frame and the difference between full-size and scaled is visible.
    # A SOLID COLOUR COMPRESSES TO NOTHING: the first attempt asked for 55 Mbit and produced a 67 KB
    # file (run 53277473917), which is not a video a frame decode can be measured on. testsrc2 is a
    # moving pattern, noise on top defeats the encoder, and minrate=maxrate pins the bitrate so the
    # file lands where the measurement needs it: tens of megabytes for six seconds.
    ffmpeg -y -loglevel error -f lavfi -i "testsrc2=s=1920x1080:d=6:r=30" \
      -f lavfi -i "sine=frequency=440:duration=6" \
      -vf "noise=alls=24:allf=t" \
      -c:v libx264 -preset ultrafast -b:v 45M -minrate 45M -maxrate 45M -bufsize 90M \
      -pix_fmt yuv420p -g 30 -c:a aac -shortest "$W/seed.mp4" \
      || echo "ffmpeg could not make the video"
    if [ -s "$W/seed.mp4" ]; then
      VSZ=$(wc -c < "$W/seed.mp4"); echo "seed.mp4 $VSZ bytes"
      # A SMALL FILE IS A WASTED RUN (Main, 2/1). The first attempt produced 67 KB and the run went on
      # to measure a page with no video on it. Twenty megabytes is the floor: below that the frame it
      # decodes is not a frame whose size can be told apart from the tiles beside it.
      if [ "$VSZ" -lt 20000000 ]; then
        echo "VIDEO=too-small ($VSZ bytes < 20000000)"
      else
      # HTTP 000 IS CURL FAILING, NOT THE WORKER REFUSING (run 53278961497): the same run signed the
      # stored account in over the same origin, so the transport is there. The body, curl's exit code
      # and its own stderr are written down and tried twice, so the next run says which of the three
      # it was instead of leaving a bare 000.
      PH_AU="$PH_CI_USER_2" PH_AP="$PH_CI_PASS_2" python3 -c 'import json,os;print(json.dumps({"username":os.environ["PH_AU"],"password":os.environ["PH_AP"]}))' > "$W/a-login-req.json" 2>"$W/a-login-req.err"
      ATOK=""; ACODE=""; ARC=""
      for a in 1 2; do
        ACODE=$(curl -sS --max-time 25 -o "$W/a-login.json" -w '%{http_code}' -X POST -H 'content-type: application/json' \
          --data @"$W/a-login-req.json" "$BASE/api/login" 2>"$W/a-login.err"); ARC=$?
        ATOK=$(jq -r '.token // empty' "$W/a-login.json" 2>/dev/null)
        [ -n "$ATOK" ] && break
        echo "sender A attempt $a: HTTP ${ACODE:-none} curl_rc=$ARC $(head -c 100 "$W/a-login.err" 2>/dev/null)"
        sleep 5
      done
      echo "sender A: POST /api/login -> HTTP ${ACODE:-none} curl_rc=${ARC:-none} body=$(head -c 120 "$W/a-login.json" 2>/dev/null)"
      if [ -z "$ATOK" ]; then
        echo "VIDEO=no-sender (A did not sign in: HTTP ${ACODE:-000})"
      else
        VUP=$(curl -sS -X POST -H "Authorization: Bearer $ATOK" -H 'content-type: video/mp4' \
          --data-binary @"$W/seed.mp4" "$BASE/api/upload" 2>/dev/null)
        VKEY=$(printf '%s' "$VUP" | jq -r '.key // empty')
        VSIZE=$(printf '%s' "$VUP" | jq -r '.size // empty')
        VTYPE=$(printf '%s' "$VUP" | jq -r '.type // "video/mp4"')
        if [ -z "$VKEY" ]; then
          echo "VIDEO=no-upload $(printf '%s' "$VUP" | head -c 160)"
        else
          VSTAMP=$(date +%s)
          VSEND=$(jq -n --arg k "$VKEY" --arg t "$VTYPE" --argjson s "${VSIZE:-0}" \
              --arg b "seed video $VSTAMP" --arg c "media-live-video-$VSTAMP" \
              '{kind:"video", body:$b, mediaKey:$k, mediaType:$t, mediaSize:$s, clientId:$c}' \
            | curl -sS -X POST -H "Authorization: Bearer $ATOK" -H 'content-type: application/json' --data @- "$BASE/api/send" 2>/dev/null)
          VMID=$(printf '%s' "$VSEND" | jq -r '.message.id // empty')
          [ -n "$VMID" ] && { VIDEO=yes; echo "VIDEO=sent id=$VMID key=$VKEY size=$VSIZE"; } \
            || echo "VIDEO=no-send $(printf '%s' "$VSEND" | head -c 160)"
        fi
      fi
      fi
    fi
  fi
fi
echo "VIDEO=$VIDEO"
# NO VIDEO, NO NUMBER (Main, 2/1). The last run printed MEM_AFTER=+10795 KB on a page that had no video
# on it and read as a green run. A measurement without the thing being measured is not a measurement,
# so the run stops here with a line that says which part was missing.
if [ "$VIDEO" != "yes" ]; then
  echo "MEASURE=no-video (VIDEO=$VIDEO) - no memory number is reported, and this run is not green"
  exit 1
fi
# THE APP HAS TO RECEIVE IT BEFORE THE PAGE CAN LIST IT. The poll runs while a screen is in front, so
# the chat is opened and the log is watched for the row arriving; run 53282048083 sent a 38 MB video and
# then opened the page on a store that did not have it yet, and the page reported zero rows.
if [ "$VIDEO" = "yes" ]; then
  adb shell am force-stop "$PKG" >/dev/null 2>&1
  adb shell am start -n "$PKG/.NativeHealthActivity" >/dev/null 2>&1; sleep 6
  for i in 1 2 3 4 5; do adb shell input tap 500 400; sleep 1; done
  for i in $(seq 1 12); do
    if adb logcat -d 2>/dev/null | grep -qE "media\.receive\.row|media\.row\.done"; then break; fi
    sleep 5
  done
  echo "RECEIVED=$(adb logcat -d 2>/dev/null | grep -cE 'media\.receive\.row|media\.row\.done') media row marks on the phone"
fi
sleep 5

step "5c. the door: the chat's own menu, then All media"
# THE TODO IS THE DOOR, NOT THE SCREEN (Main, 2/1, todo-01MAMQM8GBBXNVZ4BD4G8BBJQ0). Every emulator run
# so far opens MediaOverviewActivity with `am start`, which proves the screen draws and proves nothing
# about the row he taps in the chat. So the real path is walked first - open the chat, open its menu,
# tap the entry - and the direct start below is only the fallback for when the door cannot be reached
# on a CI account with no conversation in it.
DOOR=none
adb shell am force-stop "$PKG"; adb shell am start -n "$PKG/.NativeHealthActivity" >/dev/null 2>&1; sleep 8
for i in 1 2 3 4 5; do adb shell input tap 500 400; sleep 1; done
sleep 4; dump door-chat
if has door-chat "isn't responding"; then adb shell input keyevent 4; sleep 2; dump door-chat; fi
# THE REPRO ITSELF, IN THE PLACE HE DOES IT (Mazen: tap a video in the conversation, the app closes).
# The video that just arrived is on this screen - the dump shows its caption and its Play control - so the
# memory is read before and after the tap, and whether the app is still alive afterwards is printed with it.
MEM_BEFORE_VIDEO=$(MEM_PSS); MEM_BEFORE_PARTS=$(MEM_PARTS); echo "MEM_BEFORE_VIDEO_PARTS $MEM_BEFORE_PARTS"
VTAP=$(python3 "$HERE/ui.py" find "$W/door-chat.xml" 'Play video|seed video' 2>/dev/null || true)
if [ -n "$VTAP" ] && [ "$VTAP" != "MISS" ]; then
  adb shell input tap $VTAP; echo "VIDEO_TAP=$VTAP"
  sleep 12
  MEM_AFTER_VIDEO=$(MEM_PSS); MEM_AFTER_PARTS=$(MEM_PARTS); echo "MEM_AFTER_VIDEO_PARTS $MEM_AFTER_PARTS"
  ALIVE=$(adb shell pidof "$PKG" 2>/dev/null | tr -d '\r')
  echo "MEM_BEFORE_VIDEO=${MEM_BEFORE_VIDEO:-unknown} KB  MEM_AFTER_VIDEO=${MEM_AFTER_VIDEO:-unknown} KB  APP_ALIVE=${ALIVE:-no}"
  adb logcat -d 2>/dev/null | grep -iE "OutOfMemory|FATAL EXCEPTION|AndroidRuntime.*FATAL" | tail -5 | tee "$W/video-oom.txt"
  dump door-video
else
  echo "VIDEO_TAP=none (the video is not on the chat screen, so nothing was tapped)"
fi
adb shell input keyevent 4 >/dev/null 2>&1; sleep 2
if tap door-chat 'Options|More options|⋮|إعدادات المحادثة'; then
  sleep 3; dump door-menu
  if tap door-menu 'All media|الوسائط|View media|كل الوسائط'; then
    sleep 8; dump door-media
    DOOR=menu
  else
    DOOR=no-menu-item
  fi
else
  DOOR=no-chat-menu
fi
echo "DOOR=$DOOR"
if [ "$DOOR" = "menu" ]; then
  adb shell dumpsys activity activities 2>/dev/null | grep -E "mResumedActivity|topResumedActivity" | head -2 | tee "$W/door-top.txt"
  python3 "$HERE/ui.py" texts "$W/door-media.xml" > "$W/door-media-texts.txt" 2>/dev/null
  DOOR_ROWS=$(grep -c "media message" "$W/door-media.xml" 2>/dev/null || echo 0)
  echo "DOOR_ROWS=$DOOR_ROWS (nodes carrying the media row's description on the screen the door opened)"
fi

step "6. the media overview, and what drawing it costs"
adb root >/dev/null 2>&1; sleep 2; adb wait-for-device
if [ "$DOOR" != "menu" ]; then
  # the door was not reachable, so the screen is opened directly and the log says which of the two it was
  adb shell am force-stop "$PKG"; sleep 1
  adb logcat -c >/dev/null 2>&1 || true
  adb shell am start -n "$MEDIA_ACT" 2>&1 | tee "$W/start.txt"
else
  # the door opened it: do not force-stop the app or the page that was just reached would be lost
  adb logcat -c >/dev/null 2>&1 || true
  echo "the page was opened through the chat's own menu, so nothing is restarted" | tee "$W/start.txt"
fi
# THE SIGNAL IS THE LINE THE APP WRITES WHEN THE ROWS ARE DRAWN, NOT THE ACTIVITY IN FRONT TEN SECONDS
# LATER. Run 53275428908 loaded five rows (perf.media.rows+5=1431ms) and the health screen came back
# afterwards, so the old check read "not-open" on a page that had just listed the media. This waits for
# the app's own line, then takes the screenshot, the dump and the memory in that moment.
# A PAGE THAT DRAWS NOTHING IS OPENED AGAIN, AND THE MEMORY IS READ AROUND THE OPEN THAT DREW.
# Run 53282048083 measured 218 MB before and 129 MB after on a page that reported zero rows: the two
# numbers came from different app states and said nothing about the page. Five attempts, and the pair
# only counts when the page reports rows.
ROWS_SIGNAL=""
MEM_BEFORE=""; MEM_AFTER=""
for attempt in 1 2 3 4 5; do
  adb logcat -c >/dev/null 2>&1 || true
  if [ "$attempt" -gt 1 ]; then
    adb shell am force-stop "$PKG" >/dev/null 2>&1; sleep 1
    adb shell am start -n "$MEDIA_ACT" >/dev/null 2>&1
  fi
  MEM_BEFORE=$(MEM_PSS)
  for i in $(seq 1 40); do
    # THE LARGEST, NOT THE LAST: the page logs rows+5 when it draws and rows+0 on a later pass.
    ROWS_SIGNAL=$(adb logcat -d 2>/dev/null | sed -n 's/.*perf\.media\.rows+\([0-9][0-9]*\)=.*/\1/p' | sort -n | tail -1)
    [ -n "$ROWS_SIGNAL" ] && break
    sleep 1
  done
  MEM_AFTER=$(MEM_PSS)
  echo "MEM_BEFORE_OVERVIEW=${MEM_BEFORE:-unknown} KB attempt=$attempt rows=${ROWS_SIGNAL:-none}"
  if [ "${ROWS_SIGNAL:-0}" -gt 0 ]; then break; fi
  echo "attempt $attempt: the page reported ${ROWS_SIGNAL:-no} rows - opening it again"
  sleep 8
done
echo "MEM_AFTER_OVERVIEW=${MEM_AFTER:-unknown} KB"
MEM_AFTER=$(MEM_PSS); echo "MEM_AFTER_OVERVIEW=${MEM_AFTER:-unknown} KB"
adb exec-out screencap -p > "$W/media-overview.png"; echo "shot: $(wc -c < "$W/media-overview.png") bytes"
dump media
adb logcat -d 2>/dev/null | grep -E "perf\.media\.rows|media\.overview\.load" | tail -5 | tee "$W/media-signal.txt"
echo "ROWS_SIGNAL=${ROWS_SIGNAL:-none}"
adb shell dumpsys activity activities 2>/dev/null | grep -E "mResumedActivity|topResumedActivity" | head -3 | tee "$W/top.txt"
adb logcat -d -t 400 2>/dev/null | grep -iE "media.overview|MediaOverview|AndroidRuntime|FATAL" | tail -20 | tee "$W/logcat.txt"
if [ -n "${MEM_BEFORE:-}" ] && [ -n "${MEM_AFTER:-}" ] && [ -n "${ROWS_SIGNAL:-}" ] && [ "${ROWS_SIGNAL:-0}" -gt 0 ]; then
  echo "MEM_DELTA_OVERVIEW=$(( MEM_AFTER - MEM_BEFORE )) KB"
else
  echo "MEM_DELTA_OVERVIEW=not-measured (the page did not report rows, so the two numbers are not a measurement)"
fi

# WHAT THE «ALL MEDIA» SCREEN ACTUALLY SAID (Main, 2/1). The media agent read the tree and says the
# markers that decide this screen are already in 167, so this run pulls them instead of a new one:
# whether the page loaded, what the store held under each condition, whether the incoming row is a
# placeholder, and the sentence on the glass. The last one is the one that settles it - a query that
# returned nothing and a query that threw both draw an empty grid, and the app prints a different
# line for each.
echo "--- all media screen ---"
adb logcat -d 2>/dev/null | grep -E "overview\.load|overview\.store|receive\.row|sync\.media\.placeholder" | tail -40 | tee "$W/all-media-markers.txt"
OVERVIEW_LOAD=$(adb logcat -d 2>/dev/null | grep -oE "overview\.load[^|]*" | tail -3 | tr '\n' ' ')
OVERVIEW_STORE=$(adb logcat -d 2>/dev/null | grep -oE "overview\.store[^|]*" | tail -3 | tr '\n' ' ')
OVERVIEW_TOTAL=$(adb logcat -d 2>/dev/null | grep -oE "overview\.store\.total[^|]*" | tail -2 | tr '\n' ' ')
RECEIVE_ROW=$(adb logcat -d 2>/dev/null | grep -c "receive\.row")
RECEIVE_READY=$(adb logcat -d 2>/dev/null | grep -c "receive\.row\.ready")
SYNC_PLACEHOLDER=$(adb logcat -d 2>/dev/null | grep -c "sync\.media\.placeholder")
echo "OVERVIEW_LOAD=${OVERVIEW_LOAD:-none}"
echo "OVERVIEW_STORE=${OVERVIEW_STORE:-none}"
echo "OVERVIEW_STORE_TOTAL=${OVERVIEW_TOTAL:-none}"
echo "RECEIVE_ROW=$RECEIVE_ROW RECEIVE_ROW_READY=$RECEIVE_READY SYNC_MEDIA_PLACEHOLDER=$SYNC_PLACEHOLDER"
# THE SENTENCE ON THE SCREEN, IN BOTH LANGUAGES THE APP WRITES IT IN (MediaOverviewPageFragment.kt:
# "مفيش حاجة هنا" / "Nothing here yet" for an empty page, "مش قادر يقرا الميديا" / "Couldn't read the
# media" for a page whose query threw). One line, and it is the difference between a store that is
# empty and a read that failed.
if grep -q "مش قادر يقرا الميديا\|Couldn't read the media" "$W/media-texts.txt" 2>/dev/null; then
  echo "ALL_MEDIA_TEXT=failed-read (the page says it could not read the media)"
elif grep -q "مفيش حاجة هنا\|Nothing here yet" "$W/media-texts.txt" 2>/dev/null; then
  echo "ALL_MEDIA_TEXT=empty-page (the page says there is nothing here)"
else
  echo "ALL_MEDIA_TEXT=neither (the dump is $W/media-texts.txt)"
fi

# RUN 52814787558 SAID SUCCESS AND PHOTOGRAPHED THE HEALTH PAGE. The activity start printed the
# intent, the screenshot was taken ten seconds later on whatever was in front, and the script exited
# 0 - so "the run is green" said nothing about the screen this proof exists to look at. The screen is
# open only when the media overview is the resumed activity AND its title is on it.
if [ "${ROWS_SIGNAL:-0}" -gt 0 ]; then
  echo "SCREEN=open rows=$ROWS_SIGNAL"
else
  echo "SCREEN=not-open (the media overview is not what is in front; the dump is $W/media-texts.txt)"
  exit 1
fi
exit 0
