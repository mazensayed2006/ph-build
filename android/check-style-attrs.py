#!/usr/bin/env python3
"""Fail when a style sets an attribute that nothing declares.

A style writes its values as <item name="x">. Each one needs a matching <attr name="x"> somewhere:
the app's own attrs file, a declare-styleable, or a library's. aapt only reports this at
processReleaseResources, by name, one round at a time - and a style file is not a layout, so the
layout-side reference guard never looks at it.

The library half is read from the exploded AARs in the Gradle cache, which is where the attributes
appcompat and material bring in actually live. Without that, every appcompat attribute reads as
missing and the guard is noise.
"""
import glob
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))


def res_dirs():
    """The res dirs the build merges, read from app/build.gradle."""
    gradle = os.path.join(HERE, 'app', 'build.gradle')
    try:
        text = open(gradle, encoding='utf-8').read()
    except OSError:
        return []
    for line in text.splitlines():
        if 'res.srcDirs' not in line:
            continue
        found = []
        for raw in re.findall(r"'\.\./([^']+)'", line):
            path = os.path.join(HERE, raw)
            if os.path.isdir(path) and raw not in found:
                found.append(raw)
        if found:
            return found
    return []


ATTR = re.compile(r'<attr\s+name="([^"]+)"')
STYLE = re.compile(r'<style\s+name="([^"]+)"[^>]*>(.*?)</style>', re.S)
ITEM = re.compile(r'<item\s+name="([^"]+)"')

declared = set()
styles = []

for res in res_dirs():
    for dp, _, fns in os.walk(os.path.join(HERE, res)):
        values = os.path.basename(dp).startswith('values')
        for fn in fns:
            if not fn.endswith('.xml'):
                continue
            path = os.path.join(dp, fn)
            try:
                text = open(path, encoding='utf-8', errors='ignore').read()
            except OSError:
                continue
            if not values:
                continue
            for m in ATTR.finditer(text):
                declared.add(m.group(1))
            for m in STYLE.finditer(text):
                styles.append((os.path.relpath(path, HERE), m.group(1), m.group(2)))

library = set()
for lib in glob.glob(os.path.expanduser('~/.gradle/caches/*/transforms/*/transformed/*/res')):
    for dp, _, fns in os.walk(lib):
        if not os.path.basename(dp).startswith('values'):
            continue
        for fn in fns:
            if not fn.endswith('.xml'):
                continue
            try:
                text = open(os.path.join(dp, fn), encoding='utf-8', errors='ignore').read()
            except OSError:
                continue
            for m in ATTR.finditer(text):
                library.add(m.group(1))

missing = []
for path, style, body in styles:
    for m in ITEM.finditer(body):
        name = m.group(1)
        if name.startswith('android:') or name.startswith('*'):
            continue
        if name in declared or name in library:
            continue
        missing.append((path, style, name))

# The names already here are baselined: most are attributes a library declares in a file this
# machine has not unpacked. Only a NEW name fails the build, which is the mistake this guard
# exists for - a style that sets an attribute nobody declared.
BASELINE = os.path.join(HERE, 'style-attrs-baseline.txt')
known = set()
if os.path.exists(BASELINE):
    for line in open(BASELINE, encoding='utf-8'):
        line = line.strip()
        if line and not line.startswith('#'):
            known.add(line)

# A layout attribute with a namespace that is not android: has to be an attribute we or a library
# declares. A framework attribute written as app:layout_gravity looks fine and fails in aapt by
# name only, which is how a dialog layout cost a build round.
LAYOUT_ATTR = re.compile(r'([a-zA-Z][\w]*):([a-zA-Z_][\w]*)=')
for res in res_dirs():
    for dp, _, fns in os.walk(os.path.join(HERE, res)):
        if os.path.basename(dp).startswith('values') or os.path.basename(dp) == 'navigation':
            continue
        for fn in fns:
            if not fn.endswith('.xml'):
                continue
            path = os.path.join(dp, fn)
            try:
                text = open(path, encoding='utf-8', errors='ignore').read()
            except OSError:
                continue
            for m in LAYOUT_ATTR.finditer(text):
                ns, name = m.group(1), m.group(2)
                if ns in ('android', 'xmlns', 'tools', 'xml'):
                    continue
                if name in declared or name in library:
                    continue
                missing.append((os.path.relpath(path, HERE), 'layout ' + ns + ':' + name, name))

seen = set()
for path, style, name in missing:
    if name in seen:
        continue
    seen.add(name)
    if name in known:
        continue
    print('MISSING %s: style %s sets %s, and no attr declares it' % (path, style, name))
new = sorted(n for n in seen if n not in known)
print('check-style-attrs: %d new name(s), %d already on the baseline' % (len(new), len(seen) - len(new)))
sys.exit(1 if new else 0)
