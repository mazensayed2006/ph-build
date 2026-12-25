#!/usr/bin/env python3
"""Fail if a .java file's braces do not balance.

A Java file that lost a brace still parses far enough that the errors surface in *other* files: an
"unresolved reference" for a getter that is right there in the source. That is how a missing `}` from
the payments cut cost six compile errors across five Kotlin files.

Strings, char literals and comments are stripped before counting: raw counting flags every file with a
brace inside a string or a comment, and a guard people learn to ignore is worse than no guard.
"""
import os, re, sys

SRC = """java store-port-next glide-port glue net-port appsettings-port archive-port attachments-port audio-port avatar-port backup-port badges-port bubble-port camera-port core-network-port core-util-jvm-port core-util-port database-model-port database-port dependencies-port donations-port editor-port emoji-port groups-port jobmanager-port jobs-port keyvalue-port migrations-port mms-port network-port notifications-port payments-port providers-port recipients-port registration-port remote-config-port settings-port share-port stories-port mediakeyboard-port uicomponents-port passwordmanager-port conversation-port contacts-port paging-port fills-port stickers-media-port singles-port recipients-ui-port signal-service-port storage-port store-port tail-port ui-port util-port video-port viewer-port""".split()

def source_dirs():
    """Read the java/kotlin srcDirs out of app/build.gradle, so a new port layer is scanned the
    moment it is wired instead of being silently skipped by a hardcoded list."""
    here = os.path.dirname(os.path.abspath(__file__))
    gradle = os.path.join(here, "app", "build.gradle")
    try:
        text = open(gradle, encoding="utf-8").read()
    except OSError:
        return []
    found = []
    for line in text.splitlines():
        if "srcDirs" not in line:
            continue
        for raw in re.findall(r"'(\.\./[^']+)'", line):
            name = raw[3:]
            if os.path.isdir(os.path.join(here, name)) and name not in found:
                found.append(name)
    return found


def strip_code(text):
    out = []
    i, n = 0, len(text)
    while i < n:
        c = text[i]
        if c == '/' and i + 1 < n and text[i + 1] == '/':
            j = text.find('\n', i)
            i = n if j < 0 else j
        elif c == '/' and i + 1 < n and text[i + 1] == '*':
            j = text.find('*/', i + 2)
            i = n if j < 0 else j + 2
        elif c == '"':
            i += 1
            while i < n:
                if text[i] == '\\':
                    i += 2
                    continue
                if text[i] == '"':
                    i += 1
                    break
                i += 1
        elif c == "'":
            i += 1
            while i < n:
                if text[i] == '\\':
                    i += 2
                    continue
                if text[i] == "'":
                    i += 1
                    break
                i += 1
        else:
            out.append(c)
            i += 1
    return ''.join(out)

bad = []
unreadable = []
count = 0
for d in (source_dirs() or SRC):
    for dp, _, fns in os.walk(d):
        if '/build/' in dp or '/generated/' in dp:
            continue
        for fn in fns:
            if not fn.endswith('.java'):
                continue
            count += 1
            p = os.path.join(dp, fn)
            code = strip_code(open(p, encoding='utf-8', errors='ignore').read())
            delta = code.count('{') - code.count('}')
            if delta != 0:
                bad.append((p, delta))

for p, delta in sorted(bad):
    print(f'UNBALANCED {p}: {delta:+d} braces')
print(f'{len(bad)} unbalanced of {count} java files' + ('' if not bad else ' -- FIX BEFORE PUSH'))
sys.exit(1 if bad else 0)
