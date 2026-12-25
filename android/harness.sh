#!/usr/bin/env bash
# The JVM harness: every layout inflated, every declared activity launched, every navigation graph
# walked, the send path built with fakes. No device, no emulator, no account, no APK.
#
#   bash android/harness.sh                        # run it (release variant, all harness tests)
#   bash android/harness.sh --variant debug        # the debug variant: same tests, no release signing
#   bash android/harness.sh --test 'com.devicehealth.app.harness.NavigationGraphTest'
#   bash android/harness.sh --accept-baseline      # after reading the report: record what it found
#   bash android/harness.sh --quiet                # for check-all.sh and the build: no report dump
#
# The exit status is the tests' own. android/HARNESS.md says what each test catches and what the
# baseline may and may not excuse.
set -uo pipefail

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO="$(cd "$HERE/.." && pwd)"
REPORT_DIR="$HERE/app/build/harness"
BASELINE="$HERE/harness/baseline.tsv"

VARIANT=debug
FILTER='com.devicehealth.app.harness.*'
QUIET=0
ACCEPT=0

while [ $# -gt 0 ]; do
  case "$1" in
    --variant) VARIANT="$2"; shift 2 ;;
    --test) FILTER="$2"; shift 2 ;;
    --quiet) QUIET=1; shift ;;
    --accept-baseline) ACCEPT=1; shift ;;
    -h|--help) sed -n '2,16p' "${BASH_SOURCE[0]}"; exit 0 ;;
    *) echo "unknown option: $1" >&2; exit 2 ;;
  esac
done

say() { [ "$QUIET" -eq 1 ] || printf '%s\n' "$*"; }

case "$VARIANT" in
  release) TASK=":app:testReleaseUnitTest"; TASK_NAME="testReleaseUnitTest" ;;
  debug) TASK=":app:testDebugUnitTest"; TASK_NAME="testDebugUnitTest" ;;
  *) echo "unknown variant: $VARIANT (release or debug)" >&2; exit 2 ;;
esac

# --- the Android SDK -----------------------------------------------------------------------------
# The same places ci/build-release.sh looks, in the same order: the harness compiles the app, so it
# needs the same SDK.
if [ -d /home/codespace/android-sdk ]; then
  export ANDROID_HOME=/home/codespace/android-sdk
elif [ -d "$HOME/android-sdk" ]; then
  export ANDROID_HOME="$HOME/android-sdk"
elif [ -n "${ANDROID_HOME:-}" ] && [ -d "${ANDROID_HOME}" ]; then
  export ANDROID_HOME
elif [ -n "${ANDROID_SDK_ROOT:-}" ] && [ -d "${ANDROID_SDK_ROOT}" ]; then
  export ANDROID_HOME="$ANDROID_SDK_ROOT"
else
  echo "harness: no Android SDK (expected /home/codespace/android-sdk or ANDROID_HOME)." >&2
  echo "         android/devcontainer-setup.sh installs it; the harness did NOT run." >&2
  exit 2
fi
export ANDROID_SDK_ROOT="$ANDROID_HOME"
printf 'sdk.dir=%s\n' "$ANDROID_HOME" > "$HERE/local.properties"

if ! command -v gradle >/dev/null 2>&1; then
  echo "harness: no gradle on PATH. AGP 9.4 needs Gradle 9.6; the harness did NOT run." >&2
  exit 2
fi

# --- which unit-test task this module actually has ----------------------------------------------
# AGP creates a unit-test task per build type it considers testable, and this module only has the
# debug one: asking for :app:testReleaseUnitTest dies inside Gradle with "Cannot locate tasks that
# match", which is a task-selection error and not a test result. So the task is looked up first and
# a missing one is said out loud, in this script's own words, before anything runs.
# stderr is kept, not thrown away: when Gradle cannot configure the project at all this command
# produces no task list, and a build that then says "no unit-test task to run" hides the one line
# that explains why.
TASKS="$( (cd "$HERE" && gradle :app:tasks --all --console=plain) 2>&1 )"
if [ -z "$TASKS" ] || ! printf '%s\n' "$TASKS" | grep -qE "^test[A-Za-z]*UnitTest"; then
  echo "harness: Gradle listed no unit-test task. What it said:" >&2
  printf '%s\n' "$TASKS" | tail -n 40 >&2
fi
if [ -n "$TASKS" ] && ! printf '%s\n' "$TASKS" | grep -qE "^${TASK_NAME}([[:space:]]|$)"; then
  AVAILABLE="$(printf '%s\n' "$TASKS" | grep -oE "^test[A-Za-z]*UnitTest" | sort -u | tr '\n' ' ')"
  if printf '%s\n' "$TASKS" | grep -qE "^testDebugUnitTest([[:space:]]|$)"; then
    echo "harness: this module has no $TASK_NAME task (Gradle has: ${AVAILABLE:-none})." >&2
    echo "harness: the tests are the same in every variant, so the debug one runs instead." >&2
    VARIANT=debug
    TASK=":app:testDebugUnitTest"
    TASK_NAME="testDebugUnitTest"
  else
    echo "harness: no unit-test task to run (Gradle has: ${AVAILABLE:-none})." >&2
    echo "harness: the harness did NOT run." >&2
    exit 2
  fi
fi

# --- a clean report for this run ----------------------------------------------------------------
rm -rf "$REPORT_DIR"

# The daemon needs more heap than android/gradle.properties gives it: that file is written for the
# 2 GB laptop box and sets 1 GiB, and the Kotlin compiler runs inside the daemon (in-process), so a
# harness run there dies with OutOfMemoryError before a single test starts. This keeps the caller's
# value when one is set.
export GRADLE_OPTS="${GRADLE_OPTS:--Dorg.gradle.jvmargs=-Xmx4g -XX:MaxMetaspaceSize=1g}"

GRADLE_ARGS=("$TASK" "--tests" "$FILTER" "--console=plain")
if [ "${CI:-}" != "" ]; then
  GRADLE_ARGS+=("--no-daemon")
fi

say "harness: $TASK --tests $FILTER"
(cd "$HERE" && gradle "${GRADLE_ARGS[@]}")
status=$?

if [ -f "$REPORT_DIR/report.txt" ] && [ "$QUIET" -eq 0 ]; then
  echo
  cat "$REPORT_DIR/report.txt"
fi

if [ "$ACCEPT" -eq 1 ]; then
  # Everything this run found, plus every entry the baseline already had, with the reviewed notes
  # kept. A case that failed here with an exception class a human accepted is the only thing that
  # ends up in the file; the report above is what they read first.
  tmp="$BASELINE.new"
  grep '^#' "$BASELINE" > "$tmp"
  printf '\n' >> "$tmp"
  cat "$BASELINE" "$REPORT_DIR"/suggest-*.tsv 2>/dev/null \
    | grep -v '^#' \
    | grep -v '^[[:space:]]*$' \
    | sed 's/[[:space:]]*$//' \
    | awk -F'\t' 'NF >= 3 { key = $1 "\t" $2; if (!(key in seen)) { seen[key] = 1; print } }' \
    | sort >> "$tmp"
  mv "$tmp" "$BASELINE"
  echo "harness: baseline written to $BASELINE - review it with: git diff -- $BASELINE"
fi

if [ "$status" -ne 0 ]; then
  echo "harness: FAILED ($TASK)" >&2
  if [ -f "$REPORT_DIR/report.txt" ] && [ "$QUIET" -eq 1 ]; then
    echo "harness: the report is at $REPORT_DIR/report.txt" >&2
  fi
  exit "$status"
fi

echo "harness: passed"
