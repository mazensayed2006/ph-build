#!/usr/bin/env python3
"""A ServiceId constant serialized through libsignal, which can answer null.

`ServiceId.toString()` is `libSignalServiceId.toServiceIdString()`, and Kotlin's null check turns a
null there into

  NullPointerException: toServiceIdString(...) must not be null

At runtime the id came from the database and the call has always answered. A *constant* has no such
fallback, and one of them is written while the database is being created on a fresh install:

  SignalDatabase.onCreate -> RecipientTable.insertDeletedContactAtCreationTime
    -> ACI.DELETED_CONTACT.toString() -> NullPointerException

The database never finishes creating, so account setup dies with PH-1B14 - and only on a first open,
which is why it was invisible for weeks of upgrades.

What this refuses: `toString()` on a ServiceId constant (DELETED_CONTACT, UNKNOWN). Use the plain
string constant instead - a constant does not need a native library to tell it its own name.
"""
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
PATTERN = re.compile(r"\b(ACI|PNI|ServiceId)\s*\.\s*(DELETED_CONTACT|UNKNOWN)\s*\.\s*toString\s*\(\s*\)")


def compiled_dirs():
    gradle = os.path.join(HERE, "app", "build.gradle")
    dirs = []
    try:
        with open(gradle, encoding="utf-8", errors="replace") as fh:
            m = re.search(r"java\.srcDirs\s*=\s*\[([^\]]*)\]", fh.read())
        if m:
            for item in re.findall(r"'([^']+)'", m.group(1)):
                p = os.path.normpath(os.path.join(HERE, "app", item))
                if os.path.isdir(p):
                    dirs.append(p)
    except OSError:
        pass
    return dirs or [HERE]


def main():
    problems = []
    for root in compiled_dirs():
        for base, dirs, files in os.walk(root):
            dirs[:] = [d for d in dirs if d not in ("build", ".git", "test", "androidTest")]
            for name in files:
                if not name.endswith((".kt", ".java")):
                    continue
                path = os.path.join(base, name)
                with open(path, encoding="utf-8", errors="replace") as fh:
                    text = fh.read()
                for m in PATTERN.finditer(text):
                    line = text.count("\n", 0, m.start()) + 1
                    problems.append((os.path.relpath(path, HERE), line, m.group(0)))
    if problems:
        print("check-service-id-constants: %d constant(s) serialized through libsignal" % len(problems))
        for path, line, call in problems:
            print("  %s:%d  %s" % (path, line, call))
        print("  Use the plain string constant (ACI.DELETED_CONTACT_STRING) - a null from that call")
        print("  during database creation leaves a fresh install unable to finish setting up.")
        return 1
    print("check-service-id-constants: ok (no ServiceId constant goes through toString())")
    return 0


if __name__ == "__main__":
    sys.exit(main())
