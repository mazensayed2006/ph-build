#!/usr/bin/env bash
# OURS: point the emulator at the stub, and make it trust the stub's CA.
#
# Two things happen here, both of them in the system image rather than in the app:
#   1. the hostname the app is compiled with is added to /system/etc/hosts and pointed at 10.0.2.2,
#      which is the runner as the emulator sees it;
#   2. the CA is copied into /system/etc/security/cacerts under its hashed name and the device is
#      rebooted, because the system store is read at boot.
#
# This needs an emulator booted with -writable-system (a Play image refuses `adb root`).
#
# Env: CERTDIR, HOST. ADB defaults to adb.
set -uo pipefail
ADB="${ADB:-adb}"
CERTDIR="${CERTDIR:?}"
HOST="${HOST:?}"

"$ADB" root >/dev/null 2>&1
sleep 2
"$ADB" wait-for-device
"$ADB" remount >/tmp/remount.txt 2>&1 || { echo "the system partition would not remount:"; cat /tmp/remount.txt; exit 1; }

HASHED=$(ls "$CERTDIR"/*.0 2>/dev/null | head -1)
[ -n "$HASHED" ] || { echo "no hashed CA in $CERTDIR"; exit 1; }

if ! "$ADB" shell "grep -q ' $HOST' /system/etc/hosts"; then
  "$ADB" shell "echo '10.0.2.2 $HOST' >> /system/etc/hosts"
fi
"$ADB" shell "cat /system/etc/hosts" | tail -3

"$ADB" push "$HASHED" "/system/etc/security/cacerts/$(basename "$HASHED")" >/dev/null || { echo "the CA did not push"; exit 1; }
"$ADB" shell "chmod 644 /system/etc/security/cacerts/$(basename "$HASHED")"
"$ADB" shell "ls -l /system/etc/security/cacerts/$(basename "$HASHED")"

"$ADB" reboot
sleep 5
"$ADB" wait-for-device
for i in $(seq 1 60); do
  [ "$("$ADB" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] && break
  sleep 4
done
echo "device back up with $(basename "$HASHED") in the system store"
