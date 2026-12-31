#!/usr/bin/env bash
# THE SHA, BEFORE ANYTHING EXPENSIVE.
#
# On 31/12 a features run was dispatched with the short sha dc79e13c. The release tag carries the full
# 40 characters (apk-<40>-x86_64), so the run tried to resolve the short form against the app repo
# with this repo's token, which cannot see a private repo: HTTP 404, and the run died at 2:43 - after
# the emulator image was downloaded and the AVD was booted. Two and a half minutes for a typo.
#
# So every workflow that takes a sha from outside checks it FIRST, before the SDK, the image and the
# boot. A short sha is resolved here against this repo's own release tags, which needs nothing but the
# token the run already has; if it matches no tag, or more than one, the run stops in seconds with a
# message that says what to send instead.
#
#   sha-guard.sh <given sha>     -> prints "sha=<full 40>" and writes it to $GITHUB_ENV as PH_SHA
#                                   the -x86_64 suffix is accepted and kept
set -uo pipefail
GIVEN=${1:-}
if [ -z "$GIVEN" ]; then
  echo "::error::no sha was given. This run opens the -x86_64 gate release of one app commit: pass the full 40-character sha (the tag is apk-<sha>-x86_64)."
  exit 1
fi
SHA=${GIVEN#apk-}
SUFFIX=""
case "$SHA" in
  *-x86_64) SUFFIX="-x86_64"; SHA=${SHA%-x86_64} ;;
esac
if ! printf '%s' "$SHA" | grep -Eq '^[0-9a-f]+$'; then
  echo "::error::[$GIVEN] is not a sha. Pass the 40-character hex sha of the app commit; the tag it opens is apk-<sha>-x86_64."
  exit 1
fi
FULL=""
if [ "${#SHA}" -eq 40 ]; then
  FULL=$SHA
else
  # THE RELEASE TAGS ARE THE INDEX. Every gate build leaves apk-<40>[-x86_64], so a prefix of a real
  # build is answerable from here; anything else is not a build this repo has ever made.
  REPO=${GITHUB_REPOSITORY:-mazensayed2006/ph-build}
  MATCHES=$(gh release list --repo "$REPO" --limit 300 --json tagName \
    --jq '.[].tagName' 2>/dev/null \
    | sed -nE 's/^apk-([0-9a-f]{40})(-x86_64)?$/\1/p' | sort -u | grep -E "^${SHA}" || true)
  COUNT=$(printf '%s\n' "$MATCHES" | grep -c . || true)
  if [ "${COUNT:-0}" -eq 0 ]; then
    echo "::error::[$GIVEN] matches no release in this repo. A short sha cannot be resolved here (this token cannot read the app repo), so pass the full 40-character sha; the tags are apk-<sha>-x86_64."
    exit 1
  fi
  if [ "${COUNT:-0}" -gt 1 ]; then
    echo "::error::[$GIVEN] is ambiguous - it matches $(echo "$MATCHES" | tr '\n' ' '). Pass the full 40-character sha."
    exit 1
  fi
  FULL=$MATCHES
  echo "resolved $GIVEN to $FULL from the release tags"
fi
echo "sha=$FULL$SUFFIX"
if [ -n "${GITHUB_ENV:-}" ]; then echo "PH_SHA=$FULL$SUFFIX" >> "$GITHUB_ENV"; fi
