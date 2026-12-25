#!/usr/bin/env bash
# THE MERGE GATE. What has to be true before a branch is pushed or merged into integration/chat:
# the stage suites pass (node), it compiles (release Kotlin and release Java), and the JVM harness
# passes.
#
# THE NODE STEP IS GLOB-BASED, ON PURPOSE. It runs whatever `test/stage*.mjs` the tree actually has,
# and "no such files" is NOTHING TO RUN, not a failure. Trees differ: the stage suites live on the
# branches that carry the stage work, and a build or fix branch cut from trunk may have none of them.
# A gate that demanded a fixed list of five files would go red on every such branch for a reason that
# has nothing to do with that branch's change - and a gate that goes red for the wrong reason gets
# ignored, which is worse than one that says plainly "nothing to run here".
#
#   bash ci/merge-gate.sh                       # the tree as it is on disk, uncommitted work included
#   bash ci/merge-gate.sh feat/chat-store       # a branch: fetched if it is not here, checked out
#   bash ci/merge-gate.sh origin/feat/x --checks # also run android/check-all.sh (slower)
#   bash ci/merge-gate.sh --keep                # leave the checkout behind to look at
#
# It never pushes and never touches your working tree: a branch is checked out into a temporary git
# worktree at /tmp/merge-gate-<sha>, and that is thrown away at the end unless --keep is given.
#
# Cost on the 4-core/16 GB codespace: 6-12 minutes cold (nothing compiled yet), about 3 warm. The
# static checks are another 2. That is one build cycle, and it is the build cycle that does not need
# a phone.
set -uo pipefail

REPO="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
REF=""
CHECKS=0
KEEP=0
# The harness runs on the debug variant: this module has no unit-test task for release, and the
# tests are the same sources either way. The compile step below is still the release one, which is
# what a shipped APK is built from.
VARIANT=debug

while [ $# -gt 0 ]; do
  case "$1" in
    --checks) CHECKS=1; shift ;;
    --keep) KEEP=1; shift ;;
    --variant) VARIANT="$2"; shift 2 ;;
    -h|--help) sed -n '2,16p' "${BASH_SOURCE[0]}"; exit 0 ;;
    -*) echo "unknown option: $1" >&2; exit 2 ;;
    *) REF="$1"; shift ;;
  esac
done

say() { printf '%s\n' "$*"; }
die() { say "GATE FAILED: $*" >&2; exit 1; }

WORKTREE=""
cleanup() {
  if [ -n "$WORKTREE" ] && [ "$KEEP" -eq 0 ]; then
    git -C "$REPO" worktree remove --force "$WORKTREE" >/dev/null 2>&1
  fi
}
trap cleanup EXIT

# --- which tree ----------------------------------------------------------------------------------
if [ -z "$REF" ]; then
  TREE="$REPO"
  BRANCH="$(git -C "$REPO" rev-parse --abbrev-ref HEAD)"
  SHA="$(git -C "$REPO" rev-parse HEAD)"
  DIRTY="$(git -C "$REPO" status --porcelain | wc -l | tr -d ' ')"
  say "gate: the working tree ($BRANCH at ${SHA:0:7}, $DIRTY changed files)"
else
  if ! git -C "$REPO" rev-parse --verify --quiet "$REF^{commit}" >/dev/null; then
    say "gate: $REF is not here yet; fetching it"
    git -C "$REPO" fetch origin "$REF" || die "cannot fetch $REF from origin"
  fi
  SHA="$(git -C "$REPO" rev-parse "$REF^{commit}")" || die "cannot resolve $REF"
  BRANCH="$REF"
  WORKTREE="/tmp/merge-gate-${SHA:0:7}"
  rm -rf "$WORKTREE"
  git -C "$REPO" worktree add --detach "$WORKTREE" "$SHA" >/dev/null 2>&1 \
    || die "cannot check out $REF into $WORKTREE"
  TREE="$WORKTREE"
  say "gate: $BRANCH at ${SHA:0:7} in $WORKTREE"
fi

LOGS="/tmp/merge-gate-logs/${SHA:0:7}"
mkdir -p "$LOGS"
say "gate: logs in $LOGS"

# --- 1. the stage suites (node) --------------------------------------------------------------------
# The harness the stages were written against: build the worker the way the app builds it, then run
# every stage suite. Seconds, and no SDK needed, so they run before the compiler: a suite that fails
# should fail the gate before six minutes of Gradle.
#
# The activation flags decide what a skip means, and that is the only thing that decides it. A tree
# that carries stage 4 gets STAGE4_REQUIRED=1, so a skip there is a failure. Stages 1-3 are not: their server
# code lives on server/v1-keys and server/recovery-conformance, neither merged to trunk, so a skip
# there is the honest answer until those merges happen. STAGE4_STRICT turns the three sheet-exact
# stage 4 shapes into checks, and it belongs in this list the day the worker answers them.
say "gate: 1/4 the stage suites (node)"
STAGE_FLAGS="STAGE4_REQUIRED=1"
command -v node >/dev/null 2>&1 \
  || die "no node on PATH: the stage suites did NOT run (the harness needs node >= 22.5 for node:sqlite)"
