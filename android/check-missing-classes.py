#!/usr/bin/env python3
"""Refuse an import of one of our own classes that is not in the source set.

javac answers a missing class with "cannot find symbol" and a missing directory with "package
does not exist", and neither line says whether the class was never ported or was ported into the
wrong package. The build log then costs a full round trip to read. This reads the same source
roots the build reads (app/build.gradle) and says it here, in one second, with the file:line.

It only checks our own namespaces: a missing third-party class is a dependency question, and the
dependency block answers it. Generated packages (the databinding classes, the wire protos) are
built, not ported, so they are not counted against the tree.
"""

import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
GRADLE = os.path.join(HERE, "app", "build.gradle")

# Ours: everything the port put in the tree.
OURS = ("org.thoughtcrime.", "org.signal.", "org.whispersystems.", "com.devicehealth.", "org.webrtc.")
# Built, not ported: no file to find, and the build generates them before javac runs.
GENERATED = (".databinding.", "org.signal.archive.proto.", "org.whispersystems.signalservice.api.protobuf")
GENERATED_EXACT = ("com.devicehealth.app.R", "org.thoughtcrime.securesms.R", "org.signal.core.ui.R",
                   "org.signal.appsettings.R", "org.signal.mediakeyboard.R", "org.signal.mediasend.R",
                   "org.signal.mediaviewer.R", "org.signal.registration.R", "org.signal.signallogin.R",
                   "com.devicehealth.app.BuildConfig", "org.thoughtcrime.securesms.BuildConfig")


def source_roots():
    text = open(GRADLE, encoding="utf-8").read()
    roots = []
    for match in re.finditer(r"(java|kotlin)\.srcDirs\s*\+?=\s*\[([^\]]*)\]", text):
        for entry in match.group(2).split(","):
            entry = entry.strip().strip("'\"")
            if not entry:
                continue
            path = os.path.normpath(os.path.join(HERE, "app", entry))
            if os.path.isdir(path) and path not in roots:
                roots.append(path)
    return roots


def index(roots):
    """Every class name the build can see, and every package it can see."""
    classes = set()
    packages = set()
    files = []
    for root in roots:
        for base, dirs, names in os.walk(root):
            dirs[:] = [d for d in dirs if d not in ("build", ".git")]
            for name in names:
                if not name.endswith((".java", ".kt")):
                    continue
                path = os.path.join(base, name)
                files.append(path)
                stem = name.rsplit(".", 1)[0]
                try:
                    head = open(path, encoding="utf-8", errors="replace").read(4000)
                except OSError:
                    continue
                m = re.search(r"^\s*package\s+([\w.]+)", head, re.M)
                pkg = m.group(1) if m else ""
                if pkg:
                    packages.add(pkg)
                fqn = (pkg + "." + stem) if pkg else stem
                classes.add(fqn)
                # a Kotlin file facade: Foo.kt is compiled to FooKt when it holds top-level members
                if name.endswith(".kt"):
                    classes.add(fqn + "Kt")
    return classes, packages, files


def import_lines(path):
    try:
        text = open(path, encoding="utf-8", errors="replace").read()
    except OSError:
        return
    for idx, line in enumerate(text.splitlines(), 1):
        m = re.match(r"\s*import\s+(?:static\s+)?([\w.]+(?:\.\*)?)\s*;?\s*$", line)
        if m:
            yield idx, m.group(1)


def main():
    roots = source_roots()
    if not roots:
        print("check-missing-classes: app/build.gradle names no source root")
        return 1
    classes, packages, files = index(roots)

    missing_class = []
    missing_package = []
    for path in files:
        rel = os.path.relpath(path, os.path.dirname(HERE))
        for line_no, target in import_lines(path):
            if not target.startswith(OURS):
                continue
            if any(target.startswith(g) or g in target for g in GENERATED):
                continue
            if target in GENERATED_EXACT:
                continue
            if target.endswith(".*"):
                if target[:-2] not in packages:
                    missing_package.append((rel, line_no, target))
                continue
            if target in classes:
                continue
            # a nested class, a companion, or a member imported from one of our classes
            if any(target.startswith(c + ".") or target.startswith(c + "$") for c in classes):
                continue
            pkg = target.rsplit(".", 1)[0]
            if pkg not in packages:
                missing_package.append((rel, line_no, target))
            else:
                missing_class.append((rel, line_no, target))

    if not missing_class and not missing_package:
        print("check-missing-classes: every import of ours resolves (" + str(len(files)) + " files)")
        return 0

    if missing_package:
        print(str(len(missing_package)) + " import(s) name a package this tree does not have:")
        for rel, line_no, target in missing_package:
            print("  " + rel + ":" + str(line_no) + ": " + target)
    if missing_class:
        print(str(len(missing_class)) + " import(s) name a class this tree does not have:")
        for rel, line_no, target in missing_class:
            print("  " + rel + ":" + str(line_no) + ": " + target)
    return 1


if __name__ == "__main__":
    sys.exit(main())
