#!/usr/bin/env python3
"""Refuse a build when a source directory named in app/build.gradle is not on disk.

The ported sources live in sibling directories - ../bubble-port, ../tail-port, ../share-port and
about fifty more - and the build file names every one of them. If the tree is moved, copied without
them, or built from the wrong place, javac answers with a couple of hundred "package does not
exist" lines and none of them says the directory is gone.

This guard says it.
"""

import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
GRADLE = os.path.join(HERE, "app", "build.gradle")


def main():
    try:
        text = open(GRADLE, encoding="utf-8").read()
    except OSError as error:
        print("check-sourcedirs: cannot read app/build.gradle: " + str(error))
        return 1

    missing = []
    checked = 0
    for match in re.finditer(r"(\w+)\.srcDirs\s*\+?=\s*\[([^\]]*)\]", text):
        kind = match.group(1)
        for entry in match.group(2).split(","):
            entry = entry.strip().strip("'\"")
            if not entry:
                continue
            checked += 1
            path = os.path.normpath(os.path.join(HERE, "app", entry))
            if not os.path.isdir(path):
                missing.append((kind, entry, path))

    if missing:
        print("check-sourcedirs: " + str(len(missing)) + " of " + str(checked) + " source director(ies) not on disk:")
        for kind, entry, path in missing:
            print("  " + kind + ".srcDirs: " + entry + "  (" + os.path.relpath(path, HERE) + ")")
        return 1

    print("check-sourcedirs: all " + str(checked) + " source director(ies) present")
    return 0


if __name__ == "__main__":
    sys.exit(main())
