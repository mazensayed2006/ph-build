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
    # Kotlin writes `package a.b` with no semicolon, Java writes `package a.b;`: a Kotlin class read
    # through the Java line alone looked like it was not there at all (MediaOverviewViewModel, which
    # the media branch moved from a stand-in to a real .kt).
    package_line = re.compile(r"^\s*package\s+" + re.escape(package) + r"\s*;?\s*$", re.MULTILINE)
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
                if package_line.search(text) and declaration.search(text):
                    return True
    return False




NAV_NAME_RE = re.compile(r'android:name\s*=\s*"([\w.]+)"')

PACKAGE_RE = re.compile(r"^\s*package\s+([\w.]+)", re.MULTILINE)
TYPE_RE = re.compile(r"^\s*(?:(?:public|abstract|final|sealed|data|open|value|inner|enum|annotation|private|internal|protected)\s+)*(?:class|interface|object|record)\s+([A-Z]\w*)", re.MULTILINE)
IMPORT_RE = re.compile(r"^\s*import\s+(?:static\s+)?([\w.]+)\s*;", re.MULTILINE)

# Imports that come from a dependency or the platform rather than from a file here.
LIBRARY_PREFIXES = (
    "android.", "androidx.", "java.", "javax.", "kotlin.", "kotlinx.",
    "com.google.android.", "com.google.common.", "com.google.protobuf.",
    "dagger.", "io.reactivex", "org.jetbrains.", "org.json.", "org.xmlpull.",
    "org.whispersystems.libsignal.", "org.signal.libsignal.",
)


def declared_types(roots):
    """Every top-level type the tree declares, by fully-qualified name."""
    declared = set()
    for root in roots:
        for dirpath, _dirnames, filenames in os.walk(root):
            for name in filenames:
                if not name.endswith((".java", ".kt")):
                    continue
                try:
                    text = open(os.path.join(dirpath, name), encoding="utf-8", errors="replace").read()
                except OSError:
                    continue
                match = PACKAGE_RE.search(text)
                if not match:
                    continue
                for type_match in TYPE_RE.finditer(text):
                    declared.add(match.group(1) + "." + type_match.group(1))
    return declared


def bad_stub_imports(entries, roots):
    """Stub files whose imports name a class this tree does not declare.

    A stub that imports a class we never ported reads as ordinary code and fails only when the
    build reaches it. Checking the stubs on their own keeps the answer short enough to act on.
    """
    declared = declared_types(roots)
    stub_paths = set(os.path.join(HERE, rel) for _fqcn, rel in entries)
    shared = shared_imports(roots, stub_paths)
    problems = []
    for _fqcn, rel in entries:
        path = os.path.join(HERE, rel)
        if not os.path.exists(path):
            continue
        try:
            text = open(path, encoding="utf-8", errors="replace").read()
        except OSError:
            continue
        for match in IMPORT_RE.finditer(text):
            name = match.group(1)
            if name.startswith(LIBRARY_PREFIXES) or name.endswith(".*"):
                continue
            if name in declared:
                continue
            if name.rsplit(".", 1)[0] in declared:
                continue
            if name in shared:
                continue
            problems.append((rel, name))
    return problems


def shared_imports(roots, stub_paths):
    """Imports that a file outside the stub list also makes.

    Something outside our own files provides those - a jar, a generated source, a dependency - and
    a stub using them is no different from the rest of the tree using them.
    """
    shared = set()
    for root in roots:
        for dirpath, _dirnames, filenames in os.walk(root):
            for name in filenames:
                if not name.endswith((".java", ".kt")):
                    continue
                path = os.path.join(dirpath, name)
                if path in stub_paths:
                    continue
                try:
                    text = open(path, encoding="utf-8", errors="replace").read()
                except OSError:
                    continue
                for match in IMPORT_RE.finditer(text):
                    shared.add(match.group(1))
    return shared


def safe_args_classes():
    """The Safe Args classes the navigation graphs make Gradle generate.

    A destination <fragment android:name="a.b.CreateSvrPinFragment"> in a graph makes the
    safeargs plugin emit a.b.CreateSvrPinFragmentArgs and a.b.CreateSvrPinFragmentDirections.
    Those two are build output: a stand-in file for one is a duplicate class, and a stand-in that
    went away is not a missing class. Returns {fully-qualified name: graph path}.
    """
    generated = {}
    for dirpath, _dirnames, filenames in os.walk(HERE):
        if os.sep + "build" + os.sep in dirpath + os.sep:
            continue
        if os.path.basename(dirpath) != "navigation":
            continue
        for name in filenames:
            if not name.endswith(".xml"):
                continue
            path = os.path.join(dirpath, name)
            try:
                text = open(path, encoding="utf-8", errors="replace").read()
            except OSError:
                continue
            if "<navigation" not in text:
                continue
            rel = os.path.relpath(path, HERE)
            for destination in NAV_NAME_RE.findall(text):
                for suffix in ("Args", "Directions"):
                    generated[destination + suffix] = rel
    return generated


def main():
    if not os.path.exists(MANIFEST):
        print("check-javac-stubs: stubs.txt is missing")
        return 1

    roots = source_roots()
    if not roots:
        print("check-javac-stubs: could not read source roots from app/build.gradle")
        return 1

    generated = safe_args_classes()
    duplicates = []
    entries = []
    missing = []
    resolved = []
    generated_gone = []
    for line in open(MANIFEST, encoding="utf-8"):
        line = line.strip()
        if not line or line.startswith("#"):
            continue
        parts = line.split()
        if len(parts) < 2:
            print("check-javac-stubs: bad line in stubs.txt: " + line)
            return 1
        fqcn, rel = parts[0], parts[1]
        entries.append((fqcn, rel))
        if os.path.exists(os.path.join(HERE, rel)):
            if fqcn in generated:
                duplicates.append(fqcn)
            continue
        if fqcn in generated:
            generated_gone.append(fqcn)
        elif declared_in_tree(fqcn, roots):
            resolved.append(fqcn)
        else:
            missing.append(fqcn)

    if duplicates:
        print("check-javac-stubs: " + str(len(duplicates)) + " stand-in file(s) duplicate a class Safe Args generates - delete them:")
        for fqcn in duplicates:
            print("  " + fqcn + "  (" + generated[fqcn] + " generates it)")
        return 1

    for fqcn in generated_gone:
        print("check-javac-stubs: " + fqcn + " is generated by " + generated[fqcn] + ", drop its line from stubs.txt")

    for fqcn in resolved:
        print("check-javac-stubs: the real " + fqcn + " is in the tree now, drop its line from stubs.txt")

    if missing:
        print("check-javac-stubs: " + str(len(missing)) + " stand-in class(es) gone and no real class behind them:")
        for fqcn in missing:
            print("  " + fqcn)
        return 1

    problems = bad_stub_imports(entries, roots)
    if problems:
        print("check-javac-stubs: " + str(len(problems)) + " stub import(s) name a class this tree does not declare:")
        for rel, name in problems:
            print("  " + rel + " -> " + name)
        return 1

    print("check-javac-stubs: ok")
    return 0


if __name__ == "__main__":
    sys.exit(main())
