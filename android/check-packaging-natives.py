#!/usr/bin/env python3
"""The release APK is 220 MB because two packaging excludes are there.

libsignal-client's jar is a plain jar: its 698.8 MB of desktop natives (macOS .dylib, Windows
.dll, linux .so) land in the APK as resources. libsignal-android's AAR adds 628 MB of
libsignal_jni_testing.so across four ABIs. Without the excludes the APK builds fine and is
1.3 GB - nothing fails, the file is just unshippable, so no other check would catch it.

Refuses two things: the excludes missing, and the block appearing twice. It appeared twice for
weeks: the same two lines were added to a file that already had them, and both copies were
committed. Groovy merges them, so the build never complained and the duplicate was invisible.
"""
import io, os, re, sys

HERE = os.path.dirname(os.path.abspath(__file__))
GRADLE = os.path.join(HERE, "app", "build.gradle")

NEEDED = ["**/*.dylib", "**/*.dll", "**/libsignal_jni_testing.so"]

def main():
    text = io.open(GRADLE, encoding="utf-8").read()
    problems = []

    blocks = len(re.findall(r"\bpackagingOptions\s*\{", text))
    if blocks == 0:
        problems.append("no packagingOptions block: the release APK would ship libsignal's desktop "
                        "and testing natives (1.3 GB instead of about 220 MB)")
    elif blocks > 1:
        problems.append("packagingOptions appears %d times: one block, or the next copy-paste adds a "
                        "third and nobody sees either" % blocks)

    for pattern in NEEDED:
        if pattern not in text:
            problems.append('the excludes no longer name "%s"' % pattern)

    for p in problems:
        print("check-packaging-natives: " + p)
    if problems:
        return 1
    print("check-packaging-natives: ok (1 packaging block, desktop and testing natives excluded)")
    return 0

sys.exit(main())
