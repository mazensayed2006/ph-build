#!/usr/bin/env python3
"""Refuse a build where the recovery screen writes on its own.

The recovery code is the one thing in this app that can lose an account: it lives in the identity
blob next to the keys the conversation runs on. Two files own that, and this guard keeps the split:

  * `NativeDashSections.showWords()` asks `RecoverySync.ensure(...)` and paints what comes back. It
    must never write: no `storeWords`, no `Ek.save`, no `putString`. A screen that writes is a
    screen that can write twice, and two codes is one account that cannot be recovered.

  * `RecoverySync` stores the code before it sends it. If the box went out first and the write then
    failed, the other phone would hold a code this phone does not have. So `words.keep(` has to come
    before `api.postBox(`, and the phone that is not the maker has to leave before any generation.

  * `RecoveryStore.storeWords()` goes through `RecoveryWrite.save(`, which is the copy-and-verify
    path. A direct write to the blob key here would skip the copy.
"""

import os
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
APP = os.path.join(ROOT, "android", "java", "com", "devicehealth", "app")

def read(name):
    with open(os.path.join(APP, name), encoding="utf-8") as f:
        return f.read()

def method(text, start):
    """The body of the method that begins at `start`, up to its closing brace at the same indent."""
    i = text.index(start)
    j = text.index("\n    }", i)
    return text[i:j]

problems = []

sections = read("NativeDashSections.java")

# OURS: the gate and the sheet are one method now - the words and the field that unlocks them are a
# single sheet (512977d3), so there is no second method to open. The two promises are checked where
# they live: `showWords()` still asks for the PIN before anything is shown, and the sheet's own
# filler is still the only thing that asks `RecoverySync.ensure` and the thing that must never write.
if "private void showWords()" not in sections:
    problems.append("NativeDashSections: showWords is gone - the recovery row has no screen")
else:
    gate = method(sections, "private void showWords()")
    # OURS: one question, asked in one place. `PinStore.asksForPin(...)` is the door's own test - the
    # account's PIN state first, the phone's record second - and the sheet asks it instead of keeping
    # a second copy of the rule (`PinStore.has(...) || hasPin` was the copy that put a PIN field in
    # front of the words on an install whose account had no PIN). Either spelling passes; a sheet
    # that asks neither does not.
    if "PinStore.asksForPin(" not in gate and "PinStore.has(" not in gate:
        problems.append("NativeDashSections.showWords no longer asks for the PIN - the code is on screen for whoever holds the phone")
    if "fillWords(" not in gate:
        problems.append("NativeDashSections.showWords no longer fills the sheet - the row would do nothing")

if "private void fillWords(" not in sections:
    problems.append("NativeDashSections: fillWords is gone - the sheet has nothing to put the words in")
else:
    filler = method(sections, "private void fillWords(")
    if "RecoverySync.ensure(" not in filler:
        problems.append("NativeDashSections.fillWords does not ask RecoverySync.ensure - a code would never be made")
    for forbidden in ("storeWords(", "Ek.save(", "RecoveryWrite.save(", ".putString("):
        if forbidden in filler:
            problems.append("NativeDashSections.fillWords writes on its own (%s) - it must only ask and paint" % forbidden)

sync = read("RecoverySync.java")
if "if (!maker) return Result.waiting();" not in sync:
    problems.append("RecoverySync: the phone that is not the maker no longer stops before generating")
keep = sync.find("words.keep(made")
post = sync.find("api.postBox(")
if keep < 0:
    problems.append("RecoverySync: the made code is never stored")
elif post >= 0 and post < keep:
    problems.append("RecoverySync: the box is sent before the code is stored - the two phones could disagree")

store = read("RecoveryStore.java")
if "RecoveryWrite.save(" not in store:
    problems.append("RecoveryStore.storeWords no longer goes through RecoveryWrite.save - the copy-and-verify path is skipped")
if 'putString(RecoveryWrite.BLOB' in store:
    problems.append("RecoveryStore writes the blob key directly - that skips the copy")

if problems:
    print("check-recovery-wiring: REFUSED")
    for p in problems:
        print("  - " + p)
    sys.exit(1)

print("check-recovery-wiring: ok (the screen asks, the sync stores before it sends, the write keeps a copy)")
