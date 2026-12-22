#!/usr/bin/env python3
"""Refuse when code reads `R.<type>.<name>` and no res dir defines that name.

`add-r-forwarders.py` adds the bridge line when the resource exists. This is the other half: the
resource itself does not exist. The brand-strip renamed ids as well as values
(`Recipient_signal_call` -> `Recipient_call`), which leaves a name in the code with nothing behind it,
and the compiler reports it at the use site as a plain unresolved reference.

Names that are generated at build time are not in res and are listed in GENERATED below. Everything
else has to exist, and the report names the file and line that reads it.
"""
import os, re, sys

SRC = """java store-port-next glide-port net-port appsettings-port archive-port attachments-port audio-port avatar-port backup-port badges-port bubble-port camera-port core-network-port core-util-jvm-port core-util-port database-model-port database-port dependencies-port donations-port editor-port emoji-port groups-port jobmanager-port jobs-port keyvalue-port migrations-port mms-port network-port notifications-port payments-port providers-port recipients-port registration-port remote-config-port settings-port share-port stories-port mediakeyboard-port uicomponents-port passwordmanager-port conversation-port contacts-port paging-port fills-port stickers-media-port singles-port recipients-ui-port signal-service-port storage-port store-port tail-port ui-port util-port video-port video-transcode-port viewer-port""".split()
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
              'mipmap', 'font', 'interpolator', 'transition', 'color')
VALUE_TAGS = {'string': ('string',), 'plurals': ('plurals',), 'color': ('color',),
              'dimen': ('dimen',), 'style': ('style',), 'integer': ('integer',),
              'bool': ('bool',), 'array': ('string-array', 'integer-array', 'array'),
              'id': ('item',)}
GENERATED = ('action_',)  # the navigation plugin writes these ids at build time

unreadable = []
defined = {t: set() for t in list(FILE_TYPES) + list(VALUE_TAGS) + ['id', 'attr', 'styleable']}
name_re = re.compile(r'<(string-array|integer-array|array|plurals|string|color|dimen|style|integer|bool|item|attr)\b[^>]*\bname="([^"]+)"')
styleable_re = re.compile(r'<declare-styleable\b[^>]*\bname="([^"]+)"')
id_use_re = re.compile(r'@\+id/(\w+)')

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
IMPORT_R = re.compile(r'^\s*import\s+([\w.]+)\.R(?:\s+as\s+(\w+))?\s*;?\s*$', re.M)
PKG = re.compile(r'^\s*package\s+([\w.]+)', re.M)
VAL = re.compile(r'^\s*val\s+([A-Za-z0-9_]+)\s*=', re.M)

_forwarders = {}


def forwarders(path):
    """The names a bridge file forwards, or None when it is not a bridge."""
    if path not in _forwarders:
        try:
            _forwarders[path] = set(VAL.findall(open(path, encoding='utf-8').read()))
        except OSError:
            _forwarders[path] = set()
    return _forwarders[path]


APP_R = re.compile(r'^\s*import\s+com\.devicehealth\.app\.R(?:\s+as\s+(\w+))?\s*;?\s*$', re.M)
IMPORT_R_ALL = re.compile(r'^\s*import\s+([\w.]+)\.R(?:\s+as\s+(\w+))?\s*;?\s*$', re.M)


def r_aliases(text):
    """Every name this file uses to reach an R class, and the bridge behind each (None for app R).

    Aliases matter: a file that writes `import org.signal.appsettings.R as AppSettingsR` and then
    `AppSettingsR.color.core_grey_25` was invisible to a scan that only looked for `R.`.
    """
    out = {}
    for pkg, alias in IMPORT_R_ALL.findall(text):
        if pkg == 'com.devicehealth.app':
            continue
        if pkg in BRIDGES:
            out[alias or 'R'] = BRIDGES[pkg]
    app_match = APP_R.search(text)
    if app_match:
        # the app's own R, directly; no bridge in the way
        out[app_match.group(1) or 'R'] = None
    elif not out:
        pkg_m = PKG.search(text)
        if pkg_m:
            pkg = pkg_m.group(1)
            hit = next((b for b in sorted(BRIDGES, key=len, reverse=True)
                        if pkg == b or pkg.startswith(b + '.')), None)
            if hit:
                out['R'] = BRIDGES[hit]
    return out

use_re = re.compile(r'@\+id/(\w+)')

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
IMPORT_R = re.compile(r'^\s*import\s+([\w.]+)\.R(?:\s+as\s+(\w+))?\s*;?\s*$', re.M)
PKG = re.compile(r'^\s*package\s+([\w.]+)', re.M)
VAL = re.compile(r'^\s*val\s+([A-Za-z0-9_]+)\s*=', re.M)

_forwarders = {}


def forwarders(path):
    """The names a bridge file forwards, or None when it is not a bridge."""
    if path not in _forwarders:
        try:
            _forwarders[path] = set(VAL.findall(open(path, encoding='utf-8').read()))
        except OSError:
            _forwarders[path] = set()
    return _forwarders[path]


