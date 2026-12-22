#!/usr/bin/env python3
"""Drop R forwarders whose resource does not exist in any res dir.

An entry that points at a name the resource compiler never generates is a compile error in the
glue file, so this keeps the forwarders honest. Run it after editing res or merging an R conflict.
"""
import os, re, sys, glob

RES_DIRS = ['ported-res', 'res', 'avatar-res', 'bubble-res', 'donations-res', 'emoji-res',
            'share-res', 'stories-res', 'mediakeyboard-res', 'passwordmanager-res']
FILE_TYPES = ('drawable', 'layout', 'anim', 'animator', 'menu', 'navigation', 'raw', 'xml',
              'mipmap', 'font', 'color', 'interpolator', 'transition')

names = set()
files = {}
ids = set()
styleables = set()
arrays = set()
for base in RES_DIRS:
    if not os.path.isdir(base):
        continue
    for dp, _, fns in os.walk(base):
        d = os.path.basename(dp)
        kind = d.split('-')[0]
        for fn in fns:
            stem = fn.rsplit('.', 1)[0]
            if kind in FILE_TYPES:
                files.setdefault(kind, set()).add(stem)
                if stem.endswith('.9'):
                    files[kind].add(stem[:-2])
            if fn.endswith('.xml'):
                try:
                    txt = open(os.path.join(dp, fn), encoding='utf-8', errors='ignore').read()
                except OSError:
                    continue
                for m in re.finditer(r'name="([^"]+)"', txt):
                    names.add(m.group(1))
                for m in re.finditer(r'@\+id/([A-Za-z0-9_]+)', txt):
                    ids.add(m.group(1))
                for m in re.finditer(r'<(?:string-array|integer-array|array)\s+name="([^"]+)"', txt):
                    arrays.add(m.group(1))
                for blk in re.finditer(r'<declare-styleable\s+name="([^"]+)"[^>]*>(.*?)</declare-styleable>', txt, re.S):
                    for am in re.finditer(r'<attr\s+name="([^"]+)"', blk.group(2)):
                        styleables.add(blk.group(1) + '_' + am.group(1))

ENTRY = re.compile(r'^(\s*)val\s+([A-Za-z0-9_]+)\s*=\s*com\.devicehealth\.app\.R\.(\w+)\.([A-Za-z0-9_]+)\s*$')


def exists(kind, name):
    """Per type, not "some resource somewhere has this name".

    The old version fell back to the whole-name pool for every type, so a forwarder to a color passed
    as soon as any string or styleable happened to share the name - which is why it pruned almost
    nothing while check-r-forwarders-resolve found 802 broken ones.
    """
    if kind == 'id':
        return name in ids or name in names
    if kind in files:
        return name in files[kind]
    if kind == 'styleable':
        return name in styleables
    if kind == 'style':
        return name in names or name.replace('_', '.') in names
    if kind == 'array':
        return name in arrays
    return name in names


def prune(path, apply):
    out, dropped = [], []
    for line in open(path, encoding='utf-8').read().split('\n'):
        m = ENTRY.match(line)
        if m and not exists(m.group(3), m.group(4)):
            dropped.append(f'{m.group(3)}/{m.group(4)}')
            continue
        out.append(line)
    if apply and dropped:
        open(path, 'w', encoding='utf-8').write('\n'.join(out))
    return dropped


def main():
    apply = '--apply' in sys.argv
    files_to_check = [a for a in sys.argv[1:] if not a.startswith('--')]
    total = 0
    for f in files_to_check:
        dropped = prune(f, apply)
        total += len(dropped)
        print(f'{f}: {len(dropped)} forwarders without a resource' + (' (removed)' if apply else ''))
        for d in dropped[:15]:
            print('   ', d)
    print(f'{total} total' + ('' if apply else ' -- rerun with --apply to remove'))
    return 0


if __name__ == '__main__':
    sys.exit(main())
