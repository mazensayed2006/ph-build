#!/usr/bin/env python3
"""A report from this app never leaves for anyone but us.

Their build pre-addressed the share sheet to Signal's support address, and the debug-log screen
offered to upload to Signal's own server. This app is not Signal: a disguised app that mails a
package name and a stack trace to a third party is a leak, whatever the intent behind it.

So the addresses are refused here rather than remembered.
"""
import re
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent

FORBIDDEN = [
    (re.compile(r'support@signal\.org', re.I), 'Signal support address'),
    (re.compile(r'setEmailTo', re.I), 'a share intent with a fixed recipient'),
    (re.compile(r'debuglogs?\.signal\.org', re.I), 'Signal debug-log host'),
]


def main():
    problems = []
    for path in sorted(list(HERE.rglob('*.kt')) + list(HERE.rglob('*.java'))):
        if 'build/' in str(path):
            continue
        text = path.read_text(encoding='utf-8', errors='replace')
        for pattern, what in FORBIDDEN:
            for m in pattern.finditer(text):
                line = text[:m.start()].count('\n') + 1
                problems.append('%s:%d carries %s' % (path.relative_to(HERE), line, what))

    if problems:
        for p in problems:
            print('check-no-external-support: FAIL - ' + p)
        print('\nREFUSING: a report that goes to a third party is a leak, not a feature.')
        return 1

    print('check-no-external-support: ok (no report path addresses anyone but our own endpoint)')
    return 0


if __name__ == '__main__':
    sys.exit(main())
