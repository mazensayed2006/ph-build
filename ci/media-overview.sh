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

step "6. the media overview"
adb root >/dev/null 2>&1; sleep 2; adb wait-for-device
adb shell am force-stop "$PKG"; sleep 1
adb shell am start -n "$MEDIA_ACT" 2>&1 | tee "$W/start.txt"
sleep 10
adb exec-out screencap -p > "$W/media-overview.png"; echo "shot: $(wc -c < "$W/media-overview.png") bytes"
dump media
adb shell dumpsys activity activities 2>/dev/null | grep -E "mResumedActivity|topResumedActivity" | head -3 | tee "$W/top.txt"
adb logcat -d -t 400 2>/dev/null | grep -iE "media.overview|MediaOverview|AndroidRuntime|FATAL" | tail -20 | tee "$W/logcat.txt"

# RUN 52814787558 SAID SUCCESS AND PHOTOGRAPHED THE HEALTH PAGE. The activity start printed the
# intent, the screenshot was taken ten seconds later on whatever was in front, and the script exited
# 0 - so "the run is green" said nothing about the screen this proof exists to look at. The screen is
# open only when the media overview is the resumed activity AND its title is on it.
if grep -qiE "MediaOverview|media" "$W/top.txt" && grep -qF "All storage use" "$W/media-texts.txt"; then
  echo "SCREEN=open"
else
  echo "SCREEN=not-open (the media overview is not what is in front; the dump is $W/media-texts.txt)"
  exit 1
fi
exit 0
