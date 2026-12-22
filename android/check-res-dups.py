#!/usr/bin/env python3
"""Fail if a resource name is defined twice for the same qualifier across our res dirs.

All of these dirs are merged into one module, so two files defining the same
type/name/qualifier stop the build at "Duplicate resources" before Kotlin runs.
"""
import re, sys, collections, pathlib

RES_DIRS = ['res', 'ported-res', 'avatar-res', 'bubble-res', 'donations-res', 'emoji-res',
            'share-res', 'stories-res', 'mediakeyboard-res', 'passwordmanager-res']
TAGS = r'(string|color|dimen|bool|integer|style|plurals|string-array|integer-array|array|fraction)'
NAME_RE = re.compile(r'<' + TAGS + r'\s+name="([^"]+)"')
LAYOUT_TAGS = ('layout', 'drawable', 'mipmap', 'anim', 'animator', 'menu', 'navigation', 'raw', 'xml',
               'font', 'color', 'interpolator', 'transition')

seen = collections.defaultdict(list)
for base in RES_DIRS:
    root = pathlib.Path(base)
    if not root.is_dir():
        continue
    for f in root.rglob('*'):
        if not f.is_file():
            continue
        qual = f.parent.name
        if f.suffix == '.xml':
            try:
                txt = f.read_text(encoding='utf-8')
            except OSError:
                continue
            for m in NAME_RE.finditer(txt):
                seen[(m.group(1), m.group(2), qual)].append(str(f))
        kind = qual.split('-')[0]
        if kind in LAYOUT_TAGS:
            stem = f.name.split('.')[0]
            seen[(kind, stem, qual)].append(str(f))

bad = {k: sorted(set(v)) for k, v in seen.items() if len(set(v)) > 1}
for (tag, name, qual), files in sorted(bad.items()):
    print(f'DUP {tag}/{name} [{qual}]: {", ".join(files)}')
print(f'{len(bad)} duplicate resource names' + ('' if not bad else ' -- FIX BEFORE PUSH'))
sys.exit(1 if bad else 0)
