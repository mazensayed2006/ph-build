#!/usr/bin/env bash
# OURS: the CA and the server certificate the update stub answers with.
#
# The app has one compiled-in https hostname and no build knob, so the proof intercepts at the
# emulator instead of in the app: the device's hosts file points that hostname at the runner, the stub
# answers there with this certificate, and the device trusts the CA that signed it (installed into the
# SYSTEM store, which is why the emulator is booted with -writable-system).
#
# Env: OUT (certificate directory), HOST (the hostname the app uses).
set -euo pipefail
OUT="${OUT:?}"; HOST="${HOST:?}"
mkdir -p "$OUT"

openssl req -x509 -newkey rsa:2048 -nodes -days 2 \
  -keyout "$OUT/ca.key" -out "$OUT/ca.pem" \
  -subj "/CN=phone health ci stub CA" >/dev/null 2>&1

openssl req -newkey rsa:2048 -nodes \
  -keyout "$OUT/leaf.key" -out "$OUT/leaf.csr" \
  -subj "/CN=$HOST" >/dev/null 2>&1

printf 'subjectAltName=DNS:%s\n' "$HOST" > "$OUT/ext.cnf"
openssl x509 -req -days 2 -in "$OUT/leaf.csr" -CA "$OUT/ca.pem" -CAkey "$OUT/ca.key" \
  -CAcreateserial -out "$OUT/leaf.pem" -extfile "$OUT/ext.cnf" >/dev/null 2>&1

# android wants the CA in the system store under its legacy subject hash
HASH=$(openssl x509 -in "$OUT/ca.pem" -subject_hash_old -noout 2>/dev/null || openssl x509 -in "$OUT/ca.pem" -subject_hash -noout)
cp "$OUT/ca.pem" "$OUT/$HASH.0"

for f in ca.pem leaf.pem leaf.key "$HASH.0"; do
  [ -s "$OUT/$f" ] || { echo "cert: $f is missing or empty"; exit 1; }
done
echo "cert: $OUT/ca.pem, $OUT/leaf.pem and $OUT/$HASH.0 for $HOST"
