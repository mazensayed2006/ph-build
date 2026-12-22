#!/usr/bin/env python3
"""Refuse an Arabic string that the runtime sweep cannot translate.

The static page is written in Arabic and translated on the phone. That only works while every
Arabic string in src/index.html has a key in the DICT table in src/app.js: without the key the
string stays Arabic on an English phone, which is exactly the bug this guard exists for.

Also checks that the sweep is still wired: initLang() called once, trAll() after every screen
paint, and a missing key logged instead of skipped.
"""
import re
import sys
import os

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
APP = os.path.join(ROOT, 'src', 'app.js')
HTML = os.path.join(ROOT, 'src', 'index.html')
# a real Arabic letter only: digits, U+066B and U+066A are numbers, not untranslated text
AR = re.compile(r'[\u0621-\u065F\u066E-\u06D3]')

app = open(APP, encoding='utf-8').read()
html = open(HTML, encoding='utf-8').read()

keys = set()
for m in re.finditer(r'(?:const DICT = \{|Object\.assign\(DICT, \{)(.*?)\}\)?;', app, re.S):
    for k in re.findall(r'"((?:[^"\\]|\\.)*)"\s*:', m.group(1)):
        keys.add(k.encode().decode('unicode_escape') if '\\u' in k else k)

body = re.sub(r'<(script|style)\b.*?</\1>', '', html, flags=re.S)
texts = [t.strip() for t in re.findall(r'>([^<>]+)<', body) if AR.search(t)]
attrs = [v for _k, v in re.findall(r'([\w-]+)="([^"]*)"', body) if AR.search(v)]
static = sorted(set(texts) | set(attrs))

missing = [s for s in static if s not in keys]

# the reading format must not count as Arabic: this was the false positive that named 34,1 C as a
# missing key, and a guard that cannot tell a number from a word is worse than none
if AR.search('34\u066b1\u00b0C') or AR.search('0\u066b35 Mbps') or not AR.search('\u0627\u0644\u0628\u0637\u0627\u0631\u064a\u0629'):
    fail_self = ['the Arabic test cannot tell a reading (34,1 C) from a word']

fail = []
fail_self = []
if fail_self:
    fail.extend(fail_self)
if missing:
    fail.append('%d Arabic string(s) in src/index.html have no DICT key, so they stay Arabic on an English phone:' % len(missing))
    for s in missing:
        fail.append('  ' + s)
if not re.search(r'\ntry \{ initLang\(\); \}', app):
    fail.append('initLang() is not called at load: nothing sweeps the page')
if 'trAll(document.body)' not in app:
    fail.append('show() no longer sweeps the screen it just painted')
if 'function missKey(' not in app:
    fail.append('a missing DICT key is no longer logged')

if fail:
    print('check-i18n-sweep: FAIL')
    for line in fail:
        print(line)
    sys.exit(1)

print('check-i18n-sweep: ok  (%d DICT keys, %d static Arabic strings, all covered)' % (len(keys), len(static)))
