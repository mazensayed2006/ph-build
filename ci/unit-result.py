#!/usr/bin/env python3
"""The unit-test verdict, computed from the XML and never from Gradle's process.

QA's restated condition (f), 29/12:

  * A run is VALID when every compiled test class produced a result file.
  * A valid run's colour comes from its assertions only.
  * An INVALID run - any compiled class with no result file - is retried once on the same sha. If the
    retry is valid, the job takes the retry's colour and prints the invalid attempt as one line.
  * If the retry is also invalid, the job is red, named TRUNCATED, missing classes listed, marked
    infrastructure. That red blocks a merge because an incomplete suite is not evidence.
  * The crash count is printed in every summary and never fails anything. There is no baseline.
  * A crash attributable to a class inside the change's diff fails, and is named with the class.

Exit codes: 0 GREEN, 1 FAILED (assertions), 3 TRUNCATED (incomplete). Anything else is a bug here.
"""
import glob
import os
import re
import subprocess
import sys
import xml.etree.ElementTree as ET

RESULT_GLOB = 'app/build/test-results/**/*.xml'
CLASS_ROOTS = (
    # AGP 9.4's built-in Kotlin, measured on run 53160380344 rather than guessed: the diag step found
    # app/build/intermediates/built_in_kotlinc/debugUnitTest and app/build/kotlin/compileDebugUnitTestKotlin,
    # and NO kotlin-classes directory anywhere. The two roots below were the AGP 8 layout; they are kept
    # after it so a tree that still writes them is not missed.
    'app/build/intermediates/built_in_kotlinc/debugUnitTest/compileDebugUnitTestKotlin/classes',
    'app/build/tmp/kotlin-classes/debugUnitTest',
    'app/build/intermediates/javac/debugUnitTest/classes',
)


def all_compiled():
    """Every class file the test source set produced, inner classes collapsed onto their outer one.

    QA (30/12): `FooTest$Inner` used to be a name that does not end in Test, so an inner class was
    outside `expected` - and its missing result file was therefore never counted as missing, which is
    the exact hole this file exists to close. The outer class is the unit that gets a result file.
    """
    names = set()
    for root in CLASS_ROOTS:
        for path in glob.glob(root + '/**/*.class', recursive=True):
            name = os.path.relpath(path, root)[:-len('.class')].replace(os.sep, '.')
            names.add(name.split('$')[0])
    return names


def compiled_classes():
    """The test classes a valid run has to report: compiled, and not on the exclusion registry.

    QA (1/1): a class that is registered in `ci/excluded-tests.txt` is a class the suite does not run
    on purpose, so it cannot produce a result file - and counting it in `expected` made every run
    TRUNCATED for a reason that was already written down. The registry is the one place that says a
    class does not run; `expected` subtracts it here so the TRUNCATED verdict means "a class that
    should have run did not", which is the only reading that can act on.
    """
    registered = registered_exclusions()
    return {n for n in all_compiled()
            if (n.endswith('Test') or n.endswith('Tests')) and n not in registered}


def results():
    ran = failed = errors = 0
    per = {}
    reported = set()
    for path in glob.glob(RESULT_GLOB, recursive=True):
        try:
            root = ET.parse(path).getroot()
        except Exception as exc:
            print('unreadable: %s %s' % (path, exc))
            continue
        for case in root.iter('testcase'):
            ran += 1
            cls = case.get('classname') or '?'
            reported.add(cls)
            per[cls] = per.get(cls, 0) + 1
            bad = [c for c in case if c.tag in ('failure', 'error')]
            if not bad:
                continue
            if bad[0].tag == 'error':
                errors += 1
            else:
                failed += 1
            print('FAILED %s.%s' % (cls, case.get('name')))
            msg = (bad[0].get('message') or '').strip().replace('\n', ' ')
            if msg:
                print('       ' + msg[:300])
    return ran, failed, errors, per, reported


def log_path():
    return '/tmp/unit.log'


def crashes(log='/tmp/unit.log'):
    """One dead worker is printed twice - the failure and its 'Caused by:' - so count the executors
    that died, not the phrase. Counting the phrase reported two crashes for every one worker, which
    is the same decoration in a new place: a number that does not mean what it says."""
    try:
        text = open(log, errors='ignore').read()
        return len(set(re.findall(r"Process '(Gradle Test Executor \d+)' finished with non-zero exit value", text)))
    except Exception:
        return 0


def registered_exclusions():
    """`ci/excluded-tests.txt`: `fully.qualified.Class | reason`, one per line.

    An exclusion that is not written down is indistinguishable from a test that was deleted, and the
    two are not the same thing: one is a known limit, the other is a forgotten question."""
    # RELATIVE TO THIS FILE, NOT TO THE CALLER'S DIRECTORY. The gate runs this script by absolute
    # path from inside android/, so a bare 'ci/...' resolved to nothing and the registry read as
    # empty: gate 52837100456 printed `EXCLUDED: 0 (none)` with the file right there in the tree.
    path = os.path.join(os.path.dirname(os.path.abspath(__file__)), 'excluded-tests.txt')
    out = {}
    try:
        with open(path, encoding='utf-8') as f:
            for line in f:
                line = line.strip()
                if not line or line.startswith('#'):
                    continue
                name, _, reason = line.partition('|')
                if name.strip():
                    out[name.strip()] = reason.strip() or '(no reason written)'
    except FileNotFoundError:
        pass
    return out


def changed_sources():
    """Files touched by the commit(s) under test, best effort - used only to attribute a crash."""
    try:
        out = subprocess.run(['git', 'diff', '--name-only', 'HEAD^', 'HEAD'],
                             capture_output=True, text=True, timeout=30).stdout
        return [line.strip() for line in out.splitlines() if line.strip()]
    except Exception:
        return []


