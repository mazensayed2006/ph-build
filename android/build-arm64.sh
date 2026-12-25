#!/usr/bin/env bash
# Build the arm64 release APK on any machine, signed with the app's own key.
#
#   android/build-arm64.sh /path/to/phonehealth.jks /path/to/ks.pass2
#
# Why this exists: the signing key used to be read from one absolute path inside the Codespace
# (/downloads/phone-health/.secrets), so a build anywhere else had no key at all. app/build.gradle
# now reads PH_KEYSTORE / PH_KEYSTORE_PASSWORD / PH_KEY_ALIAS from the environment, and this script
# is the one line that fills them in. The key stays outside the repository: keep the .jks and the
# file holding its password wherever you keep secrets, and pass their paths here.
#
# Codemagic does the same thing from its own signing identity (codemagic.yaml); this script is for a
# fresh Codespace, a laptop, or any other box with the Android SDK and Gradle 9.6.
set -euo pipefail

KS="${1:-}"
PASSFILE="${2:-}"
if [ -z "$KS" ] || [ -z "$PASSFILE" ]; then
  echo "usage: $0 /path/to/phonehealth.jks /path/to/ks.pass2" >&2
  exit 2
fi
[ -f "$KS" ] || { echo "no keystore at $KS" >&2; exit 2; }
[ -f "$PASSFILE" ] || { echo "no password file at $PASSFILE" >&2; exit 2; }

export PH_KEYSTORE="$KS"
export PH_KEYSTORE_PASSWORD="$(head -1 "$PASSFILE")"
export PH_KEY_ALIAS="${PH_KEY_ALIAS:-phonehealth}"

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$HERE"

echo "keystore: $PH_KEYSTORE (alias $PH_KEY_ALIAS)"
# The two positional arguments are the keystore and the password file, already turned into
# environment variables above. They have to be consumed here: left in "$@" they reach gradle as
# extra arguments, and gradle reads a path as a task name and dies with
#   Task '/path/phonehealth.jks' not found in root project 'phone-health'
shift 2
gradle :app:assembleRelease -Pabi=arm64-v8a --no-daemon "$@"

APK="$(ls -1t app/build/outputs/apk/release/*.apk | head -1)"
echo "APK: $APK"
ls -l "$APK"
APKSIGNER="$(ls -d "${ANDROID_SDK_ROOT:-${ANDROID_HOME:-/usr/lib/android-sdk}}"/build-tools/*/apksigner 2>/dev/null | tail -1 || true)"
if [ -n "$APKSIGNER" ]; then
  # the fingerprint must be 81:BB:37:E6:…:CC:6E, or Android will refuse the update
  "$APKSIGNER" verify --print-certs "$APK" | head -5
fi
