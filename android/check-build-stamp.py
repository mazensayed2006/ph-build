#!/usr/bin/env python3
"""Every failure screen has to name the build it came from.

Registration failed twice with the same message on two different commits, and nothing on the phone
could tell them apart: the copied text carried "app 1.4.2", which is the same string for every build
of that version. Two cycles went by on a fix that was already in the tree.

So the commit is a build constant, it is on every failure screen under the code, and it is in the
copied text. This refuses any of those three being dropped - the failure that names no build cannot
be matched to source, and that is the failure nobody can act on.
"""
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
GRADLE = HERE / 'app' / 'build.gradle'
DIAG = HERE / 'java' / 'com' / 'devicehealth' / 'app' / 'Diag.java'
SCREEN = HERE / 'java' / 'com' / 'devicehealth' / 'app' / 'ConversationHostActivity.kt'
STRINGS = [HERE / 'res' / 'values' / 'strings_native_chat_empty.xml',
           HERE / 'res' / 'values-ar' / 'strings_native_chat_empty.xml']


def read(path):
    try:
        return path.read_text(encoding='utf-8')
    except OSError as e:
        print('check-build-stamp: CANNOT CHECK - %s: %s' % (path, e))
        sys.exit(2)


def main():
    problems = []

    gradle = read(GRADLE)
    if "buildConfigField 'String', 'GIT_SHA'" not in gradle:
        problems.append('%s: no GIT_SHA build constant, so nothing in the app knows its commit.' % GRADLE.name)
    elif 'rev-parse' not in gradle:
        problems.append('%s: GIT_SHA is not read from git; it has to name the commit that was built.' % GRADLE.name)

    diag = read(DIAG)
    if 'static String build()' not in diag:
        problems.append('%s: Diag.build() is gone; the copied text has no build in it.' % DIAG.name)
    if 'b.append("\\nbuild ")' not in diag:
        problems.append('%s: the copied text no longer carries the build line.' % DIAG.name)

    if 'R.string.native_chat_build' not in read(SCREEN):
        problems.append('%s: the failure screens no longer show the build under the code.' % SCREEN.name)

    for path in STRINGS:
        if 'name="native_chat_build"' not in read(path):
            problems.append('%s: native_chat_build is missing, so that screen has no build line.' % path.parent.name)

    if problems:
        for p in problems:
            print('check-build-stamp: FAIL - ' + p)
        return 1

    print('check-build-stamp: ok - every failure screen names its commit')
    return 0


if __name__ == '__main__':
    sys.exit(main())
