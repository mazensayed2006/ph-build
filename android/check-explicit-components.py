#!/usr/bin/env python3
"""Refuse a component this tree starts by name and the manifest does not declare.

`check-declared-components.py` covers the two easy shapes: an activity under
java/com/devicehealth/app, and a service some code builds `Intent(ctx, X::class)`
for. This one covers the rest of the tree, where a screen names another screen
explicitly - `new Intent(this, X.class)`, `X::class.java`, `new ComponentName(ctx,
X.class)` - and nothing compares that list to AndroidManifest.xml.

That is the crash he keeps finding: Settings -> color & wallpaper opened
ChatWallpaperActivity, which routed through its base class to an explicit
`PassphraseCreateActivity` that the manifest never named, and the phone threw
ActivityNotFoundException on the tap.

Rules:
  1. Every class this tree names in an Intent, a ComponentName or a PendingIntent
     must be declared in the manifest as the component it is (activity, service,
     receiver, provider).
  2. Every such name must resolve to a class in the compiled sources; a name that
     resolves to nothing is a reference to a screen that was never ported.

Classes are typed by walking their superclass chain inside the tree, so an
activity that inherits from a ported base is still an activity.
"""
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
MANIFEST = os.path.join(HERE, 'AndroidManifest.xml')

# The dirs app/build.gradle puts in java.srcDirs / kotlin.srcDirs. A file outside
# them is not compiled, so what it starts cannot crash the app.
SOURCES = ['java', 'store-port-next', 'glide-port', 'glue', 'net-port', 'appsettings-port',
           'archive-port', 'attachments-port', 'audio-port', 'avatar-port', 'backup-port',
           'badges-port', 'bubble-port', 'camera-port', 'core-network-port', 'core-util-jvm-port',
           'core-util-port', 'database-model-port', 'database-port', 'dependencies-port',
           'donations-port', 'editor-port', 'emoji-port', 'groups-port', 'jobmanager-port',
           'jobs-port', 'keyvalue-port', 'migrations-port', 'mms-port', 'network-port',
           'notifications-port', 'providers-port', 'recipients-port', 'registration-port',
           'remote-config-port', 'settings-port', 'share-port', 'stories-port',
           'mediakeyboard-port', 'uicomponents-port', 'passwordmanager-port', 'conversation-port',
           'contacts-port', 'paging-port', 'fills-port', 'stickers-media-port', 'singles-port',
           'recipients-ui-port', 'signal-service-port', 'storage-port', 'store-port', 'tail-port',
           'ui-port', 'util-port', 'video-port', 'video-transcode-port', 'viewer-port']

KIND_BY_PARENT = {
    'Activity': 'activity',
    'AppCompatActivity': 'activity',
    'FragmentActivity': 'activity',
    'ComponentActivity': 'activity',
    'Service': 'service',
    'IntentService': 'service',
    'JobService': 'service',
    'FirebaseMessagingService': 'service',
    'MediaSessionService': 'service',
    'BroadcastReceiver': 'receiver',
    'ContentProvider': 'provider',
}

CLASS_RE = re.compile(
    r'^\s*(?:@\w+(?:\([^)]*\))?\s*)*(?:(?:public|internal|open|final|abstract|sealed|data|private|protected)\s+)*'
    r'(?:class|object)\s+(\w+)\s*(?:<[^>]*>)?\s*(?:\([^)]*\))?\s*'
    r'(?::|extends)\s*([\w.]+)', re.M)
BARE_CLASS_RE = re.compile(
    r'^\s*(?:@\w+(?:\([^)]*\))?\s*)*(?:(?:public|internal|open|final|abstract|sealed|data|private|protected)\s+)*'
    r'(?:class|object)\s+(\w+)', re.M)
PACKAGE_RE = re.compile(r'^\s*package\s+([\w.]+)', re.M)
NESTED_RE = re.compile(
    r'^\s+(?:(?:public|private|protected|internal|open|abstract|static|final|sealed|data)\s+)*'
    r'(?:class|object)\s+(\w+)\s*(?:<[^>]*>)?\s*(?:\([^)]*\))?\s*'
    r'(?::|extends)\s*([\w.]+)', re.M)
