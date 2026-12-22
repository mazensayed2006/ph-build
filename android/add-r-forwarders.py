#!/usr/bin/env python3
"""Add the R forwarders our compiled code asks for and the glue bridge is missing.

The bridge files (glue/.../R.kt) forward names to com.devicehealth.app.R. A name that exists in res
but is missing from the bridge is a compile error in every file that asks for it, one line per use.
This scans the compiled sources for `R.<type>.<name>` and adds what is missing.
Run with --apply to write; without it, it only reports.
"""
import os, re, sys, collections

SRC = """java store-port-next glide-port glue net-port appsettings-port archive-port attachments-port audio-port avatar-port backup-port badges-port bubble-port camera-port core-network-port core-util-jvm-port core-util-port database-model-port database-port dependencies-port donations-port editor-port emoji-port groups-port jobmanager-port jobs-port keyvalue-port migrations-port mms-port network-port notifications-port payments-port providers-port recipients-port registration-port remote-config-port settings-port share-port stories-port mediakeyboard-port uicomponents-port passwordmanager-port conversation-port contacts-port paging-port fills-port stickers-media-port singles-port recipients-ui-port signal-service-port storage-port store-port tail-port ui-port util-port video-port viewer-port""".split()
RES_DIRS = ['res', 'ported-res', 'avatar-res', 'bubble-res', 'donations-res', 'emoji-res',
            'share-res', 'stories-res', 'mediakeyboard-res', 'passwordmanager-res']

def res_dirs():
    """The res dirs the build actually merges, read from app/build.gradle.

    A hardcoded list drifts the moment a layer is wired: the guard then counts definitions in a folder
    the resource merger never sees, says zero, and the build stops at mergeReleaseResources. Reading
    the same line the build reads is the only way the two cannot disagree.
    """
    here = os.path.dirname(os.path.abspath(__file__))
    gradle = os.path.join(here, 'app', 'build.gradle')
    try:
        text = open(gradle, encoding='utf-8').read()
    except OSError:
        return RES_DIRS
    for line in text.splitlines():
        if 'res.srcDirs' not in line:
            continue
        found = []
        for raw in re.findall(r"'\.\./([^']+)'", line):
            if os.path.isdir(os.path.join(here, raw)) and raw not in found:
                found.append(raw)
        if found:
            return found
    return RES_DIRS

FILE_TYPES = ('drawable', 'layout', 'anim', 'animator', 'menu', 'navigation', 'raw', 'xml',
              'mipmap', 'font', 'color', 'interpolator', 'transition')

names = set()
files = collections.defaultdict(set)
ids = set()
styleables = set()
colors = set()
attrs = set()
for base in res_dirs():
    if not os.path.isdir(base):
        continue
    for dp, _, fns in os.walk(base):
        qual = os.path.basename(dp)
        kind = qual.split('-')[0]
        for fn in fns:
            stem = fn.rsplit('.', 1)[0]
            if kind in FILE_TYPES:
                files[kind].add(stem)
                if stem.endswith('.9'):
                    files[kind].add(stem[:-2])
            if fn.endswith('.xml'):
                txt = open(os.path.join(dp, fn), encoding='utf-8', errors='ignore').read()
                names.update(re.findall(r'name="([^"]+)"', txt))
                colors.update(re.findall(r'<color\s+name="([^"]+)"', txt))
                attrs.update(re.findall(r'<attr\s+name="([^"]+)"', txt))
                ids.update(re.findall(r'@\+id/([A-Za-z0-9_]+)', txt))
                for sm in re.finditer(r'<declare-styleable\s+name="([^"]+)"', txt):
                    styleables.add(sm.group(1))
                for blk in re.finditer(r'<declare-styleable\s+name="([^"]+)"[^>]*>(.*?)</declare-styleable>', txt, re.S):
                    for am in re.finditer(r'<attr\s+name="([^"]+)"', blk.group(2)):
                        styleables.add(blk.group(1) + '_' + am.group(1))


