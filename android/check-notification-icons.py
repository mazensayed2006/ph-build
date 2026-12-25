#!/usr/bin/env python3
"""Refuse a notification that carries the messenger's own mark.

The words were fixed and he still caught it: the small icon beside the notification was Signal's
speech bubble, circled in a screenshot. A notification is the one surface he cannot control - it
sits on a locked screen under a name that claims to be a device-health app - so the mark beside it
has to be this app's own.

Two verdicts:
  - a setSmallIcon() naming a drawable that is not one of this app's own -> REFUSED (exit 1)
  - a Signal-branded drawable anywhere in a file that builds a notification -> REFUSED

`setSmallIcon(active.iconRes)` (a value carried in from a caller) cannot be read here; those files
are still covered by the second rule, which looks at every drawable they name.

The icon itself is `ic_notification_device`: the gauge the launcher already uses, drawn as a
silhouette. A status-bar icon is tinted by the system and only its alpha survives, which is why a
coloured launcher bitmap cannot be used for it directly.
"""
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
SKIP = {'build', 'parked', 'staged', '.git', 'node_modules', 'assets'}

BUILDER = re.compile(r'NotificationCompat\.Builder\(|Notification\.Builder\(')

# The small icons this app is allowed to put in the status bar.
APP_ICONS = {'ic_notification_device'}

# Signal's own marks: the bubble (and its unlocked twin), and anything else named after them.
SIGNAL_BRANDED = re.compile(r'^(ic_signal|signal_|ic_notification$|ic_notification_unlocked$)')

SET_SMALL = re.compile(r'setSmallIcon\(([^)]*)\)')
DRAWABLE = re.compile(r'\.(?:drawable|mipmap)\.(\w+)')


def sources():
    for root, dirs, files in os.walk(HERE):
        dirs[:] = [d for d in dirs if d not in SKIP]
        for name in files:
            if name.endswith(('.kt', '.java')):
                yield os.path.join(root, name)


def main():
    bad_icon = []
    bad_brand = []
    unreadable = []

    for path in sources():
        text = open(path, encoding='utf-8', errors='replace').read()
        if not BUILDER.search(text):
            continue
        rel = os.path.relpath(path, HERE)

        for argument in SET_SMALL.findall(text):
            if ':' in argument or '@' in argument:
                continue  # a declaration, not a call: setSmallIcon(@DrawableRes drawable: Int)
            m = DRAWABLE.search(argument)
            if not m:
                unreadable.append((rel, argument.strip()))
                continue
            if m.group(1) not in APP_ICONS:
                bad_icon.append((rel, m.group(1)))

        for name in sorted(set(DRAWABLE.findall(text))):
            if SIGNAL_BRANDED.match(name):
                bad_brand.append((rel, name))

    for rel, name in bad_icon:
        print(f'{rel}: setSmallIcon names "{name}", which is not this app\'s icon')
    for rel, name in bad_brand:
        print(f'{rel}: names the Signal-branded drawable "{name}"')
    for rel, argument in unreadable:
        print(f'note: {rel}: setSmallIcon({argument}) carries its icon from a caller')

    if bad_icon or bad_brand:
        print(f'\nREFUSING: {len(bad_icon) + len(bad_brand)} notification icon(s) would show the')
        print('messenger\'s own mark on a lock screen. Use ic_notification_device.')
        return 1

    icon = os.path.join(HERE, 'res', 'drawable', 'ic_notification_device.xml')
    if not os.path.exists(icon):
        print('REFUSING: res/drawable/ic_notification_device.xml is missing')
        return 1

    print('check-notification-icons: ok (every notification icon is this app\'s own)')
    return 0


if __name__ == '__main__':
    sys.exit(main())
