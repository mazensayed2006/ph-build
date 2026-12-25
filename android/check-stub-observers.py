#!/usr/bin/env python3
"""Refuse a build when a constraint stand-in is not shaped like a constraint observer.

The observer list in JobManagerFactories is a List<ConstraintObserver>. A stand-in that does not
implement that interface fails type inference there, and javac reports it as "inference variable T
has incompatible bounds" with a long list of types, which names nothing to fix. The stand-ins are
generated, so this guard checks the shape the generator is supposed to produce and refuses when a
regenerated or hand-edited stand-in drifts away from it.

Two shapes are required:
  * a stand-in whose name ends with ConstraintObserver implements ConstraintObserver;
  * a stand-in whose name ends with Constraint carries a nested Observer that does.
"""

import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
MANIFEST = os.path.join(HERE, "stubs.txt")


def read_manifest():
    entries = []
    try:
        text = open(MANIFEST, encoding="utf-8").read()
    except OSError:
        return entries
    for line in text.splitlines():
        parts = line.split()
        if len(parts) == 2 and parts[0].endswith(("ConstraintObserver", "Constraint")):
            entries.append((parts[0], parts[1]))
    return entries


def main():
    problems = []

    for fqcn, rel in read_manifest():
        path = os.path.join(HERE, rel)
        simple = fqcn.rpartition(".")[2]

        try:
            text = open(path, encoding="utf-8").read()
        except OSError:
            problems.append(fqcn + ": listed in stubs.txt but " + rel + " is missing")
            continue

        if simple.endswith("ConstraintObserver"):
            if "implements ConstraintObserver" not in text:
                problems.append(fqcn + ": does not implement ConstraintObserver")
            elif "void register(" not in text:
                problems.append(fqcn + ": implements ConstraintObserver but has no register method")
        elif simple.endswith("Constraint"):
            if "class Observer" not in text:
                problems.append(fqcn + ": has no nested Observer for call sites that name " + simple + ".Observer")
            elif "implements ConstraintObserver" not in text:
                problems.append(fqcn + ": nested Observer does not implement ConstraintObserver")

    if problems:
        print("check-stub-observers: " + str(len(problems)) + " problem(s)")
        for problem in problems:
            print("  " + problem)
        print("regenerate the stand-in with gen-javac-stubs.py, or give it the interface's own shape")
        return 1

    print("check-stub-observers: ok")
    return 0


if __name__ == "__main__":
    sys.exit(main())
