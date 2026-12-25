#!/usr/bin/env python3
"""Refuse an app whose notifications land on a channel that was never created.

On API 26+ `notify()` on a missing channel is dropped silently: the notification is never shown and
nothing is logged that a person would notice. That makes a stale channel id the quietest possible
bug, and this tree had seventeen channels with message names on a device-health app before it was
cut down to three.

Two verdicts:
  - a channel used to build a notification and never created -> REFUSED (exit 1)
  - a channel created and never used                         -> a warning, not a failure. An empty
    channel still shows in the system's notification settings, so it is worth knowing about, but it
    costs nothing at runtime.

Channel ids reach the builder through `NotificationChannels.getInstance().SOMETHING`, so the
constants are resolved here, including constants defined as another constant.
"""
import glob
import re
import sys

CHANNELS_JAVA = 'notifications-port/org/thoughtcrime/securesms/notifications/NotificationChannels.java'
WATCH_SERVICE = 'java/com/devicehealth/app/WatchService.java'

# channel -> who created it, for the report
created = {}
notes = []


def read(path):
    try:
        return open(path, encoding='utf-8', errors='ignore').read()
    except OSError:
        return None


def constants(path):
    """name -> literal value, resolving `X = Y` where Y is another constant in the same file."""
    text = read(path)
    if text is None:
        return {}
    raw = dict(re.findall(r'\bString\s+(\w+)\s*=\s*"([^"]*)"', text))
    alias = dict(re.findall(r'\bString\s+(\w+)\s*=\s*(\w+)\s*;', text))
    for _ in range(5):
        for name, other in alias.items():
            if name not in raw and other in raw:
                raw[name] = raw[other]
    return raw


# ---- what is created ----
text = read(CHANNELS_JAVA)
if text is None:
    print(f'CANNOT CHECK: {CHANNELS_JAVA} is not on this box, so no verdict is possible')
    sys.exit(2)
consts = constants(CHANNELS_JAVA)
for m in re.finditer(r'new NotificationChannel\(\s*([A-Z_][A-Z0-9_]*)\s*,', text):
    name = m.group(1)
    cid = consts.get(name, name)
    created[cid] = f'{CHANNELS_JAVA} ({name})'

# channels the app's own service creates, with its ids as constants
wtext = read(WATCH_SERVICE)
if wtext is None:
    print(f'CANNOT CHECK: {WATCH_SERVICE} is not on this box, so no verdict is possible')
    sys.exit(2)
wconsts = dict(re.findall(r'\bString\s+(CH_\w+)\s*=\s*"([^"]*)"', wtext))
for m in re.finditer(r'new NotificationChannel\(\s*(CH_\w+)\s*,', wtext):
    cid = wconsts.get(m.group(1), m.group(1))
    created[cid] = f'{WATCH_SERVICE} ({m.group(1)})'

# ---- what is used ----
# the channel argument wraps onto the next line in this tree, so take a window and read it out
BUILDER = re.compile(r'(?:NotificationCompat\.Builder|new Notification\.Builder|Notification\.Builder)\s*\(\s*[^,()]+?\s*,\s*([\s\S]{0,200})')
CHANNEL_EXPR = re.compile(r'NotificationChannels\s*\.\s*getInstance\(\)\s*\.\s*(\w+)|(CH_\w+)|(getMessagesChannel\(\))|(\.messagesChannel)')
used = {}          # channel id -> [file:line]
dynamic = []       # channel handed in from outside, cannot be resolved statically

for path in glob.glob('**/*.java', recursive=True) + glob.glob('**/*.kt', recursive=True):
    if '/build/' in path:
        continue
    body = read(path)
    if body is None:
        notes.append(f'cannot read {path}')
        continue
    for m in BUILDER.finditer(body):
        window = m.group(1)
        line = body[:m.start()].count('\n') + 1
        hit = CHANNEL_EXPR.search(window)
        if hit is None:
            dynamic.append((f'{path}:{line}', ' '.join(window.split())[:60]))
            continue
        if hit.group(1):
            name = hit.group(1)
            # the messages channel is a method, not a constant, and it returns the alerts channel
            cid = consts.get(name) if name not in ('getMessagesChannel', 'messagesChannel') else consts.get('DEVICE_ALERTS')
        elif hit.group(2):
            cid = wconsts.get(hit.group(2))
        else:
            cid = consts.get('DEVICE_ALERTS', 'device_alerts')
        if cid is None:
            dynamic.append((f'{path}:{line}', hit.group(0)))
            continue
        used.setdefault(cid, []).append(f'{path}:{line}')

missing = sorted(cid for cid in used if cid not in created)
unused = sorted(cid for cid in created if cid not in used)

for cid in missing:
    print(f'NOT CREATED {cid}  <- ' + ', '.join(used[cid][:4]))
for cid in unused:
    print(f'created but never used: {cid}  ({created[cid]})')
for where, expr in dynamic[:5]:
    print(f'cannot resolve statically: {where} -> {expr}')
for n in notes[:5]:
    print(n)

if missing:
    print(f'\nREFUSING: {len(missing)} channel(s) used by a notification and never created. On API 26+ '
          f'that notification is dropped silently.')
    sys.exit(1)

print(f'{len(created)} channel(s) created, {len(used)} used by a notification, '
      f'{len(unused)} created and unused, {len(dynamic)} handed in from outside')
