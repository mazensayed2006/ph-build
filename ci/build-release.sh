#!/usr/bin/env bash
# The release build, non-interactive, for the branch this file lives on.
#
# It is what .vscode/tasks.json runs as "Build APK", and it can be run by hand:
#
#     bash ci/build-release.sh
#
# Signing here is a placeholder. The APK this produces is re-signed with the real key by apksigner
# before it is delivered, so the key that matters never has to be on the build machine - and this
# script does not need it. Gradle still wants a keystore for a release build, so:
#
#   PH_KEYSTORE                 path to a keystore to use, if one is around
#   PH_KEYSTORE_PASSWORD        its password
#   PH_KEYSTORE_PASSWORD_FILE   a file holding the password, one line
#   PH_KEY_ALIAS                defaults to "phonehealth"
#
# With PH_KEYSTORE unset, the places a key is known to live are tried
# (/downloads/phone-health/.secrets/phonehealth.jks, then android/phonehealth.jks, which is
# gitignored), and failing both, a throwaway key is made at /tmp/ci-throwaway.jks. Nothing here
# prints a password or writes one anywhere.
#
# Results:
#   /tmp/build.log    everything the build said
#   /tmp/BUILD-OK     the APK's path, size and sha256, on success
#   /tmp/BUILD-FAIL   why it stopped, and the last 120 lines of the log, on failure
set -uo pipefail

REPO="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
LOG=/tmp/build.log
OK=/tmp/BUILD-OK
FAIL=/tmp/BUILD-FAIL
APK="$REPO/android/app/build/outputs/apk/release/app-release.apk"

rm -f "$OK" "$FAIL"
: > "$LOG"

# --- a download that fails is not a test that fails -------------------------------------------
# Maven Central drops a connection often enough that it has cost two runs tonight: the build dies
# with "Could not download ...nativeruntime-dist-compat... / Received status code", which says
# nothing about this tree. A run whose log shows a fetch failure is retried once, and only then is
# it reported.
network_flake() {
  grep -qE 'Could not (download|GET|HEAD)|Received status code (4[0-9][0-9]|5[0-9][0-9])' "$LOG"
}

fail() {
  {
    echo "$*"
    echo
    echo "--- last 120 lines of $LOG ---"
    tail -n 120 "$LOG" 2>/dev/null
  } > "$FAIL"
  echo "BUILD FAILED: $*" >&2
  exit 1
}

# --- the key Gradle signs with (a placeholder: the APK is re-signed later) ----
KS="${PH_KEYSTORE:-}"
KSPASS="${PH_KEYSTORE_PASSWORD:-}"
ALIAS="${PH_KEY_ALIAS:-phonehealth}"

if [ -z "$KS" ] && [ -f /downloads/phone-health/.secrets/phonehealth.jks ]; then
  KS=/downloads/phone-health/.secrets/phonehealth.jks
fi
if [ -z "$KS" ] && [ -f "$REPO/android/phonehealth.jks" ]; then
  KS="$REPO/android/phonehealth.jks"
fi
if [ -z "$KSPASS" ] && [ -n "${PH_KEYSTORE_PASSWORD_FILE:-}" ] && [ -f "${PH_KEYSTORE_PASSWORD_FILE}" ]; then
  KSPASS="$(head -n 1 "$PH_KEYSTORE_PASSWORD_FILE")"
fi
if [ -z "$KSPASS" ] && [ -f /downloads/phone-health/.secrets/ks.pass2 ]; then
  KSPASS="$(head -n 1 /downloads/phone-health/.secrets/ks.pass2)"
fi
if [ -z "$KSPASS" ] && [ -f "$REPO/android/phonehealth.pass" ]; then
  KSPASS="$(head -n 1 "$REPO/android/phonehealth.pass")"
fi

if [ -n "$KS" ] && [ -f "$KS" ]; then
  if [ -z "$KSPASS" ]; then
    fail "the keystore is at $KS but its password is not: set PH_KEYSTORE_PASSWORD or PH_KEYSTORE_PASSWORD_FILE."
  fi
  echo "signing with the keystore at $KS" >> "$LOG"
else
  # A release build needs something to sign with. This one is thrown away: the APK is re-signed with
  # the real key before it is delivered, so the key that matters is never on the build machine.
  THROWAWAY=/tmp/ci-throwaway.jks
  THROWAWAY_PASS=ci-throwaway
  if [ ! -f "$THROWAWAY" ]; then
    command -v keytool >/dev/null 2>&1 || fail "no keytool (it comes with the JDK), and no keystore to sign with."
    rm -f "$THROWAWAY"
    keytool -genkeypair -keystore "$THROWAWAY" -storepass "$THROWAWAY_PASS" -keypass "$THROWAWAY_PASS" \
      -alias phonehealth -keyalg RSA -keysize 2048 -validity 10000 \
      -dname "CN=phone-health ci, O=phone-health, C=EG" >> "$LOG" 2>&1 \
      || fail "could not make the throwaway keystore (see $LOG)"
    echo "made a throwaway keystore at $THROWAWAY: the APK is re-signed before delivery" >> "$LOG"
  fi
  KS="$THROWAWAY"
  KSPASS="$THROWAWAY_PASS"
  ALIAS=phonehealth
