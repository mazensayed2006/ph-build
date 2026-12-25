#!/usr/bin/env bash
# device-shots.sh - the same screenshots from a real emulator or a USB phone
# through adb. Unlimited and free; needs Android Studio's emulator on the
# machine that runs it. Nothing here touches the network.
#
#   ./device-shots.sh --label build-1042 --serial emulator-5554
#   ./device-shots.sh --label build-1042 --start-avd Pixel_6_API_34
#
# Options
#   --label NAME        run name (default: timestamp)
#   --screens FILE      one component per line, e.g. com.devicehealth.wiring/.MainActivity
#                       (default: ./visual-device-screens.txt)
#   --sizes "a,b,c"     WxH@dpi list (default: 1080x2340@420,720x1600@320,800x1280@213)
#   --serial SERIAL     adb serial (default: the only connected device)
#   --start-avd NAME    boot this AVD first and shut it down at the end
#   --out DIR           where images go (default: ./build/visual-runs-device)
#   --settle SECONDS    wait after launching each screen (default: 2)
set -euo pipefail

LABEL=""; SCREENS_FILE="./visual-device-screens.txt"; SIZES="1080x2340@420,720x1600@320,800x1280@213"
SERIAL=""; AVD=""; OUT="./build/visual-runs-device"; SETTLE="2"
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

while [ $# -gt 0 ]; do
  case "$1" in
    --label) LABEL="$2"; shift 2 ;;
    --screens) SCREENS_FILE="$2"; shift 2 ;;
    --sizes) SIZES="$2"; shift 2 ;;
    --serial) SERIAL="$2"; shift 2 ;;
    --start-avd) AVD="$2"; shift 2 ;;
    --out) OUT="$2"; shift 2 ;;
    --settle) SETTLE="$2"; shift 2 ;;
    -h|--help) sed -n '2,20p' "${BASH_SOURCE[0]}"; exit 0 ;;
    *) echo "unknown option: $1" >&2; exit 2 ;;
  esac
done

command -v adb >/dev/null || { echo "adb not on PATH" >&2; exit 2; }
LABEL="${LABEL:-$(date +%Y%m%d-%H%M%S)}"
RUN_DIR="$OUT/$LABEL"
mkdir -p "$RUN_DIR"

if [ -n "$AVD" ]; then
  echo "booting $AVD"
  emulator -avd "$AVD" -no-snapshot-save -no-boot-anim -netdelay none -netspeed full >/dev/null 2>&1 &
  until [ -n "$(adb devices | awk 'NR>1 && $2=="device"{print $1}')" ]; do sleep 2; done
  adb wait-for-device
  until [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ]; do sleep 2; done
fi

if [ -z "$SERIAL" ]; then
  SERIAL="$(adb devices | awk 'NR>1 && $2=="device"{print $1; exit}')"
  [ -n "$SERIAL" ] || { echo "no device: start an emulator or plug a phone" >&2; exit 2; }
fi
ADB="adb -s $SERIAL"

restore() {
  $ADB shell wm size reset >/dev/null 2>&1 || true
  $ADB shell wm density reset >/dev/null 2>&1 || true
  if [ -n "$AVD" ]; then adb -s "$SERIAL" emu kill >/dev/null 2>&1 || true; fi
}
trap restore EXIT

[ -f "$SCREENS_FILE" ] || { echo "missing screens file: $SCREENS_FILE" >&2; exit 2; }

for size in ${SIZES//,/ }; do
  wh="${size%@*}"; dpi="${size#*@}"
  w="${wh%x*}"; h="${wh#*x}"
  $ADB shell wm size "${w}x${h}" >/dev/null
  $ADB shell wm density "$dpi" >/dev/null
  sleep 1
  while IFS= read -r line; do
    case "$line" in ''|'#'*) continue ;; esac
    comp="$(echo "$line" | tr -d ' \t\r')"
    name="$(echo "$comp" | sed 's#.*[/.]##; s/Activity$//' | tr '[:upper:]' '[:lower:]')"
    $ADB shell am force-stop "${comp%%/*}" >/dev/null 2>&1 || true
    $ADB shell am start -W -n "$comp" >/dev/null
    sleep "$SETTLE"
    $ADB exec-out screencap -p > "$RUN_DIR/${name}__${w}x${h}-${dpi}.png"
    echo "  ${name}__${w}x${h}-${dpi}.png"
  done < "$SCREENS_FILE"
done

echo
echo "$(find "$RUN_DIR" -maxdepth 1 -name '*.png' | wc -l | tr -d ' ') images in $RUN_DIR"
echo "compare with: python3 $HERE/compare.py --current $RUN_DIR --previous <earlier run>"
