#!/usr/bin/env python3
"""Refuse a class our own Java declares package-private and another package calls.

`NativeHealth` was `final class NativeHealth` - package-private - and Kotlin in three other
packages called `NativeHealth.openIntent(...)`. Nothing on this box compiled those files: javac's
set in check-java-compile.sh is thirteen files that the stubs cover, and kotlinc only runs on the
runner. The build paid for it: `cannot access 'NativeHealth': it is package-private in
'com.devicehealth.app'`.

This is the reliable half of that check: a *type* is one declaration line, so it can be read
exactly. Whether a member inside it is public is still the Kotlin compiler's question - a member
reader written here was wrong 54 times out of 54 and was thrown away rather than shipped noisy.
"""
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
JAVA_ROOT = os.path.join(HERE, "java")
OURS = "com.devicehealth.app"

PACKAGE = re.compile(r"^\s*package\s+([\w.]+)\s*;?", re.M)
DECL = re.compile(r"^(?:(public|protected|private)\s+)?((?:abstract|final|strictfp|static)\s+)*(class|interface|enum|record)\s+([A-Z]\w*)", re.M)


def sources(ext):
    for root, dirs, names in os.walk(HERE):
        dirs[:] = [d for d in dirs if d not in ("build", "test", "androidTest", "__pycache__")]
        for n in names:
            if n.endswith(ext):
                yield os.path.join(root, n)


def strip_noise(text):
    """comments and literals removed, one character at a time - a regex ran away here once"""
    out = []
    i, n, state = 0, len(text), None
    while i < n:
        c = text[i]
        nxt = text[i + 1] if i + 1 < n else ""
        if state is None:
            if c == "/" and nxt == "/":
                state = "line"; i += 2; continue
            if c == "/" and nxt == "*":
                state = "block"; i += 2; continue
            if c == '"':
                state = "str"; out.append(" "); i += 1; continue
            if c == "'":
                state = "chr"; out.append(" "); i += 1; continue
            out.append(c); i += 1; continue
        if state == "line":
            if c == "\n":
                state = None; out.append("\n")
            i += 1; continue
        if state == "block":
            if c == "*" and nxt == "/":
                state = None; i += 2; continue
            if c == "\n":
                out.append("\n")
            i += 1; continue
        if c == "\\":
            i += 2; continue
        if (state == "str" and c == '"') or (state == "chr" and c == "'"):
            state = None
        i += 1
    return "".join(out)


def main():
    # OUR package only: the ported layers carry dozens of same-named classes (Util, AlphaAnimation,
    # Log), and a name there says nothing about which one a file means. This guards the code we
    # write, where the names are ours alone.
    ours = {}
    for path in sources(".java"):
        raw = open(path, encoding="utf-8", errors="ignore").read()
        pkg = PACKAGE.search(raw)
        if not pkg or not pkg.group(1).startswith(OURS):
            continue
        for m in DECL.finditer(raw):
            modifier, _, kind, name = m.groups()
            ours[name] = {"path": path, "package": pkg.group(1), "public": modifier == "public"}

    bad = 0
    # one pass per file: every capitalised name that is used as a type, then the map decides
    use = re.compile(r"(?<![\w.$])([A-Z]\w*)\s*(?:\.|\(|\s+[a-z]\w*\s*[=;,)]|\[\])")
    for ext in (".kt", ".java"):
        for path in sources(ext):
            raw = open(path, encoding="utf-8", errors="ignore").read()
            pkg = PACKAGE.search(raw)
            pkg = pkg.group(1) if pkg else ""
            if pkg.startswith(OURS):
                continue              # same package: package-private is the point of it
            # a fully qualified use is the same use: strip the prefix so the pattern sees the name
            text = strip_noise(raw).replace(OURS + ".", "")
            for m in use.finditer(text):
                name = m.group(1)
                info = ours.get(name)
                if info is None or info["public"] or info["path"] == path:
                    continue
                before = text[max(0, m.start() - 12):m.start()]
                if re.search(r"\b(class|object|interface|enum|record)\s+$", before):
                    continue          # this file declares a type of the same name
                line = text[:m.start()].count("\n") + 1
                print(f"{os.path.relpath(path, HERE)}:{line}: {name} is package-private in "
                      f"{info['package']} ({os.path.relpath(info['path'], HERE)}), and this file is in {pkg or '(default)'}")
                bad += 1

    if bad:
        print(f"\nREFUSING: {bad} use(s) of a package-private type from another package. javac and "
              f"kotlinc both say 'cannot access', and the runner build is the one that finds out.")
        return 1

    print(f"check-public-cross-package: ok ({len(ours)} type(s) declared here, every one reached from outside is public)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
