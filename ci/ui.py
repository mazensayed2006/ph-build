#!/usr/bin/env python3
"""OURS: read the screen, and press one thing on it, without guessing coordinates.

    ui.py texts  ui.xml                 every text and content-description on the screen
    ui.py find   ui.xml <regex>         the first node whose text or desc matches, as "x y"
    ui.py tap    ui.xml <regex>         the same, printed as "TAP <what> at x y"

Bounds in a uiautomator dump are "[x1,y1][x2,y2]"; the press point is the middle of that box.
"""
import re
import sys


def nodes(path):
    import xml.etree.ElementTree as ET
    root = ET.parse(path).getroot()
    for n in root.iter('node'):
        text = n.get('text') or ''
        desc = n.get('content-desc') or ''
        if not text and not desc:
            continue
        m = re.match(r'\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]', n.get('bounds') or '')
        if not m:
            continue
        x1, y1, x2, y2 = (int(v) for v in m.groups())
        yield text, desc, (x1 + x2) // 2, (y1 + y2) // 2


def main():
    if len(sys.argv) < 3:
        print('usage: ui.py texts|find|tap <dump.xml> [regex]')
        return 2
    what, path = sys.argv[1], sys.argv[2]
    pattern = sys.argv[3] if len(sys.argv) > 3 else ''
    if what == 'texts':
        for text, desc, _, _ in nodes(path):
            print(('text=' + text if text else '') + (' desc=' + desc if desc else ''))
        return 0
    rx = re.compile(pattern, re.I)
    for text, desc, x, y in nodes(path):
        if rx.search(text) or rx.search(desc):
            if what == 'find':
                print('%d %d' % (x, y))
            else:
                print('TAP [%s] at %d %d' % (text or desc, x, y))
            return 0
    print('MISS [%s]' % pattern)
    return 1


if __name__ == '__main__':
    sys.exit(main())
