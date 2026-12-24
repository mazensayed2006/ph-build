#!/usr/bin/env python3
"""Refuse a file whose name carries a copy marker.

An upload that is repeated in one browser session renames the second copy instead of replacing the
first: app.js becomes app (2).js and lands beside the real one. Nothing fails at that moment - the
build reads src/app.js and the copy sits there quietly - until a glob picks it up or a merge carries
it into main.

So a name with a space and a bracketed number is refused, in the trees an upload can reach.
"""

import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.dirname(HERE)
ROOTS = [os.path.join(HERE, "java"), os.path.join(HERE, "res"), os.path.join(REPO, "src")]
SKIP = {"build", ".git", "node_modules", "__pycache__"}
COPY = re.compile(r" \(\d+\)")


def main():
    bad = []
    for root in ROOTS:
        if not os.path.isdir(root):
            continue
        for path, dirs, files in os.walk(root):
            dirs[:] = [d for d in dirs if d not in SKIP]
            for name in sorted(files):
                if COPY.search(name):
                    bad.append(os.path.relpath(os.path.join(path, name), REPO))

    if bad:
        print("check-stray-filenames: " + str(len(bad)) + " file(s) carry a copy marker:")
        for name in bad:
            print("  " + name)
        print("rename it back to its real name, or delete it.")
        return 1

    print("check-stray-filenames: ok")
    return 0


if __name__ == "__main__":
    sys.exit(main())
