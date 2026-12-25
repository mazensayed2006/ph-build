#!/usr/bin/env python3
"""Refuse a build that carries a URL for the product this app is dressed up as.

Everything a person can read in this app is our own wording, and a link out to another product's
site or help centre breaks that on its own: it needs no screen of ours, it survives every string
sweep, and the person who taps it lands on a page that has nothing to do with a device-health app.

The URLs that are left are the ones that do real work - the image CDN, the username and sticker
link formats, the store page - and they are listed below by file. A new file, or a new URL in a
file already here, is refused. Editing a listed URL is refused too, because that is how the
help-centre links came back the first time.

Usage: check-brand-urls.py [--list]
"""
import glob
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
BRAND = re.compile(r'https?://[A-Za-z0-9.-]*(?:signal|whispersystems)[A-Za-z0-9.\\/=#_-]*')

# file -> the URLs that file is allowed to keep, and why.
ALLOWED = {
  'database-port/org/thoughtcrime/securesms/database/helpers/migration/V340_ProfileAvatarFullUrl.kt': {
      'https://cdn-staging.signal.org/': 'the image CDN the ported avatar code uploads to',
      'https://cdn.signal.org/': 'the image CDN the ported avatar code uploads to',
  },
  'bubble-port/org/thoughtcrime/securesms/profiles/manage/UsernameRepository.kt': {
      'https://signal.me/#eu/': 'the username link format the ported code parses',
  },
  'bubble-port/org/thoughtcrime/securesms/stickers/StickerUrl.java': {
      'https://signal.art/addstickers/#pack_id=': 'the sticker pack link format the ported code parses',
  },
  'bubble-port/org/thoughtcrime/securesms/calls/links/CallLinks.kt': {
      'https://signal.link/call#key=': 'the call link format the ported code parses',
      'https://signal.link/call/#key=': 'the call link format the ported code parses',
  },
  'core-util-port/org/signal/core/util/PlayStoreUtil.kt': {
      'https://signal.org/android/apk': 'the update prompt that is not reachable in this build',
  },
  'settings-port/org/thoughtcrime/securesms/components/settings/app/appearance/AppearanceSettingsViewModel.kt': {
      'https://signal.org/android/apk': 'the update prompt that is not reachable in this build',
  },
  'settings-port/org/thoughtcrime/securesms/components/settings/app/internal/InternalSettingsRepository.kt': {
      'https://signal.org': 'the internal debug screen',
  },
  'donations-port/org/signal/donations/StripeApi.kt': {
      'https://signaldonations.org/stripe/return/ideal': 'the payment provider return URL',
  },
}

SKIP_DIRS = ('build', 'glue', '.git')
EXTS = ('.kt', '.java', '.xml')


def walk():
    for root, dirs, files in os.walk(HERE):
        dirs[:] = [d for d in dirs if d not in SKIP_DIRS]
        for name in files:
            if name.endswith(EXTS):
                yield os.path.join(root, name)


def main():
    bad, seen = [], set()
    for path in walk():
        rel = os.path.relpath(path, HERE)
        try:
            text = open(path, encoding='utf-8', errors='replace').read()
        except OSError:
            continue
        for m in BRAND.finditer(text):
            url = m.group(0).replace('\\', '').rstrip('.,);\'"')
            line = text[:m.start()].count('\n') + 1
            seen.add((rel, url))
            if url not in ALLOWED.get(rel, {}):
                bad.append((rel, line, url))

    if '--list' in sys.argv:
        for rel, url in sorted(seen):
            print(f'{rel}\t{url}')

    if bad:
        for rel, line, url in bad:
            print(f'{rel}:{line} -> {url}')
        print(f'\nREFUSING: {len(bad)} brand URL(s) outside the list of ones that do real work. '
              f'A link out to that product is a leak a string sweep cannot see.')
        sys.exit(1)

    print(f'{len(seen)} brand URL(s), all on the allowed list')


if __name__ == '__main__':
    main()
