#!/usr/bin/env python3
"""Fail if one package+class is declared in two source layers (Kotlin redeclaration / javac duplicate class)."""
import os, re, sys, collections
SRC = """java store-port-next glide-port glue net-port appsettings-port archive-port attachments-port audio-port avatar-port backup-port badges-port bubble-port camera-port core-network-port core-util-jvm-port core-util-port database-model-port database-port dependencies-port donations-port editor-port emoji-port groups-port jobmanager-port jobs-port keyvalue-port migrations-port mms-port network-port notifications-port payments-port providers-port recipients-port registration-port remote-config-port settings-port share-port stories-port mediakeyboard-port uicomponents-port passwordmanager-port conversation-port contacts-port paging-port fills-port stickers-media-port singles-port recipients-ui-port signal-service-port storage-port store-port tail-port ui-port util-port video-port viewer-port""".split()
root = os.path.join(os.path.dirname(os.path.abspath(__file__)))
pkg_re = re.compile(r"^\s*package\s+([\w.]+)", re.M)
seen = collections.defaultdict(list)
for d in SRC:
    for dp, _, fns in os.walk(os.path.join(root, d)):
        for fn in fns:
            if not fn.endswith((".kt", ".java")):
                continue
            p = os.path.join(dp, fn)
            try:
                txt = open(p, encoding="utf-8", errors="ignore").read(4000)
            except OSError:
                continue
            m = pkg_re.search(txt)
            seen[((m.group(1) if m else "(default)"), fn.rsplit(".", 1)[0])].append(os.path.relpath(p, root))
bad = {k: v for k, v in seen.items() if len(v) > 1}
for (pkg, cls), files in sorted(bad.items()):
    print(f"DUP {pkg}.{cls}: {', '.join(sorted(files))}")
print(f"{len(bad)} duplicate classes" + ("" if not bad else " -- FIX BEFORE PUSH"))
sys.exit(1 if bad else 0)

