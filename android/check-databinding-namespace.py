#!/usr/bin/env python3
"""Fail if a file imports a view binding from a namespace this app does not generate.

The app's namespace is com.devicehealth.app, so every generated binding lives under
com.devicehealth.app.databinding. A file ported verbatim from the reference still imports
org.thoughtcrime.securesms.databinding (or a module's own), which does not exist here.

This only reports. The rewrite is a separate, deliberate step: a blanket rewrite can erase an import
that was correct, and a guard that fixes things silently hides the pattern behind the error.
"""
import os, re, sys

SRC = """java store-port-next glide-port glue net-port appsettings-port archive-port attachments-port audio-port avatar-port backup-port badges-port bubble-port camera-port core-network-port core-util-jvm-port core-util-port database-model-port database-port dependencies-port donations-port editor-port emoji-port groups-port jobmanager-port jobs-port keyvalue-port migrations-port mms-port network-port notifications-port payments-port providers-port recipients-port registration-port remote-config-port settings-port share-port stories-port mediakeyboard-port uicomponents-port passwordmanager-port conversation-port contacts-port paging-port fills-port stickers-media-port singles-port recipients-ui-port signal-service-port storage-port store-port tail-port ui-port util-port video-port viewer-port""".split()

BAD = re.compile(r'^\s*import\s+(org\.thoughtcrime\.securesms\.databinding|org\.signal\.[\w.]*\.?databinding)\.', re.M)

hits = []
for d in SRC:
    for dp, _, fns in os.walk(d):
        if '/build/' in dp or '/generated/' in dp:
            continue
        for fn in fns:
            if not fn.endswith(('.kt', '.java')):
                continue
            p = os.path.join(dp, fn)
            txt = open(p, encoding='utf-8', errors='ignore').read()
            for m in BAD.finditer(txt):
                hits.append((p, m.group(0).strip()))

for p, imp in sorted(hits):
    print(f'{p}: {imp}')

print(f'{len(hits)} imports from a foreign binding namespace' + ('' if not hits else ' -- fix by hand'))
sys.exit(1 if hits else 0)
