#!/usr/bin/env bash
# OURS: the certificate the updater stub needs, and the two files the device wants.
#
# The app has no way to be pointed at another host, so the stub intercepts at the emulator: the
# worker's hostname resolves to 10.0.2.2 and this certificate answers for it. TLS is not optional -
# `Endpoints.BASE` is https and the app has no cleartext allowance - so the proof needs a CA the device
# trusts and a leaf for the hostname the app asks for.
#
# Output, all under $OUT (default /tmp/update-stub-cert):
#   ca.pem        the CA certificate, to be installed as a SYSTEM ca on the device
#   ca.key        its key (kept only so the leaf can be reissued inside one run)
#   leaf.pem      the certificate the stub serves, with the hostname as its SAN
#   leaf.key      its key
#   ca-hash.txt   the Android filename the CA must have in /system/etc/security/cacerts (<hash>.0)
#
# WHY THE SYSTEM STORE AND NOT THE USER STORE: an app targeting API 24+ does not trust user-installed
# CAs unless its network security config opts in, and this app has no network security config at all.
# The system store is the only one it reads. That means the emulator has to be started with
# `-writable-system` so /system can be remounted - see ci/update-stub-device.sh.
set -euo pipefail

OUT="${OUT:-/tmp/update-stub-cert}"
HOST="${HOST:-phone-health-preview.studentmailmail28.workers.dev}"
mkdir -p "$OUT"

openssl req -x509 -newkey rsa:2048 -nodes -days 2 \
  -keyout "$OUT/ca.key" -out "$OUT/ca.pem" \
  -subj "/CN=phone-health update stub CA" >/dev/null 2>&1

openssl req -newkey rsa:2048 -nodes \
  -keyout "$OUT/leaf.key" -out "$OUT/leaf.csr" \
  -subj "/CN=$HOST" >/dev/null 2>&1

cat > "$OUT/leaf.ext" <<EXT
subjectAltName = DNS:$HOST
basicConstraints = CA:FALSE
keyUsage = digitalSignature, keyEncipherment
extendedKeyUsage = serverAuth
EXT

openssl x509 -req -in "$OUT/leaf.csr" -CA "$OUT/ca.pem" -CAkey "$OUT/ca.key" \
  -CAcreateserial -days 2 -extfile "$OUT/leaf.ext" -out "$OUT/leaf.pem" >/dev/null 2>&1

# Android names a system CA after the OLD subject hash, and refuses one whose name does not match.
HASH=$(openssl x509 -in "$OUT/ca.pem" -subject_hash_old -noout)
printf '%s.0\n' "$HASH" > "$OUT/ca-hash.txt"

echo "CA:    $OUT/ca.pem"
echo "leaf:  $OUT/leaf.pem (CN=$HOST)"
echo "device name for the CA: $(cat "$OUT/ca-hash.txt")"
openssl x509 -in "$OUT/leaf.pem" -noout -subject -ext subjectAltName | sed 's/^/  /'