ABSTRACT_RE = re.compile(r'\babstract\s+(?:class|open\s+class)\s+(\w+)')

# Where a class is named as a component target.
TARGET_PATTERNS = [
    re.compile(r'Intent\s*\([^;{}]*?([\w.]+)\s*(?:\.class|::class)'),
    re.compile(r'ComponentName\s*\([^;{}]*?([\w.]+)\s*(?:\.class|::class)'),
    re.compile(r'setClass(?:Name)?\s*\([^;{}]*?([\w.]+)\s*(?:\.class|::class)'),
]

# Where the class name appears with its package, which pins it to that package.
FULL_TARGET = re.compile(r'([\w.]+?)\s*(?:\.class|::class)')

COMPONENT_TAGS = ('activity', 'activity-alias', 'service', 'receiver', 'provider')


def manifest_declared():
    text = open(MANIFEST, encoding='utf-8').read()
    package = re.search(r'<manifest[^>]*\bpackage="([\w.]+)"', text)
    package = package.group(1) if package else 'com.devicehealth.app'
    declared = {}
    for tag in COMPONENT_TAGS:
        for m in re.finditer(r'<' + tag + r'\b[^>]*android:name="([\w.$]+)"', text):
            name = m.group(1)
            if name.startswith('.'):
                name = package + name
            elif '.' not in name:
                name = package + '.' + name
            declared[name] = 'activity' if tag == 'activity-alias' else tag
    return package, declared


def index_sources():
    """class simple name -> (package, parent simple name, path, is_abstract)"""
    index = {}
    nested = {}
    nested_by_name = {}
    for root_dir in SOURCES:
        root = os.path.join(HERE, root_dir)
        if not os.path.isdir(root):
            continue
        for dirpath, dirnames, filenames in os.walk(root):
            for name in filenames:
                if not name.endswith(('.java', '.kt')):
                    continue
                path = os.path.join(dirpath, name)
                try:
                    text = open(path, encoding='utf-8', errors='replace').read()
                except OSError:
                    continue
                pkg = PACKAGE_RE.search(text)
                pkg = pkg.group(1) if pkg else ''
                cls = name.rsplit('.', 1)[0]
                if not re.search(r'\b(?:class|interface|object)\s+' + re.escape(cls) + r'\b', text):
                    continue
                parent = ''
                m = re.search(r'\bclass\s+' + re.escape(cls) + r'\s*(?:<[^>]*>)?\s*'
                              r'(?:\([^)]*\))?\s*(?::|extends)\s*([\w.]+)', text)
                if m:
                    parent = m.group(1).split('.')[-1]
                abstract = bool(re.search(r'\babstract\s+class\s+' + re.escape(cls) + r'\b', text))
                index[cls] = (pkg, parent, os.path.relpath(path, HERE), abstract)

                # Nested components: a BroadcastReceiver or Service declared inside another class
                # is still a component the manifest has to name, as Outer$Inner.
                for nm in NESTED_RE.finditer(text):
                    inner, inner_parent = nm.group(1), (nm.group(2) or '').split('.')[-1]
                    if inner == cls:
                        continue
                    nested[(cls, inner)] = (inner_parent,
                                            bool(re.search(r'\babstract\s+class\s+' + re.escape(inner) + r'\b', text)),
                                            os.path.relpath(path, HERE))
                    nested_by_name.setdefault(inner, (cls, inner_parent,
                                                      bool(re.search(r'\babstract\s+class\s+' + re.escape(inner) + r'\b', text)),
                                                      os.path.relpath(path, HERE)))
    return index, nested, nested_by_name


def component_kind(cls, index, seen=None):
    seen = seen or set()
    if cls in seen or cls not in index:
        return None
    seen.add(cls)
    pkg, parent, path, abstract = index[cls]
    if parent in KIND_BY_PARENT:
        return KIND_BY_PARENT[parent]
    return component_kind(parent, index, seen)


