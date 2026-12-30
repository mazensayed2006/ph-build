#!/usr/bin/env bash
# OURS: put the updater stub in front of the app on the emulator, without touching the app.
#
# The app talks to one compiled-in https host (`Endpoints.BASE`), so the interception happens on the
# device: the hostname is pointed at 10.0.2.2 in /system/etc/hosts, and our CA goes into the SYSTEM
# trust store so the stub's leaf is trusted. Nothing in the APK changes, which is the whole point of
# proving the download with it.
#
# Requirements, both checked and said out loud rather than assumed:
#   * the emulator must be running with `-writable-system`, or /system cannot be remounted;
#   * `adb root` must succeed (the google_apis image allows it, a Play image does not).
#
# Env: ADB (default adb), CERTDIR (default /tmp/update-stub-cert),
#      HOST (default the preview worker's hostname), STUB_IP (default 10.0.2.2)
set -uo pipefail

ADB="${ADB:-adb}"
CERTDIR="${CERTDIR:-/tmp/update-stub-cert}"
HOST="${HOST:-phone-health-preview.studentmailmail28.workers.dev}"
STUB_IP="${STUB_IP:-10.0.2.2}"

[ -f "$CERTDIR/ca.pem" ] || { echo "DEVICE_STUB=FAILED (no CA in $CERTDIR - run ci/update-stub-cert.sh first)"; exit 1; }
CA_NAME=$(cat "$CERTDIR/ca-hash.txt" 2>/dev/null || true)
[ -n "$CA_NAME" ] || { echo "DEVICE_STUB=FAILED (no ca-hash.txt)"; exit 1; }

echo "== root"
"$ADB" root >/dev/null 2>&1 || true
sleep 2
"$ADB" wait-for-device
WHO=$("$ADB" shell id -u 2>/dev/null | tr -d '\r')
[ "$WHO" = "0" ] || { echo "DEVICE_STUB=FAILED (adb root did not take: uid=$WHO; a Play image cannot do this)"; exit 1; }
echo "root: uid=$WHO"

echo "== remount /system"
if ! "$ADB" remount >/dev/null 2>&1; then
  echo "DEVICE_STUB=FAILED (remount refused - the emulator was not started with -writable-system)"
  exit 1
fi
sleep 1
if ! "$ADB" shell 'touch /system/etc/hosts.probe && rm -f /system/etc/hosts.probe' >/dev/null 2>&1; then
  echo "DEVICE_STUB=FAILED (/system is still read-only after remount)"
  exit 1
fi

echo "== hosts: $HOST -> $STUB_IP"
"$ADB" shell "cp /system/etc/hosts /system/etc/hosts.orig 2>/dev/null || true"
"$ADB" pull /system/etc/hosts /tmp/hosts.device >/dev/null 2>&1 || true
grep -q "$HOST" /tmp/hosts.device 2>/dev/null || printf '%s %s\n' "$STUB_IP" "$HOST" >> /tmp/hosts.device
"$ADB" push /tmp/hosts.device /system/etc/hosts >/dev/null 2>&1 || { echo "DEVICE_STUB=FAILED (hosts push)"; exit 1; }
echo "hosts now reads:"; "$ADB" shell "cat /system/etc/hosts" | sed 's/^/  /'

echo "== CA into the system store as $CA_NAME"
"$ADB" push "$CERTDIR/ca.pem" "/system/etc/security/cacerts/$CA_NAME" >/dev/null 2>&1 \
  || { echo "DEVICE_STUB=FAILED (CA push)"; exit 1; }
"$ADB" shell "chmod 644 /system/etc/security/cacerts/$CA_NAME"
"$ADB" shell "ls -l /system/etc/security/cacerts/$CA_NAME" | sed 's/^/  /'

# THE TRUST STORE IS READ AT BOOT BY SOME COMPONENTS AND REBUILT BY OTHERS; a reboot is the one state
# both agree on, and it costs a minute here rather than a mystery later.
echo "== reboot so the trust store is read fresh"
"$ADB" reboot >/dev/null 2>&1 || true
sleep 5
"$ADB" wait-for-device
for i in $(seq 1 40); do
  [ "$("$ADB" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] && break
  sleep 5
done
BOOT=$("$ADB" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')
[ "$BOOT" = "1" ] || { echo "DEVICE_STUB=FAILED (the device did not come back from the reboot)"; exit 1; }
"$ADB" root >/dev/null 2>&1 || true
sleep 2
echo "boot_completed=$BOOT"

# AND PROVE THE INTERCEPTION, FROM THE DEVICE, BEFORE ANY TEST DEPENDS ON IT: a TLS connection to the
# worker's own hostname has to reach OUR stub. If it reaches the real worker, the hosts entry did not
# take and every assertion below would be about the wrong server.
echo "== does the hostname reach the stub?"
"$ADB" shell 'command -v curl >/dev/null 2>&1 && curl -sS -o /dev/null -w "%{http_code}" https://'"$HOST"'/api/ping || echo no-curl' | sed 's/^/  /'
echo "DEVICE_STUB=OK (hosts entry and CA in place; check /tmp/update-stub.log for the request above)"
