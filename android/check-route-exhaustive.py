#!/usr/bin/env python3
"""A `when` over ChatEntry's Route has to name every Route.

Route is a sealed interface, so Kotlin refuses a `when` that misses a member - but only when the
build runs, and this tree's guards run in a second while the build takes minutes. Adding
Route.NotReady, Route.Refused and Route.SessionEnded broke ConversationHostActivity.paint() exactly
that way, and the only thing that noticed was the runner's compiler.

Reads the member list out of ChatEntry.kt itself (no second list to keep in step) and checks every
`when` over a Route in the files that consume it. A missing name is an error, not a warning: an
`else` branch would hide the next Route the same way.
"""
import io, os, re, sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = HERE
ENTRY = os.path.join(ROOT, "glue", "org", "thoughtcrime", "securesms", "bridge", "ChatEntry.kt")


def members():
    """The Route variants, read from the sealed interface's own body."""
    text = io.open(ENTRY, encoding="utf-8").read()
    at = text.find("sealed interface Route {")
    if at < 0:
        return []
    depth = 0
    end = len(text)
    for i in range(at, len(text)):
        if text[i] == '{':
            depth += 1
        elif text[i] == '}':
            depth -= 1
            if depth == 0:
                end = i
                break
    body = text[at:end]
    names = re.findall(r"^\s*(?:data\s+class|data\s+object|class|object)\s+([A-Z][A-Za-z0-9_]*)", body, re.M)
    return sorted(set(names))


def when_blocks(text):
    """Every `when (route)` / `when (val route = ...)` body, brace-matched."""
    out = []
    for m in re.finditer(r"when\s*\(\s*(?:val\s+route\s*=.+?|route)\s*\)\s*\{", text):
        start = m.end() - 1
        depth = 0
        for i in range(start, len(text)):
            if text[i] == '{':
                depth += 1
            elif text[i] == '}':
                depth -= 1
                if depth == 0:
                    out.append((m.start(), text[start:i + 1]))
                    break
    return out


def main():
    names = members()
    if not names:
        print("check-route-exhaustive: Route has no members - the parser is looking at the wrong file")
        return 1

    problems = []
    checked = 0
    for dirpath, _dirs, files in os.walk(ROOT):
        for f in files:
            if not f.endswith(".kt"):
                continue
            path = os.path.join(dirpath, f)
            text = io.open(path, encoding="utf-8", errors="replace").read()
            # only the files that consume ChatEntry's Route: another Route type in the ported tree
            # is their own and this guard has no opinion about it
            if "ChatEntry" not in text:
                continue
            for offset, body in when_blocks(text):
                checked += 1
                missing = [n for n in names if not re.search(r"\b" + n + r"\b", body)]
                line = text.count("\n", 0, offset) + 1
                rel = os.path.relpath(path, ROOT)
                if missing:
                    problems.append("%s:%d: a when over Route does not name %s" % (rel, line, ", ".join(missing)))
                if re.search(r"^\s*else\s*->", body, re.M):
                    problems.append("%s:%d: an else branch hides the next Route; name them instead" % (rel, line))

    for p in problems:
        print("check-route-exhaustive: " + p)
    if problems:
        return 1
    print("check-route-exhaustive: ok (%d when block(s), all %d Route member(s) named)" % (checked, len(names)))
    return 0


sys.exit(main())
