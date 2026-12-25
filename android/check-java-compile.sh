#!/usr/bin/env bash
# Compile the app's own Java files before the build does.
#
# Two builds in a row failed on things javac finds in a second: a Java property written the Kotlin
# way (`thread.isDaemon = true`), and a class left package-private while another package used it.
# Neither is caught by the other guards, and each one costs a full runner build.
#
# The stubs in java-stubs/ are the Android APIs these files touch, reduced to their signatures. They
# are never compiled into the app: the folder is outside every source set.
#
# Skips loudly when there is no javac on this machine: a guard that cannot run must say so, not pass.
set -u
HERE="$(cd "$(dirname "$0")" && pwd)"

JAVAC="${JAVA_HOME:-}/bin/javac"
if [ ! -x "$JAVAC" ]; then
  JAVAC="$(command -v javac || true)"
fi
if [ -z "$JAVAC" ]; then
  echo "check-java-compile: skipped (no javac on this machine)"
  exit 0
fi

OUT="$(mktemp -d)"
trap 'rm -rf "$OUT"' EXIT

FILES="
$HERE/java/com/devicehealth/app/Endpoints.java
$HERE/java/com/devicehealth/app/ErrorLog.java
$HERE/java/com/devicehealth/app/ErrorUpload.java
$HERE/java/com/devicehealth/app/Crash.java
$HERE/java/com/devicehealth/app/NativeTheme.java
$HERE/java/com/devicehealth/app/NativeMedia.java
$HERE/java/com/devicehealth/app/AvatarSeal.java
$HERE/java/com/devicehealth/app/Ek.java
$HERE/java/com/devicehealth/app/Recovery.java
$HERE/java/com/devicehealth/app/RecoveryBlob.java
$HERE/java/com/devicehealth/app/RecoveryWrite.java
$HERE/java/com/devicehealth/app/RecoveryStore.java
$HERE/java/com/devicehealth/app/RecoveryApi.java
$HERE/java/com/devicehealth/app/RecoverySync.java
"

LOG="$OUT/log.txt"
# shellcheck disable=SC2086
"$JAVAC" -nowarn -d "$OUT/classes" -sourcepath "$HERE/java-stubs:$HERE/java" $FILES >"$LOG" 2>&1
STATUS=$?
if [ $STATUS -ne 0 ]; then
  echo "check-java-compile: REFUSED - the build would fail on this"
  grep -v '^Note:' "$LOG" | head -20
  exit 1
fi

COUNT=$(echo $FILES | wc -w)
echo "check-java-compile: ok ($COUNT file(s) compiled against the stubs)"
