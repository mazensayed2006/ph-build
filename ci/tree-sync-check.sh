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

SHA=$(grep -oE 'SOURCE_SHA: [0-9a-f]{40}' .github/workflows/gate.yml | head -1 | awk '{print $2}')
[ -n "$SHA" ] || { echo "TREE_SYNC=FAILED (no SOURCE_SHA in gate.yml)"; exit 1; }
echo "SOURCE_SHA=$SHA"

WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT
# THE TOKEN NEVER GOES IN THE URL. A URL with credentials is printed by `git remote -v`, by `ps`
# while the clone runs, and by any log that echoes the command - which is how a token ends up in a
# report. git asks the helper instead, and the helper holds it for the life of this run only.
ASK="$WORK/askpass.sh"
printf '#!/bin/sh\ncase "$1" in Username*) printf %%s x-access-token ;; *) printf %%s %s ;; esac\n' "$TOKEN" > "$ASK"
chmod +x "$ASK"
GIT_ASKPASS="$ASK" GIT_TERMINAL_PROMPT=0 \
  git clone -q --filter=blob:none --no-checkout "https://x-access-token@github.com/$REPO.git" "$WORK/app" 2>/dev/null \
  || { echo "TREE_SYNC=FAILED (the app repo could not be cloned)"; exit 1; }
mkdir -p "$WORK/appsrc"
git -C "$WORK/app" archive "$SHA" android 2>/dev/null | tar -x -C "$WORK/appsrc" \
  || { echo "TREE_SYNC=FAILED (sha $SHA has no android/ in $REPO)"; exit 1; }

# FILE LISTS FIRST: a missing or extra file is the failure people actually hit.
git -C "$WORK/app" ls-tree -r --name-only "$SHA" android | sed 's|^android/||' | sort > "$WORK/app.txt"
find android -type f | sed 's|^android/||' | sort > "$WORK/tree.txt"
missing=$(comm -23 "$WORK/app.txt" "$WORK/tree.txt" | wc -l)
extra=$(comm -13 "$WORK/app.txt" "$WORK/tree.txt" | wc -l)
echo "FILES app=$(wc -l < "$WORK/app.txt") tree=$(wc -l < "$WORK/tree.txt") missing=$missing extra=$extra"

# AND CONTENT, because a same-named file can carry a different body - which is exactly how a fix can
# be present by name and absent in fact. One diff over two directories rather than a `git show` and a
# sha256sum per file: 6556 files is 13,000 processes the slow way and one the fast way, and the job has
# ten minutes.
diff -rq "$WORK/appsrc/android" android 2>/dev/null | grep '^Files .* differ$' > "$WORK/differs.txt" || true
diffs=$(wc -l < "$WORK/differs.txt")
head -20 "$WORK/differs.txt" | sed -E 's|^Files .*/([^/]+) and .*|DIFFERS \1|'

[ "$missing" -eq 0 ] || comm -23 "$WORK/app.txt" "$WORK/tree.txt" | head -20 | sed 's/^/MISSING /'
[ "$extra" -eq 0 ] || comm -13 "$WORK/app.txt" "$WORK/tree.txt" | head -20 | sed 's/^/EXTRA   /'

# THE BASELINE (30/12): a number to be a delta from. The first green tree was 6558 files, 0 missing,
# 0 extra, 0 content diffs; the file count moves when the app gains or loses a file, which is not a
# failure, so it is printed as a delta rather than left for a reader to judge from a bare number.
BASE_FILE="ci/tree-sync-baseline.txt"
base_get() { [ -f "$BASE_FILE" ] && grep -E "^$1=" "$BASE_FILE" | head -1 | cut -d= -f2- || true; }
BASE_FILES=$(base_get FILES); BASE_SHA=$(base_get SOURCE_SHA); BASE_TREE=$(base_get TREE_SHA); BASE_WHEN=$(base_get MEASURED)
TREE_FILES=$(wc -l < "$WORK/tree.txt")
if [ -n "$BASE_FILES" ]; then
  echo "BASELINE files=$BASE_FILES source=${BASE_SHA:-?} tree=${BASE_TREE:-?} measured=${BASE_WHEN:-?}"
  echo "FILES=$TREE_FILES BASELINE=$BASE_FILES DELTA=$((TREE_FILES - BASE_FILES))"
else
  echo "FILES=$TREE_FILES (no $BASE_FILE, so no delta to state)"
fi

if [ "$missing" -eq 0 ] && [ "$extra" -eq 0 ] && [ "$diffs" -eq 0 ]; then
  echo "TREE_SYNC=OK ($TREE_FILES files identical to $REPO@${SHA:0:8})"
  exit 0
fi
echo "TREE_SYNC=DRIFTED (missing=$missing extra=$extra content=$diffs)"
[ -n "$BASE_FILES" ] && echo "DRIFT vs baseline: missing +$missing, extra +$extra, content +$diffs (baseline is 0, 0, 0)"
echo "The tree is not the app at $SHA. Run ci/sync-tree.sh with that sha, or update SOURCE_SHA to the sha the tree actually is."
exit 1
