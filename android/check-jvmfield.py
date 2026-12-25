#!/usr/bin/env python3
"""Refuse two @JvmField annotations on the same property.

A forwarder is two lines: @JvmField and the val under it. When prune-r-forwarders.py dropped a
forwarder whose resource was gone it dropped only the val, so the annotation landed on the next
property - and Kotlin refuses the file for a repeated annotation. It cost 21 Kotlin errors, and
nothing said why, because the file is generated and nobody reads it.

The generator no longer does that. This is what catches it if it ever does again.
"""
import glob
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))


def main():
    bad = []
    files = sorted(glob.glob(os.path.join(HERE, "glue", "**", "R.kt"), recursive=True))
    for path in files:
        lines = open(path, encoding="utf-8").read().split("\n")
        for i in range(1, len(lines)):
            if lines[i].strip() == "@JvmField" and lines[i - 1].strip() == "@JvmField":
                bad.append((os.path.relpath(path, os.path.dirname(HERE)), i + 1))
    if bad:
        print(f"{len(bad)} repeated @JvmField annotation(s):")
        for rel, line in bad:
            print(f"  {rel}:{line}")
        return 1
    print(f"no repeated @JvmField in {len(files)} bridge file(s)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
