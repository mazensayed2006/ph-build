#!/usr/bin/env python3
"""Refuse an activity that exists and cannot be opened.

An activity class that no `<activity>` element names is a button that does nothing: the tap
reaches a startActivity that throws, the catch swallows it, and the screen never appears. Four
screens sat like that - the health page, the sign-in, the profile and the settings - while their
own comments said "not declared in AndroidManifest", because a compile cannot see this.

Only the app's own activities are checked: everything under `java/com/devicehealth/app`. A
library's activity is declared by the library's manifest, which the merger reads.
"""
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
APP = os.path.join(HERE, 'java', 'com', 'devicehealth', 'app')
MANIFEST = os.path.join(HERE, 'AndroidManifest.xml')

CLASS = re.compile(r'^\s*(?:public\s+|internal\s+|open\s+)*(?:abstract\s+)?class\s+(\w+)\s*(?:extends\s+([\w.]+)|:\s*([\w.]+))', re.M)

if not os.path.isdir(APP):
    print('no app sources at', APP)
    sys.exit(0)

manifest = open(MANIFEST, encoding='utf-8').read()
declared = set(re.findall(r'<activity[^>]*android:name="\.?([\w.]+)"', manifest))

missing, checked = [], 0
for name in sorted(os.listdir(APP)):
    if not name.endswith(('.java', '.kt')):
        continue
    path = os.path.join(APP, name)
    text = open(path, encoding='utf-8', errors='replace').read()
    for m in CLASS.finditer(text):
        cls, parent = m.group(1), (m.group(2) or m.group(3) or '')
        if 'Activity' not in parent.split('.')[-1]:
            continue
        if re.search(r'^\s*abstract\s+class\s+' + cls, text, re.M):
            continue
        checked += 1
        if cls not in declared:
            missing.append((name, cls))

if missing:
    for f, cls in missing:
        print(f'{f}: {cls} is an activity and no <activity> names it')
    print(f'\nREFUSING: {len(missing)} of {checked} activity class(es) cannot be opened. A tap '
          f'reaches a startActivity that throws and a catch swallows it.')
    sys.exit(1)

print(f'{checked} activity class(es), all declared')
