#!/usr/bin/env python3
"""Refuse a component that exists and cannot be started.

An activity class that no `<activity>` element names is a button that does nothing: the tap
reaches a startActivity that throws, the catch swallows it, and the screen never appears. Four
screens sat like that - the health page, the sign-in, the profile and the settings - while their
own comments said "not declared in AndroidManifest", because a compile cannot see this.

A service is the same hole with a worse symptom. Starting an undeclared service throws
`ActivityNotFoundException` before any work happens, so a data-only push woke the app, the first
call in the handler threw, and the fetch was never enqueued - six ported services were missing,
and the message only appeared when the app was opened.

Two checks, one rule:

1. Every concrete activity in `java/com/devicehealth/app` must be named by an `<activity>`. A
   library's activity is declared by the library's manifest, which the merger reads, so only the
   app's own are checked.
2. Every concrete service class in this tree that some code builds an `Intent(context, X::class)`
   for must be named by a `<service>`. That reference is the exact failure mode: nothing else
   starts a service by class name.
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

# ---------- services ----------

SKIP = {'build', 'parked', 'staged', '.git', 'node_modules', 'assets'}
SERVICE_BASE = ('Service', 'JobService', 'FirebaseMessagingService', 'SafeForegroundService',
                'MediaSessionService', 'IntentService')
DECLARED_SERVICE = re.compile(r'<service[^>]*android:name="([\w.$]+)"')

declared_services = set()
for name in DECLARED_SERVICE.findall(manifest):
    declared_services.add(re.split(r'[.$]', name)[-1])

def sources():
    for root, dirs, files in os.walk(HERE):
        dirs[:] = [d for d in dirs if d not in SKIP]
        for name in files:
            if name.endswith(('.java', '.kt')):
                yield os.path.join(root, name)

texts = {path: open(path, encoding='utf-8', errors='replace').read() for path in sources()}

services = []
for path, text in texts.items():
    for m in CLASS.finditer(text):
        cls, parent = m.group(1), (m.group(2) or m.group(3) or '')
        if parent.split('.')[-1] not in SERVICE_BASE:
            continue
        if re.search(r'^\s*abstract\s+class\s+' + cls, text, re.M):
            continue
        services.append((path, cls))

missing_services = []
checked_services = 0
for path, cls in sorted(services):
    started = [
        where for where, text in texts.items()
        if re.search(r'Intent\s*\([^)]*,\s*' + cls + r'(\.class|::class)', text)
    ]
    if not started:
        continue
    checked_services += 1
    if cls not in declared_services:
        missing_services.append((os.path.relpath(started[0], HERE), cls))

if missing_services:
    for where, cls in missing_services:
        print(f'{where}: starts {cls} and no <service> names it')
    print(f'\nREFUSING: {len(missing_services)} of {checked_services} service(s) a start would throw '
          f'on. The work never runs and the caller sees an exception instead.')

# 3. A ComponentName built for a class the manifest does not name is the same hole one layer down:
#    JobScheduler schedules against exactly that component and throws on the main thread.
component_targets = []
for where, text in texts.items():
    for cls in re.findall(r'new\s+ComponentName\s*\(\s*[^,]+,\s*(\w+)\.class', text):
        component_targets.append((where, cls))

missing_components = [(os.path.relpath(where, HERE), cls)
                      for where, cls in component_targets
                      if cls not in declared_services]

if missing_components:
    for where, cls in missing_components:
        print(f'{where}: schedules a job on {cls}, and no <service> names it')
    print(f'\nREFUSING: {len(missing_components)} component(s) the system would refuse to schedule. '
          f'On the phone that is "Tried to schedule job for non-existent component", thrown on the '
          f'main thread as the app opens.')

print(f'{checked} activity class(es), all declared')
if missing_services or missing_components:
    sys.exit(1)
print(f'{checked_services} service class(es) started by name, all declared')
