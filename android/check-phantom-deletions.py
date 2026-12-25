#!/usr/bin/env python3
"""Refuse when the work tree claims a large number of tracked files are deleted.

Removing the skip-worktree bit from every file at once, then interrupting the sparse-checkout
reapply, leaves a partial clone whose files are on disk but which git reports as deleted - 3569 of
them in our case. Nothing is actually lost, and the remote is fine, but a `git add -A` from that
state stages the deletions and a push erases half the repository.

A handful of real deletions is normal (a cut layer, a parked screen). A large burst is not, so the
threshold stops it before anyone pushes, and says how to get back:

    git reset --hard origin/<branch>     # only after confirming your commits are pushed
"""
import subprocess
import sys

THRESHOLD = 50

try:
    out = subprocess.run(["git", "status", "--porcelain"], capture_output=True, text=True, check=True).stdout
except (OSError, subprocess.CalledProcessError) as exc:
    print(f"STOP: cannot read git status: {exc}")
    sys.exit(2)

deleted = []
for line in out.splitlines():
    if len(line) < 4:
        continue
    code, path = line[:2], line[3:]
    if "D" in code:
        deleted.append(path)

if len(deleted) <= THRESHOLD:
    print(f"0 phantom deletions ({len(deleted)} deleted file(s), threshold {THRESHOLD})")
    sys.exit(0)

print(f"STOP: {len(deleted)} tracked files show as deleted, over the threshold of {THRESHOLD}.")
print("      That is almost always a broken sparse checkout, not real work.")
for path in deleted[:20]:
    print(f"      {path}")
if len(deleted) > 20:
    print(f"      ... and {len(deleted) - 20} more")
print("      Check `git log origin/$(git branch --show-current)` first, then")
print("      `git reset --hard origin/$(git branch --show-current)` to restore the tree.")
sys.exit(2)
