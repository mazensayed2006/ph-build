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
    # MEASURED, NOT REMEMBERED (Main, 1/1 20:33; run 53160380344): AGP 9 compiles the test source set
    # through built-in Kotlin and writes the classes under this path - 18,606 .class files, while
    # `app/build/tmp/kotlin-classes/debugUnitTest` did not exist in that build at all. With only the
    # two old roots this file counted 36 classes out of 50 and called it green.
    # Every root prints its own count as `ROOT <path> <n>` on every run, so a rename by a future AGP
    # reads as a zero on the line instead of as a smaller denominator nobody notices.
    'app/build/intermediates/built_in_kotlinc/debugUnitTest/compileDebugUnitTestKotlin/classes',
    'app/build/tmp/kotlin-classes/debugUnitTest',
    'app/build/intermediates/javac/debugUnitTest/classes',
)


# THE PATHS ABOVE ARE THE ONES THAT WERE MEASURED, AND THEY ARE NOT ALL OF THEM. Run 53264841247
# named the fourteen classes that reported a result file and were not in `expected`: thirteen of them
# are the tree's Java tests, and `app/build/intermediates/javac/debugUnitTest/classes` holds zero
# class files under AGP 9 - so the javac output lives somewhere this list does not name. Rather than
# replace one remembered path with another, the roots are discovered: every `classes` directory the
# two compilers write under the test variant, kept only when it actually contains class files, and
# still printed with its own count so a rename reads as a line rather than as a smaller denominator.
# THE UNIT-TEST VARIANTS ONLY. The first version of this discovery matched every variant and pulled the
# app's own compile roots in as well - run 53265667776 printed 15,738 and 2,868 class files from
# `built_in_kotlinc/debug` and `javac/debug`, 5,844 "not a test class" lines, and a COMPILED_SAMPLE of
# androidx.documentfile. EXPECTED still came out at 50 only because no main class happens to end in
# Test; one that did would have been counted as a class that must report. The variant name is the
# filter: UnitTest, never the plain debug output.
CLASS_ROOT_PATTERNS = (
    'app/build/intermediates/built_in_kotlinc/*UnitTest*/**/classes',
    'app/build/intermediates/javac/*UnitTest*/**/classes',
    'app/build/tmp/kotlin-classes/*UnitTest*',
)


def discovered_roots():
    roots = []
    for pattern in CLASS_ROOT_PATTERNS:
        for path in glob.glob(pattern, recursive=True):
            if os.path.isdir(path) and glob.glob(path + '/**/*.class', recursive=True):
                roots.append(path)
    return roots


def class_roots():
    """The measured roots first, then anything the two compilers wrote that they do not name."""
    ordered = []
    for root in list(CLASS_ROOTS) + discovered_roots():
        if root not in ordered:
            ordered.append(root)
    return ordered


def all_compiled():
    """Every class file the test source set produced, inner classes collapsed onto their outer one.

    QA (30/12): `FooTest$Inner` used to be a name that does not end in Test, so an inner class was
    outside `expected` - and its missing result file was therefore never counted as missing, which is
    the exact hole this file exists to close. The outer class is the unit that gets a result file.
    """
    names = set()
    for root in class_roots():
        for path in glob.glob(root + '/**/*.class', recursive=True):
            name = os.path.relpath(path, root)[:-len('.class')].replace(os.sep, '.')
            names.add(name.split('$')[0])
    return names


def root_count(root):
    """How many class files one root produced. Printed per root, so a renamed path reads as a 0."""
    return len(glob.glob(root + '/**/*.class', recursive=True))


def compiled_classes():
    return {n for n in all_compiled() if n.endswith('Test') or n.endswith('Tests')}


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
    """Files touched by the commit under test, and whether the diff could be read at all.

    THE EMPTY ANSWER AND THE UNREADABLE ANSWER ARE DIFFERENT (QA, 2/1). `git diff HEAD^ HEAD` in a
    depth-1 checkout has no HEAD^, so it returns nothing - and the crash attribution below then found
    no class in the change and stayed green while EXECUTOR_CRASHES=1 sat on the line. The second
    return value says which of the two it was, so the caller can fail on "unknown" instead of reading
    it as "nothing changed".
    """
    for rev in ('HEAD^', 'HEAD~1'):
        try:
            out = subprocess.run(['git', 'diff', '--name-only', rev, 'HEAD'],
                                 capture_output=True, text=True, timeout=30)
            if out.returncode == 0:
                return [line.strip() for line in out.stdout.splitlines() if line.strip()], True
        except Exception:
            continue
    return [], False


