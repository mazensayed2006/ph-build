#!/usr/bin/env python3
"""Generate the R bridges this tree is missing, one per namespace that is imported as `R`.

Ported code lives in modules, so it imports its own module's R: `org.thoughtcrime.securesms.notifications.R`,
`org.signal.core.ui.R` and so on. This app is one module, so those classes do not exist - and the
imported name resolves to nothing, which the compiler reports as an unresolved reference on the line
that reads a colour or a string.

For every namespace imported as R this writes (or extends) glue/<ns path>/R.kt, forwarding the names
the code reads to com.devicehealth.app.R. A name is only forwarded when this tree defines it (res
scan) or the merged R produced it (symbol list), because a forwarder to nothing is a compile error in
the bridge instead of at the use site. A name that is used and defined nowhere is printed, not
invented.

Existing bridges are merged, never replaced: add-r-forwarders.py also feeds these files, and it sees
call sites this script's regex does not (Java static imports). Nothing is ever removed here, so the
two cannot fight.

Run with --apply to write; without it, it only reports.
"""
import collections
import os
import re
import sys

import rnames

R_TXT = 'app/build/intermediates/runtime_symbol_list/release/processReleaseResources/R.txt'
GLUE = 'glue'
SRC = """java store-port-next glide-port net-port appsettings-port archive-port attachments-port audio-port
avatar-port backup-port badges-port bubble-port camera-port core-network-port core-util-jvm-port
core-util-port database-model-port database-port dependencies-port donations-port editor-port
emoji-port groups-port jobmanager-port jobs-port keyvalue-port migrations-port mms-port network-port
notifications-port payments-port providers-port recipients-port registration-port remote-config-port
settings-port share-port stories-port mediakeyboard-port uicomponents-port passwordmanager-port
conversation-port contacts-port paging-port fills-port stickers-media-port singles-port
recipients-ui-port signal-service-port storage-port store-port tail-port ui-port util-port video-port
video-transcode-port viewer-port""".split()

# Their own packages need a bridge. A third-party package (glide, material, zxing, wire, libsignal)
# ships a real R class in its artifact, so importing it is fine as it is.
OURS = ('org.thoughtcrime.securesms', 'org.signal.')
NOT_OURS = ('org.signal.libsignal', 'org.signal.protos')

# The navigation plugin generates R.id.action_* from the graphs at build time, so they are never in res.
GENERATED_PREFIXES = ('action_',)

IMPORT_R = re.compile(r'^\s*import\s+([\w.]+)\.R(?:\s+as\s+(\w+))?\s*;?\s*$', re.M)
FWD_LINE = re.compile(r'^\s*val\s+(\w+)\s*=\s*com\.devicehealth\.app\.R\.(\w+)\.(\w+)\s*$', re.M)
FWD_OBJECT = re.compile(r'^\s*object\s+(\w+)\s*\{', re.M)


def load_symbols():
    """What the merged resource class produced, plus what this tree defines, as one set."""
    symbols = collections.defaultdict(set)
    try:
        text = open(R_TXT, encoding='utf-8', errors='ignore').read()
    except OSError:
        text = ''
    for line in text.splitlines():
        parts = line.split()
        if len(parts) == 4 and parts[0] == 'int':
            symbols[parts[1]].add(parts[2])
    defined, unreadable = rnames.scan()
    for vtype, names in defined.items():
        symbols[vtype] |= names
    return symbols, bool(text), unreadable


symbols, have_r_txt, unreadable = load_symbols()


def known(kind, name):
    """Does the merged R have this member? Styles are written Foo.Bar in XML and Foo_Bar in R."""
    pool = symbols.get(kind)
    if pool is None:
        return False
    if kind == 'style' and name.replace('_', '.') in pool:
        return True
    return name in pool
needs = collections.defaultdict(lambda: collections.defaultdict(set))   # namespace -> type -> names
unresolved = collections.defaultdict(set)                              # namespace -> names not defined

for base in SRC:
    if not os.path.isdir(base):
        continue
    for dp, _, fns in os.walk(base):
        if '/build/' in dp or '/generated/' in dp:
            continue
        for fn in fns:
            if not fn.endswith(('.kt', '.java')):
                continue
            path = os.path.join(dp, fn)
            try:
                text = open(path, encoding='utf-8', errors='ignore').read()
            except OSError:
                unreadable.append(path)
                continue
            for ns, alias in IMPORT_R.findall(text):
                if not ns.startswith(OURS) or ns.startswith(NOT_OURS):
                    continue
                if ns == 'com.devicehealth.app':
                    continue
                pattern = re.compile(r'(?<![\w.])' + re.escape(alias or 'R') + r'\.(\w+)\.(\w+)')
                for kind, name in pattern.findall(text):
                    if kind.startswith(GENERATED_PREFIXES) or name.startswith(GENERATED_PREFIXES):
                        continue
                    if known(kind, name):
                        needs[ns][kind].add(name)
                    elif kind in symbols:
                        unresolved[ns].add(f'{kind}/{name}')

