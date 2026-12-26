#!/usr/bin/env python3
"""Where the chat header's avatar is, read from the phone's own UI dump.

The profile picture travels through the account, not through the thread, so the only honest proof
that it works is the OTHER phone drawing it. That phone's header holds a small disc, and the gate
crops the screenshot to exactly that disc before counting pixels of the colour it sent, so a
coloured dot anywhere else on the screen cannot pass the check.

  avatarrect.py <ui.xml>  ->  "x1 y1 x2 y2", or "0 0 0 0" when nothing on the screen is avatar-shaped

A node whose resource id names an avatar wins. Failing that, the first square ImageView in the top
band of the screen - which is where the header sits - is used, because the id is a property of the
layout and the gate should not fail just because a screen names its views differently.
"""
import re
import sys
import xml.etree.ElementTree as ET

BOUNDS = re.compile(r"\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]")


def box(node):
    m = BOUNDS.match(node.get("bounds") or "")
    return tuple(int(v) for v in m.groups()) if m else None


def main(path):
    try:
        root = ET.parse(path).getroot()
    except Exception:
        print("0 0 0 0")
        return
    named, square = None, None
    for node in root.iter("node"):
        b = box(node)
        if not b:
            continue
        x1, y1, x2, y2 = b
        w, h = x2 - x1, y2 - y1
        if w <= 0 or h <= 0:
            continue
        rid = (node.get("resource-id") or "").lower()
        cls = node.get("class") or ""
        if "avatar" in rid and y1 < 700 and w >= 40:
            named = named or b
            continue
        if (square is None and y1 < 700 and cls.endswith("ImageView")
                and abs(w - h) <= 6 and 60 <= w <= 260 and x1 < 400):
            square = b
    found = named or square
    print("%d %d %d %d" % found if found else "0 0 0 0")


main(sys.argv[1])
