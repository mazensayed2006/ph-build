#!/usr/bin/env python3
"""Every resource name this tree defines, by R type.

Two scripts need the same answer - "does this tree define colour/foo?" - and they must give the same
answer: the guard that refuses a forwarder to nothing, and the generator that writes the forwarders.
One copy, so they cannot drift.

The res dirs come from app/build.gradle, the same line the resource merger reads. A hardcoded list
drifts the moment a layer is wired: the scanner then counts definitions in a folder the merger never
sees and reports a false number.
"""
import os
import re

HERE = os.path.dirname(os.path.abspath(__file__))

RES_DIRS = ['res', 'ported-res', 'avatar-res', 'bubble-res', 'donations-res', 'emoji-res',
            'share-res', 'stories-res', 'mediakeyboard-res', 'passwordmanager-res']

FILE_TYPES = ('drawable', 'layout', 'anim', 'animator', 'menu', 'navigation', 'raw', 'xml',
              'mipmap', 'font', 'interpolator', 'transition', 'color')
VALUE_TYPES = {'string': ('string',), 'plurals': ('plurals',), 'color': ('color',),
               'dimen': ('dimen',), 'style': ('style',), 'integer': ('integer',),
               'bool': ('bool',), 'array': ('string-array', 'integer-array', 'array'),
               'id': ('item',)}

FILE_SUFFIXES = ('.xml', '.png', '.webp', '.jpg', '.ttf', '.otf', '.json', '.txt', '.html',
                 '.csv', '.pdf', '.mp3', '.ogg', '.wav', '.zip')

name_re = re.compile(r'<(string-array|integer-array|array|plurals|string|color|dimen|style|integer|bool|item|attr)\b[^>]*\bname="([^"]+)"')
styleable_re = re.compile(r'<declare-styleable\b[^>]*\bname="([^"]+)"')
sty_block_re = re.compile(r'<declare-styleable\s+name="([^"]+)"[^>]*>(.*?)</declare-styleable>', re.S)
sty_attr_re = re.compile(r'<attr\s+name="([^"]+)"')
id_use_re = re.compile(r'@\+id/(\w+)')


def res_dirs():
    """The res dirs the build merges, read from app/build.gradle."""
    gradle = os.path.join(HERE, 'app', 'build.gradle')
    try:
        text = open(gradle, encoding='utf-8').read()
    except OSError:
        return RES_DIRS
    for line in text.splitlines():
        if 'res.srcDirs' not in line:
            continue
        found = []
        for raw in re.findall(r"'\.\./([^']+)'", line):
            if os.path.isdir(os.path.join(HERE, raw)) and raw not in found:
                found.append(raw)
        if found:
            return found
    return RES_DIRS


def scan():
    """{R type: set of member names}, plus the list of files that could not be read.

    A file that cannot be read is reported, never skipped: a scanner that quietly ignores a file it
    failed to open produces a smaller set and a confident, wrong verdict.
    """
    defined = {t: set() for t in list(FILE_TYPES) + list(VALUE_TYPES) + ['attr', 'styleable']}
    unreadable = []
    for base in res_dirs():
        if not os.path.isdir(base):
            continue
        for dp, _, fns in os.walk(base):
            qual = os.path.basename(dp).split('-')[0]
            for fn in fns:
                path = os.path.join(dp, fn)
                stem = fn.rsplit('.', 1)[0]
                if qual == 'raw' or (qual in FILE_TYPES and fn.endswith(FILE_SUFFIXES)):
                    defined[qual].add(stem)
                if not fn.endswith('.xml'):
                    continue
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
    return defined, unreadable


def defines(defined, vtype, name):
    """Whether the tree defines `vtype/name`. Styles are written Foo.Bar in XML and Foo_Bar in R."""
    pool = defined.get(vtype)
    if pool is None:
        return True
    if vtype == 'style' and name.replace('_', '.') in pool:
        return True
    return name in pool
