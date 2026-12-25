#!/usr/bin/env python3
"""Refuse a stub field that javac will not accept.

Two shapes came out of the stub generator and both stop the build at the first file:

1. `public static Object NAME;` with no initializer. Inside an interface - and most of the
   stand-ins are interfaces - a field is implicitly final and must be assigned, so javac says
   "= expected" and the error names a line that looks perfectly normal.

2. The same field declared twice in one file, once with a real type and once as `Object`. That
   one compiles the first error away and then answers "variable NAME is already defined".

The fix is always the same and never changes behaviour: write `= null`, and keep one declaration.
"""

import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
SKIP = {"app/build", ".git", "build"}

UNINITIALISED = re.compile(r"^(\s*)public static Object ([A-Za-z_][A-Za-z0-9_]*);[ \t]*$", re.M)
DECLARED = re.compile(r"^[ \t]*(?:public|private|protected)?[ \t]*(?:static[ \t]+)?(?:final[ \t]+)?"
                      r"([A-Za-z_][\w.<>\[\]]*)[ \t]+([A-Za-z_][A-Za-z0-9_]*)[ \t]*(?:=|;)", re.M)


def java_files():
    for root, dirs, files in os.walk(HERE):
        dirs[:] = [d for d in dirs if os.path.relpath(os.path.join(root, d), HERE) not in SKIP]
        for name in files:
            if name.endswith(".java"):
                yield os.path.join(root, name)


def main():
    uninitialised = []
    duplicated = []
    for path in java_files():
        try:
            text = open(path, encoding="utf-8", errors="ignore").read()
        except OSError:
            continue
        rel = os.path.relpath(path, HERE)
        for match in UNINITIALISED.finditer(text):
            line = text.count("\n", 0, match.start()) + 1
            uninitialised.append((rel, line, match.group(2)))
        types = {}
        for match in DECLARED.finditer(text):
            kind, name = match.group(1), match.group(2)
            if kind in ("return", "new", "else", "if", "for", "while", "case", "throw"):
                continue
            # a parameter list is not a field: `Object model,` inside a callback signature
            line_start = text.rfind("\n", 0, match.start()) + 1
            if "(" in text[line_start:match.end()]:
                continue
            types.setdefault(name, set()).add(kind)
        for name, kinds in types.items():
            if len(kinds) > 1 and "Object" in kinds:
                duplicated.append((rel, name, sorted(kinds)))

    if uninitialised:
        print("check-stub-fields: %d static field(s) with no initializer - write `= null`:" % len(uninitialised))
        for rel, line, name in uninitialised[:20]:
            print("  %s:%d  %s" % (rel, line, name))
    if duplicated:
        print("check-stub-fields: %d field(s) declared twice, once as Object:" % len(duplicated))
        for rel, name, kinds in duplicated[:20]:
            print("  %s  %s  %s" % (rel, name, ", ".join(kinds)))
    if uninitialised or duplicated:
        print("STOP: fix the above before pushing.")
        return 1
    print("check-stub-fields: ok")
    return 0


if __name__ == "__main__":
    sys.exit(main())
