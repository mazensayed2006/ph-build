#!/usr/bin/env python3
"""Refuse a layout that names a view class this tree does not have.

`attachment_keyboard_button_item.xml` named `org.thoughtcrime.securesms.components.ButtonStripItemView`,
a class nobody ported. Nothing failed until the keyboard was opened on a phone, and then it was an
`InflateException` on the first measure: the "+" button looked dead and the stack named the layout,
not the missing class.

So: every fully-qualified class named in a layout (`<org.foo.Bar`, `<view class="...">`) must have a
`.kt` or `.java` file of that name in this tree, in that package. Anything else is a screen that
inflates fine until somebody taps it.

A class that legitimately comes from a library rather than this tree goes in
`android/layout-classes-allow.txt` with the reason, so the exception is visible in review.
"""
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ALLOW = os.path.join(HERE, "layout-classes-allow.txt")

# their classes live in these packages, ours in com.devicehealth: anything else is a platform or
# androidx widget, which the framework resolves and this check has no business judging
THEIRS = ("org.thoughtcrime.securesms.", "org.signal.", "org.whispersystems.")
OURS = ("com.devicehealth.",)

TAG = re.compile(r"<([a-z][\w]*\.[\w.]+)")
CLASS_ATTR = re.compile(r'<view[^>]*class="([\w.]+)"', re.S)


def allowed():
    out = set()
    try:
        text = open(ALLOW, encoding="utf-8").read()
    except OSError:
        return out
    for line in text.splitlines():
        line = line.split("#", 1)[0].strip()
        if line:
            out.add(line)
    return out


def layouts():
    for root, dirs, files in os.walk(HERE):
        dirs[:] = [d for d in dirs if d not in ("build", ".git", "java-stubs")]
        if not os.path.basename(root).startswith(("res", "ported-res", "bubble-res")) and "/layout" not in root:
            continue
        for name in files:
            if name.endswith(".xml") and os.path.basename(root) == "layout":
                yield os.path.join(root, name)


def declared():
    """package.Class -> the file that declares it"""
    table = {}
    for root, dirs, files in os.walk(HERE):
        dirs[:] = [d for d in dirs if d not in ("build", ".git", "java-stubs")]
        for name in files:
            if not name.endswith((".kt", ".java")):
                continue
            path = os.path.join(root, name)
            try:
                text = open(path, encoding="utf-8", errors="ignore").read(4000)
            except OSError:
                continue
            pkg = re.search(r"^\s*package\s+([\w.]+)", text, re.M)
            if pkg:
                table[pkg.group(1) + "." + name.rsplit(".", 1)[0]] = path
    return table


def main():
    have = declared()
    allow = allowed()
    bad = 0
    seen = set()
    for path in layouts():
        rel = os.path.relpath(path, HERE)
        text = open(path, encoding="utf-8", errors="ignore").read()
        names = TAG.findall(text) + CLASS_ATTR.findall(text)
        for fq in names:
            if not fq.startswith(THEIRS + OURS):
                continue
            if fq in have or fq in allow or fq in seen:
                continue
            seen.add(fq)
            print(f"{rel}: <{fq}> - no {fq.rsplit('.', 1)[-1]}.kt/.java in that package, so this "
                  f"layout throws InflateException the moment it is opened")
            bad += 1

    if bad:
        print(f"\nREFUSING: {bad} view class(es) a layout names and this tree does not have.")
        return 1

    print("check-layout-classes: ok (every their-class a layout names is in the tree)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
