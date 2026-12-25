#!/usr/bin/env python3
"""Refuse a SignalStore.account read from code that runs before anyone has signed in.

Firebase starts the messaging service the moment the app is installed. `SignalStore.account`
throws when the store holds no account - it does not answer null - so a direct read there is a
NullPointerException on the first launch of every new install. That is exactly what happened:

    java.lang.NullPointerException
      at org.thoughtcrime.securesms.keyvalue.SignalStore$Companion.getAccount(SignalStore.kt:179)
      at org.thoughtcrime.securesms.gcm.BridgeFcmService.onNewToken(BridgeFcmService.kt:56)

The rule: a component that the system or Firebase can start before sign-in (messaging services,
services, job services, receivers) never reads `SignalStore.account` directly. It goes through a
guarded helper that answers null, and it returns quietly when there is no account.
"""
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
# our own code only: bubble-port is upstream's, and its observer is not constructed in this build
ROOTS = [os.path.join(HERE, 'glue'), os.path.join(HERE, 'java')]

DIRECT = re.compile(r'SignalStore\.account\b')
GUARDED = re.compile(r'runCatching\s*\{\s*SignalStore\.account\s*\}')
COMPONENT = re.compile(r':\s*(FirebaseMessagingService|FirebaseInstanceIdService|BroadcastReceiver|Service|JobService|IntentService|AppWidgetProvider)\b')

problems = []
for root_dir in ROOTS:
    if not os.path.isdir(root_dir):
        continue
    for root, _dirs, files in os.walk(root_dir):
        if '/build/' in root:
            continue
        for name in files:
            if not name.endswith(('.kt', '.java')):
                continue
            path = os.path.join(root, name)
            try:
                lines = open(path, encoding='utf-8', errors='ignore').read().splitlines()
            except OSError:
                continue
            text = '\n'.join(lines)
            if not COMPONENT.search(text) and 'FirebaseMessaging' not in text:
                continue
            for number, line in enumerate(lines, 1):
                stripped = line.strip()
                if stripped.startswith(('*', '//', '/*')):   # a comment is not a read
                    continue
                if not DIRECT.search(line) or GUARDED.search(line):
                    continue
                rel = os.path.relpath(path, HERE)
                problems.append('%s:%d reads SignalStore.account unguarded - it throws before sign-in; '
                                'use a runCatching helper that answers null' % (rel, number))

if problems:
    print('check-preaccount-account: %d problem(s)' % len(problems))
    for p in problems:
        print('  ' + p)
    sys.exit(1)

print('check-preaccount-account: ok')
