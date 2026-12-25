#!/usr/bin/env python3
"""Refuse a notification that says what this app really is.

The app presents as a device-health app ("Device care" / «عناية بالجهاز»). A notification is the
one surface he cannot control: it appears on a locked screen, in front of whoever is holding the
phone, with no app open. The first build he installed put "Message delivery failed. Failed to
deliver message." there, and that single line undid the disguise.

So this reads every string a notification builder can reach and refuses the vocabulary that names
a messenger: message, chat, deliver, story, unread, typing, SMS/MMS, mention. The failures are
supposed to be log lines instead; a build that puts them back on the shade is a build that leaks.

Two verdicts:
  - a forbidden word in a string a builder uses  -> REFUSED (exit 1)
  - a builder that uses no string at all          -> nothing to check, not a failure

Strings that are deliberately kept are listed in ALLOWED with the reason, so a change to this rule
has to be a deliberate change here and not an accident in a resource file.
"""
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
SKIP = {'build', 'parked', 'staged', '.git', 'node_modules', 'assets'}

# A notification builder, in either language, is the marker for "this file can post something".
BUILDER = re.compile(r'NotificationCompat\.Builder\(|Notification\.Builder\(')

FORBIDDEN = re.compile(
    r'(message|messaging|\bchat|chats\b|deliver|story|unread|typing|\bsms\b|\bmms\b|mention'
    r'|\blinked device\b|contacts are on)',
    re.I,
)

# Deliberately kept: the two action labels of the message notification. They are only ever added
# when the privacy setting is "all", which is also the only setting that puts the message text on
# the screen, so they cannot be the first thing a lock screen shows.
ALLOWED = {
    'MessageNotifier_reply': 'action label, only added when privacy is "all"',
    'MessageNotifier_mark_read': 'action label, only added when privacy is "all"',
    'MessageNotifier_mark_all_as_read': 'action label, only added when privacy is "all"',
}


def strings():
    """name -> [(file, value)] for every <string> and <plurals> in the tree."""
    out = {}
    for root, dirs, files in os.walk(HERE):
        dirs[:] = [d for d in dirs if d not in SKIP]
        for name in files:
            if not name.endswith('.xml'):
                continue
            path = os.path.join(root, name)
            text = open(path, encoding='utf-8', errors='replace').read()
            for m in re.finditer(r'<(string|plurals)\s+name="([^"]+)"[^>]*>(.*?)</\1>', text, re.S):
                if m.group(1) == 'string':
                    value = m.group(3)
                else:
                    value = ' | '.join(re.findall(r'<item[^>]*>(.*?)</item>', m.group(3), re.S))
                out.setdefault(m.group(2), []).append((path, value))
    return out


def main():
    values = strings()
    refused = []
    checked = 0

    for root, dirs, files in os.walk(HERE):
        dirs[:] = [d for d in dirs if d not in SKIP]
        for name in files:
            if not name.endswith(('.kt', '.java')):
                continue
            path = os.path.join(root, name)
            text = open(path, encoding='utf-8', errors='replace').read()
            if not BUILDER.search(text):
                continue
            for string_name in sorted(set(re.findall(r'R\.(?:string|plurals)\.(\w+)', text))):
                if string_name in ALLOWED:
                    continue
                for value_file, value in values.get(string_name, []):
                    checked += 1
                    if FORBIDDEN.search(value):
                        refused.append((os.path.relpath(path, HERE), string_name,
                                        os.path.relpath(value_file, HERE), value.strip()[:120]))

    for builder, string_name, value_file, value in refused:
        print(f'{builder}: {string_name} -> "{value}"')
        print(f'    in {value_file}')
    if refused:
        print(f'\nREFUSING: {len(refused)} notification string(s) name a messenger. A notification is')
        print('the one surface he cannot control - a lock screen in front of whoever is holding the')
        print('phone. Make the failure a log line, or word it as device health.')
        return 1

    print(f'check-notification-words: ok ({checked} notification string(s), none names a messenger)')
    return 0


if __name__ == '__main__':
    sys.exit(main())
