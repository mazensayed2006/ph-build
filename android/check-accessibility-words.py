#!/usr/bin/env python3
"""Refuse an accessibility description that says what this app really is.

The app presents as a device-health app ("Device care" / «عناية بالجهاز»). Everything visible was
renamed; what a screen reader says was not, and it is the same kind of leak: TalkBack reads a
description out loud, in front of whoever is holding the phone, and a description is never on a
screen of its own for him to notice and fix.

Two rules, because the two kinds of word carry different weight:

  1. A product name - Signal, Messenger, SMS, MMS - is REFUSED everywhere, an open conversation
     included. No screen of this app has a reason to say the name of the app it is pretending not
     to be, and nothing about being inside the conversation makes it acceptable.

  2. Messenger vocabulary that a device-health app could plausibly own - message, voice, call,
     sticker, chat, conversation, group, contact photo - is REFUSED unless the description can only
     be heard from inside an open conversation. There the chat is already on the glass, and the
     words name what is actually there. Those are listed in IN_CONVERSATION with the reason, so a
     change to this rule has to be a deliberate change here and not an accident in a layout.

What counts as "heard": a string is checked only when a live file reaches it through
contentDescription / setContentDescription / setNavigationContentDescription /
setAccessibilityPaneTitle / announceForAccessibility, and only when the layout that holds it is
actually inflated by something the build compiles. A layout nothing inflates is not on any screen
and is skipped by name, so a layout that comes back to life is checked again by itself.
"""
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
SKIP = {'build', 'parked', 'staged', '.git', 'node_modules', 'assets', 'glue'}

# The name of another product. Never acceptable in a description, anywhere.
PRODUCT = re.compile(r'(signal|\bmessenger\b|\bsms\b|\bmms\b)', re.I)

# Messenger vocabulary a device-health app could own - acceptable only inside an open conversation.
MESSENGER = re.compile(r'(message|voice|\bcall|sticker|\bchat|conversation|\bgroup\b|contact photo)', re.I)

# Every one of these is heard only from inside an open conversation, where the chat itself is on the
# glass. The reason says where it is heard; it is not a promise that the word is harmless.
IN_CONVERSATION = {
    'ConversationSettingsFragment__message':
        'the "Message" button of the peer profile sheet, opened from the open conversation',
    'ConversationSettingsFragment__start_audio_call':
        'the voice-call button of the peer profile sheet, opened from the open conversation',
    'ConversationSettingsFragment__start_video_call':
        'the video-call button of the peer profile sheet, opened from the open conversation',
    'MediaKeyboard__search_stickers':
        'the sticker picker, opened from the composer of the open conversation',
    'MediaReviewFragment__finish_adding_a_message_accessibility_label':
        'the media composer, opened from the attach button of the open conversation',
    'PinnedMessage__disappearing_message_content_description':
        'the pin / disappearing-message sheet, opened from the open conversation',
    'VoiceNotePlayerView__pause_voice_message':
        'the voice-note player inside the open conversation',
    'VoiceNotePlayerView__stop_voice_message':
        'the voice-note player inside the open conversation',
    'VoiceNotePlayerView__change_voice_message_speed':
        'the voice-note player inside the open conversation',
    'VoiceNotePlayerView__navigate_to_voice_message':
        'the voice-note player inside the open conversation',
    'conversation_item__mms_image_description':
        'a media item of the thread, inside the open conversation',
    'conversation_item__secure_message_description':
        'the footer of a thread item, inside the open conversation',
    'conversation_item_received__contact_photo_description':
        'the avatar beside a received item, inside the open conversation',
    'SingleContactSelectionActivity_contact_photo':
        'the contact-search row; the port ships no contact-selection screen, only the row',
    'conversation_list_item_view__contact_photo_image':
        'the avatar in the chat header, included by the open conversation',
}

A11Y_XML = re.compile(r'android:contentDescription="@string/(\w+)"')
A11Y_CODE = re.compile(
    r'(setContentDescription|setNavigationContentDescription|setAccessibilityPaneTitle'
    r'|announceForAccessibility|contentDescription\s*=\s*(?:stringResource|getString|context\.getString)?)'
)
STRING_REF = re.compile(r'R\.(?:string|plurals)\.(\w+)')
LAYOUT_CODE = re.compile(r'R\.layout\.(\w+)')
LAYOUT_XML = re.compile(r'@layout/(\w+)')
STRING_DEF = re.compile(r'<(string|plurals)\s+name="([^"]+)"[^>]*>(.*?)</\1>', re.S)


def gradle_roots(key):
    """The roots the build compiles, read out of app/build.gradle. Empty when it cannot be read."""
    try:
        text = open(os.path.join(HERE, 'app', 'build.gradle'), encoding='utf-8').read()
    except OSError:
        return []
    roots = []
    for m in re.finditer(key + r'\.srcDirs\s*=\s*\[(.*?)\]', text, re.S):
        for entry in re.findall(r"'([^']+)'", m.group(1)):
            path = os.path.normpath(os.path.join(HERE, 'app', entry))
            if os.path.isdir(path) and path not in roots:
                roots.append(path)
    return roots


