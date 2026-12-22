#!/usr/bin/env python3
"""Turn a javac log into stand-in classes.

javac reports a class we never ported twice: once as "package X does not exist" where the import
is, and once as "cannot find symbol / symbol: class Y / location: package X" at the use. The second
form names both halves, which is enough to write the file.

    python3 gen-javac-stubs.py /tmp/javac.txt            # print what it would write
    python3 gen-javac-stubs.py /tmp/javac.txt --write    # write the files and add them to stubs.txt

It only ever writes a class with no members: a class javac can find. The next build then names the
members the call sites use, which is a much smaller question than "which class is missing".
"""

import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
MANIFEST = os.path.join(HERE, "stubs.txt")
JAVA_ROOT = os.path.join(HERE, "java")

SYMBOL = re.compile(r"symbol:\s+class\s+([\w$]+)")
LOCATION = re.compile(r"location:\s+package\s+([\w.]+)")
PACKAGE_MISSING = re.compile(r"error:\s+package\s+([\w.]+)\s+does not exist")

HEADER = """package {package};

/**
 * OURS. A stand-in for {simple}, which this tree does not carry.
 *
 * Generated from a javac log: the class exists so the build can name it, and it has no members
 * yet. The next build names the members the call sites use.
 */
public class {simple} {{
}}
"""

# A stand-in for a constraint observer is always registered as one: the list in JobManagerFactories
# is a List<ConstraintObserver>, so a stand-in that does not implement the interface fails type
# inference there instead of naming a missing member. The interface methods are the shape the
# interface itself declares, which is not a guess.
OBSERVER_HEADER = """package {package};

import androidx.annotation.NonNull;

import org.thoughtcrime.securesms.jobmanager.ConstraintObserver;

/**
 * OURS. A stand-in for {simple}, which this tree does not carry.
 *
 * Generated from a javac log. It implements ConstraintObserver because every call site registers
 * it as one; the members below are the interface's own, so nothing here is invented.
 */
public class {simple} implements ConstraintObserver {{

  public {simple}(Object... args) {{ }}

  @Override
  public void register(@NonNull Notifier notifier) {{ }}
}}
"""

# A constraint names its observer as a nested type (SomeConstraint.Observer). A stand-in with no
# members cannot satisfy that, so every constraint stand-in carries the nested observer too.
CONSTRAINT_HEADER = """package {package};

import androidx.annotation.NonNull;

import org.thoughtcrime.securesms.jobmanager.ConstraintObserver;

/**
 * OURS. A stand-in for {simple}, which this tree does not carry.
 *
 * Generated from a javac log. It carries a nested Observer because call sites name
 * {simple}.Observer and register it as a ConstraintObserver.
 */
public class {simple} {{

  public {simple}(Object... args) {{ }}

  public static class Observer implements ConstraintObserver {{

    public Observer(Object... args) {{ }}

    @Override
    public void register(@NonNull Notifier notifier) {{ }}
  }}
}}
"""


def parse(path):
    wanted = {}
    pending = None
    for line in open(path, encoding="utf-8", errors="replace"):
        match = SYMBOL.search(line)
        if match:
            pending = match.group(1)
            continue
        if pending:
            where = LOCATION.search(line)
            if where:
                wanted.setdefault((where.group(1), pending), 0)
                pending = None
                continue
            if line.strip() and not line.strip().startswith("location:"):
                pending = None
    packages = set()
    for line in open(path, encoding="utf-8", errors="replace"):
        match = PACKAGE_MISSING.search(line)
        if match:
            packages.add(match.group(1))
    return wanted, packages


def main():
    args = [a for a in sys.argv[1:] if not a.startswith("--")]
    write = "--write" in sys.argv
    if not args:
        print("usage: gen-javac-stubs.py <javac log> [--write]")
        return 2

    wanted, packages = parse(args[0])
    if not wanted:
        print("no 'cannot find symbol / class' pairs in that log")
        print("packages javac called missing: " + (", ".join(sorted(packages)) or "none"))
        return 0

    written = []
    for (package, simple) in sorted(wanted):
        rel = os.path.join("java", *package.split(".")) if package.startswith(("org.", "com.", "net.")) else os.path.join("bubble-port", *package.split("."))
        path = os.path.join(HERE, rel, simple + ".java")
        if os.path.exists(path):
            continue
        if simple.endswith("ConstraintObserver"):
            body = OBSERVER_HEADER.format(package=package, simple=simple)
        elif simple.endswith("Constraint"):
            body = CONSTRAINT_HEADER.format(package=package, simple=simple)
        else:
            body = HEADER.format(package=package, simple=simple)
        if write:
            os.makedirs(os.path.dirname(path), exist_ok=True)
            open(path, "w", encoding="utf-8").write(body)
            written.append((package + "." + simple, rel.replace(os.sep, "/") + "/" + simple + ".java"))
        else:
            print("would write " + rel + "/" + simple + ".java")

    if write and written:
        manifest = open(MANIFEST, encoding="utf-8").read().rstrip("\n")
        for fqcn, rel in written:
            if fqcn + " " not in manifest:
                manifest += "\n" + fqcn.ljust(69) + " " + rel
        open(MANIFEST, "w", encoding="utf-8").write(manifest + "\n")

    print(str(len(written)) + " stand-in(s) written, " + str(len(wanted)) + " pair(s) in the log")
    return 0


if __name__ == "__main__":
    sys.exit(main())