NODE_SQLITE=""
if ! node -e "require('node:sqlite')" >/dev/null 2>&1; then
  if node --experimental-sqlite -e "require('node:sqlite')" >/dev/null 2>&1; then
    NODE_SQLITE="--experimental-sqlite"
  else
    die "node $(node -v) has no node:sqlite (needs >= 22.5): the stage suites did NOT run"
  fi
fi
mkdir -p "$TREE/dist"
if ! (cd "$TREE" && node build.mjs) > "$LOGS/build-worker.log" 2>&1; then
  tail -n 20 "$LOGS/build-worker.log" >&2
  die "build.mjs failed, so the stage suites could not run (full log: $LOGS/build-worker.log)"
fi
# whatever this tree has: no test/stage*.mjs means nothing to run, and that is an answer, not a red
shopt -s nullglob
SUITES=("$TREE"/test/stage*.mjs)
shopt -u nullglob
if [ "${#SUITES[@]}" -eq 0 ]; then
  say "gate:   no test/stage*.mjs in this tree - nothing to run, and that is not a failure"
else
  for f in "${SUITES[@]}"; do
    suite="$(basename "$f" .test.mjs)"
    if ! (cd "$TREE" && env $STAGE_FLAGS node $NODE_SQLITE "test/$suite.test.mjs") > "$LOGS/$suite.log" 2>&1; then
      grep -E '^(FAIL|BLOCK)' "$LOGS/$suite.log" | head -20 >&2
      tail -n 3 "$LOGS/$suite.log" >&2
      die "test/$suite.test.mjs failed (full log: $LOGS/$suite.log)"
    fi
    say "gate:   $suite: $(tail -n 1 "$LOGS/$suite.log")"
  done
fi
say "gate: 1/4 the stage suites passed"

# --- the SDK and gradle, exactly as ci/build-release.sh finds them ---------------------------------
if [ -d /home/codespace/android-sdk ]; then
  export ANDROID_HOME=/home/codespace/android-sdk
elif [ -d "$HOME/android-sdk" ]; then
  export ANDROID_HOME="$HOME/android-sdk"
elif [ -n "${ANDROID_HOME:-}" ] && [ -d "${ANDROID_HOME}" ]; then
  export ANDROID_HOME
elif [ -n "${ANDROID_SDK_ROOT:-}" ] && [ -d "${ANDROID_SDK_ROOT}" ]; then
  export ANDROID_HOME="$ANDROID_SDK_ROOT"
else
  die "no Android SDK (expected /home/codespace/android-sdk or ANDROID_HOME); android/devcontainer-setup.sh installs it"
fi
export ANDROID_SDK_ROOT="$ANDROID_HOME"
command -v gradle >/dev/null 2>&1 || die "no gradle on PATH (AGP 9.4 needs Gradle 9.6)"
printf 'sdk.dir=%s\n' "$ANDROID_HOME" > "$TREE/android/local.properties"

# --- 2. the static checks (optional) ---------------------------------------------------------------
if [ "$CHECKS" -eq 1 ]; then
  say "gate: 2/4 android/check-all.sh"
  if ! bash "$TREE/android/check-all.sh" > "$LOGS/checks.log" 2>&1; then
    tail -n 60 "$LOGS/checks.log" >&2
    die "android/check-all.sh failed (full log: $LOGS/checks.log)"
  fi
  say "gate: 2/4 checks passed"
else
  say "gate: 2/4 static checks skipped (--checks runs them)"
fi

# --- 3. it compiles -------------------------------------------------------------------------------
say "gate: 3/4 compile: release Kotlin and release Java"
if ! (cd "$TREE/android" && gradle :app:compileReleaseKotlin :app:compileReleaseJavaWithJavac \
        --console=plain) > "$LOGS/compile.log" 2>&1; then
  grep -E "^e: |error:|FAILURE|What went wrong" "$LOGS/compile.log" | head -40 >&2
  die "the tree does not compile (full log: $LOGS/compile.log)"
fi
say "gate: 3/4 compiles"

# --- 4. the harness -------------------------------------------------------------------------------
say "gate: 4/4 the JVM harness"
if ! bash "$TREE/android/harness.sh" --variant "$VARIANT" --quiet > "$LOGS/harness.log" 2>&1; then
  tail -n 80 "$LOGS/harness.log" >&2
  if [ -f "$TREE/android/app/build/harness/report.txt" ]; then
    say ""
    say "--- what the harness found ---"
    cat "$TREE/android/app/build/harness/report.txt" >&2
  fi
  die "the JVM harness failed (full log: $LOGS/harness.log)"
fi
say "gate: 4/4 harness passed"

say ""
say "GATE PASSED: $BRANCH at $SHA"
say "  the stage suites passed, and the tree compiled release Kotlin + Java with the JVM harness."
[ "$CHECKS" -eq 1 ] && say "  android/check-all.sh passed."
say "  logs: $LOGS"
exit 0