# merge what the existing bridges already forward: they may cover call sites this scan misses
existing_members = collections.defaultdict(lambda: collections.defaultdict(set))
for dp, _, fns in os.walk(GLUE):
    for fn in fns:
        if fn != 'R.kt':
            continue
        path = os.path.join(dp, fn)
        try:
            text = open(path, encoding='utf-8', errors='ignore').read()
        except OSError:
            unreadable.append(path)
            continue
        m = re.search(r'^package\s+([\w.]+)\s*$', text, re.M)
        if not m:
            continue
        ns = m.group(1)
        for _, kind, name in FWD_LINE.findall(text):
            existing_members[ns][kind].add(name)
        for kind in FWD_OBJECT.findall(text):
            needs[ns][kind]  # keep the object even if this scan found no member for it

for ns in existing_members:
    needs.setdefault(ns, collections.defaultdict(set))
    for kind, names in existing_members[ns].items():
        needs[ns][kind] |= names

HEADER = '''/*
 * OURS. Their code imports its own module's R class; this app is one module, so the name has to
 * exist somewhere. Every member below forwards to the merged resource class, and only names this
 * tree defines or the merged R produced are here - anything else would be a forwarder to nothing.
 */
package %s

object R {'''


def render(ns):
    body = [HEADER % ns]
    for kind in sorted(needs[ns]):
        members = sorted(needs[ns][kind])
        if not members:
            continue
        body.append(f'  object {kind} {{')
        for name in members:
            body.append(f'    val {name} = com.devicehealth.app.R.{kind}.{name}')
        body.append('  }')
    body.append('}')
    return '\n'.join(body) + '\n'


def add_members(text, kind, names):
    """Put the missing members inside the existing file, where they belong, and nothing else.

    A bridge another script also writes must not be regenerated wholesale: re-sorting 6,700 lines to
    add one is a diff nobody can review and a conflict with every other hand that touches the file.
    """
    lines = text.split('\n')
    for i, line in enumerate(lines):
        m = re.match(r'^(\s*)object\s+' + re.escape(kind) + r'\s*\{\s*$', line)
        if m:
            indent = m.group(1) + '  '
            # copy the indent the file already uses for members, so the new lines sit like the old
            for j in range(i + 1, min(i + 6, len(lines))):
                mm = re.match(r'^(\s*)val\s', lines[j])
                if mm:
                    indent = mm.group(1)
                    break
            lines[i + 1:i + 1] = [f'{indent}val {n} = com.devicehealth.app.R.{kind}.{n}'
                                  for n in sorted(names)]
            return '\n'.join(lines)
    last = max((i for i, l in enumerate(lines) if l.strip() == '}'), default=None)
    if last is None:
        return text
    outer = re.match(r'^(\s*)', lines[last]).group(1)
    block = [f'{outer}  object {kind} {{']
    block += [f'{outer}    val {n} = com.devicehealth.app.R.{kind}.{n}' for n in sorted(names)]
    block += [f'{outer}  }}']
    lines[last:last] = block
    return '\n'.join(lines)


written = unchanged = 0
pending = []
for ns in sorted(needs):
    target = os.path.join(GLUE, ns.replace('.', '/'), 'R.kt')
    old = None
    if os.path.exists(target):
        try:
            old = open(target, encoding='utf-8').read()
        except OSError:
            old = None
    had = collections.defaultdict(set)
    if old:
        for _, kind, name in FWD_LINE.findall(old):
            had[kind].add(name)
    missing = {kind: names - had[kind] for kind, names in needs[ns].items() if names - had[kind]}
    members = sum(len(v) for v in needs[ns].values())
    if not missing:
        unchanged += 1
        print(f'{target}: {members} members (complete)')
        continue
    added = sum(len(v) for v in missing.values())
    if old is None:
        content = render(ns)
    else:
        content = old
        for kind in sorted(missing):
            content = add_members(content, kind, missing[kind])
    if '--apply' in sys.argv:
        os.makedirs(os.path.dirname(target), exist_ok=True)
        open(target, 'w', encoding='utf-8').write(content)
        written += 1
    else:
        pending.append((target, added))
    print(f'{target}: {members} members (+{added} new)')

if '--apply' in sys.argv:
    print(f'{len(needs)} namespaces, {written} written, {unchanged} already correct')
else:
    total_new = sum(n for _, n in pending)
    print(f'{len(needs)} namespaces, {total_new} member(s) missing across {len(pending)} bridge(s)')

if not have_r_txt:
    print(f'NOTE: {R_TXT} is missing, so the symbol set is this tree\'s res dirs alone')
if unresolved:
    print('\nused but defined nowhere (real gaps, not generated):')
    for ns in sorted(unresolved, key=lambda k: -len(unresolved[k]))[:12]:
        names = sorted(unresolved[ns])
        print(f'  {ns} ({len(names)}): ' + ', '.join(names[:5]) + ('...' if len(names) > 5 else ''))
if unreadable:
    print(f'\nCANNOT CHECK: {len(unreadable)} file(s) could not be read, so this report is incomplete')
    for path in unreadable[:5]:
        print(f'   {path}')
    sys.exit(2)

if '--apply' not in sys.argv and pending:
    # the guard half: a bridge that is behind its call sites is a compile error waiting for the next
    # build. Refuse here, where the fix is one command, instead of in the compiler's error list.
    print('\nREFUSING: bridge(s) missing members. Run: python3 gen-r-bridges.py --apply')
    sys.exit(1)
