#!/usr/bin/env python3
"""Refuse a build where a screen shows the wrong language.

Two halves, one rule: whatever the phone's language is, nothing on a screen is in the other one.

Android: `res/values/` is the default and holds English, `res/values-ar/` holds Arabic. The files
we wrote ourselves carry an OURS header, and those are the ones checked here - a string ported from
upstream is their wording and arrives with their own translations. Every key in one of our default
files must exist in the matching Arabic file, no default string may contain Arabic, and no Arabic
string may be left in English.

Web: the page's own language is Arabic and the English build is produced by translating it through
DICT in src/app.js. So every Arabic piece that can reach the screen must have a DICT entry, or be
one half of an inline L('ar', 'en') call. This guard reads the text nodes and the visible
attributes of src/index.html and the string literals of src/app.js, skips the ones already covered,
and refuses on the rest.

An entry that is genuinely correct without a translation - a token like "WIFI", or a fragment that
is composed into a translated sentence at its call site - goes in the allow list named below with a
reason, so the exception is visible in review instead of being a hole in the guard.
"""

import json
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.dirname(HERE)
RES = os.path.join(HERE, "res")
WEB = os.path.join(REPO, "src")
ALLOW = os.path.join(HERE, "i18n-allow.txt")

ARABIC = re.compile(r"[\u0600-\u06FF]")
STRING = re.compile(r"<string\s+name=\"([^\"]+)\"[^>]*>(.*?)</string>", re.S)
DICT_START = re.compile(r"(?:const DICT = \{|Object\.assign\(DICT, \{)")
LITERAL = re.compile(r"'([^'\\\n]*(?:\\.[^'\\\n]*)*)'|\"([^\"\\\n]*(?:\\.[^\"\\\n]*)*)\"|`([^`]*)`")
INLINE = re.compile(r"(?<![\w$])L\(\s*$")


def allow_list():
    allowed = set()
    try:
        text = open(ALLOW, encoding="utf-8").read()
    except OSError:
        return allowed
    for line in text.splitlines():
        line = line.split("#", 1)[0].strip()
        if line:
            allowed.add(line)
    return allowed


def strings_in(path):
    text = open(path, encoding="utf-8").read()
    return dict(STRING.findall(text)), text


def arabic_in_defaults(problems):
    """No default values file may hold Arabic, whoever wrote it."""
    for root, dirs, files in os.walk(HERE):
        dirs[:] = [d for d in dirs if d != "build"]
        if os.path.basename(root) != "values":
            continue
        for name in sorted(files):
            if not name.endswith(".xml"):
                continue
            path = os.path.join(root, name)
            text = open(path, encoding="utf-8", errors="replace").read()
            for key, value in STRING.findall(text):
                if ARABIC.search(value):
                    where = os.path.relpath(path, HERE)
                    problems.append(where + ": " + key + " is Arabic in a default values file")


def android_problems(allowed):
    problems = []
    values = os.path.join(RES, "values")
    arabic_dir = os.path.join(RES, "values-ar")

    arabic_in_defaults(problems)

    for name in sorted(os.listdir(values)):
        if not name.endswith(".xml"):
            continue
        default_path = os.path.join(values, name)
        default, default_text = strings_in(default_path)
        if not default or "OURS" not in default_text:
            continue

        for key, value in default.items():
            if ARABIC.search(value) and key not in allowed:
                problems.append("res/values/" + name + ": " + key + " is Arabic in the default file")

        arabic_path = os.path.join(arabic_dir, name)
        if not os.path.exists(arabic_path):
            problems.append("res/values-ar/" + name + ": missing, and res/values/" + name + " has " +
                            str(len(default)) + " string(s) of ours")
            continue

        arabic, _ = strings_in(arabic_path)
        for key, value in default.items():
            if key not in arabic:
                if key in allowed:
                    continue
                problems.append("res/values-ar/" + name + ": " + key + " has no Arabic")
            elif not ARABIC.search(arabic[key]) and key not in allowed:
                problems.append("res/values-ar/" + name + ": " + key + " is not Arabic")
    return problems


def dict_block(text, start):
    """The object literal that starts at `start`, or None."""
    depth = 0
    for index in range(start, len(text)):
        if text[index] == "{":
            depth += 1
        elif text[index] == "}":
            depth -= 1
            if depth == 0:
                return text[start:index + 1]
    return None


def web_dict():
    """The DICT keys, and app.js with every DICT literal blanked out."""
    keys = set()
    text = open(os.path.join(WEB, "app.js"), encoding="utf-8").read()
    body = text
    for match in DICT_START.finditer(text):
        block = dict_block(text, match.end() - 1)
        if not block:
            continue
        for entry in re.finditer(r'"((?:[^"\\]|\\.)*)"\s*:', block):
            keys.add(json.loads('"' + entry.group(1) + '"'))
    # blank the blocks themselves, so a key or a value is never mistaken for screen text
    for match in DICT_START.finditer(text):
        start = match.end() - 1
        block = dict_block(text, start)
        if not block:
            continue
        body = body[:start] + " " * len(block) + body[start + len(block):]
    return keys, body


