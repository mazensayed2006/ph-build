#!/usr/bin/env python3
"""Refuse a colour a source file names and the bridge does not forward.

Ten javac errors once came from five colours that their code names (org.signal.core.ui.R.color.
core_red and friends) and the bridge for that package never mirrored. All five were defined in
res/values the whole time: only the glue R was short, and nothing said so until a build ran.

This reads the use sites and the bridges together, so the answer comes in a second instead of a
build. A name is fine when the bridge forwards it, or when the bridge is the generated one and the
name is defined in a merged res directory.
"""

import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))

# package -> the glue bridge that answers for it
BRIDGES = {
    "org.signal.core.ui": "glue/org/signal/core/ui/R.kt",
    "org.thoughtcrime.securesms": "glue/org/thoughtcrime/securesms/R.kt",
    "org.signal.appsettings": "glue/org/signal/appsettings/R.kt",
    "org.signal.mediakeyboard": "glue/org/signal/mediakeyboard/R.kt",
    "org.signal.mediasend": "glue/org/signal/mediasend/R.kt",
    "org.signal.mediaviewer": "glue/org/signal/mediaviewer/R.kt",
    "org.signal.registration": "glue/org/signal/registration/R.kt",
    "org.signal.signallogin": "glue/org/signal/signallogin/R.kt",
}

SKIP = {"build", ".git", "parked", "staged", "assets", "__pycache__"}


def res_colors():
    """Every colour name the build can see, from the res dirs app/build.gradle merges."""
    gradle = os.path.join(HERE, "app", "build.gradle")
    dirs = []
    try:
        for line in open(gradle, encoding="utf-8"):
            if "res.srcDirs" not in line:
                continue
            for raw in re.findall(r"'\.\./([^']+)'", line):
                path = os.path.join(HERE, raw)
                if os.path.isdir(path):
                    dirs.append(path)
    except OSError:
        pass
    names = set()
    for root in dirs:
        for base, subdirs, files in os.walk(root):
            subdirs[:] = [d for d in subdirs if d.startswith("values")]
            for name in files:
                if not name.endswith(".xml"):
                    continue
                try:
                    text = open(os.path.join(base, name), encoding="utf-8", errors="replace").read()
                except OSError:
                    continue
                names.update(re.findall(r'<color\s+name="([^"]+)"', text))
    return names


def forwarded(pkg):
    path = os.path.join(HERE, BRIDGES[pkg])
    try:
        text = open(path, encoding="utf-8").read()
    except OSError:
        return None
    start = text.find("object color {")
    if start < 0:
        return set()
    end = text.find("\n    }", start)
    return set(re.findall(r"val (\w+) =", text[start:end]))


def main():
    colors = res_colors()
    bridges = {pkg: forwarded(pkg) for pkg in BRIDGES}
    pattern = re.compile(r"\b(" + "|".join(re.escape(p) for p in BRIDGES) + r")\.R\.color\.(\w+)")

    problems = []
    for base, dirs, files in os.walk(HERE):
        dirs[:] = [d for d in dirs if d not in SKIP]
        for name in files:
            if not name.endswith((".java", ".kt")):
                continue
            path = os.path.join(base, name)
            try:
                text = open(path, encoding="utf-8", errors="replace").read()
            except OSError:
                continue
            for idx, line in enumerate(text.splitlines(), 1):
                for m in pattern.finditer(line):
                    pkg, colour = m.group(1), m.group(2)
                    have = bridges[pkg]
                    if have is None:
                        problems.append((os.path.relpath(path, os.path.dirname(HERE)), idx,
                                         f"{pkg}.R.color.{colour}", "no bridge file"))
                        continue
                    if colour in have:
                        continue
                    if colour in colors:
                        problems.append((os.path.relpath(path, os.path.dirname(HERE)), idx,
                                         f"{pkg}.R.color.{colour}",
                                         "defined in res, missing from the bridge"))
                    else:
                        problems.append((os.path.relpath(path, os.path.dirname(HERE)), idx,
                                         f"{pkg}.R.color.{colour}", "no such colour"))

    if problems:
        print(f"{len(problems)} colour reference(s) the bridge does not answer:")
        for rel, line, target, why in problems:
            print(f"  {rel}:{line}: {target}  ({why})")
        return 1
    print("every R.color reference resolves through its bridge")
    return 0


if __name__ == "__main__":
    sys.exit(main())
