#!/usr/bin/env python3
"""Refuse when a glue R forwarder points at a resource that does not exist.

glue/*/R.kt forwards names to com.devicehealth.app.R. A forwarder whose target was renamed or never
defined is a compile error inside the bridge, and a missing forwarder is a compile error at every use
site. The brand-strip renamed ids (Recipient_signal_call -> Recipient_call) and left several with no
definition behind them; this finds that class directly instead of waiting for the compiler.
"""
import os, re, sys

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
VALUE_TYPES = {'string': ('string',), 'plurals': ('plurals',), 'color': ('color',),
               'dimen': ('dimen',), 'style': ('style',), 'integer': ('integer',),
               'bool': ('bool',), 'array': ('string-array', 'integer-array', 'array'),
               'id': ('item',)}

unreadable = []
defined = {t: set() for t in list(FILE_TYPES) + list(VALUE_TYPES) + ['attr', 'styleable']}
name_re = re.compile(r'<(string-array|integer-array|array|plurals|string|color|dimen|style|integer|bool|item|attr)\b[^>]*\bname="([^"]+)"')
styleable_re = re.compile(r'<declare-styleable\b[^>]*\bname="([^"]+)"')
sty_block_re = re.compile(r'<declare-styleable\s+name="([^"]+)"[^>]*>(.*?)</declare-styleable>', re.S)
sty_attr_re = re.compile(r'<attr\s+name="([^"]+)"')
id_use_re = re.compile(r'@\+id/(\w+)')
# the navigation plugin generates R.id.action_* from the graphs at build time, so they are never in res
GENERATED_PREFIXES = ('action_',)

for base in res_dirs():
    if not os.path.isdir(base):
        continue
    for dp, _, fns in os.walk(base):
        qual = os.path.basename(dp).split('-')[0]
        for fn in fns:
            path = os.path.join(dp, fn)
            stem = fn.rsplit('.', 1)[0]
            if qual == 'raw' or (qual in FILE_TYPES and fn.endswith(('.xml', '.png', '.webp', '.jpg', '.ttf', '.otf', '.json', '.txt', '.html', '.csv', '.pdf', '.mp3', '.ogg', '.wav', '.zip'))):
                defined[qual].add(stem)
            if fn.endswith('.xml'):
                try:
                    text = open(path, encoding='utf-8', errors='ignore').read()
                except OSError:
                    unreadable.append(path)
                    continue
                for t, n in name_re.findall(text):
                    for vtype, tags in VALUE_TYPES.items():
                        if t in tags:
                            defined[vtype].add(n)
                    if t == 'attr':
                        defined['attr'].add(n)
                for n in styleable_re.findall(text):
                    defined['styleable'].add(n)
                for sty, blk in sty_block_re.findall(text):
                    for attr in sty_attr_re.findall(blk):
                        defined['styleable'].add(f"{sty}_{attr}")
                for n in id_use_re.findall(text):
                    defined['id'].add(n)

fwd_re = re.compile(r'^\s*val\s+(\w+)\s*=\s*com\.devicehealth\.app\.R\.(\w+)\.(\w+)', re.M)
bad, total = [], 0
for dp, _, fns in os.walk('glue'):
    for fn in fns:
        if not fn.endswith('.kt'):
            continue
        path = os.path.join(dp, fn)
        try:
            text = open(path, encoding='utf-8', errors='ignore').read()
        except OSError:
            unreadable.append(path)
            continue
        for _, vtype, name in fwd_re.findall(text):
            total += 1
            pool = defined.get(vtype)
            if pool is None:
                continue
            if name.startswith(GENERATED_PREFIXES):
                continue
            if vtype == 'style' and name.replace('_', '.') in pool:
                continue
            if name not in pool:
                bad.append((path, vtype, name))

uniq = sorted(set(bad))
for path, vtype, name in uniq[:60]:
    print(f"MISSING {vtype}/{name}  <- {path}")
if len(uniq) > 60:
    print(f"... and {len(uniq) - 60} more")
if unreadable:
    print(f"CANNOT CHECK: {len(unreadable)} file(s) could not be read on this box, so no verdict is possible")
    for path in unreadable[:5]:
        print(f"   {path}")
    sys.exit(2)

print(f"{len(uniq)} forwarder(s) point at nothing, of {total} checked")
sys.exit(1 if uniq else 0)