def crash_context(lines=60):
    """The lines around the crash phrase, printed whatever the verdict is.

    The artifact is a thing nobody remembers to open; the log is the thing they read.
    """
    try:
        text = open(log_path(), errors='ignore').read().splitlines()
    except Exception:
        return
    at = [i for i, line in enumerate(text)
          if 'non-zero exit value' in line or 'Gradle Test Executor' in line]
    if not at:
        print('CRASH_CONTEXT: the crash phrase is in the count but not in the log - the count and the '
              'log disagree')
        return
    first = at[0]
    # THE DEATH IS BEFORE THE SUMMARY (Main, 2/1). The phrase this file looks for is Gradle's
    # post-mortem; the reason the JVM died is the last thing the test wrote, which is earlier and
    # was never printed - two runs reported CRASH_UNEXPLAINED with a context full of compiler
    # warnings and no exception at all. So the tail before the phrase is printed in full, and so is
    # the last stderr block the test JVM produced.
    print('CRASH_TAIL (the last 80 lines before the process was declared dead, line %d):' % (first + 1))
    for line in text[max(0, first - 80):first]:
        print('  | ' + line)
    errs = [i for i, line in enumerate(text[:first]) if 'STANDARD_ERROR' in line]
    if errs:
        start = errs[-1]
        print('CRASH_STDERR (the last stderr block the test JVM wrote, line %d):' % (start + 1))
        for line in text[start:min(first, start + 60)]:
            print('  | ' + line)
    else:
        print('CRASH_STDERR: the test JVM wrote no stderr block before it died')
    print('CRASH_CONTEXT (from line %d of the gradle log):' % (first + 1))
    for line in text[max(0, first - lines // 2): first + lines // 2]:
        print('  | ' + line)


def main(attempt):
    ran, failed, errors, per, reported = results()
    expected = compiled_classes()
    missing = sorted(expected - reported)
    # NO FALLBACK TO THE REPORTED COUNT (Main, 1/1 20:33). `len(expected) if expected else len(reported)`
    # meant a run that compiled nothing scored 100% by counting only the result files that exist,
    # which is the false green this file was written to end. The denominator is what was compiled.
    total = len(expected)
    crash_count = crashes()

    for cls in sorted(per):
        print('CLASS %-64s %d' % (cls, per[cls]))
    print('TESTS_RAN=%d TESTS_FAILED=%d TESTS_ERRORS=%d' % (ran, failed, errors))
    print('CLASSES=%d REPORTED=%d MISSING=%d' % (total, len(reported), len(missing)))
    # THE THREE NUMBERS THAT SAY WHAT THE DENOMINATOR IS, AND WHERE IT CAME FROM (Main, 1/1 20:33).
    print('EXPECTED=%d REPORTED=%d MISSING=%d' % (len(expected), len(reported), len(missing)))
    for root in class_roots():
        print('ROOT %s %d' % (root, root_count(root)))
    # A CLASS THAT REPORTED AND IS NOT IN THE DENOMINATOR IS A HOLE IN THE DENOMINATOR, NOT A BONUS.
    # Run 53263757486: EXPECTED=36, REPORTED=50, 290 tests, and the verdict called it GREEN - so the
    # scan of the compiled roots is missing fourteen classes that plainly ran. Named here, one per
    # line, because the fix has to be measured against the names and not guessed.
    not_expected = sorted(reported - expected)
    print('NOT_EXPECTED=%d' % len(not_expected))
    for name in not_expected[:20]:
        print('NOT_EXPECTED  %s' % name)
    compiled_all = all_compiled()
    if compiled_all:
        print('COMPILED_SAMPLE=%s' % sorted(compiled_all)[0])
    # A FAILING CLASS WITH A ZERO COUNT IS NOT "NO CRASH", IT IS "THE PHRASE WAS NOT FOUND". The
    # count is a regex over gradle's words (run e7ce1555); if gradle ever rewords it, a zero would
    # read as "the worker survived" when nothing was parsed at all. Said out loud instead.
    if crash_count == 0 and (failed + errors) > 0 and re.search(
            r'non-zero exit value|Gradle Test Executor', open(log_path(), errors='ignore').read()):
        print('EXECUTOR_CRASHES=UNPARSED (a class failed and the crash phrase did not parse)')
    else:
        print('EXECUTOR_CRASHES=%d (the verdict below fails on this - see CRASH_*)' % crash_count)
    # WHAT WAS COMPILED AND IS NOT A TEST CLASS, COUNTED. It used to be the literal "EXCLUDED: none",
    # which is a sentence that cannot be wrong and therefore says nothing (QA, 30/12).
    registered = registered_exclusions()
    excluded = sorted(set(n for n in all_compiled() if not (n.endswith('Test') or n.endswith('Tests'))) | set(registered))
    print('EXCLUDED: %d%s' % (len(excluded), (': ' + ', '.join(excluded[:10])) if excluded else ' (none)'))
    # EVERY EXCLUSION WITH ITS REASON, ON ITS OWN LINE. A count without a reason is a number a reader
    # cannot act on: the class is not run, and nothing says why or until when.
    # A LINE PER EXCLUSION IS READABLE AT SEVEN AND UNREADABLE AT FIVE THOUSAND (run 53265667776). The
    # first forty are named; the rest are counted, and the count is the thing to fix if it is wrong.
    for name in excluded[:40]:
        print('EXCLUDED  %-64s %s' % (name, registered.get(name, 'not a test class')))
    if len(excluded) > 40:
        print('EXCLUDED  ... and %d more (the list is printed to 40)' % (len(excluded) - 40))
    # AND A LINE THAT NO LONGER MATCHES ANYTHING IS SAID OUT LOUD, so the file cannot rot.
    compiled = all_compiled()
    for name in sorted(registered):
        if name not in compiled:
            print('EXCLUDED-STALE  %-60s (registered, but not compiled)' % name)

    # ZERO CLASSES IS NOT A GREEN. Gate 52614104744 compiled nothing - the build failed before the
    # test source set - and the job reported "GREEN (0 of 0 classes, 0 ran)". An empty run is an
    # incomplete run: there is no evidence in it.
    # THE ZERO IS CHECKED ON WHAT WAS COMPILED, NOT ON WHAT WAS EXPECTED (Main, 1/1 20:33).
    # `expected` can be empty with every compiled class registered as an exclusion, and that is not a
    # run that compiled nothing - it is a run whose exclusions cover the tree. The question this guard
    # asks is whether any class file exists at all.
    if not compiled_all:
        print('TRUNCATED: no class files were compiled at all, so there is nothing to report')
        print('UNIT_ATTEMPT=%d UNIT_VERDICT=UNKNOWN (0 compiled classes)' % attempt)
        return 3

    # THE MISSING CHECK COMES FIRST (Main, 30/12 21:56): the crash is the moment result files are
    # lost, so a run that lost them is TRUNCATED - and if the crash check ran first it would answer
    # FAILED and never print which classes are missing. The incomplete run is the stronger statement,
    # and it is the one that names what is missing.
    touched, touched_known = changed_sources()
    crashed_in_change = []
    if crash_count > 0:
        # A dead executor names no class, so the attribution is a test class the change itself
        # touched: when one exists, that class is the suspect.
        crashed_in_change = sorted(c for c in expected
                                   if any(c.split('.')[-1] == os.path.basename(t).split('.')[0] for t in touched))
        crash_context()

    if not_expected:
        # THE DENOMINATOR IS WRONG, SO NOTHING THIS RUN SAYS CAN BE CALLED GREEN. The tests may all
        # have passed; the count that would have caught a class that did not run cannot see these,
        # and a proof that cannot see its own blind spot is not a proof.
        verdict, code = 'SUSPECT', 4
    elif missing:
        print('TRUNCATED: %d of %d classes reported, no result file for: %s'
              % (len(reported), total, ', '.join(missing[:15])))
        inside = [m for m in missing if any(m.split('.')[-1] in t for t in touched)]
        if inside:
            print('TRUNCATED_IN_CHANGE: %s' % ', '.join(inside))
        verdict, code = 'TRUNCATED', 3
    elif crash_count > 0:
        # A CRASH IS A FAILURE, FULL STOP (Main, 2/1). It used to fail only when a test class in the
        # diff could be named, and the diff was empty in every CI run, so this branch never ran and a
        # run with a dead executor came out GREEN. The three lines below are the three states that can
        # be known, and none of them is green: the crash is in the change, the change could not be
        # read, or the change is known and does not explain it. Only evidence that this is noise may
        # move it back, and there is none yet.
        if crashed_in_change:
            print('CRASH_IN_CHANGE: %s (an executor died and the change touches this class)'
                  % ', '.join(crashed_in_change))
        elif not touched_known:
            print('CRASH_UNATTRIBUTED: %d executor crash(es) and the changed files could not be read '
                  '(git diff found no parent) - unknown is not green' % crash_count)
        else:
            print('CRASH_UNEXPLAINED: %d executor crash(es); the %d changed file(s) name no test class'
                  % (crash_count, len(touched)))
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