def walk(roots, suffixes):
    for root in roots:
        for dirpath, dirs, files in os.walk(root):
            dirs[:] = [d for d in dirs if d not in SKIP]
            for name in files:
                if name.endswith(suffixes):
                    yield os.path.join(dirpath, name)


def call_argument(text, start):
    """The text of the call that starts at `start`: its parenthesised argument, or its own line.

    A description is one call - setContentDescription(getString(R.string.X)) - so only what is
    inside that call can be the description. Reading a fixed window instead would pick up the
    string of the next statement and refuse a screen that never says anything.
    """
    open_at = text.find('(', start)
    if open_at == -1 or open_at - start > 60:
        end = text.find('\n', start)
        return text[start:end if end != -1 else len(text)]
    depth = 0
    for i in range(open_at, min(len(text), open_at + 800)):
        if text[i] == '(':
            depth += 1
        elif text[i] == ')':
            depth -= 1
            if depth == 0:
                return text[open_at:i + 1]
    return text[open_at:open_at + 800]


def main():
    res_roots = gradle_roots('res')
    src_roots = gradle_roots('java') + gradle_roots('kotlin')
    if not res_roots or not src_roots:
        print('check-accessibility-words: cannot read res.srcDirs / java.srcDirs out of '
              'app/build.gradle - nothing was checked')
        return 1

    values = {}
    for path in walk(res_roots, ('.xml',)):
        text = open(path, encoding='utf-8', errors='replace').read()
        if '/values' not in path.replace(os.sep, '/'):
            continue
        for m in STRING_DEF.finditer(text):
            if m.group(1) == 'string':
                value = m.group(3)
            else:
                value = ' | '.join(re.findall(r'<item[^>]*>(.*?)</item>', m.group(3), re.S))
            values.setdefault(m.group(2), []).append((path, value))

    # What is actually inflated: a layout name a compiled file or a compiled layout asks for.
    inflated = set()
    for path in walk(src_roots, ('.kt', '.java')):
        inflated.update(LAYOUT_CODE.findall(open(path, encoding='utf-8', errors='replace').read()))
    for path in walk(res_roots, ('.xml',)):
        inflated.update(LAYOUT_XML.findall(open(path, encoding='utf-8', errors='replace').read()))

    heard = {}   # string name -> set of files that put it in front of a screen reader
    dead = set()
    for path in walk(res_roots, ('.xml',)):
        if '/layout' not in path.replace(os.sep, '/'):
            continue
        layout = os.path.splitext(os.path.basename(path))[0]
        names = set(A11Y_XML.findall(open(path, encoding='utf-8', errors='replace').read()))
        if not names:
            continue
        if layout not in inflated:
            dead.add(layout)
            continue
        for name in names:
            heard.setdefault(name, set()).add(path)

    for path in walk(src_roots, ('.kt', '.java')):
        text = open(path, encoding='utf-8', errors='replace').read()
        if not A11Y_CODE.search(text):
            continue
        for m in A11Y_CODE.finditer(text):
            for name in STRING_REF.findall(call_argument(text, m.end())):
                heard.setdefault(name, set()).add(path)

    refused = []
    checked = 0
    allowed = 0
    for name in sorted(heard):
        if name not in values:
            continue
        if name in IN_CONVERSATION:
            allowed += 1
        for value_file, value in values[name]:
            # A product name is refused even inside a conversation: it is never the answer to
            # "what is on the screen", and being in the chat does not make it one.
            if PRODUCT.search(value):
                refused.append((name, value, value_file, heard[name],
                                'names another product - refused everywhere'))
            elif name in IN_CONVERSATION:
                continue
            else:
                checked += 1
                if MESSENGER.search(value):
                    refused.append((name, value, value_file, heard[name],
                                    'names a messenger and is not listed in IN_CONVERSATION'))

    for name, value, value_file, hosts, why in refused:
        print(f'{name} -> "{value.strip()[:120]}"')
        print(f'    {why}')
        print(f'    in {os.path.relpath(value_file, HERE)}')
        for host in sorted(hosts):
            print(f'    heard from {os.path.relpath(host, HERE)}')
    if refused:
        print(f'\nREFUSING: {len(refused)} accessibility description(s) name a messenger. TalkBack')
        print('reads a description out loud, in front of whoever is holding the phone, and it is')
        print('never on a screen of its own for him to notice. Word it as device health, or list it')
        print('in IN_CONVERSATION with the screen that can hear it.')
        return 1

    print(f'check-accessibility-words: ok ({checked} accessibility string(s) checked, '
          f'{allowed} heard only inside an open conversation, {len(dead)} dead layout(s) skipped, '
          f'none names a messenger)')
    return 0


if __name__ == '__main__':
    sys.exit(main())
