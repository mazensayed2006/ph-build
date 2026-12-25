#!/usr/bin/env bash
# The Android SDK for a fresh Codespace, so a new one builds with nothing downloaded by hand.
#
# Idempotent: an SDK that is already there is left alone, and only the packages that are missing are
# installed. Running it again after a rebuild is a no-op.
#
# It is what .devcontainer/devcontainer.json runs as postCreateCommand, and it can be run by hand on
# any machine that has a JDK and nothing else: bash android/devcontainer-setup.sh
set -euo pipefail

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$HOME/android-sdk}}"
CMDLINE="$SDK/cmdline-tools/latest"

TOOLS_URL="https://dl.google.com/android/repository/commandlinetools-linux-17093898_latest.zip"
TOOLS_SIZE=172115615
TOOLS_SHA1="004febf4fc1c08a429c3a8bb9811ce5b48c69652"

PACKAGES=(
  "platforms;android-37.0"
  "build-tools;37.0.0"
  "platform-tools"
  "ndk;27.0.12077973"
)

say() { printf '%s\n' "$*"; }

# unzip is the one thing a bare image may not have.
if ! command -v unzip >/dev/null 2>&1; then
  say "unzip is missing; installing it"
  if command -v sudo >/dev/null 2>&1; then
    sudo apt-get update -qq
    sudo apt-get install -y -qq unzip
  else
    apt-get update -qq
    apt-get install -y -qq unzip
  fi
fi

if [ -x "$CMDLINE/bin/sdkmanager" ]; then
  say "command line tools already at $CMDLINE"
else
  say "downloading the command line tools"
  tmp="$(mktemp -d)"
  trap 'rm -rf "$tmp"' EXIT
  curl -fsSL -o "$tmp/tools.zip" "$TOOLS_URL"

  size="$(wc -c < "$tmp/tools.zip" | tr -d ' ')"
  if [ "$size" != "$TOOLS_SIZE" ]; then
    say "the download is $size bytes, not $TOOLS_SIZE: it is not the archive this script knows"
    exit 1
  fi
  sha="$(sha1sum "$tmp/tools.zip" | cut -d' ' -f1)"
  if [ "$sha" != "$TOOLS_SHA1" ]; then
    say "the download hashes to $sha, not $TOOLS_SHA1"
    exit 1
  fi

  # sdkmanager only works from .../cmdline-tools/latest/bin, so the archive's single folder is
  # renamed on the way in.
  rm -rf "$CMDLINE"
  mkdir -p "$CMDLINE"
  unzip -q "$tmp/tools.zip" -d "$tmp/unzipped"
  cp -a "$tmp/unzipped/cmdline-tools/." "$CMDLINE/"
  say "unpacked into $CMDLINE"
fi

export ANDROID_SDK_ROOT="$SDK"
export ANDROID_HOME="$SDK"
export PATH="$CMDLINE/bin:$PATH"

say "accepting the licences"
yes | sdkmanager --licenses >/dev/null || true

say "installing: ${PACKAGES[*]}"
yes | sdkmanager "${PACKAGES[@]}" >/dev/null

# The build reads sdk.dir from here, and the file is gitignored: it names a path on this machine.
printf 'sdk.dir=%s\n' "$SDK" > "$HERE/local.properties"
say "wrote $HERE/local.properties"

say ""
say "Android SDK at $SDK"
sdkmanager --version
say ""
sdkmanager --list_installed 2>/dev/null | sed -n '1,20p' || true
