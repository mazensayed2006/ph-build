#!/usr/bin/env python3
"""A blocking call on the main thread is a frozen app, and it is invisible in review.

`runBlocking` in our own code parks the calling thread until the work finishes. On the main thread
that is the frame that never draws and the "isn't responding" dialog: the app froze for 270 seconds
this way, and nothing in the diff said so.

`Thread.sleep` is the same mistake spelled differently and it is deliberately not checked here yet:
`ScanMetrics.cpuPct` samples /proc/stat across a 180ms sleep by design, and `WorkerAttachmentTransport`
sleeps between upload retries. Both are worth a reason of their own; until they carry one, a guard
that failed on them today would be switched off on the first push instead of obeyed.

So this fails the build when one of them appears in `java/com/devicehealth/app` without saying, on
the spot, why it cannot block the main thread:

    // main-thread-ok: the caller is the "chat-entry" worker, never the UI thread
    runBlocking { BridgeIdentityFlow.resolve(app) }

A line of justification is the whole cost, and it is the line that was missing every time.
"""
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.join(HERE, "java", "com", "devicehealth", "app")
MARK = "main-thread-ok:"
PATTERN = re.compile(r"\brunBlocking\b")
LOOKBACK = 3


def main():
    if not os.path.isdir(ROOT):
        print("check-main-thread: no %s in this checkout" % ROOT)
        return 2

    bad = []
    for base, _dirs, files in os.walk(ROOT):
        for name in sorted(files):
            if not (name.endswith(".kt") or name.endswith(".java")):
                continue
            path = os.path.join(base, name)
            with open(path, "r", encoding="utf-8", errors="replace") as handle:
                lines = handle.read().split("\n")
            for index, line in enumerate(lines):
                if not PATTERN.search(line):
                    continue
                # `import kotlinx.coroutines.runBlocking` is a name, not a call
                if line.lstrip().startswith("import "):
                    continue
                window = lines[max(0, index - LOOKBACK): index + 1]
                if any(MARK in near for near in window):
                    continue
                bad.append((os.path.relpath(path, HERE), index + 1, line.strip()))

    if not bad:
        print("check-main-thread: 0 blocking calls on the main thread without a reason")
        return 0

    for path, line_no, text in bad:
        print("%s:%d: %s" % (path, line_no, text))
        print("  add `// %s <why this cannot block the main thread>` on the line above," % MARK)
        print("  or move the call off the main thread")
    print("check-main-thread: %d blocking call(s) with no reason" % len(bad))
    return 1


if __name__ == "__main__":
    sys.exit(main())
