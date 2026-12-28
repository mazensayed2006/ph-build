#!/usr/bin/env bash
# Put the app's android/ tree into this repository EXACTLY, deleting what the app deleted.
#
# THE BUG THIS EXISTS FOR (28/12): the sync was `git archive <sha> android | tar -x`, which overwrites
# the files the app changed and leaves the ones it removed. The mirror kept ten such files, one of them
# `glue/org/thoughtcrime/securesms/recovery/RecoverySelfTest.kt`, and the delivery build died on it:
# "Unresolved reference 'ownerIssueTempCode'" - a test file the app no longer has, compiled against an
# app that no longer has the API it called. The compile gate was green because it builds the app repo
# itself; only the mirror build saw the leftovers.
#
# Usage: ci/sync-tree.sh <app-repo-dir> <full app sha>
set -euo pipefail
APP=${1:?usage: sync-tree.sh <app-repo-dir> <full sha>}
SHA=${2:?usage: sync-tree.sh <app-repo-dir> <full sha>}
HERE=$(cd "$(dirname "$0")/.." && pwd)
cd "$HERE"

git -C "$APP" cat-file -e "$SHA^{commit}"
rm -rf android
git -C "$APP" archive "$SHA" android | tar -x -C "$HERE"

# the mirror must hold exactly the app's files: none missing, none left over
git -C "$APP" ls-tree -r --name-only "$SHA" android | sed 's|^android/||' | sort > /tmp/sync-app.txt
find android -type f | sed 's|^android/||' | sort > /tmp/sync-mir.txt
missing=$(comm -23 /tmp/sync-app.txt /tmp/sync-mir.txt | wc -l)
extra=$(comm -13 /tmp/sync-app.txt /tmp/sync-mir.txt | wc -l)
echo "android/: $(wc -l < /tmp/sync-mir.txt) files, $missing missing, $extra left over"
if [ "$missing" -ne 0 ] || [ "$extra" -ne 0 ]; then
  echo "REFUSING: the mirror does not match $SHA"
  comm -23 /tmp/sync-app.txt /tmp/sync-mir.txt | head -10
  comm -13 /tmp/sync-app.txt /tmp/sync-mir.txt | head -10
  exit 1
fi
python3 - "$SHA" <<'PY'
import re, sys
sha = sys.argv[1]
p = '.github/workflows/build.yml'
s = open(p, encoding='utf-8').read()
if not re.search(r'SOURCE_SHA: [0-9a-f]{40}', s):
    raise SystemExit('SOURCE_SHA not found in build.yml')
s2 = re.sub(r'SOURCE_SHA: [0-9a-f]{40}', 'SOURCE_SHA: ' + sha, s, count=1)
if s2 != s:
    open(p, 'w', encoding='utf-8').write(s2)
print('SOURCE_SHA is', sha)
PY
