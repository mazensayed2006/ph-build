#!/usr/bin/env python3
"""Refuse when any tracked file carries the skip-worktree bit.

A sparse checkout sets `skip-worktree` on the files outside the cone. Git then
treats those files as unchanged no matter what is on disk: `git status` hides
edits to them, `git add -A` silently skips them, and a commit can be pushed
believing work is in it that is not. That is worse than any compile error,
because nothing reports it. If the bit is set, this checkout cannot be trusted
to tell the truth about its own contents, so we stop instead of guessing.

Fix with:  git sparse-checkout reapply   (or  git update-index --no-skip-worktree <path>)
"""
import subprocess
import sys

try:
    out = subprocess.run(["git", "ls-files", "-v"], capture_output=True, text=True, check=True).stdout
except (OSError, subprocess.CalledProcessError) as exc:
    print(f"STOP: cannot list tracked files: {exc}")
    sys.exit(2)

flagged = [line[2:] for line in out.splitlines() if line[:1] == "S"]

if not flagged:
    print("0 files hidden by skip-worktree")
    sys.exit(0)

print(f"STOP: {len(flagged)} tracked file(s) are hidden by the skip-worktree bit.")
print("      Edits to these files do not show in git status and are silently left out of commits.")
for path in flagged[:50]:
    print(f"      {path}")
if len(flagged) > 50:
    print(f"      ... and {len(flagged) - 50} more")
print("      Run `git sparse-checkout reapply` before trusting this tree, then re-run.")
sys.exit(2)
