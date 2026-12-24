#!/usr/bin/env bash
# visual.sh - screenshot every screen of this Android app at several sizes,
# name each image by screen + size, and diff the run against a previous one.
#
# Runs on the JVM: no emulator, no device, no account. It drives the
# VisualScreensTest that ships next to this script (drop it into
# app/src/test/java/<your/package>/).
#
#   ./visual.sh --label build-1042
#   ./visual.sh --label build-1043 --previous build/visual-runs/build-1042
#
# Options
#   --label NAME          run name; images land in <out>/NAME (default: timestamp)
#   --previous DIR        compare against an earlier run directory
#   --screens FILE        one activity per line (default: ./visual-screens.txt)
#   --sizes "a,b,c"       Robolectric qualifiers (default: 360dp phone, 411dp phone, 800dp tablet)
#   --out DIR             root for runs (default: <project>/build/visual-runs)
#   --project DIR         project root (default: the directory you run it from)
#   --task TASK           gradle task (default: :app:testDebugUnitTest)
set -euo pipefail

LABEL=""; PREVIOUS=""; SCREENS_FILE=""; SIZES=""; OUT_ROOT=""; PROJECT_DIR=""
GRADLE_TASK=":app:testDebugUnitTest"
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

while [ $# -gt 0 ]; do
  case "$1" in
    --label) LABEL="$2"; shift 2 ;;
    --previous) PREVIOUS="$2"; shift 2 ;;
    --screens) SCREENS_FILE="$2"; shift 2 ;;
    --sizes) SIZES="$2"; shift 2 ;;
    --out) OUT_ROOT="$2"; shift 2 ;;
    --project) PROJECT_DIR="$2"; shift 2 ;;
    --task) GRADLE_TASK="$2"; shift 2 ;;
    -h|--help) sed -n '2,22p' "${BASH_SOURCE[0]}"; exit 0 ;;
    *) echo "unknown option: $1" >&2; exit 2 ;;
  esac
done

PROJECT_DIR="${PROJECT_DIR:-$PWD}"
[ -d "$PROJECT_DIR" ] || { echo "no project at $PROJECT_DIR" >&2; exit 2; }
LABEL="${LABEL:-$(date +%Y%m%d-%H%M%S)}"
SCREENS_FILE="${SCREENS_FILE:-}"
if [ -z "$SCREENS_FILE" ]; then
  for cand in "$PROJECT_DIR/visual/visual-screens.txt" "$PROJECT_DIR/visual-screens.txt"; do
    if [ -f "$cand" ]; then SCREENS_FILE="$cand"; break; fi
  done
fi
SCREENS_FILE="${SCREENS_FILE:-$PROJECT_DIR/visual/visual-screens.txt}"
SCREENS="$(grep -v '^[[:space:]]*#' "$SCREENS_FILE" 2>/dev/null | grep -v '^[[:space:]]*$' | tr -d ' \t\r' | paste -sd, -)"
OUT_ROOT="${OUT_ROOT:-$PROJECT_DIR/build/visual-runs}"
SIZES="${SIZES:-w360dp-h780dp-xxhdpi,w411dp-h891dp-420dpi,w800dp-h1280dp-mdpi}"
RUN_DIR="$OUT_ROOT/$LABEL"

[ -f "$SCREENS_FILE" ] || { echo "missing screens file: $SCREENS_FILE" >&2; exit 2; }
[ -n "$SCREENS" ] || { echo "no screens listed in $SCREENS_FILE" >&2; exit 2; }

if [ -z "${JAVA_HOME:-}" ]; then
  command -v java >/dev/null || { echo "no java on PATH and JAVA_HOME unset" >&2; exit 2; }
fi
if [ -z "${ANDROID_HOME:-}" ] && [ -z "${ANDROID_SDK_ROOT:-}" ]; then
  if [ -f "$PROJECT_DIR/local.properties" ]; then
    ANDROID_HOME="$(sed -n 's/^sdk\.dir=//p' "$PROJECT_DIR/local.properties")"
    export ANDROID_HOME
  elif [ -d "$HOME/Android/Sdk" ]; then
    export ANDROID_HOME="$HOME/Android/Sdk"
  else
    echo "set ANDROID_HOME (or sdk.dir in local.properties)" >&2; exit 2
  fi
fi

GRADLE="$PROJECT_DIR/gradlew"
[ -x "$GRADLE" ] || GRADLE="$(command -v gradle || true)"
[ -n "$GRADLE" ] || { echo "no gradlew and no gradle on PATH" >&2; exit 2; }

echo "run:      $RUN_DIR"
echo "screens:  $SCREENS"
echo "sizes:    $SIZES"
echo

( cd "$PROJECT_DIR" && "$GRADLE" --console=plain "$GRADLE_TASK" \
    -PvisualOut="$RUN_DIR" -PvisualScreens="$SCREENS" -PvisualSizes="$SIZES" )

COUNT=$(find "$RUN_DIR" -maxdepth 1 -name '*.png' | wc -l | tr -d ' ')
echo
echo "$COUNT images in $RUN_DIR"
find "$RUN_DIR" -maxdepth 1 -name '*.png' -printf '%f\n' | sort | sed 's/^/  /'

if [ -n "$PREVIOUS" ]; then
  echo
  python3 "$HERE/compare.py" --current "$RUN_DIR" --previous "$PREVIOUS" || true
fi
