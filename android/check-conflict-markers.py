#!/usr/bin/env python3
"""Refuse a tree that still has a merge conflict in it.

A conflict marker in a Kotlin file is a compile error, but in an XML or Markdown file it is not:
the resource parser sees a tag it ignores, the build succeeds, and the marker ships. This is the
one guard that has to run on every file type to be worth anything.
"""
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
SKIP_DIRS = ('build', '.git', 'node_modules')
MARKERS = ('<<<<<<< ', '>>>>>>> ')
TEXT = ('.kt', '.java', '.xml', '.md', '.json', '.gradle', '.py', '.sh', '.pro', '.properties')

bad = []
for root, dirs, files in os.walk(HERE):
    dirs[:] = [d for d in dirs if d not in SKIP_DIRS]
    for name in files:
        if not name.endswith(TEXT):
            continue
        path = os.path.join(root, name)
        try:
            for n, line in enumerate(open(path, encoding='utf-8', errors='replace'), 1):
                if line.startswith(MARKERS) or line.rstrip() == '=======':
                    bad.append((os.path.relpath(path, HERE), n))
                    break
        except OSError:
            pass

if bad:
    for path, line in bad[:10]:
        print(f'{path}:{line}')
    print(f'\nREFUSING: {len(bad)} file(s) still carry a merge conflict marker.')
    sys.exit(1)
print('0 conflict markers')
