#!/usr/bin/env python3
"""Refuse a new colour that is written in the code instead of in a resource.

Every screen we build ourselves has to take their theme. A colour written as `0xFF070B12` in a
Java file cannot follow the system's night mode, cannot be changed in one place, and cannot be
compared against their palette - and this tree has five screens that each spell the same six
colours out again.

The list below is the state on the day the guard was written. It is a floor, not a licence: a new
occurrence anywhere is refused, and converting a screen means deleting its lines from
`hardcoded-colors.baseline` as the colours move into `res/values/colors.xml`.
"""
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
APP = os.path.join(HERE, 'java', 'com', 'devicehealth')
BASELINE = os.path.join(HERE, 'hardcoded-colors.baseline')

COLOUR = re.compile(
    r'0x[0-9A-Fa-f]{8}'          # an ARGB int, the usual way these are written
    r'|#[0-9A-Fa-f]{6,8}'        # a hex string
    r'|Color\.parseColor\s*\('
    r'|Color\.rgb\s*\('
    r'|Color\.argb\s*\('
)
TYPEFACE = re.compile(r'Typeface\.create\s*\(|Typeface\.(DEFAULT_BOLD|SERIF|MONOSPACE|DEFAULT)\b')


def scan():
    found = {}
    for root, dirs, files in os.walk(APP):
        dirs[:] = [d for d in dirs if d not in ('build', '.git')]
        for name in sorted(files):
            if not name.endswith(('.java', '.kt')):
                continue
            path = os.path.join(root, name)
            rel = os.path.relpath(path, HERE)
            hits = []
            for n, line in enumerate(open(path, encoding='utf-8', errors='replace'), 1):
                if line.lstrip().startswith(('*', '//', '/*')):
                    continue
                if COLOUR.search(line) or TYPEFACE.search(line):
                    hits.append((n, line.strip()))
            if hits:
                found[rel] = hits
    return found


def load_baseline():
    if not os.path.exists(BASELINE):
        return {}
    out = {}
    for line in open(BASELINE, encoding='utf-8'):
        line = line.rstrip('\n')
        if not line or line.startswith('#'):
            continue
        rel, _, snippet = line.partition('\t')
        out.setdefault(rel, []).append(snippet)
    return out


def main():
    found = scan()
    if '--write-baseline' in sys.argv:
        with open(BASELINE, 'w', encoding='utf-8') as f:
            f.write('# colours and typefaces written in code, one line per occurrence.\n')
            f.write('# delete a line when its colour moves into res/values/colors.xml.\n')
            for rel in sorted(found):
                for _, snippet in found[rel]:
                    f.write(f'{rel}\t{snippet}\n')
        total = sum(len(v) for v in found.values())
        print(f'baseline written: {total} occurrence(s) in {len(found)} file(s)')
        return 0

    baseline = load_baseline()
    new, kept = [], 0
    for rel, hits in found.items():
        allowed = list(baseline.get(rel, []))
        for n, snippet in hits:
            if snippet in allowed:
                allowed.remove(snippet)
                kept += 1
            else:
                new.append((rel, n, snippet))

    if new:
        for rel, n, snippet in new[:12]:
            print(f'{rel}:{n}  {snippet[:90]}')
        print(f'\nREFUSING: {len(new)} new colour(s) or typeface(s) written in code. They belong in '
              f'res/values/colors.xml so the screen can follow their theme.')
        return 1

    print(f'{kept} hardcoded colour(s) left, all on the baseline, in {len(found)} file(s)')
    return 0


if __name__ == '__main__':
    sys.exit(main())