def main(attempt):
    ran, failed, errors, per, reported = results()
    # AN EMPTY COMPILED SET IS NOT A GREEN (Main, 1/1 17:30). This script used to fall back to
    # `len(reported)` when `expected` was empty, so a run where the class roots matched nothing printed
    # CLASSES=49 REPORTED=49 MISSING=0 and a GREEN verdict - the compiled-versus-reported check was
    # empty and the colour came from the result files alone. On run 53157497090 that is exactly what
    # happened. If nothing is found where the roots point, the verdict is UNKNOWN and the job is red,
    # because "nothing was expected" and "everything was reported" are not the same statement.
    compiled_all = all_compiled()
    if not compiled_all:
        print('COMPILED_CLASSES=0 - no .class file under any of these roots:')
        for root in CLASS_ROOTS:
            print('  ' + root)
        print('UNIT_VERDICT=UNKNOWN (the build put no class files where this script looks, so the'
              ' compiled-versus-reported check cannot be made)')
        return 3
    expected = compiled_classes()
    missing = sorted(expected - reported)
    total = len(expected) if expected else len(reported)
    crash_count = crashes()

    for cls in sorted(per):
        print('CLASS %-64s %d' % (cls, per[cls]))
    print('TESTS_RAN=%d TESTS_FAILED=%d TESTS_ERRORS=%d' % (ran, failed, errors))
    print('CLASSES=%d REPORTED=%d MISSING=%d' % (total, len(reported), len(missing)))
    # A FAILING CLASS WITH A ZERO COUNT IS NOT "NO CRASH", IT IS "THE PHRASE WAS NOT FOUND". The
    # count is a regex over gradle's words (run e7ce1555); if gradle ever rewords it, a zero would
    # read as "the worker survived" when nothing was parsed at all. Said out loud instead.
    if crash_count == 0 and (failed + errors) > 0 and re.search(
            r'non-zero exit value|Gradle Test Executor', open(log_path(), errors='ignore').read()):
        print('EXECUTOR_CRASHES=UNPARSED (a class failed and the crash phrase did not parse)')
    else:
        print('EXECUTOR_CRASHES=%d (printed, never fails)' % crash_count)
    # WHAT WAS COMPILED AND IS NOT A TEST CLASS, COUNTED. It used to be the literal "EXCLUDED: none",
    # which is a sentence that cannot be wrong and therefore says nothing (QA, 30/12).
    registered = registered_exclusions()
    excluded = sorted(set(n for n in compiled_all if not (n.endswith('Test') or n.endswith('Tests'))) | set(registered))
    print('EXCLUDED: %d%s' % (len(excluded), (': ' + ', '.join(excluded[:10])) if excluded else ' (none)'))
    # EVERY EXCLUSION WITH ITS REASON, ON ITS OWN LINE. A count without a reason is a number a reader
    # cannot act on: the class is not run, and nothing says why or until when.
    for name in excluded:
        print('EXCLUDED  %-64s %s' % (name, registered.get(name, 'not a test class')))
    # AND A LINE THAT NO LONGER MATCHES ANYTHING IS SAID OUT LOUD, so the file cannot rot.
    compiled = compiled_all
    for name in sorted(registered):
        if name not in compiled:
            print('EXCLUDED-STALE  %-60s (registered, but not compiled)' % name)

    # ZERO CLASSES IS NOT A GREEN. Gate 52614104744 compiled nothing - the build failed before the
    # test source set - and the job reported "GREEN (0 of 0 classes, 0 ran)". An empty run is an
    # incomplete run: there is no evidence in it.
    if total == 0 and ran == 0:
        print('TRUNCATED: no test classes were compiled, so there is nothing to report')
        print('UNIT_ATTEMPT=%d UNIT_VERDICT=TRUNCATED (0 of 0 classes)' % attempt)
        return 3

    # THE MISSING CHECK COMES FIRST (Main, 30/12 21:56): the crash is the moment result files are
    # lost, so a run that lost them is TRUNCATED - and if the crash check ran first it would answer
    # FAILED and never print which classes are missing. The incomplete run is the stronger statement,
    # and it is the one that names what is missing.
    touched = changed_sources()
    crashed_in_change = []
    if crash_count > 0:
        # A dead executor names no class, so the attribution is a test class the change itself
        # touched: when one exists, that class is the suspect.
        crashed_in_change = sorted(c for c in expected
                                   if any(c.split('.')[-1] == os.path.basename(t).split('.')[0] for t in touched))

    if missing:
        print('TRUNCATED: %d of %d classes reported, no result file for: %s'
              % (len(reported), total, ', '.join(missing[:15])))
        inside = [m for m in missing if any(m.split('.')[-1] in t for t in touched)]
        if inside:
            print('TRUNCATED_IN_CHANGE: %s' % ', '.join(inside))
        verdict, code = 'TRUNCATED', 3
    elif crashed_in_change:
        print('CRASH_IN_CHANGE: %s (an executor died and the change touches this class)'
              % ', '.join(crashed_in_change))
        verdict, code = 'FAILED', 1
    elif failed + errors > 0:
        verdict, code = 'FAILED', 1
    else:
        verdict, code = 'GREEN', 0

    print('UNIT_ATTEMPT=%d UNIT_VERDICT=%s (%d of %d classes, %d ran, %d failed, %d errors, %d crashes)'
          % (attempt, verdict, len(reported), total, ran, failed, errors, crash_count))
    return code


if __name__ == '__main__':
    sys.exit(main(int(sys.argv[1]) if len(sys.argv) > 1 else 1))
