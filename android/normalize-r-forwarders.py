#!/usr/bin/env python3
"""Give every R forwarder exactly one @JvmField, and leave no orphan annotation behind.

Two things went wrong and both end in the same Kotlin error: "This annotation is not repeatable".

- prune-r-forwarders.py dropped a forwarder and its @JvmField, but not the blank line that followed,
  so a later run could put a second annotation on the same property.
- a sweep that added the missing annotation to the forwarders a patch had added could not tell an
  annotation already there from one separated from its val by a blank line, so it added another.

This rewrites each glue R file from its forwarders: one annotation directly above each val, no
annotation anywhere else, no run of blank lines. Idempotent, so it can run on every check.
"""
import glob
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
VAL = re.compile(r'^\s+val\s+[A-Za-z0-9_]+\s*=\s*com\.devicehealth\.app\.R\.\w+\.[A-Za-z0-9_]+\s*$')


def rewrite(path, apply):
    lines = open(path, encoding='utf-8').read().split('\n')
    out = []
    for line in lines:
        stripped = line.strip()
        if stripped == '@JvmField':
            continue                      # re-added below, once, where it belongs
        if VAL.match(line):
            out.append('        @JvmField')
            out.append(line)
            continue
        if stripped == '' and out and out[-1].strip() == '':
            continue                      # never two blank lines in a row
        out.append(line)
    new = '\n'.join(out)
    old = '\n'.join(lines)
    if new != old:
        if apply:
            open(path, 'w', encoding='utf-8').write(new)
        return True
    return False


def main():
    apply = '--apply' in sys.argv
    files = sorted(glob.glob(os.path.join(HERE, 'glue', '**', 'R.kt'), recursive=True))
    bad = [f for f in files if rewrite(f, apply)]
    for f in bad:
        print(f'{os.path.relpath(f, HERE)}: forwarders rewritten')
    print(f'{len(bad)} file(s)' + ('' if apply else ' -- rerun with --apply to write'))
    return 0


if __name__ == '__main__':
    sys.exit(main())
