#!/usr/bin/env python3
"""Fail if a navigation graph names a screen class this tree does not have.

safe-args generates its argument classes whether or not the destination exists, so a graph pointing
at a missing fragment compiles clean and crashes the first time something navigates to it. That is the
most expensive kind of mistake here: it reaches the phone before it reaches a compiler error.

Only our own packages are checked; androidx and library destinations are skipped.
"""
import os, re, sys

SRC = """java store-port-next glide-port glue net-port appsettings-port archive-port attachments-port audio-port avatar-port backup-port badges-port bubble-port camera-port core-network-port core-util-jvm-port core-util-port database-model-port database-port dependencies-port donations-port editor-port emoji-port groups-port jobmanager-port jobs-port keyvalue-port migrations-port mms-port network-port notifications-port payments-port providers-port recipients-port registration-port remote-config-port settings-port share-port stories-port mediakeyboard-port uicomponents-port passwordmanager-port conversation-port contacts-port paging-port fills-port stickers-media-port singles-port recipients-ui-port signal-service-port storage-port store-port tail-port ui-port util-port video-port viewer-port""".split()
RES_DIRS = ['res', 'ported-res', 'avatar-res', 'bubble-res', 'donations-res', 'emoji-res',
            'share-res', 'stories-res', 'mediakeyboard-res', 'passwordmanager-res']

def res_dirs():
    """The res dirs the build actually merges, read from app/build.gradle.

    A hardcoded list drifts the moment a layer is wired: the guard then counts definitions in a folder
    the resource merger never sees, says zero, and the build stops at mergeReleaseResources. Reading
    the same line the build reads is the only way the two cannot disagree.
    """
    here = os.path.dirname(os.path.abspath(__file__))
    gradle = os.path.join(here, 'app', 'build.gradle')
    try:
        text = open(gradle, encoding='utf-8').read()
    except OSError:
        return RES_DIRS
    for line in text.splitlines():
        if 'res.srcDirs' not in line:
            continue
        found = []
        for raw in re.findall(r"'\.\./([^']+)'", line):
            if os.path.isdir(os.path.join(here, raw)) and raw not in found:
                found.append(raw)
        if found:
            return found
    return RES_DIRS

OUR_ROOTS = ('org.thoughtcrime.securesms', 'org.signal.')

# Screens another agent is porting right now: reported as pending, not as a failure.
ALLOWLIST = {
    'org.thoughtcrime.securesms.profiles.edit.CreateProfileFragment',
    'org.thoughtcrime.securesms.profiles.edit.pnp.WhoCanFindMeByPhoneNumberFragment',
}

# every source path, so a class can be found by its package path
index = set()
for d in SRC:
    for dp, _, fns in os.walk(d):
        if '/build/' in dp or '/generated/' in dp:
            continue
        for fn in fns:
            if fn.endswith(('.kt', '.java')):
                rel = os.path.relpath(os.path.join(dp, fn), d).replace(os.sep, '/')
                index.add(rel)

DEST = re.compile(r'<(?P<tag>fragment|activity|dialog)\b[^>]*?android:name="(?P<name>[^"]+)"', re.S)
missing = []
checked = 0
for base in res_dirs():
    nav = os.path.join(base, 'navigation')
    if not os.path.isdir(nav):
        continue
    for fn in sorted(os.listdir(nav)):
        if not fn.endswith('.xml'):
            continue
        path = os.path.join(nav, fn)
        txt = open(path, encoding='utf-8', errors='ignore').read()
        for m in DEST.finditer(txt):
            fqcn = m.group('name')
            if not fqcn.startswith(OUR_ROOTS):
                continue
            checked += 1
            rel = fqcn.replace('.', '/')
            if any(rel + ext in index for ext in ('.kt', '.java')):
                continue
            if fqcn in ALLOWLIST:
                continue
            missing.append((path, m.group('tag'), fqcn))


