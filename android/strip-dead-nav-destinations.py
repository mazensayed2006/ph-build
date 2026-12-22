#!/usr/bin/env python3
"""Remove navigation destinations whose class does not exist, and the actions that reach them."""
import os, re, sys

TAGS = ('fragment', 'activity', 'dialog')
CLASS_RE = re.compile(r'android:name="([^"]+)"')
ID_RE = re.compile(r'android:id="@\+id/([^"]+)"')
OUR_ROOTS = ('org.thoughtcrime.securesms', 'org.signal.')

# Screens another agent is porting right now: their destination is kept even while the class is
# missing, so the port can land and be wired in one piece instead of fighting this script.
ALLOWLIST = {
    'org.thoughtcrime.securesms.profiles.edit.CreateProfileFragment',
    'org.thoughtcrime.securesms.profiles.edit.pnp.WhoCanFindMeByPhoneNumberFragment',
}

SRC = """java store-port-next glide-port glue net-port appsettings-port archive-port attachments-port audio-port avatar-port backup-port badges-port bubble-port camera-port core-network-port core-util-jvm-port core-util-port database-model-port database-port dependencies-port donations-port editor-port emoji-port groups-port jobmanager-port jobs-port keyvalue-port migrations-port mms-port network-port notifications-port payments-port providers-port recipients-port registration-port remote-config-port settings-port share-port stories-port mediakeyboard-port uicomponents-port passwordmanager-port conversation-port contacts-port paging-port fills-port stickers-media-port singles-port recipients-ui-port signal-service-port storage-port store-port tail-port ui-port util-port video-port viewer-port""".split()
RES_DIRS = ['res', 'ported-res', 'avatar-res', 'bubble-res', 'donations-res', 'emoji-res',
            'share-res', 'stories-res', 'mediakeyboard-res', 'passwordmanager-res']

index = set()
for d in SRC:
    for dp, _, fns in os.walk(d):
        if '/build/' in dp or '/generated/' in dp:
            continue
        for fn in fns:
            if fn.endswith(('.kt', '.java')):
                index.add(os.path.relpath(os.path.join(dp, fn), d).replace(os.sep, '/'))

def class_exists(fqcn):
    rel = fqcn.replace('.', '/')
    return any(rel + ext in index for ext in ('.kt', '.java'))

def find_element_end(text, start, tag):
    i = start; depth = 0
    while True:
        nxt_open = text.find('<' + tag, i)
        nxt_close = text.find('</' + tag + '>', i)
        if nxt_close < 0:
            return -1
        if 0 <= nxt_open < nxt_close:
            seg_end = text.find('>', nxt_open)
            if seg_end < 0:
                return -1
            if text[seg_end - 1] == '/':
                i = seg_end + 1
                continue
            depth += 1; i = seg_end + 1
            continue
        depth -= 1; i = nxt_close + len('</' + tag + '>')
        if depth == 0:
            return i

def drop_element(text, start, end):
    while end < len(text) and text[end] == '\n':
        end += 1
    return text[:start] + text[end:]

def drop_action(text, dest_id):
    while True:
        m = re.search(r'<action\b[^>]*?app:destination="@id/' + re.escape(dest_id) + r'"[^>]*?/>', text, re.S)
        if not m:
            return text
        text = drop_element(text, m.start(), m.end())

def strip_file(path, apply):
    text = open(path, encoding='utf-8').read()
    original = text; removed = []
    for tag in TAGS:
        pos = 0
        while True:
            m = re.compile(r'<' + tag + r'\b').search(text, pos)
            if not m:
                break
            seg_end = text.find('>', m.start())
            if seg_end < 0:
                break
            head = text[m.start():seg_end + 1]
            cm = CLASS_RE.search(head)
            if not cm or not cm.group(1).startswith(OUR_ROOTS) or cm.group(1) in ALLOWLIST or class_exists(cm.group(1)):
                pos = seg_end + 1; continue
            if head.endswith('/>'):
                end = seg_end + 1
            else:
                end = find_element_end(text, m.start(), tag)
                if end < 0:
                    pos = seg_end + 1; continue
            im = ID_RE.search(head)
            removed.append((tag, cm.group(1), im.group(1) if im else None))
            text = drop_element(text, m.start(), end)
            if im:
                text = drop_action(text, im.group(1))
            pos = m.start()
    if apply and text != original:
        open(path, 'w', encoding='utf-8').write(text)
    return removed

CUT_LOG = 'CUT-LOG.md'

def log_to_cut_log(entries):
    if not entries:
        return
    with open(CUT_LOG, 'a', encoding='utf-8') as f:
        f.write('\n## navigation destinations removed by strip-dead-nav-destinations.py\n\n')
        f.write('Each of these named a class this tree does not have, so safe-args would have generated\n')
        f.write('arguments for a screen that crashes the moment something navigates to it. The actions that\n')
        f.write('reached them are gone with them; restoring one means restoring its destination too.\n\n')
        for path, tag, cls, dest in entries:
            f.write(f'- `{path}`: <{tag}> `{cls}`' + (f' (actions to `@id/{dest}`)' if dest else '') + '\n')

apply = '--apply' in sys.argv
total = 0
logged = []
for base in RES_DIRS:
    nav = os.path.join(base, 'navigation')
    if not os.path.isdir(nav):
        continue
    for fn in sorted(os.listdir(nav)):
        if not fn.endswith('.xml'):
            continue
        path = os.path.join(nav, fn)
        removed = strip_file(path, apply)
        if removed:
            total += len(removed)
            print(f'{path}: {len(removed)}' + (' removed' if apply else ''))
            logged.extend((path, tag, cls, dest) for tag, cls, dest in removed)
if apply:
    log_to_cut_log(logged)
print(f'{total} total' + ('' if apply else ' -- rerun with --apply to remove'))
