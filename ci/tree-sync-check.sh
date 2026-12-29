#!/usr/bin/env bash
# OURS: the tree in this repo must be the app repo at SOURCE_SHA, or the gate is testing something
# else.
#
# Why this exists: on 29/12 a fix was pushed to this repository's `fix/send-503-wait` while the same
# app lived in mazensayed2006/phone-health, and the build - which is cut from the tree in THIS repo -
# did not have it. Nothing enforced the two being the same, so a green in one and a missing fix in the
# other were both true at once. This job makes that state red instead of invisible.
#
# It is a comparison, not a copy: `ci/sync-tree.sh` is still what writes the tree, and this refuses to
# let a tree drift from the sha it claims.
set -uo pipefail

REPO="${PH_APP_REPO:-mazensayed2006/phone-health}"
TOKEN="${PH_APP_TOKEN:-}"

[ -n "$TOKEN" ] || { echo "TREE_SYNC=SKIPPED (no PH_APP_TOKEN in this run)"; exit 0; }

SHA=$(grep -oE 'SOURCE_SHA: [0-9a-f]{40}' .github/workflows/build.yml | head -1 | awk '{print $2}')
[ -n "$SHA" ] || { echo "TREE_SYNC=FAILED (no SOURCE_SHA in build.yml)"; exit 1; }
echo "SOURCE_SHA=$SHA"

WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT
git clone -q --filter=blob:none --no-checkout "https://x-access-token:$TOKEN@github.com/$REPO.git" "$WORK/app" 2>/dev/null \
  || { echo "TREE_SYNC=FAILED (the app repo could not be cloned)"; exit 1; }
git -C "$WORK/app" checkout -q "$SHA" -- android 2>/dev/null \
  || { echo "TREE_SYNC=FAILED (sha $SHA has no android/ in $REPO)"; exit 1; }

# FILE LISTS FIRST: a missing or extra file is the failure people actually hit.
git -C "$WORK/app" ls-tree -r --name-only "$SHA" android | sed 's|^android/||' | sort > "$WORK/app.txt"
find android -type f | sed 's|^android/||' | sort > "$WORK/tree.txt"
missing=$(comm -23 "$WORK/app.txt" "$WORK/tree.txt" | wc -l)
extra=$(comm -13 "$WORK/app.txt" "$WORK/tree.txt" | wc -l)
echo "FILES app=$(wc -l < "$WORK/app.txt") tree=$(wc -l < "$WORK/tree.txt") missing=$missing extra=$extra"

# AND CONTENT, because a same-named file can carry a different body - which is exactly how a fix can
# be present by name and absent in fact.
diffs=0
while IFS= read -r f; do
  [ -f "android/$f" ] || continue
  want=$(git -C "$WORK/app" show "$SHA:android/$f" 2>/dev/null | sha256sum | cut -d' ' -f1)
  have=$(sha256sum "android/$f" | cut -d' ' -f1)
  [ "$want" = "$have" ] || { diffs=$((diffs+1)); [ "$diffs" -le 20 ] && echo "DIFFERS $f"; }
done < <(comm -12 "$WORK/app.txt" "$WORK/tree.txt")

[ "$missing" -eq 0 ] || comm -23 "$WORK/app.txt" "$WORK/tree.txt" | head -20 | sed 's/^/MISSING /'
[ "$extra" -eq 0 ] || comm -13 "$WORK/app.txt" "$WORK/tree.txt" | head -20 | sed 's/^/EXTRA   /'

if [ "$missing" -eq 0 ] && [ "$extra" -eq 0 ] && [ "$diffs" -eq 0 ]; then
  echo "TREE_SYNC=OK ($(wc -l < "$WORK/tree.txt") files identical to $REPO@${SHA:0:8})"
  exit 0
fi
echo "TREE_SYNC=DRIFTED (missing=$missing extra=$extra content=$diffs)"
echo "The tree is not the app at $SHA. Run ci/sync-tree.sh with that sha, or update SOURCE_SHA to the sha the tree actually is."
exit 1
