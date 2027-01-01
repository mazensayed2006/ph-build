#!/usr/bin/env bash
# OURS: does the media overview list media, asked on the emulator without a phone and without a peer.
#
# WHY THIS EXISTS. `ci/media-overview.sh` seeds by picking a picture in the composer, and it cannot:
# a CI account is a throwaway with no peer, so it has no conversation to open, so there is no composer
# to attach from - the run stops at `SEED=failed:no-attach-control` with nothing tapped. This script
# seeds the STORE instead of the UI: one recipient, one thread, one message and one attachment row,
# written straight into the database the app already made, then the media overview is opened and
# photographed.
#
# WHAT THIS PROVES, AND WHAT IT DOES NOT. It proves the READ path: MediaTable's query over real rows
# in the real schema, drawn by the real screen. It says nothing about the ATTACH path - picking a
# picture in the composer and uploading it is still unproven until a build with the attach diagnostics
# runs on his phone. Do not read a green here as "sending media works".
#
# EMULATOR ONLY, BY CONSTRUCTION. It refuses to run unless `ro.kernel.qemu` is 1, and it writes to
# /data/data/<pkg>/databases with adb root - neither of which is a real phone's path. There is no
# environment variable that turns that off, on purpose.
#
# NO APP CODE IS TOUCHED. This is a CI script: it installs a release APK, writes rows the app itself
# would have written, and reads the screen. Nothing in the app or in the release path changes.
#
# Env: PH_CI_USER, PH_CI_PASS, APK, OUT (default media-seed-artifacts).
# Prints SEED= and SCREEN= lines. Exit 0 means "the run happened", not "the screen listed media" -
# SCREEN is the answer, and it is red when the page is empty or not in front.
set -uo pipefail
HERE=$(cd "$(dirname "$0")" && pwd)
W="${OUT:-media-seed-artifacts}"; mkdir -p "$W"
PKG=com.devicehealth.app
MEDIA_ACT="$PKG/org.thoughtcrime.securesms.mediaoverview.MediaOverviewActivity"
step(){ echo; echo "== $*"; }
dump(){ adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml "$W/$1.xml" >/dev/null 2>&1; python3 "$HERE/ui.py" texts "$W/$1.xml" > "$W/$1-texts.txt" 2>/dev/null; echo "--- $1"; head -30 "$W/$1-texts.txt"; }
finish(){ echo "SEED=$1"; exit 0; }

step "0. emulator, or nothing"
QEMU=$(adb shell getprop ro.kernel.qemu 2>/dev/null | tr -d '\r')
if [ "$QEMU" != "1" ]; then
  echo "FAIL ro.kernel.qemu='$QEMU' - this script writes the app's database with adb root and only runs on an emulator"
  finish "refused:not-an-emulator"
fi
echo "emulator: $(adb shell getprop ro.product.model | tr -d '\r')"

step "1. install"
adb install -r "$APK" || { echo "FAIL the APK did not install"; finish "no-install"; }

step "2. sign in"
# shellcheck source=ci-account.sh
. "$HERE/ci-account.sh"

# TAKE BACK WHAT THIS RUN MADE (Main, 1/1 13:56). ci_account records the id of every account it
# registers; this hands exactly those ids back to POST /api/admin/ci-cleanup on the way out, whether
# the proof passed or failed. rc is captured first so a cleanup that cannot reach the route never
# turns a green proof red - the cleanup prints its own line and the verdict stays the proof's.
trap 'rc=$?; ci_cleanup_registered || true; exit $rc' EXIT
if ! ci_account; then echo "FAIL no account signed in"; finish "no-account"; fi
PH_CI_USER="$PH_CI_USER" PH_CI_PASS="$PH_CI_PASS" W="$W/setup" bash "$HERE/setup-fresh-install.sh" > "$W/setup.txt" 2>&1
SETUP=$?; echo "setup exit $SETUP"; tail -12 "$W/setup.txt"
[ "$SETUP" -eq 0 ] || finish "no-signin"

