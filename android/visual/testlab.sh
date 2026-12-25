#!/usr/bin/env bash
# testlab.sh - one Robo test on Firebase Test Lab: it walks the app on its own,
# screenshots every screen it reaches, and records a video. No test code needed.
#
#   ./testlab.sh --apk app/build/outputs/apk/debug/app-debug.apk --label build-1042 \
#                --project my-firebase-project --bucket gs://my-testlab-bucket
#
# Prerequisites, once, on the machine that runs it (Mazen's):
#   gcloud auth login
#   gcloud config set project <PROJECT_ID>
#   gcloud services enable testing.googleapis.com toolresults.googleapis.com
#   a Cloud Storage bucket for results (gsutil mb gs://<BUCKET>)
#   the project must be on the Blaze plan for physical devices; virtual devices
#   are inside the free Spark quota
#
# Options
#   --apk FILE          the debug APK (required)
#   --label NAME        run name, also the results folder (default: timestamp)
#   --project ID        Google Cloud project id (default: gcloud's current project)
#   --bucket gs://B     results bucket (required for pulling the screenshots back)
#   --device DIM=VAL    gcloud device spec, repeatable
#                       (default: model=Pixel6,version=34,locale=en_US,orientation=portrait)
#   --timeout 15m       Robo timeout (default: 15m, the maximum)
#   --out DIR           where screenshots are copied (default: ./build/testlab/<label>)
set -euo pipefail

APK=""; LABEL=""; PROJECT=""; BUCKET=""; OUT=""; TIMEOUT="15m"
DEVICES=("model=Pixel6,version=34,locale=en_US,orientation=portrait")

while [ $# -gt 0 ]; do
  case "$1" in
    --apk) APK="$2"; shift 2 ;;
    --label) LABEL="$2"; shift 2 ;;
    --project) PROJECT="$2"; shift 2 ;;
    --bucket) BUCKET="$2"; shift 2 ;;
    --device) DEVICES+=("$2"); shift 2 ;;
    --timeout) TIMEOUT="$2"; shift 2 ;;
    --out) OUT="$2"; shift 2 ;;
    -h|--help) sed -n '2,27p' "${BASH_SOURCE[0]}"; exit 0 ;;
    *) echo "unknown option: $1" >&2; exit 2 ;;
  esac
done

command -v gcloud >/dev/null || { echo "gcloud not on PATH" >&2; exit 2; }
[ -f "$APK" ] || { echo "no APK at $APK" >&2; exit 2; }
LABEL="${LABEL:-$(date +%Y%m%d-%H%M%S)}"
OUT="${OUT:-./build/testlab/$LABEL}"
mkdir -p "$OUT"

DEVICE_ARGS=()
for d in "${DEVICES[@]}"; do DEVICE_ARGS+=(--device "$d"); done

PROJECT_ARGS=()
[ -n "$PROJECT" ] && PROJECT_ARGS=(--project "$PROJECT")

BUCKET_ARGS=()
[ -n "$BUCKET" ] && BUCKET_ARGS=(--results-bucket "$BUCKET" --results-dir "$LABEL")

gcloud "${PROJECT_ARGS[@]}" firebase test android run \
  --type robo \
  --app "$APK" \
  "${DEVICE_ARGS[@]}" \
  --timeout "$TIMEOUT" \
  --record-video \
  "${BUCKET_ARGS[@]}" \
  --results-history-name "$LABEL"

if [ -n "$BUCKET" ]; then
  echo
  echo "copying artifacts from $BUCKET/$LABEL"
  gsutil -m -q cp -r "$BUCKET/$LABEL/*" "$OUT/" 2>/dev/null || \
    gcloud storage cp --recursive "$BUCKET/$LABEL/*" "$OUT/" 2>/dev/null || \
    echo "could not copy artifacts; open the run in the Firebase console"
fi

echo
echo "screenshots found:"
find "$OUT" -type f -iname '*screenshot*' | sort | sed 's/^/  /'
echo
echo "they are Robo's annotated screens (what it reached, in crawl order)."
echo "run:      $OUT"
echo "console:  https://console.firebase.google.com/project/${PROJECT:-_}/testlab/histories"