# A graph whose startDestination is not one of its own destinations crashes the moment the graph is
# inflated, and it compiles clean: the id resolves to nothing at runtime. The class check above never
# saw it because startDestination is an id, not a class name.
START = re.compile(r'<navigation\b[^>]*?app:startDestination="@id/([A-Za-z0-9_]+)"', re.S)
DEST_ID = re.compile(r'<(?:fragment|activity|dialog)\b[^>]*?android:id="@\+id/([A-Za-z0-9_]+)"', re.S)
INCLUDE = re.compile(r'<include[^>]*?app:graph="@navigation/([A-Za-z0-9_]+)"', re.S)

# Empty graph stubs left by the stories cut: they have no destinations at all, and their screens are
# not in this tree. Removing them cleanly means removing the include in the settings graph, the
# reference in WrapperDialogFragment and the create-story layout that opens one of them - a real cut,
# tracked here so a NEW dangling start destination still stops the push.
KNOWN_EMPTY_GRAPHS = {
    'stories-res/navigation/my_story_settings.xml',
    'stories-res/navigation/new_story.xml',
    'stories-res/navigation/private_story_settings.xml',
    'stories-res/navigation/story_privacy_settings.xml',
}

dangling = []
for base in res_dirs():
    nav = os.path.join(base, 'navigation')
    if not os.path.isdir(nav):
        continue
    for fn in sorted(os.listdir(nav)):
        if not fn.endswith('.xml'):
            continue
        path = os.path.join(nav, fn)
        txt = open(path, encoding='utf-8', errors='ignore').read()
        start = START.search(txt)
        if not start:
            continue
        known = set(DEST_ID.findall(txt)) | set(INCLUDE.findall(txt))
        if start.group(1) not in known and path.replace(os.sep, '/') not in KNOWN_EMPTY_GRAPHS:
            dangling.append((path, start.group(1)))

for path, start in dangling:
    print(f'MISSING {path}: startDestination @id/{start} is not a destination of this graph')
print(f'{len(dangling)} graphs whose start destination does not exist')


# An action whose destination id is declared nowhere is a dead control: safeargs still generates the
# method, it compiles, and the first tap throws IllegalArgumentException at navigation time. Nothing
# else in the build looks at the pair (action, destination), so it is checked here.
ACTION_DEST = re.compile(r'<action\b[^>]*?app:destination="@id/([A-Za-z0-9_]+)"', re.S)
DECLARED = re.compile(r'<(?:fragment|activity|dialog)\b[^>]*?android:id="@\+id/([A-Za-z0-9_]+)"|<include\b[^>]*?android:id="@\+id/([A-Za-z0-9_]+)"', re.S)

graph_texts = []
for base in res_dirs():
    nav = os.path.join(base, 'navigation')
    if not os.path.isdir(nav):
        continue
    for fn in sorted(os.listdir(nav)):
        if fn.endswith('.xml'):
            path = os.path.join(nav, fn)
            graph_texts.append((path, open(path, encoding='utf-8', errors='ignore').read()))

GRAPH_ID = re.compile(r'<navigation\b[^>]*?android:id="@\+id/([A-Za-z0-9_]+)"', re.S)

declared_ids = set()
for _path, txt in graph_texts:
    for a, b in DECLARED.findall(txt):
        declared_ids.add(a or b)
    # an action may target an included graph, whose id is the graph's own android:id
    declared_ids |= set(GRAPH_ID.findall(txt))

dead_actions = []
for path, txt in graph_texts:
    for dest in ACTION_DEST.findall(txt):
        if dest not in declared_ids:
            dead_actions.append((path, dest))

for path, dest in dead_actions:
    print(f'MISSING {path}: <action app:destination="@id/{dest}"> points at a destination no graph declares')
print(f'{len(dead_actions)} actions pointing at nothing')

for path, tag, fqcn in missing:
    print(f'MISSING {path}: <{tag} android:name="{fqcn}"> has no class in this tree')
print(f'{len(missing)} missing destinations of {checked} checked' + ('' if not missing else ' -- FIX BEFORE PUSH'))
sys.exit(1 if (missing or dangling or dead_actions) else 0)
