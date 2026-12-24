#!/usr/bin/env python3
"""A font named in the code is a font in the APK, and no font can stop a screen.

The chat died on its first frame with

    RuntimeException: Font asset not found fonts/SignalSymbols-Regular.otf
      at android.graphics.Typeface.createFromAsset
      at SignalSymbols.getRegularWeightedFont (SignalSymbols.kt:369)

Two things were wrong and this refuses both:

  1. the asset was named in the code and was not in android/assets/fonts at all;
  2. the call that reads it throws when it is missing, so a decoration took the whole
     screen down with it.

Every font a file asks for must exist, and every read must go through
com.devicehealth.app.Fonts.load, which falls back to the system face and writes the
missing name into trace.txt instead of throwing.
"""
import re
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
FONTS = HERE / 'assets' / 'fonts'
SAFE = HERE / 'java' / 'com' / 'devicehealth' / 'app' / 'Fonts.java'

NAMED = re.compile(r'fonts/([A-Za-z0-9_.-]+\.(?:otf|ttf))')
DIRECT = 'Typeface.createFromAsset'


def main():
    problems = []
    named = {}
    if not FONTS.is_dir():
        print('check-font-assets: FAIL - %s is gone' % FONTS)
        return 1

    present = {p.name for p in FONTS.iterdir() if p.is_file()}

    for path in sorted(list(HERE.rglob('*.kt')) + list(HERE.rglob('*.java'))):
        if 'build/' in str(path):
            continue
        text = path.read_text(encoding='utf-8', errors='replace')
        rel = path.relative_to(HERE)

        for name in NAMED.findall(text):
            named.setdefault(name, set()).add(str(rel))

        if DIRECT in text and path.resolve() != SAFE.resolve():
            problems.append('%s calls %s directly: a missing font throws there. Use '
                            'com.devicehealth.app.Fonts.load' % (rel, DIRECT))

    for name, where in sorted(named.items()):
        if name not in present:
            problems.append('fonts/%s is named in %s and is not in assets/fonts'
                            % (name, ', '.join(sorted(where))))

    for name in sorted(present - set(named)):
        print('check-font-assets: note - assets/fonts/%s is not named anywhere' % name)

    if problems:
        for p in problems:
            print('check-font-assets: FAIL - ' + p)
        print('\nREFUSING: a font the code asks for and the APK does not have is a crash on a screen.')
        return 1

    print('check-font-assets: ok (%d font(s) in the APK, every one named in the code, '
          'every read through Fonts.load)' % len(present))
    return 0


if __name__ == '__main__':
    sys.exit(main())
