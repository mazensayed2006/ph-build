#!/usr/bin/env python3
"""Refuse a build when a stand-in class has gone and its real class is still not in the tree.

The stand-in classes are listed in android/stubs.txt, one per line: the fully-qualified name and
the path that holds it. Each one exists only because something in the tree names the type. If such
a file disappears while the type is still named somewhere, javac answers with a couple of hundred
"cannot find symbol" lines and the actual missing class is hard to find in them.

This guard turns that into one line naming the class.

It reads the source roots from app/build.gradle, so a new source set is picked up without editing
this file.
"""

import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
GRADLE = os.path.join(HERE, "app", "build.gradle")
MANIFEST = os.path.join(HERE, "stubs.txt")


def source_roots():
    """The java/kotlin source roots, taken from app/build.gradle."""
    roots = []
    try:
        text = open(GRADLE, encoding="utf-8").read()
    except OSError:
        return roots
    for match in re.finditer(r"srcDirs\s*\+?=\s*\[([^\]]*)\]", text):
        for entry in match.group(1).split(","):
            entry = entry.strip().strip("'\"")
            if not entry:
                continue
            path = os.path.normpath(os.path.join(HERE, "app", entry))
            if os.path.isdir(path) and path not in roots:
                roots.append(path)
    # The build file lists most roots; java/ sits beside app/ and is always there.
    for fallback in (os.path.join(HERE, "java"), os.path.join(HERE, "app", "src", "main", "java")):
        if os.path.isdir(fallback) and fallback not in roots:
            roots.append(fallback)
    return roots


def declared_in_tree(fqcn, roots):
    """True when some file in the source roots declares this class itself."""
    package, _, simple = fqcn.rpartition(".")
    package_line = "package " + package + ";"
    declaration = re.compile(r"\b(?:class|interface|enum|object|record)\s+" + re.escape(simple) + r"\b")
    for root in roots:
        for dirpath, _dirnames, filenames in os.walk(root):
            for name in filenames:
                if not name.endswith((".java", ".kt")):
                    continue
                if os.path.splitext(name)[0] not in (simple,):
                    continue
                path = os.path.join(dirpath, name)
                try:
                    text = open(path, encoding="utf-8", errors="replace").read()
                except OSError:
                    continue
                if package_line in text and declaration.search(text):
                    return True
    return False


def main():
    if not os.path.exists(MANIFEST):
        print("check-javac-stubs: stubs.txt is missing")
        return 1

    roots = source_roots()
    if not roots:
        print("check-javac-stubs: could not read source roots from app/build.gradle")
        return 1

    missing = []
    resolved = []
    for line in open(MANIFEST, encoding="utf-8"):
        line = line.strip()
        if not line or line.startswith("#"):
            continue
        parts = line.split()
        if len(parts) < 2:
            print("check-javac-stubs: bad line in stubs.txt: " + line)
            return 1
        fqcn, rel = parts[0], parts[1]
        if os.path.exists(os.path.join(HERE, rel)):
            continue
        if declared_in_tree(fqcn, roots):
            resolved.append(fqcn)
        else:
            missing.append(fqcn)

    for fqcn in resolved:
        print("check-javac-stubs: the real " + fqcn + " is in the tree now, drop its line from stubs.txt")

    if missing:
        print("check-javac-stubs: " + str(len(missing)) + " stand-in class(es) gone and no real class behind them:")
        for fqcn in missing:
            print("  " + fqcn)
        return 1

    print("check-javac-stubs: ok")
    return 0


if __name__ == "__main__":
    sys.exit(main())
