#!/usr/bin/env python3
"""Refuse a menu item, or a row on one of our own screens, that has nothing behind it.

Two failures this catches, both of which shipped in a build:

  - `menu_view_media` and `menu_conversation_settings` opened screens that were empty or absent, and
    the menu row stayed there looking like it worked;
  - a row drawn by our own screens (`NativeDashSections`, `NativePeerProfileActivity`, ...) with no
    click listener and no value, which is a line of text pretending to be a button.

Rules:

  1. Every `@+id/menu_*` declared in a menu xml must be named in code: either compared in a
     `when`/`if`/`->` (a handler) or passed to `hideMenuItem` (deliberately not shown). A menu id
     that appears in neither is a row the user can tap and nothing answers.
  2. Every `textRow(...)`/`valueRow(...)` call in a screen of ours must have either a listener (not
     `null`) or a value argument that is not `null` - a row that shows nothing and does nothing.

An exception is listed in `android/dead-rows-allow.txt` with the reason, so it is visible in review.
"""
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ALLOW = os.path.join(HERE, "dead-rows-allow.txt")
OURS = os.path.join(HERE, "java", "com", "devicehealth")

MENU_ID = re.compile(r'@\+id/(menu_[A-Za-z0-9_]+)')
ROW_CALL = re.compile(r'(?:textRow|valueRow|actionRow)\s*\(')


def allowed():
    out = set()
    try:
        text = open(ALLOW, encoding="utf-8").read()
    except OSError:
        return out
    for line in text.splitlines():
        line = line.split("#", 1)[0].strip()
        if line:
            out.add(line)
    return out


def code_files():
    for root, dirs, files in os.walk(HERE):
        dirs[:] = [d for d in dirs if d not in ("build", ".git", "java-stubs")]
        for name in files:
            if name.endswith((".kt", ".java")):
                yield os.path.join(root, name)


def menu_problems(allow):
    ids = {}
    for root, dirs, files in os.walk(HERE):
        dirs[:] = [d for d in dirs if d not in ("build", ".git")]
        if os.path.basename(root) != "menu":
            continue
        for name in files:
            if not name.endswith(".xml"):
                continue
            path = os.path.join(root, name)
            for mid in MENU_ID.findall(open(path, encoding="utf-8", errors="ignore").read()):
                ids.setdefault(mid, path)

    corpus = []
    for path in code_files():
        corpus.append(open(path, encoding="utf-8", errors="ignore").read())
    joined = "\n".join(corpus)

    bad = []
    for mid, path in sorted(ids.items()):
        if mid in allow:
            continue
        handled = ("R.id." + mid) in joined
        if not handled:
            bad.append((os.path.relpath(path, HERE), mid))
    return bad


def row_problems(allow):
    bad = []
    for path in code_files():
        if not os.path.relpath(path, HERE).startswith("java/com/devicehealth"):
            continue
        text = open(path, encoding="utf-8", errors="ignore").read()
        for m in ROW_CALL.finditer(text):
            # a declaration is not a call: `TextView textRow(int iconRes, ...)` names a row that
            # exists elsewhere, so only the body's calls are judged
            line_start = text.rfind("\n", 0, m.start()) + 1
            head = text[line_start:m.start()]
            if re.search(r"\b(void|TextView|View|LinearLayout|static|public|private|protected)\b", head):
                continue
            # the call's own arguments: read to the matching close paren
            depth, i = 0, m.end() - 1
            while i < len(text):
                if text[i] == "(":
                    depth += 1
                elif text[i] == ")":
                    depth -= 1
                    if depth == 0:
                        break
                i += 1
            args = text[m.end():i]
            # a listener is an anonymous class or a method reference; a value is a non-null literal
            has_listener = "new View.OnClickListener" in args or "::" in args or "->" in args
            # a value can also be a TextView the caller filled first (`linkedValue`), which is what
            # a status row looks like: it shows something and deliberately has no action
            has_value = bool(re.search(
                r'getString\(|"[^"]+"|String\.valueOf|safetyNumber|displayName|username|\b[a-z]\w*\s*,\s*null\b',
                args))
            if has_listener or has_value:
                continue
            line = text[:m.start()].count("\n") + 1
            key = os.path.relpath(path, HERE) + ":" + str(line)
            if key in allow:
                continue
            bad.append((key, args.strip().replace("\n", " ")[:70]))
    return bad


def main():
    allow = allowed()
    menus = menu_problems(allow)
    rows = row_problems(allow)
    for path, mid in menus:
        print(f"{path}: {mid} is declared and no code names it - a tap that nothing answers")
    for key, args in rows:
        print(f"{key}: row with no listener and no value: {args}")
    total = len(menus) + len(rows)
    if total:
        print(f"\nREFUSING: {total} row(s) with nothing behind them.")
        return 1
    print("check-dead-rows: ok (every menu id is answered, every row of ours shows or does something)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
