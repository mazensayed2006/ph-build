#!/usr/bin/env python3
"""Refuse a Kotlin file that delegates with `by` and did not import the operator it needs.

`val state by viewModel.state.collectAsState()` is not a call to anything: the compiler turns it
into `getValue(state, thisRef, property)`, which only resolves if `androidx.compose.runtime.getValue`
is imported. The name never appears in the file, so every unused-import sweep - mine included -
reads that import as dead and deletes it, and the file then fails to compile with
"Unresolved reference 'getValue'" in a file whose diff says nothing about it.

`setValue` is the same story for `var x by remember { mutableStateOf(...) }`.
"""
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
SKIP = ('build', '.git', 'glue', 'node_modules')

DELEGATE = re.compile(r'\b(?:val|var)\s+\w+(?:\s*:\s*[^=\n]+)?\s+by\s+([\w.]+)')
VAR_DELEGATE = re.compile(r'\bvar\s+\w+(?:\s*:\s*[^=\n]+)?\s+by\s+')

# delegates that come from Compose state and need the runtime operators
COMPOSE = ('remember', 'rememberUpdatedState', 'rememberSaveable', 'animateFloatAsState',
           'animateColorAsState', 'animateDpAsState', 'animateIntAsState', 'collectAsState',
           'collectAsStateWithLifecycle', 'mutableStateOf', 'derivedStateOf', 'produceState',
           'mutableStateListOf', 'mutableStateMapOf')

GET = 'import androidx.compose.runtime.getValue'
SET = 'import androidx.compose.runtime.setValue'

bad = []
for root, dirs, files in os.walk(HERE):
    dirs[:] = [d for d in dirs if d not in SKIP]
    for name in files:
        if not name.endswith('.kt'):
            continue
        path = os.path.join(root, name)
        text = open(path, encoding='utf-8', errors='replace').read()
        uses = [m.group(1) for m in DELEGATE.finditer(text) if any(c in m.group(1) for c in COMPOSE)]
        if not uses:
            continue
        rel = os.path.relpath(path, HERE)
        if GET not in text:
            bad.append((rel, 'getValue', len(uses)))
        if VAR_DELEGATE.search(text) and SET not in text:
            bad.append((rel, 'setValue', 1))

if bad:
    for rel, op, n in bad:
        print(f'{rel}: delegates with `by` and does not import androidx.compose.runtime.{op} ({n})')
    print(f'\nREFUSING: {len(bad)} missing delegation import(s). The name never appears in the '
          f'file, so an unused-import sweep deletes it and the build fails somewhere else.')
    sys.exit(1)

print('0 missing delegation imports')
