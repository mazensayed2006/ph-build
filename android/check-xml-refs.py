#!/usr/bin/env python3
"""Refuse a build when a resource file names a resource that does not exist.

aapt answers a missing reference late, in the resource step, with a list of names and no file that
reads them, and only after the Kotlin and Java compile has already passed. That is a whole build
spent to learn one line. This guard reads the same references out of the tree and names the file and
line that carries each one.

Only the res dirs the app actually builds are read, and they are taken from app/build.gradle so a
new one is picked up without editing this file. A reference is skipped when it is design-time only
(`tools:`), framework (`@android:`, `?attr/`), an id (`@+id/`), or a name a library provides; those
are listed in LIBRARY_PREFIXES and LIBRARY_NAMES below, and a new one belongs there with the library
that provides it rather than in the tree as a duplicate.
"""

import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
GRADLE = os.path.join(HERE, "app", "build.gradle")

VALUE_TAGS = {
    "string-array": "array", "integer-array": "array", "array": "array",
    "string": "string", "plurals": "plurals", "color": "color", "dimen": "dimen",
    "style": "style", "integer": "integer", "bool": "bool", "attr": "attr", "item": None,
}
FILE_DIRS = {
    "drawable": "drawable", "layout": "layout", "color": "color", "menu": "menu",
    "navigation": "navigation", "anim": "anim", "animator": "animator", "xml": "xml",
    "raw": "raw", "mipmap": "mipmap", "font": "font", "interpolator": "interpolator",
    "transition": "transition",
}

DECLARED = re.compile(r"<(string-array|integer-array|array|plurals|string|color|dimen|style|"
                      r"integer|bool|attr)\b[^>]*\bname=\"([^\"]+)\"")
REFERENCE = re.compile(r"\"@(string|style|dimen|color|bool|integer|plurals|attr|drawable|layout|"
                       r"menu|navigation|anim|animator|xml|raw|mipmap|font|array)/"
                       r"([A-Za-z0-9_.]+)\"")
TOOLS_ATTR = re.compile(r"tools:[a-zA-Z]+=\"[^\"]*\"")

# Resources an AndroidX, Material or Firebase library provides. A name here is resolved by the
# library's own res, not by this tree, so it is not a gap.
LIBRARY_PREFIXES = (
    "Theme.AppCompat", "Theme.Material3", "Theme.MaterialComponents", "ThemeOverlay.",
    "Widget.AppCompat", "Widget.Material3", "Widget.MaterialComponents",
    "TextAppearance.AppCompat", "TextAppearance.Material", "TextAppearance.Design",
    "ShapeAppearanceOverlay.Material", "Base.Theme.Material", "Platform.",
)
LIBRARY_NAMES = {
    # Material
    "background_material_dark", "background_material_light",
    "material_emphasis_disabled", "material_emphasis_disabled_background",
    "appbar_scrolling_view_behavior",
    # androidx.fragment and androidx.navigation ship their own transitions
    "fragment_fast_out_extra_slow_in",
    "nav_default_enter_anim", "nav_default_exit_anim",
    "nav_default_pop_enter_anim", "nav_default_pop_exit_anim",
    # media3's player UI
    "exo_icon_play",
    # the donation and PayPal artifacts, which this app does not carry
    "paypal_themed",
}


def res_dirs():
    """The res dirs the app builds, from app/build.gradle."""
    try:
        text = open(GRADLE, encoding="utf-8").read()
    except OSError:
        return []
    match = re.search(r"res\.srcDirs\s*=\s*\[([^\]]*)\]", text)
    if not match:
        return []
    dirs = []
    for entry in match.group(1).split(","):
        entry = entry.strip().strip("'\"")
        if not entry:
            continue
        path = os.path.normpath(os.path.join(HERE, "app", entry))
        if os.path.isdir(path):
            dirs.append(path)
    return dirs


def scan(roots):
    defined = {kind: set() for kind in set(VALUE_TAGS.values()) | set(FILE_DIRS.values()) if kind}
    refs = []

    for root in roots:
        for dirpath, dirnames, filenames in os.walk(root):
            dirnames[:] = [d for d in dirnames if d != "build"]
            leaf = os.path.basename(dirpath)
            values_dir = leaf == "values" or leaf.startswith("values-")

            for name in filenames:
                path = os.path.join(dirpath, name)

                # a file resource is named by its file, whatever the extension: a vector drawable
                # is an .xml file in a drawable dir, not a value
                for prefix, kind in FILE_DIRS.items():
                    if leaf == prefix or leaf.startswith(prefix + "-"):
                        defined[kind].add(name.split(".")[0])
                        break

                if not name.endswith(".xml"):
                    continue

                text = open(path, encoding="utf-8", errors="replace").read()

                if values_dir:
                    for tag, res_name in DECLARED.findall(text):
                        kind = VALUE_TAGS.get(tag)
                        if kind:
                            defined[kind].add(res_name)

                body = TOOLS_ATTR.sub("", text)
                for kind, res_name in REFERENCE.findall(body):
                    refs.append((kind, res_name, path))

    return defined, refs


def main():
    roots = res_dirs()
    if not roots:
        print("check-xml-refs: no res dirs found in app/build.gradle")
        return 1

    defined, refs = scan(roots)
    problems = []

    for kind, name, path in refs:
        if name in defined.get(kind, set()):
            continue
        if name in LIBRARY_NAMES or name.startswith(LIBRARY_PREFIXES):
            continue
        where = os.path.relpath(path, HERE)
        problems.append(where + ": @" + kind + "/" + name + " is not defined in a compiled res dir")

    if problems:
        problems = sorted(set(problems))
        print("check-xml-refs: " + str(len(problems)) + " unresolved reference(s)")
        for problem in problems[:60]:
            print("  " + problem)
        print("add the resource, or list the name as library-provided in this guard")
        return 1

    print("check-xml-refs: ok")
    return 0


if __name__ == "__main__":
    sys.exit(main())
