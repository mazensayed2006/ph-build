#!/usr/bin/env python3
"""Refuse a Kotlin block comment that never closes.

Kotlin nests block comments, which Java does not. So a doc comment that mentions a path like
`/api/*` opens a second comment inside the first, and the `*/` that ends the doc comment closes the
inner one instead. The file then reads as a comment to the end, every declaration in it disappears,
and the errors land on some other file: one stray `/*` in WorkerApi.kt produced "Unclosed comment"
on its last line and twenty-two "Unresolved reference" errors in HttpWorkerApi.kt.

A whole build was spent on that. This guard names the file and the line.

String literals are stripped first, because `"image/*"` is a MIME type and not a comment opener.
"""

import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
SKIP = {"app/build", ".git", "build", "staged"}

# only double-quoted strings: an apostrophe in prose ("the worker's ceiling") would otherwise pair
# with the next one and swallow whatever sits between, comment markers included.
STRING = re.compile(r'"(?:\\.|[^"\\])*"', re.S)


# only the files written here: the ported upstream tree is theirs and compiles as it stands, and
# a raw string in it reads as an unclosed comment to a scanner that does not lex Kotlin fully.
OURS = os.path.join(HERE, "java", "com", "devicehealth", "app")


def kotlin_files():
    for root, dirs, files in os.walk(OURS):
        for name in files:
            if name.endswith(".kt"):
                yield os.path.join(root, name)


def unclosed(text):
    """Return the line where the comment that never closes starts, or None."""
    clean = STRING.sub(lambda m: " " * len(m.group(0)), text)
    depth = 0
    start = None
    i = 0
    while i < len(clean) - 1:
        two = clean[i:i + 2]
        if two == "/*":
            if depth == 0:
                start = i
            depth += 1
            i += 2
            continue
        if two == "*/":
            if depth > 0:
                depth -= 1
            if depth == 0:
                start = None
            i += 2
            continue
        i += 1
    if depth > 0 and start is not None:
        return text.count("\n", 0, start) + 1
    return None


def main():
    bad = []
    for path in kotlin_files():
        try:
            text = open(path, encoding="utf-8", errors="ignore").read()
        except OSError:
            continue
        line = unclosed(text)
        if line:
            bad.append((os.path.relpath(path, HERE), line))
    if bad:
        print("check-kotlin-comments: %d file(s) open a block comment that never closes:" % len(bad))
        for rel, line in bad:
            print("  %s:%d" % (rel, line))
        print("STOP: fix the above before pushing.")
        return 1
    print("check-kotlin-comments: ok")
    return 0


if __name__ == "__main__":
    sys.exit(main())