def main():
    package, declared = manifest_declared()
    index, nested, nested_by_name = index_sources()

    targets = {}          # (cls, kind, path) -> set of referencing files
    for root_dir in SOURCES:
        root = os.path.join(HERE, root_dir)
        if not os.path.isdir(root):
            continue
        for dirpath, dirnames, filenames in os.walk(root):
            for name in filenames:
                if not name.endswith(('.java', '.kt')):
                    continue
                path = os.path.join(dirpath, name)
                text = open(path, encoding='utf-8', errors='replace').read()
                framework = set()
                for imp in re.findall(r'^\s*import\s+((?:android|androidx|java|javax|kotlin|com\.google|dagger|okhttp|okio|kotlinx)\.[\w.]+)', text, re.M):
                    framework.add(imp.split('.')[-1])
                for pattern in TARGET_PATTERNS:
                    for m in pattern.finditer(text):
                        raw = m.group(1)
                        parts = [x for x in raw.split('.') if x]
                        if not parts:
                            continue
                        cls = parts[-1]
                        qualifier = parts[-2] if len(parts) > 1 else ''
                        if cls in ('class', 'java', 'this', 'getClass', 'T', 'V'):
                            continue
                        if cls in framework and cls not in index:
                            continue
                        key = (qualifier + '.' + cls) if qualifier in index else cls
                        targets.setdefault(key, set()).add(os.path.relpath(path, HERE))

    missing_class, undeclared = [], []
    for key, where in sorted(targets.items()):
        cls = key.split('.')[-1]
        qualifier = key.split('.')[0] if '.' in key else ''
        if cls not in index and (qualifier, cls) not in nested and cls not in nested_by_name:
            missing_class.append((key, sorted(where)))
            continue
        if cls not in index:
            if (qualifier, cls) in nested:
                outer, inner_parent, inner_abstract, inner_path = qualifier, *nested[(qualifier, cls)]
            else:
                outer, inner_parent, inner_abstract, inner_path = nested_by_name[cls]
            kind = KIND_BY_PARENT.get(inner_parent)
            if kind is None or inner_abstract:
                continue
            outer_pkg = index[outer][0] if outer in index else ''
            full = (outer_pkg + '.' + outer + '$' + cls) if outer_pkg else cls
            if full in declared or any(n.split('.')[-1] == outer + '$' + cls for n in declared):
                continue
            undeclared.append((full, kind, inner_path, sorted(where)))
            continue
        kind = component_kind(cls, index)
        if kind is None:
            # Not a component at all (a Key, an Enum, a Bundle helper): nothing to declare.
            continue
        if index[cls][3]:
            # An abstract class is never instantiated by the system.
            continue
        pkg = index[cls][0]
        full = (pkg + '.' + cls) if pkg else cls
        declared_here = full in declared or any(
            n.split('.')[-1].split('$')[-1] == cls for n in declared)
        if not declared_here:
            undeclared.append((full, kind, index[cls][2], sorted(where)))

    if undeclared:
        print('== referenced by name, class exists, manifest does not declare it')
        for full, kind, path, where in undeclared:
            print(f'  {kind:8} {full:70} {path}')
            print(f'           started from: {", ".join(where[:3])}{" ..." if len(where) > 3 else ""}')
        print('\n-- manifest lines for the ones whose class exists --')
        for full, kind, path, where in undeclared:
            print(f'        <{kind} android:name="{full}" android:exported="false"\n'
                  f'            android:configChanges="orientation|screenSize|keyboardHidden|screenLayout|uiMode"\n'
                  f'            android:theme="@style/Theme.PhoneHealth.TheirViews"/>')
    if missing_class:
        print('== referenced by name, no class in the tree')
        for cls, where in missing_class:
            print(f'  {cls:45} from {", ".join(where[:3])}{" ..." if len(where) > 3 else ""}')

    print(f'\n{len(targets)} explicit target name(s); {len(undeclared)} undeclared, '
          f'{len(missing_class)} without a class')
    if undeclared or missing_class:
        return 1
    return 0


if __name__ == '__main__':
    sys.exit(main())