def exists(kind, name):
    """Per type, never "some resource somewhere has this name"."""
    if kind == 'id':
        return name in ids or name in names
    if kind == 'color':
        # a colour is either a value or a selector file, and the build accepts both
        return name in colors or name in files.get('color', set())
    if kind in files:
        return name in files[kind]
    if kind == 'styleable':
        return name in styleables
    if kind == 'style':
        return name in names or name.replace('_', '.') in names
    if kind == 'attr':
        return name in attrs
    return name in names


BRIDGES = {
    'org.thoughtcrime.securesms': 'glue/org/thoughtcrime/securesms/R.kt',
    'org.signal.core.ui': 'glue/org/signal/core/ui/R.kt',
    'org.signal.appsettings': 'glue/org/signal/appsettings/R.kt',
    'org.signal.mediakeyboard': 'glue/org/signal/mediakeyboard/R.kt',
    'org.signal.mediasend': 'glue/org/signal/mediasend/R.kt',
    'org.signal.mediaviewer': 'glue/org/signal/mediaviewer/R.kt',
    'org.signal.registration': 'glue/org/signal/registration/R.kt',
    'org.signal.signallogin': 'glue/org/signal/signallogin/R.kt',
}

USE = re.compile(r'\bR\.(\w+)\.([A-Za-z0-9_]+)')
PKG = re.compile(r'^\s*package\s+([\w.]+)', re.M)
IMPORT_R = re.compile(r'^\s*import\s+([\w.]+)\.R(?:\s+as\s+(\w+))?\s*;?\s*$', re.M)

wanted = collections.defaultdict(lambda: collections.defaultdict(set))
for d in SRC:
    for dp, _, fns in os.walk(d):
        if '/build/' in dp or '/generated/' in dp:
            continue
        for fn in fns:
            if not fn.endswith(('.kt', '.java')):
                continue
            p = os.path.join(dp, fn)
            txt = open(p, encoding='utf-8', errors='ignore').read()
            m = IMPORT_R.search(txt)
            if m and m.group(1) in BRIDGES:
                pkg = m.group(1)
                alias = m.group(2)
            else:
                # A file with no R import still uses R: it either sits in the same package as the
                # bridge or lost its import. Infer the bridge from the package and treat it as an
                # unaliased R, so a missing forwarder is never hidden by a missing import.
                pkg_m = PKG.search(txt)
                if not pkg_m:
                    continue
                pkg = next((b for b in sorted(BRIDGES, key=len, reverse=True)
                            if pkg_m.group(1) == b or pkg_m.group(1).startswith(b + '.')), None)
                if pkg is None:
                    continue
                alias = None
            if alias:
                for kind, name in re.findall(r'\b' + alias + r'\.(\w+)\.([A-Za-z0-9_]+)', txt):
                    wanted[pkg][kind].add(name)
            else:
                for kind, name in USE.findall(txt):
                    wanted[pkg][kind].add(name)

apply = '--apply' in sys.argv
total = 0
for pkg, path in BRIDGES.items():
    if not os.path.exists(path):
        continue
    src = open(path, encoding='utf-8').read()
    have = set(re.findall(r'val\s+([A-Za-z0-9_]+)\s*=', src))
    missing = collections.defaultdict(list)
    for kind, ns in wanted.get(pkg, {}).items():
        for n in sorted(ns):
            if n not in have and exists(kind, n):
                missing[kind].append(n)
    count = sum(len(v) for v in missing.values())
    total += count
    print(f'{path}: {count} missing forwarders')
    for kind, ns in sorted(missing.items()):
        print(f'   {kind}: {", ".join(ns[:6])}{"..." if len(ns) > 6 else ""}')
    if apply and count:
        for kind, ns in sorted(missing.items()):
            block = ''.join(f'        val {n} = com.devicehealth.app.R.{kind}.{n}\n' for n in ns)
            m = re.search(r'(\s*)object ' + kind + r' \{\n', src)
            if m:
                src = src[:m.end()] + block + src[m.end():]
            else:
                idx = src.rstrip().rfind('}')
                src = src[:idx] + f'    object {kind} {{\n' + block + '    }\n}\n'
        open(path, 'w', encoding='utf-8').write(src)
print(f'{total} total' + ('' if apply else ' -- rerun with --apply to add'))
