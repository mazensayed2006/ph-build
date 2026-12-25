#!/usr/bin/env python3
"""Fail when a file calls one of the port's small language helpers without defining it.

`L("ar", "en")` and `ar()` are ours: they pick one of two strings the call site already holds.
They are easy to call and easy to forget to define, and a missing one is a javac error in a build
that takes minutes to reach - the guard check-all runs never sees it, because nothing here compiles.

The definition may live anywhere in the same file; what it may not do is be absent. Inherited
definitions are out of scope on purpose: these helpers are private by convention, so a call with
no definition in its own file is the mistake.
"""
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
HELPERS = ('L', 'ar')

problems = []
for root, _dirs, files in os.walk(os.path.join(HERE, 'java')):
    if '/build/' in root:
        continue
    for name in files:
        if not name.endswith(('.java', '.kt')):
            continue
        path = os.path.join(root, name)
        try:
            text = open(path, encoding='utf-8', errors='ignore').read()
        except OSError:
            continue
        # a call is the name followed by ( and not preceded by a dot or a word character
        for helper in HELPERS:
            if not re.search(r'(?<![\w.])' + helper + r'\(', text):
                continue
            defined = re.search(r'\b(?:String|boolean|CharSequence|fun)\s+' + helper + r'\s*\(', text)
            if not defined:
                problems.append((os.path.relpath(path, HERE), helper))

for path, helper in problems:
    print('UNDEFINED %s calls %s( and defines nothing by that name' % (path, helper))
print('check-local-helpers: %d file(s) calling a helper they do not define' % len(problems))
sys.exit(1 if problems else 0)