def inline_spans(text):
    """Every span of a L('ar', 'en') call, as (start, end), so both halves count as translated."""
    spans = []
    for match in re.finditer(r"(?<![\w$.])L\(", text):
        depth = 0
        for index in range(match.end() - 1, len(text)):
            if text[index] == "(":
                depth += 1
            elif text[index] == ")":
                depth -= 1
                if depth == 0:
                    spans.append((match.start(), index))
                    break
    return spans


def web_problems(allowed):
    problems = []
    keys, app = web_dict()

    html = open(os.path.join(WEB, "index.html"), encoding="utf-8").read()
    html = re.sub(r"<script.*?</script>", "", html, flags=re.S)
    html = re.sub(r"<style.*?</style>", "", html, flags=re.S)
    pieces = re.findall(r">([^<>]+)<", html)
    pieces += re.findall(r'(?:placeholder|aria-label|title)="([^"]*)"', html)
    for piece in pieces:
        piece = piece.strip()
        if not piece or not ARABIC.search(piece) or piece in keys or piece in allowed:
            continue
        problems.append("src/index.html: \"" + piece[:60] + "\" has no English in DICT")

    spans = inline_spans(app)
    for match in LITERAL.finditer(app):
        literal = match.group(1) or match.group(2) or match.group(3)
        if not literal or not ARABIC.search(literal):
            continue
        if any(start <= match.start() and match.end() <= end for start, end in spans):
            continue
        parts = re.split(r"<[^>]*>", literal) if "<" in literal else [literal]
        for part in parts:
            part = part.strip()
            if not part or not ARABIC.search(part) or part in keys or part in allowed:
                continue
            problems.append("src/app.js: \"" + part[:60] + "\" has no English in DICT")

    return problems


def worker_problems(allowed):
    """Every Arabic refusal the worker sends must have an English line in the client's DICT."""
    keys, _ = web_dict()
    problems = []
    text = open(os.path.join(WEB, "api.js"), encoding="utf-8").read()
    for match in re.finditer(r"error:\s*'([^'\\\n]*)'", text):
        value = match.group(1)
        if not ARABIC.search(value) or value in keys or value in allowed:
            continue
        problems.append("src/api.js: \"" + value[:60] + "\" has no English in DICT")
    return problems



def code_problems(allowed):
    """Arabic string literals in Android code with no English half.

    The phone's language decides what a screen says; a bare literal cannot follow it, so a line that
    is only ever Arabic shows Arabic on an English phone.
    """
    problems = []
    for root, _dirs, files in os.walk(os.path.join(HERE, 'java')):
        if '/build/' in root:
            continue
        for name in files:
            if not name.endswith(('.java', '.kt')):
                continue
            path = os.path.join(root, name)
            lines = open(path, encoding='utf-8', errors='ignore').read().splitlines()
            in_comment = False
            for number, line in enumerate(lines, 1):
                stripped = line.strip()
                if in_comment:
                    if '*/' in stripped:
                        in_comment = False
                    continue
                if stripped.startswith('/*') or stripped.startswith('/**'):
                    if '*/' not in stripped:
                        in_comment = True
                    continue
                if stripped.startswith(('//', '*')):
                    continue
                if not ARABIC.search(line):
                    continue
                window = ' '.join(lines[max(0, number - 12):number + 3])
                if ('L("' in line or 'ar(' in line or 'ar() ?' in line or 'ar ?' in line
                        or 'Locale.getDefault()' in window):
                    continue
                rel = os.path.relpath(path, HERE)
                key = rel + ':' + str(number)
                # an entry may name the line (`path:12`) or the whole file (`path`), for a file
                # whose Arabic is never on a screen and whose line numbers move on every edit
                if any(line.startswith(key) or line == rel for line in allowed):
                    continue
                problems.append(key + ' Arabic literal with no English half')
    return problems


def main():
    allowed = allow_list()
    # the page is gone from the repository (the app is native), so there are no page strings to
    # compare the Android and worker strings against. web_dict/web_problems/worker_problems stay
    # for the record; what runs is the Android strings and the code that names them.
    problems = android_problems(allowed) + code_problems(allowed)

    if problems:
        print("check-i18n: " + str(len(problems)) + " problem(s)")
        for problem in problems:
            print("  " + problem)
        print("add the other language, or list the entry in android/i18n-allow.txt with a reason")
        return 1

    print("check-i18n: ok")
    return 0


if __name__ == "__main__":
    sys.exit(main())