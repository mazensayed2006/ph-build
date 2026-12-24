#!/usr/bin/env bash
# The release build, non-interactive, for the branch this file lives on.
#
# It is what .vscode/tasks.json runs as "Build APK", and it can be run by hand:
#
#     bash ci/build-release.sh
#
# Signing is not optional. Android refuses an update signed with a different key, so a build that
# cannot find the key that signed every build he has installed stops here instead of producing an
# APK signed with something else - or with nothing.
#
#   PH_KEYSTORE                 path to phonehealth.jks
#   PH_KEYSTORE_PASSWORD        its password
#   PH_KEYSTORE_PASSWORD_FILE   a file holding the password, one line
#   PH_KEY_ALIAS                defaults to "phonehealth"
#
# With none of them set, the places the key is known to live are tried in order:
#
#   /downloads/phone-health/.secrets/phonehealth.jks   where this tree was built before
#   android/phonehealth.jks                            gitignored, so it is never committed
#
# and the password from the .secrets/ks.pass2 or android/phonehealth.pass beside it. Nothing here
# prints the password or writes it anywhere.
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

# --- the key that signs it ---------------------------------------------------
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

if [ -z "$KS" ] || [ ! -f "$KS" ]; then
  fail "no keystore found: set PH_KEYSTORE (with PH_KEYSTORE_PASSWORD), or put phonehealth.jks at android/phonehealth.jks. Not building: an APK signed with a different key cannot update the one already on his phone."
fi
if [ -z "$KSPASS" ]; then
  fail "the keystore is at $KS but its password is not: set PH_KEYSTORE_PASSWORD or PH_KEYSTORE_PASSWORD_FILE."
fi

export PH_KEYSTORE="$KS"
export PH_KEYSTORE_PASSWORD="$KSPASS"
export PH_KEY_ALIAS="$ALIAS"

# --- the SDK -----------------------------------------------------------------
if [ -d /home/codespace/android-sdk ]; then
  export ANDROID_HOME=/home/codespace/android-sdk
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

cd "$REPO" || fail "cannot enter $REPO"

{
  echo "== $(date -Is)"
  echo "== branch $(git rev-parse --abbrev-ref HEAD) at $(git rev-parse --short HEAD)"
  echo "== sdk $ANDROID_HOME"
  echo "== keystore $KS (alias $ALIAS)"
} >> "$LOG"

# --- the build ---------------------------------------------------------------
echo "building: $(git rev-parse --short HEAD) on $(git rev-parse --abbrev-ref HEAD)"
gradle :app:assembleRelease -Pabi=arm64-v8a --no-daemon --console=plain \
  -Dorg.gradle.jvmargs='-Xmx6g -XX:MaxMetaspaceSize=1g -Dfile.encoding=UTF-8' 2>&1 | tee -a "$LOG"
status=${PIPESTATUS[0]}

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
