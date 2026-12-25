#!/usr/bin/env python3
"""The JobManager's init must never run on the caller's thread, and never run twice.

JobManager's constructor hands its initialization to an executor. That executor is a
FilteredExecutor, and FilteredExecutor runs a task INLINE on the calling thread whenever its filter
says so - and this filter says so for everything that is not the main thread:

    if (filter.shouldRunOnExecutor()) backgroundExecutor.execute(runnable);
    else                              runnable.run();

So the first JobManager built off the main thread ran its whole init inside its own constructor,
before AppDependencies.jobManager (a Kotlin `lazy`) had stored the instance. The init touches
AppDependencies.jobManager, the lazy re-entered its own initializer on the same thread, another
JobManager was built, and that repeated until the stack died:

    store:write: StackOverflowError: stack size 1036KB at SQLiteProgram.<init>
    | cycle JobManager.lambda$new$1 x437

Registration is what first built a JobManager off the main thread, which is why this appeared at the
end of a successful registration and nowhere before it.

The init now goes to the real background executor and a second entry is a no-op. This refuses either
half being undone.
"""
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
MANAGER = HERE / 'jobmanager-port' / 'org' / 'thoughtcrime' / 'securesms' / 'jobmanager' / 'JobManager.java'


def main():
    try:
        text = MANAGER.read_text(encoding='utf-8')
    except OSError as e:
        print('check-jobmanager-init: CANNOT CHECK - %s: %s' % (MANAGER, e))
        return 2

    problems = []

    if 'backgroundExecutor.execute(() ->' not in text:
        problems.append('%s: the constructor no longer submits its init to the background executor.\n'
                        '    Through the filtered `executor` it runs inline on a non-main caller, inside the\n'
                        '    constructor, and the lazy that builds it re-enters.' % MANAGER.name)

    if 'executor.execute(() -> {\n      synchronized (this) {' in text:
        problems.append('%s: the init is back on the filtered executor.' % MANAGER.name)

    if 'if (initialized)' not in text:
        problems.append('%s: the init has no re-entry guard; a second entry re-runs the whole\n'
                        '    initialization instead of doing nothing.' % MANAGER.name)

    if problems:
        for p in problems:
            print('check-jobmanager-init: FAIL - ' + p)
        return 1

    print('check-jobmanager-init: ok - the init runs on the background executor, once')
    return 0


if __name__ == '__main__':
    sys.exit(main())
