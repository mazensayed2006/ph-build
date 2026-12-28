#!/bin/bash
# THE CI IDENTITY LIVES ON THE RUNNER (Main, 28/12 17:46). A fresh emulator has no identity, and a
# phone signing in to one of the two CI accounts cannot get one: the account's key is sealed to its 24
# words, which nobody has. So the pair keeps its app data between runs instead of starting from
# nothing, and a run begins from a phone that already holds its key.
#
# Save and restore the app's own data directory, not the whole AVD: the AVD is ~2 GB and the repo's
# Actions cache is already ~9.3 GB of 10, while this directory is tens of MB. It holds a CI account's
# identity and nothing of his, and it is treated like a secret: it is uploaded as a workflow artifact
# of the run that made it, never committed, and never printed.
#
#   ci/snapshot.sh save    <serial> <file.tgz>
#   ci/snapshot.sh restore <serial> <file.tgz>
set -uo pipefail
MODE=${1:?usage: snapshot.sh save|restore <serial> <file>}
S=${2:?serial}
F=${3:?file}
PKG=com.devicehealth.app

case "$MODE" in
  save)
    adb -s "$S" root >/dev/null 2>&1 || true
    adb -s "$S" shell "cd /data/data && tar -cf /sdcard/phdata.tgz $PKG" >/dev/null 2>&1 || { echo "snapshot: could not tar $PKG on $S"; exit 1; }
    adb -s "$S" pull /sdcard/phdata.tgz "$F" >/dev/null 2>&1 || { echo "snapshot: could not pull from $S"; exit 1; }
    adb -s "$S" shell rm -f /sdcard/phdata.tgz >/dev/null 2>&1 || true
    echo "snapshot saved from $S: $(wc -c < "$F") bytes"
    ;;
  restore)
    if [ ! -f "$F" ]; then echo "snapshot: nothing to restore ($F)"; exit 0; fi
    adb -s "$S" root >/dev/null 2>&1 || true
    adb -s "$S" push "$F" /sdcard/phdata.tgz >/dev/null 2>&1 || { echo "snapshot: push failed on $S"; exit 1; }
    UID_APP=$(adb -s "$S" shell stat -c %u /data/data/$PKG 2>/dev/null | tr -d '\r')
    adb -s "$S" shell "rm -rf /data/data/$PKG && cd /data/data && tar -xf /sdcard/phdata.tgz" >/dev/null 2>&1 || { echo "snapshot: untar failed on $S"; exit 1; }
    adb -s "$S" shell "chown -R ${UID_APP:-10000}:${UID_APP:-10000} /data/data/$PKG" >/dev/null 2>&1 || true
    adb -s "$S" shell "restorecon -R /data/data/$PKG" >/dev/null 2>&1 || true
    adb -s "$S" shell rm -f /sdcard/phdata.tgz >/dev/null 2>&1 || true
    echo "snapshot restored on $S from $(wc -c < "$F") bytes"
    ;;
  *) echo "snapshot: unknown mode $MODE"; exit 2 ;;
esac
