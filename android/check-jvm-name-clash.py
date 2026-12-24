#!/usr/bin/env python3
"""Refuse a property and a function that compile to the same JVM method.

`@get:JvmName("account") val account` generates `account()`, and `fun account()` generates
`account()`. Kotlin accepts both and the compiler reports 42 "platform declaration clash" errors in
one file - which is how this cost a build.
"""
import glob
import re
import sys

bad = []
for path in glob.glob('**/*.kt', recursive=True):
    if '/build/' in path:
        continue
    try:
        text = open(path, encoding='utf-8', errors='ignore').read()
    except OSError:
        print(f'CANNOT CHECK: {path} could not be read')
        sys.exit(2)
    jvm_names = set(re.findall(r'@get:JvmName\("(\w+)"\)', text))
    # only a function with no parameters compiles to the same method as a property getter
    funs = set(re.findall(r'^\s*fun (\w+)\(\s*\)', text, re.M))
    for name in sorted(jvm_names & funs):
        bad.append((path, name))

for path, name in bad:
    print(f'CLASH {name}() in {path}')
if bad:
    print(f'\nREFUSING: {len(bad)} name(s) generate the same JVM method twice. Remove the '
          f'@get:JvmName, or the function.')
    sys.exit(1)
print('0 property/function JVM name clashes')
