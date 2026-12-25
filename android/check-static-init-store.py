#!/usr/bin/env python3
"""A static initializer that reads the key/value store, in a class the first screen loads.

`SignalStore.misc` (and every other value class) is `instance!!`, and `instance` is set by
`SignalStore.init`, which this app runs on a background thread so the first page opens immediately.
A class whose <clinit> reads the store therefore reads it before it exists on a cold start:

    NullPointerException inside a static initializer

and the JVM never retries a failed class initialization: every later load of that class throws
NoClassDefFoundError for the rest of the process, so whatever it guarded stays broken until the app
is force-stopped. That is how 21 screens died on create:

  PassphraseRequiredActivity.onCreate -> AppDependencies.getSignalServiceNetworkAccess()
    -> new SignalServiceNetworkAccess() -> DeviceTransferBlockingInterceptor.getInstance()
    -> <clinit> -> new DeviceTransferBlockingInterceptor() -> SignalStore.misc() -> NPE

What this refuses: a static field whose initializer builds an instance of its own class, or a
`static { }` block, in a file that also touches `SignalStore` or `AppDependencies`. Those are the
two shapes that put app state into class loading. Reading the store lazily (first use, with a
fallback when it is not readable yet) is the fix.

It cannot see a static field initialized by a *method* of another class that reads the store; that
is a review question.
"""
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))


def compiled_dirs():
    gradle = os.path.join(HERE, "app", "build.gradle")
    dirs = []
    try:
        with open(gradle, encoding="utf-8", errors="replace") as fh:
            m = re.search(r"java\.srcDirs\s*=\s*\[([^\]]*)\]", fh.read())
        if m:
            for item in re.findall(r"'([^']+)'", m.group(1)):
                p = os.path.normpath(os.path.join(HERE, "app", item))
                if os.path.isdir(p):
                    dirs.append(p)
    except OSError:
        pass
    return dirs or [HERE]


CLASS = re.compile(r"(?:public\s+)?(?:final\s+)?class\s+([A-Za-z_][A-Za-z0-9_]*)")
STORE = ("SignalStore.", "AppDependencies.requireApplication", "AppDependencies.getApplication")


def main():
    problems = []
    for root in compiled_dirs():
        for base, dirs, files in os.walk(root):
            dirs[:] = [d for d in dirs if d not in ("build", ".git", "test", "androidTest")]
            for name in files:
                if not name.endswith(".java"):
                    continue
                path = os.path.join(base, name)
                with open(path, encoding="utf-8", errors="replace") as fh:
                    text = fh.read()
                if not any(s in text for s in STORE):
                    continue
                cls = CLASS.search(text)
                block = re.search(r"static\s*\{([^}]*)\}", text, re.S)
                hit = None
                if cls and re.search(r"static\s+final\s+" + re.escape(cls.group(1)) +
                                     r"\s+\w+\s*=\s*new\s+" + re.escape(cls.group(1)) + r"\s*\(", text):
                    ctor = re.search(r"\b" + re.escape(cls.group(1)) + r"\s*\([^)]*\)\s*\{", text)
                    if ctor:
                        depth, i = 0, ctor.end() - 1
                        while i < len(text):
                            if text[i] == "{":
                                depth += 1
                            elif text[i] == "}":
                                depth -= 1
                                if depth == 0:
                                    break
                            i += 1
                        if any(x in text[ctor.end():i] for x in STORE):
                            hit = "a static field builds an instance whose constructor reads app state"
                elif block and any(s in block.group(1) for s in STORE):
                    hit = "a static block reads app state"
                if hit:
                    problems.append((os.path.relpath(path, HERE), hit))
    if problems:
        print("check-static-init-store: %d class(es) read app state while being loaded" % len(problems))
        for path, why in problems:
            print("  %s  -  %s" % (path, why))
        print("  Read it on first use instead, with a fallback for a store that is not open yet:")
        print("  a failure here is a NoClassDefFoundError for the rest of the process.")
        return 1
    print("check-static-init-store: ok (no static initializer reads the store)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
