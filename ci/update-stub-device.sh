#!/usr/bin/env bash
# OURS: point the emulator at the stub, and make it trust the stub's CA.
#
# Two things happen here, both of them in the system image rather than in the app:
#   1. the hostname the app is compiled with is added to /system/etc/hosts and pointed at 10.0.2.2,
#      which is the runner as the emulator sees it;
#   2. the CA is copied into /system/etc/security/cacerts under its hashed name and the device is
#      rebooted, because the system store is read at boot.
#
# -writable-system IS NOT ENOUGH ON THIS IMAGE. Run 52803242007 booted with it and still answered
# "/system/etc/hosts: Read-only file system" and "remote couldn't create file: Read-only file system",
# because the system partition is verified: it has to be un-verified (which needs its own reboot)
# before a remount makes it writable. So the flow is root -> disable-verity -> reboot -> root ->
# remount, and then a write test says out loud whether it actually worked instead of failing later on
# a push.
#
# Env: CERTDIR, HOST. ADB defaults to adb.
set -uo pipefail
ADB="${ADB:-adb}"
CERTDIR="${CERTDIR:?}"
HOST="${HOST:?}"

wait_boot(){
  "$ADB" wait-for-device
  for i in $(seq 1 60); do
    [ "$("$ADB" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] && return 0
    sleep 4
  done
  return 1
}

"$ADB" root >/dev/null 2>&1
sleep 2
wait_boot || { echo "the device did not come back after adb root"; exit 1; }

# verity off, then a reboot, because the flag only takes effect at boot
"$ADB" disable-verity >/tmp/verity.txt 2>&1 || true
cat /tmp/verity.txt
if grep -qi "verity cannot be disabled" /tmp/verity.txt; then
  echo "the image refuses disable-verity (a Play image does); the hosts entry cannot be written"
  exit 1
fi
"$ADB" reboot
sleep 5
wait_boot || { echo "the device did not come back after the verity reboot"; exit 1; }
"$ADB" root >/dev/null 2>&1
sleep 2
wait_boot || true

"$ADB" remount >/tmp/remount.txt 2>&1 || true
sed 's/^/  remount: /' /tmp/remount.txt | head -6

# THE WRITE TEST IS THE POINT: everything below depends on /system being writable, and on this image
# it was not, twice, after a remount that reported nothing.
if ! "$ADB" shell "echo ph > /system/etc/.ph-write-test 2>/dev/null && rm -f /system/etc/.ph-write-test" >/dev/null 2>&1; then
  echo "FAIL /system is still read-only after remount:"
  "$ADB" shell "mount | grep -E ' /system | / ' " | head -5
  exit 1
fi
echo "system is writable"

HASHED=$(ls "$CERTDIR"/*.0 2>/dev/null | head -1)
[ -n "$HASHED" ] || { echo "no hashed CA in $CERTDIR"; exit 1; }

if ! "$ADB" shell "grep -q ' $HOST' /system/etc/hosts"; then
  "$ADB" shell "echo '10.0.2.2 $HOST' >> /system/etc/hosts" || { echo "the hosts entry did not write"; exit 1; }
fi
"$ADB" shell "cat /system/etc/hosts" | tail -3

"$ADB" push "$HASHED" "/system/etc/security/cacerts/$(basename "$HASHED")" >/dev/null || { echo "the CA did not push"; exit 1; }
"$ADB" shell "chmod 644 /system/etc/security/cacerts/$(basename "$HASHED")"
"$ADB" shell "ls -l /system/etc/security/cacerts/$(basename "$HASHED")"

"$ADB" reboot
sleep 5
wait_boot || { echo "the device did not come back after the CA reboot"; exit 1; }
echo "device back up with $(basename "$HASHED") in the system store and $HOST -> 10.0.2.2"