fi

export PH_KEYSTORE="$KS"
export PH_KEYSTORE_PASSWORD="$KSPASS"
export PH_KEY_ALIAS="$ALIAS"

# --- the SDK -----------------------------------------------------------------
if [ -d /home/codespace/android-sdk ]; then
  export ANDROID_HOME=/home/codespace/android-sdk
elif [ -d "$HOME/android-sdk" ]; then
  export ANDROID_HOME="$HOME/android-sdk"
elif [ -n "${ANDROID_HOME:-}" ] && [ -d "${ANDROID_HOME}" ]; then
  export ANDROID_HOME
elif [ -n "${ANDROID_SDK_ROOT:-}" ] && [ -d "${ANDROID_SDK_ROOT}" ]; then
  export ANDROID_HOME="$ANDROID_SDK_ROOT"
else
  fail "no Android SDK: expected /home/codespace/android-sdk or ANDROID_HOME. android/devcontainer-setup.sh installs it."
fi
export ANDROID_SDK_ROOT="$ANDROID_HOME"

printf 'sdk.dir=%s\n' "$ANDROID_HOME" > "$REPO/android/local.properties" \
  || fail "cannot write $REPO/android/local.properties"

cd "$REPO/android" || fail "cannot enter $REPO/android"

{
  echo "== $(date -Is)"
  echo "== branch $(git rev-parse --abbrev-ref HEAD) at $(git rev-parse --short HEAD)"
  echo "== sdk $ANDROID_HOME"
  echo "== keystore $KS (alias $ALIAS) - re-signed after this build"
} >> "$LOG"

# --- the harness -------------------------------------------------------------
# Every layout inflated, every declared activity launched, every navigation graph walked, the send
# path built with fakes - on the JVM, before an APK exists. A failure here is a crash that would
# have reached the phone, found in two minutes instead of after a build, an install and a tap.
# android/HARNESS.md is the why; android/harness.sh is the runner.
echo "== harness (android/harness.sh --variant debug)" >> "$LOG"
# debug, not release: this module has no :app:testReleaseUnitTest task at all, and the harness tests
# are the same sources in every variant. The APK this script then builds is still the release one.
harness_run() {
  bash "$REPO/android/harness.sh" --variant debug --quiet >> "$LOG" 2>&1
}
if ! harness_run; then
  if network_flake; then
    echo "== harness: a dependency download failed, not a test - retrying once" >> "$LOG"
    if ! harness_run; then
      fail "the JVM harness failed after a retry: $REPO/android/app/build/harness/report.txt"
    fi
  else
    fail "the JVM harness failed: $REPO/android/app/build/harness/report.txt"
  fi
fi

# What the harness excused, on a green run too. An excused case is a screen this APK ships that the
# harness did not exercise, so it is printed here where a person reads it, not left in the report
# file: "10 checked, 0 failed" and "10 checked, 0 failed, 64 excused" are different builds.
REPORT="$REPO/android/app/build/harness/report.txt"
if [ -f "$REPORT" ]; then
  # everything the report says about coverage, minus the stack dumps: the per-section counts, the
  # EXCUSED block with its reasons, and the STALE and SKIPPED lines, which were invisible before
  SUMMARY="$(awk '/^STACKS$/{skip=1;next} /^harness /{skip=0} !skip' "$REPORT" || true)"
  if [ -n "$SUMMARY" ]; then
    printf '%s\n' "$SUMMARY" | tee -a "$LOG"
  fi
fi

# --- the build ---------------------------------------------------------------
echo "building: $(git rev-parse --short HEAD) on $(git rev-parse --abbrev-ref HEAD)"
gradle :app:assembleRelease -Pabi=arm64-v8a --no-daemon --console=plain \
  -Dorg.gradle.jvmargs='-Xmx6g -XX:MaxMetaspaceSize=1g -Dfile.encoding=UTF-8' 2>&1 | tee -a "$LOG"
status=${PIPESTATUS[0]}
if [ "$status" -ne 0 ] && network_flake; then
  echo "== assembleRelease: a dependency download failed, not the code - retrying once" >> "$LOG"
  gradle :app:assembleRelease -Pabi=arm64-v8a --no-daemon --console=plain \
    -Dorg.gradle.jvmargs='-Xmx6g -XX:MaxMetaspaceSize=1g -Dfile.encoding=UTF-8' 2>&1 | tee -a "$LOG"
  status=${PIPESTATUS[0]}
fi

if [ "$status" -ne 0 ]; then
  fail "gradle exited $status"
fi
if [ ! -f "$APK" ]; then
  fail "gradle exited 0 but there is no APK at $APK"
fi

{
  echo "$APK"
  echo "$(wc -c < "$APK" | tr -d ' ') bytes"
  echo "sha256 $(sha256sum "$APK" | cut -d' ' -f1)"
} > "$OK"

cat "$OK"
