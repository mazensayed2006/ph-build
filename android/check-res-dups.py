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
# attrs, declare-styleables and ids are resources too, and the compiler counts them the same way.
# An attr declared inside a styleable is a global attr resource, so the same name in two files is a
# duplicate even though the styleables themselves differ. Within one file it is legal and Signal's own
# attrs.xml relies on that.
ATTR_RE = re.compile(r'<attr\s+name="([^"]+)"')
STYLEABLE_RE = re.compile(r'<declare-styleable\s+name="([^"]+)"')
ITEM_ID_RE = re.compile(r'<item\s+name="([^"]+)"\s+type="id"')
ITEM_ID_RE2 = re.compile(r'<item\s+type="id"\s+name="([^"]+)"')
LAYOUT_TAGS = ('layout', 'drawable', 'mipmap', 'anim', 'animator', 'menu', 'navigation', 'raw', 'xml',
               'font', 'color', 'interpolator', 'transition')

seen = collections.defaultdict(list)
in_file = collections.Counter()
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
                in_file[(m.group(1), m.group(2), qual, str(f))] += 1
            for m in ATTR_RE.finditer(txt):
                seen[('attr', m.group(1), qual)].append(str(f))
            for m in STYLEABLE_RE.finditer(txt):
                seen[('styleable', m.group(1), qual)].append(str(f))
            for rx in (ITEM_ID_RE, ITEM_ID_RE2):
                for m in rx.finditer(txt):
                    seen[('id', m.group(1), qual)].append(str(f))
        kind = qual.split('-')[0]
        if kind in LAYOUT_TAGS:
            stem = f.name.split('.')[0]
            seen[(kind, stem, qual)].append(str(f))

bad = {}
for k, v in seen.items():
    files = sorted(set(v))
    # an attr repeated inside several styleables of the SAME file is legal; across files it is not
    if k[0] == 'attr':
        if len(files) > 1:
            bad[k] = files
    elif len(files) > 1:
        bad[k] = files
# the same name twice in one file is the same duplicate, and the merge step stops on it first
for (tag, name, qual, path), count in sorted(in_file.items()):
    if count > 1 and (tag, name, qual) not in bad:
        bad[(tag, name, qual)] = [path + ' (defined ' + str(count) + ' times in this file)']
for (tag, name, qual), files in sorted(bad.items()):
    print(f'DUP {tag}/{name} [{qual}]: {", ".join(files)}')
print(f'{len(bad)} duplicate resource names' + ('' if not bad else ' -- FIX BEFORE PUSH'))
sys.exit(1 if bad else 0)