step "3. open the app once, so the store exists"
adb shell am force-stop "$PKG"; adb shell am start -n "$PKG/.NativeHealthActivity" >/dev/null 2>&1; sleep 12
adb root >/dev/null 2>&1; sleep 2; adb wait-for-device

step "4. a picture for the row to point at"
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
adb shell mkdir -p "/data/data/$PKG/files/media-seed" 2>/dev/null
adb push "$W/seed.png" "/data/data/$PKG/files/media-seed/seed.png" >/dev/null || { echo "FAIL the picture did not push"; finish "no-picture"; }

step "5. pull the store"
rm -rf "$W/db"; mkdir -p "$W/db"
adb pull "/data/data/$PKG/databases/" "$W/db" >/dev/null 2>&1 || { echo "FAIL the database did not pull"; finish "no-db"; }
ls -l "$W/db" | head -10

step "6. write one recipient, one thread, one message, one attachment"
python3 "$HERE/seed_media_rows.py" "$W/db" "$PKG" "$W/seed.png" > "$W/seed-rows.txt" 2>&1
ROWS=$?; cat "$W/seed-rows.txt"
[ "$ROWS" -eq 0 ] || finish "no-rows"

step "7. put it back, as the app's own user"
APP_UID=$(adb shell stat -c '%u:%g' "/data/data/$PKG" 2>/dev/null | tr -d '\r')
[ -n "$APP_UID" ] || { echo "FAIL could not read the app's uid"; finish "no-uid"; }
adb shell am force-stop "$PKG"; sleep 2
adb push "$W/db/." "/data/data/$PKG/databases/" >/dev/null || { echo "FAIL the database did not push back"; finish "push-back-failed"; }
adb shell rm -f "/data/data/$PKG/databases/"*-wal "/data/data/$PKG/databases/"*-shm 2>/dev/null
adb shell chown -R "$APP_UID" "/data/data/$PKG/databases" "/data/data/$PKG/files/media-seed" 2>/dev/null
adb shell chmod -R 771 "/data/data/$PKG/databases" 2>/dev/null
echo "database returned, owner $APP_UID"

step "8. open the media overview"
adb shell am force-stop "$PKG"; sleep 1
adb shell am start -n "$MEDIA_ACT" 2>&1 | tee "$W/start.txt"
sleep 12
adb exec-out screencap -p > "$W/media-overview.png"; echo "shot: $(wc -c < "$W/media-overview.png") bytes"
dump media
adb shell dumpsys activity activities 2>/dev/null | grep -E "mResumedActivity|topResumedActivity" | head -3 | tee "$W/top.txt"

# THE ANSWER IS THE SCREEN, NOT THE EXIT CODE. Three things have to be true together: the media
# overview is what is in front, its title is on it, and the empty line is NOT - because a page that
# says "Nothing here yet" over rows that exist is the defect this exists to catch.
EMPTY=0
grep -qE "Nothing here yet|مفيش حاجة هنا" "$W/media-texts.txt" && EMPTY=1
IN_FRONT=0
grep -qiE "MediaOverview|media" "$W/top.txt" && IN_FRONT=1
TITLED=0
grep -qF "All storage use" "$W/media-texts.txt" && TITLED=1
TILES=$(grep -cE "text=.*(kB|MB|KB|\.jpg|\.png|Dec |Jan )" "$W/media-texts.txt" 2>/dev/null || echo 0)
echo "in_front=$IN_FRONT titled=$TITLED empty_line=$EMPTY tiles=$TILES"

if [ "$IN_FRONT" -eq 1 ] && [ "$TITLED" -eq 1 ] && [ "$EMPTY" -eq 0 ] && [ "$TILES" -gt 0 ]; then
  echo "SEED=ok"
  echo "SCREEN=listing rows=$TILES"
  exit 0
fi
echo "SEED=ok"
echo "SCREEN=empty in_front=$IN_FRONT titled=$TITLED empty_line=$EMPTY tiles=$TILES (dump: $W/media-texts.txt)"
exit 1
