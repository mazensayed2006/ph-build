#!/usr/bin/env python3
"""Refuse a tree where core library desugaring is half set up.

`checkReleaseAarMetadata` fails with "requires core library desugaring" when a dependency uses a
newer java.time/java.util API than the platform has, and the fix is a pair: a flag in
`compileOptions` and a `coreLibraryDesugaring` dependency. Setting one without the other gives a
build error that names neither of them, and the flag is the kind of line a tidy-up deletes.
"""
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
GRADLE = os.path.join(HERE, 'app', 'build.gradle')

text = open(GRADLE, encoding='utf-8').read()
flag = re.search(r'coreLibraryDesugaringEnabled\s+true', text) is not None
dep = re.search(r"coreLibraryDesugaring\s+['\"]com\.android\.tools:desugar_jdk_libs", text) is not None

if flag and not dep:
    print('REFUSING: coreLibraryDesugaringEnabled is true and no coreLibraryDesugaring dependency '
          'is declared. The build fails in checkReleaseAarMetadata, naming neither.')
    sys.exit(1)
if dep and not flag:
    print('REFUSING: a coreLibraryDesugaring dependency is declared and the flag is not set.')
    sys.exit(1)

print('core library desugaring: ' + ('on, both halves' if flag else 'off, neither half'))
