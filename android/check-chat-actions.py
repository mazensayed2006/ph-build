#!/usr/bin/env python3
"""Refuse a long press row, or a selection row, whose action does nothing.

`check-dead-rows.py` refuses a menu id or a screen row with nothing behind it. The chat's message
actions are not menu ids: they are a list built in Kotlin (`ReactionMenu`) and a bar built in the
fragment, each row carrying a `ReactionAction` or a lambda. A row can be offered there while the
function it calls is empty, and the tap lands on nothing and says nothing: the "view sticker pack"
row showed on every sticker message while the function behind it was a comment.

Rules:

  1. Every `ReactionAction.X` that `ReactionMenu` offers must be answered by a branch in
     `ReactionsToolbarListener`, and the function that branch calls must have a body that is more
     than its comments.
  2. Every `handle...(...)` a row in `setCorrectActionModeMenuVisibility` calls must have a body
     that is more than its comments.

An exception is listed in `android/chat-actions-allow.txt` with the reason, so it is visible in
review.
"""
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ALLOW = os.path.join(HERE, "chat-actions-allow.txt")
FRAGMENT = os.path.join(HERE, "bubble-port", "org", "thoughtcrime", "securesms", "conversation", "v2", "ConversationFragment.kt")
MENU = os.path.join(HERE, "conversation-port", "org", "thoughtcrime", "securesms", "conversation", "ReactionMenu.kt")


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


def strip_comments(text):
    text = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
    text = re.sub(r"//[^\n]*", "", text)
    return text


def function_body(text, name):
    """The body of `fun name(`, brace matched. None when there is no such function."""
    for match in re.finditer(r"\bfun\s+" + re.escape(name) + r"\s*\(", text):
        start = text.find("{", match.end())
        if start < 0:
            continue
        depth = 0
        index = start
        while index < len(text):
            char = text[index]
            if char == "{":
                depth += 1
            elif char == "}":
                depth -= 1
                if depth == 0:
                    return text[start + 1:index]
            index += 1
    return None


def is_empty(body):
    """Nothing happens: only comments, or only locals declared and never used for anything.

    A handler that reads a record, keeps a locator in a `val` and then ends is the same dead row as
    an empty one - that is what `handleViewStickerPack` was, and its row still showed.
    """
    lines = []
    for line in strip_comments(body).splitlines():
        line = line.strip()
        if not line:
            continue
        if re.match(r"(val|var)\s", line):
            continue
        lines.append(line)
    return not lines


def reactions_toolbar_branches(fragment):
    return dict(re.findall(r"ReactionAction\.([A-Z_]+)\s*->\s*(\w+)\(", fragment))


def selection_rows(fragment):
    """The handler each row of the selection bar calls."""
    body = function_body(fragment, "setCorrectActionModeMenuVisibility")
    if body is None:
        return []
    return re.findall(r"(handle\w+)\s*\(", strip_comments(body))


def main():
    if not os.path.exists(MENU) or not os.path.exists(FRAGMENT):
        print("check-chat-actions: ok (no chat screen in this checkout)")
        return 0

    allow = allowed()
    fragment = open(FRAGMENT, encoding="utf-8").read()
    menu = open(MENU, encoding="utf-8").read()

    offered = sorted(set(re.findall(r"ReactionAction\.([A-Z_]+)\)", menu)))
    branches = reactions_toolbar_branches(fragment)

    problems = []

    for action in offered:
        if action in allow:
            continue
        handler = branches.get(action)
        if handler is None:
            problems.append("ReactionMenu offers %s and ReactionsToolbarListener answers nothing for it" % action)
            continue
        body = function_body(fragment, handler)
        if body is None:
            problems.append("ReactionMenu offers %s, answered by %s, and there is no such function" % (action, handler))
        elif is_empty(body):
            problems.append("ReactionMenu offers %s, and %s does nothing but say why" % (action, handler))

    for handler in sorted(set(selection_rows(fragment))):
        if handler in allow:
            continue
        body = function_body(fragment, handler)
        if body is None:
            problems.append("the selection bar calls %s and there is no such function" % handler)
        elif is_empty(body):
            problems.append("the selection bar offers %s, and it does nothing but say why" % handler)

    for problem in problems:
        print(problem)

    if problems:
        print("\nREFUSING: %d chat action(s) that answer nothing." % len(problems))
        return 1

    print("check-chat-actions: ok (every message action offered has a body behind it)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
