#!/usr/bin/env python3
"""The unit-test verdict, computed from the XML and never from Gradle's process.

QA's restated condition (f), 29/12:

  * A run is VALID when every compiled test class produced a result file.
  * A valid run's colour comes from its assertions only.
  * An INVALID run - any compiled class with no result file - is retried once on the same sha. If the
    retry is valid, the job takes the retry's colour and prints the invalid attempt as one line.
  * If the retry is also invalid, the job is red, named TRUNCATED, missing classes listed, marked
    infrastructure. That red blocks a merge because an incomplete suite is not evidence.
  * THE CRASH COUNT FAILS THE JOB (30/12). A thread that died during the suite is not a result: the
    count used to be printed and never fail anything, which is a number that looks like evidence and
    is not. There is no baseline, because a crash in one class can silently take the next one with
    it. The lines that named the dead workers are printed, and the classes in the change's diff are
    named when the crash can be attributed to one.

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
    'app/build/tmp/kotlin-classes/debugUnitTest',
    'app/build/intermediates/javac/debugUnitTest/classes',
)


def compiled_classes():
    expected = set()
    for root in CLASS_ROOTS:
        for path in glob.glob(root + '/**/*.class', recursive=True):
            name = os.path.relpath(path, root)[:-len('.class')].replace(os.sep, '.')
            if name.endswith('Test') or name.endswith('Tests'):
                expected.add(name)
    return expected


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


def crashes(log='/tmp/unit.log'):
    """One dead worker is printed twice - the failure and its 'Caused by:' - so count the executors
    that died, not the phrase. Counting the phrase reported two crashes for every one worker, which
    is the same decoration in a new place: a number that does not mean what it says."""
    try:
        text = open(log, errors='ignore').read()
        return len(set(re.findall(r"Process '(Gradle Test Executor \d+)' finished with non-zero exit value", text)))
    except Exception:
        return 0


def crash_lines(log='/tmp/unit.log'):
    try:
        return [line.strip() for line in open(log, errors='ignore')
                if 'finished with non-zero exit value' in line
                and 'Caused by:' not in line][:10]
    except Exception:
        return []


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
    expected = compiled_classes()
    missing = sorted(expected - reported)
    total = len(expected) if expected else len(reported)
    crash_count = crashes()

    for cls in sorted(per):
        print('CLASS %-64s %d' % (cls, per[cls]))
    print('TESTS_RAN=%d TESTS_FAILED=%d TESTS_ERRORS=%d' % (ran, failed, errors))
    print('CLASSES=%d REPORTED=%d MISSING=%d' % (total, len(reported), len(missing)))
    print('EXECUTOR_CRASHES=%d (a crash is a red suite: a thread that died is not a result)' % crash_count)
    print('EXCLUDED: none')

    # ZERO CLASSES IS NOT A GREEN. Gate 52614104744 compiled nothing - the build failed before the
    # test source set - and the job reported "GREEN (0 of 0 classes, 0 ran)". An empty run is an
    # incomplete run: there is no evidence in it.
    if total == 0 and ran == 0:
        print('TRUNCATED: no test classes were compiled, so there is nothing to report')
        print('UNIT_ATTEMPT=%d UNIT_VERDICT=TRUNCATED (0 of 0 classes)' % attempt)
        return 3

    if missing:
        # THE TWO RULES READ THE SAME COUNT. A worker can die after writing one test into a class's
        # result file, which leaves the class looking present and three of its tests missing - the
        # shape of 52249013161, 52251169629 and 30/12. So the crash count is printed beside the
        # missing classes and not only in the verdict below.
        print('TRUNCATED: %d of %d classes reported, no result file for: %s'
              % (len(reported), total, ', '.join(missing[:15])))
        print('TRUNCATED_WITH_CRASHES=%d' % crash_count)
        touched = changed_sources()
        inside = [m for m in missing
                  if any(m.split('.')[-1] in t for t in touched)]
        if inside:
            print('TRUNCATED_IN_CHANGE: %s' % ', '.join(inside))
        verdict, code = 'TRUNCATED', 3
    elif failed + errors > 0:
        verdict, code = 'FAILED', 1
    elif crash_count > 0:
        verdict, code = 'FAILED', 1
        print('CRASHED: %d test workers died during the suite' % crash_count)
        for line in crash_lines():
            print('CRASH_LINE: ' + line[:300])
        touched = changed_sources()
        if touched:
            named = sorted({t for t in touched
                            if any(part in t for part in ('Test', 'test'))
                            and any(t.split('/')[-1].split('.')[0] in line
                                    for line in crash_lines())})
            if named:
                print('CRASH_IN_CHANGE: %s' % ', '.join(named[:10]))
    else:
        verdict, code = 'GREEN', 0

    print('UNIT_ATTEMPT=%d UNIT_VERDICT=%s (%d of %d classes, %d ran, %d failed, %d errors, %d crashes)'
          % (attempt, verdict, len(reported), total, ran, failed, errors, crash_count))
    return code


if __name__ == '__main__':
    sys.exit(main(int(sys.argv[1]) if len(sys.argv) > 1 else 1))
