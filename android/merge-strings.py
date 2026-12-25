#!/usr/bin/env python3
"""Union two branches' `res/values*/strings.xml` when git left a conflict.

Every new screen branch creates `res/values/strings.xml` and `res/values-ar/strings.xml` from
nothing, so the second one to merge is an add/add conflict even though the two sides share no
string names. Taking either side loses the other screen's text and the build then fails on a
missing resource in code that is not even in the diff.

This keeps every name, ours first, theirs' new ones after, and refuses to guess when the same
name carries two different bodies - that is a real disagreement and a person has to pick.

Usage: merge-strings.py [file ...]   (default: every conflicted strings.xml in the tree)
"""
import glob
import re
import subprocess
import sys

ENTRY = re.compile(r'<(string|plurals)\b[^>]*?name="([^"]+)"[^>]*?(?:/>|>.*?</\1>)', re.S)


def conflicted():
    out = subprocess.run(['git', 'diff', '--name-only', '--diff-filter=U'],
                         capture_output=True, text=True).stdout.split()
    return [f for f in out if f.endswith('strings.xml')]


def split(text):
    m = re.search(r'^<<<<<<< [^\n]*\n(.*?)^=======\n(.*?)^>>>>>>> [^\n]*\n', text, re.S | re.M)
    if not m:
        return None
    return m.group(1), m.group(2), m.span()


def entries(block):
    seen, order = {}, []
    for e in ENTRY.finditer(block):
        name = e.group(2)
        if name not in seen:
            seen[name] = e.group(0).strip()
            order.append(name)
    return seen, order


def main():
    paths = sys.argv[1:] or conflicted()
    if not paths:
        print('no conflicted strings.xml')
        return 0
    rc = 0
    for path in paths:
        text = open(path).read()
        parts = split(text)
        if not parts:
            print(f'{path}: no conflict block here')
            continue
        ours, theirs, span = parts
        a, a_order = entries(ours)
        b, b_order = entries(theirs)
        clash = [n for n in b_order if n in a and a[n] != b[n]]
        if clash:
            print(f'{path}: {len(clash)} name(s) carry two different bodies: {", ".join(clash[:5])}')
            rc = 1
            continue
        added = [n for n in b_order if n not in a]
        merged = ''.join('  ' + a[n] + '\n' for n in a_order) + ''.join('  ' + b[n] + '\n' for n in added)
        open(path, 'w').write(text[:span[0]] + merged + text[span[1]:])
        print(f'{path}: {len(a_order) + len(added)} strings, {len(added)} kept from the other side')
    return rc


if __name__ == '__main__':
    sys.exit(main())