id_use_re = re.compile(r'@\+id/(\w+)')
sty_block_re = re.compile(r'<declare-styleable\s+name="([^"]+)"[^>]*>(.*?)</declare-styleable>', re.S)
sty_attr_re = re.compile(r'<attr\s+name="([^"]+)"')
def strip_comments(text):
    """Blank out comments so a name mentioned in a doc comment is not reported as a use."""
    out = []
    i, n = 0, len(text)
    while i < n:
        if text.startswith('//', i):
            j = text.find('\n', i)
            j = n if j < 0 else j
            out.append(' ' * (j - i))
            i = j
        elif text.startswith('/*', i):
            j = text.find('*/', i + 2)
            j = n if j < 0 else j + 2
            out.append(''.join('\n' if c == '\n' else ' ' for c in text[i:j]))
            i = j
        else:
            out.append(text[i])
            i += 1
    return ''.join(out)


use_re = re.compile(r'@\+id/(\w+)')

for base in res_dirs():
    if not os.path.isdir(base):
        continue
    for dp, _, fns in os.walk(base):
        qual = os.path.basename(dp).split('-')[0]
        for fn in fns:
            path = os.path.join(dp, fn)
            if qual == 'raw' or (qual in FILE_TYPES and fn.endswith(('.xml', '.png', '.webp', '.jpg', '.ttf', '.otf', '.json', '.txt', '.html', '.csv', '.pdf', '.mp3', '.ogg', '.wav', '.zip'))):
                defined[qual].add(fn.rsplit('.', 1)[0])
            if not fn.endswith('.xml'):
                continue
            try:
                text = open(path, encoding='utf-8', errors='ignore').read()
            except OSError:
                unreadable.append(path)
                continue
            for tag, name in name_re.findall(text):
                for vtype, tags in VALUE_TAGS.items():
                    if tag in tags:
                        defined[vtype].add(name)
                if tag == 'attr':
                    defined['attr'].add(name)
            for name in styleable_re.findall(text):
                defined['styleable'].add(name)
            for sty, blk in sty_block_re.findall(text):
                for attr in sty_attr_re.findall(blk):
                    defined['styleable'].add(f"{sty}_{attr}")
            for name in id_use_re.findall(text):
                defined['id'].add(name)

# only our own R counts: android.R.integer.config_shortAnimTime and material.R.attr.x are other
# libraries' resources, and matching them turned 19 real gaps into 40
use_re = re.compile(r'(?<![\w.])R\.(\w+)\.(\w+)')
bad = []
for base in SRC:
    for dp, _, fns in os.walk(base):
        if '/build/' in dp:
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
            aliases = r_aliases(text)
            for lineno, line in enumerate(strip_comments(text).splitlines(), 1):
                if 'com.devicehealth.app.R' in line or line.lstrip().startswith('import'):
                    continue
                for alias, bridge in aliases.items():
                    pattern = re.compile(r'(?<![\w.])' + re.escape(alias) + r'\.(\w+)\.(\w+)')
                    for vtype, name in pattern.findall(line):
                        pool = defined.get(vtype)
                        if pool is None or name.startswith(GENERATED):
                            continue
                        # the use site compiles only if the bridge forwards the name; a name with a
                        # resource but no forwarder is still an unresolved reference in the code
                        if bridge is not None and name not in forwarders(bridge):
                            bad.append((vtype, name, path, lineno))
                            continue
                        if vtype == 'style' and name.replace('_', '.') in pool:
                            continue
                        if name not in pool:
                            bad.append((vtype, name, path, lineno))

BASELINE = 'res-references-baseline.txt'
if '--write-baseline' in sys.argv:
    names = sorted({f"{v}/{n}" for v, n, _, _ in bad})
    with open(BASELINE, 'w', encoding='utf-8') as fh:
        fh.write("# resource names that were already missing when this check was written\n")
        fh.write("# work the list down; a name that is not here stops the push\n")
        fh.write("\n".join(names) + "\n")
    print(f"baseline written: {len(names)} names")
    sys.exit(0)

known = set()
if os.path.exists(BASELINE):
    for line in open(BASELINE, encoding='utf-8'):
        line = line.strip()
        if line and not line.startswith('#'):
            known.add(line)

bad = [b for b in bad if f"{b[0]}/{b[1]}" not in known]
uniq = sorted(set((v, n) for v, n, _, _ in bad))
first = {}
for vtype, name, path, lineno in bad:
    first.setdefault((vtype, name), f"{path}:{lineno}")
for vtype, name in uniq[:40]:
    print(f"MISSING {vtype}/{name}  <- {first[(vtype, name)]}")
if len(uniq) > 40:
    print(f"... and {len(uniq) - 40} more names")
if unreadable:
    print(f"CANNOT CHECK: {len(unreadable)} file(s) could not be read on this box, so no verdict is possible")
    for path in unreadable[:5]:
        print(f"   {path}")
    print("   Run this in a clean checkout (the codespace), not on a damaged work tree.")
    sys.exit(2)

print(f"{len(uniq)} new resource name(s) used but never defined ({len(bad)} use site(s)); {len(known)} already on the baseline")
sys.exit(1 if uniq else 0)
