#!/usr/bin/env bash
# OURS (Main, 1/1 17:45): AN APK THAT CARRIES THE CI TRUST MUST NEVER BE THE ONE THAT PUBLISHES.
#
# A CI build merges ../AndroidManifestCi.xml, which points at a network security config that trusts
# the USER certificate store for the worker's host. That is what lets the emulator trust the stub's CA
# without a framework restart, and it is right for a build that will not publish.
#
# The app that reaches a phone must trust the system store only. `-PciRun=false` is how that is meant
# to happen, and this is what makes it impossible to get wrong by accident: the artifact itself is
# read back, not the intention. The merged AndroidManifest.xml inside the APK is dumped and searched
# for the attribute, and the zip is listed for the CI resource.
#
# One verdict line, and the exit code is the verdict:
#   0  SHIPPED_MANIFEST=clean
#   1  SHIPPED_MANIFEST=REFUSED (the apk carries the CI trust)
#   2  SHIPPED_MANIFEST=UNKNOWN (there is no way to read it - a publish must not proceed on this)
#
#   bash ci/check-shipped-manifest.sh android/app/build/outputs/apk/release/app-release.apk
set -uo pipefail
APK="${1:-}"
[ -n "$APK" ] && [ -f "$APK" ] || { echo "SHIPPED_MANIFEST=UNKNOWN (no apk at '${APK:-<empty>}')"; exit 2; }

SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
AAPT2=""
if [ -n "$SDK" ]; then
  AAPT2=$(ls -d "$SDK"/build-tools/*/aapt2 2>/dev/null | sort -V | tail -1)
fi
if [ -z "$AAPT2" ] || [ ! -x "$AAPT2" ]; then
  AAPT2=$(command -v aapt2 2>/dev/null || true)
fi

WHY=()

if [ -n "$AAPT2" ] && [ -x "$AAPT2" ]; then
  echo "manifest read with: $AAPT2"
  TREE=$("$AAPT2" dump xmltree --file AndroidManifest.xml "$APK" 2>/dev/null)
  if [ -z "$TREE" ]; then
    echo "SHIPPED_MANIFEST=UNKNOWN (aapt2 could not dump AndroidManifest.xml out of the apk)"
    exit 2
  fi
  if echo "$TREE" | grep -qi 'networkSecurityConfig'; then
    WHY+=("the merged manifest carries android:networkSecurityConfig")
  fi
  if echo "$TREE" | grep -qi 'network_security_config_ci'; then
    WHY+=("the merged manifest names the CI network security config")
  fi
else
  # NO AAPT2 IS NOT A PASS. The attribute name lives in the manifest's string pool, so the pool is
  # read in both encodings it can be stored in; if neither answers, the verdict is UNKNOWN and a
  # publish stops.
  echo "no aapt2 on this machine: reading the manifest's string pool and the zip listing instead"
  POOL=$( { unzip -p "$APK" AndroidManifest.xml 2>/dev/null | strings -a; \
            unzip -p "$APK" AndroidManifest.xml 2>/dev/null | strings -a -e l; } 2>/dev/null )
  if [ -z "$POOL" ]; then
    echo "SHIPPED_MANIFEST=UNKNOWN (the manifest could not be read out of the apk at all)"
    exit 2
  fi
  if echo "$POOL" | grep -qi 'networkSecurityConfig'; then
    WHY+=("the merged manifest carries android:networkSecurityConfig")
  fi
fi

if unzip -l "$APK" 2>/dev/null | grep -q 'network_security_config_ci'; then
  WHY+=("the apk carries res/xml/network_security_config_ci.xml")
fi

if [ "${#WHY[@]}" -eq 0 ]; then
  echo "SHIPPED_MANIFEST=clean"
  exit 0
fi
echo "SHIPPED_MANIFEST=REFUSED"
for w in "${WHY[@]}"; do echo "  - $w"; done
exit 1
