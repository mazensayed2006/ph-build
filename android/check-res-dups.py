#!/usr/bin/env python3
"""Fail if a resource name is defined twice across ported-res/values*/ (resource merger rejects it)."""
import re, sys, collections, pathlib
root = pathlib.Path(__file__).parent / 'ported-res'
seen = collections.defaultdict(list)
for f in root.rglob('*.xml'):
    if not f.parent.name.startswith('values'):
        continue
    try:
        txt = f.read_text(encoding='utf-8')
    except Exception as e:
        print('unreadable', f, e); continue
    for m in re.finditer(r'<(string|color|dimen|bool|integer|style|plurals|string-array|integer-array|array|attr|item)\s+name="([^"]+)"', txt):
        seen[(m.group(1), m.group(2), f.parent.name)].append(str(f.relative_to(root)))
bad = {k: v for k, v in seen.items() if len(v) > 1}
for (tag, name, qual), files in sorted(bad.items()):
    print(f'DUP {tag}/{name} in {qual}: {", ".join(sorted(set(files)))}')
print(f'{len(bad)} duplicate resource names' + ('' if not bad else ' -- FIX BEFORE PUSH'))
sys.exit(1 if bad else 0)
