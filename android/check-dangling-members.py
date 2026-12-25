#!/usr/bin/env python3
"""Refuse a reference to a member our own class does not have.

Three runner builds in a row died the same way: a symbol was removed and a reference to it stayed.
`WatchService.ID_MSG`, after the message notification came out, was the third - and check-all was
green every time, because nothing on this box compiles MainActivity or the ported Kotlin.

So this reads every `OurClass.member` in the tree and asks one question of the class that owns the
name: does that word appear in its own file at all? A removed member never does.

It is a heuristic on purpose: it looks for the identifier, not for a declaration, because a real
declaration reader needs a parser and got the answer wrong every time it was tried here. The trade
is the safe way round - a word that appears in the class file passes (a missed dangling reference),
and a word that appears nowhere in it is refused.
"""
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
JAVA = os.path.join(HERE, "java")
OURS = "com.devicehealth.app"

PACKAGE = re.compile(r"^\s*package\s+([\w.]+)\s*;?", re.M)
IMPORT = re.compile(r"^\s*import\s+([\w.]+)\s*;?\s*$", re.M)
DECL = re.compile(r"^(?:(?:public|protected|private|abstract|final|strictfp|static)\s+)*(?:class|interface|enum|record)\s+([A-Z]\w*)", re.M)
KT_DECL = re.compile(
    r"^(?:@\w+(?:\([^)]*\))?\s*)*"
    r"(?:(?:public|internal|private|protected|abstract|open|final|data|sealed|annotation|value|inline|enum|fun|companion)\s+)*"
    r"(?:class|object|interface)\s+([A-Z]\w*)",
    re.M,
)
# Kotlin has no `this`-free rule of its own: these are not members of the class we are looking at
SKIP = {"this", "class", "Companion", "INSTANCE", "super", "java", "kotlin"}
ALLOW = os.path.join(HERE, "dangling-members-allow.txt")


def allowed():
    """Class.member -> reason, for a reference that is real and known"""
    out = {}
    try:
        text = open(ALLOW, encoding="utf-8").read()
    except OSError:
        return out
    for line in text.splitlines():
        line = line.split("#", 1)[0].strip()
        if line:
            parts = line.split(None, 1)
            out[parts[0]] = parts[1] if len(parts) > 1 else ""
    return out


def sources(ext):
    for root, dirs, names in os.walk(HERE):
        dirs[:] = [d for d in dirs
                   if d not in ("build", "test", "androidTest", "__pycache__", "java-stubs")]
        for n in names:
            if n.endswith(ext):
                yield os.path.join(root, n)


def strip_noise(text):
    """comments and literals removed, one character at a time"""
    out = []
    i, n, state = 0, len(text), None
    while i < n:
        c = text[i]
        nxt = text[i + 1] if i + 1 < n else ""
        if state is None:
            if c == "/" and nxt == "/":
                state = "line"; i += 2; continue
            if c == "/" and nxt == "*":
                state = "block"; i += 2; continue
            if c == '"':
                state = "str"; out.append(" "); i += 1; continue
            if c == "'":
                state = "chr"; out.append(" "); i += 1; continue
            out.append(c); i += 1; continue
        if state == "line":
            if c == "\n":
                state = None; out.append("\n")
            i += 1; continue
        if state == "block":
            if c == "*" and nxt == "/":
                state = None; i += 2; continue
            if c == "\n":
                out.append("\n")
            i += 1; continue
        if c == "\\":
            i += 2; continue
        if (state == "str" and c == '"') or (state == "chr" and c == "'"):
            state = None
        i += 1
    return "".join(out)


def package_types():
    """package -> the type names declared in it, Java and Kotlin, so a local name wins.

    `MessageSender.java` names `UploadDependencyGraph.Node`, and the class it means is the Kotlin
    one in its own package. A same-named class of ours in another package is a different type, and
    reading the reference against it was this check's first false positive.
    """
    table = {}
    for ext in (".java", ".kt"):
        for path in sources(ext):
            raw = open(path, encoding="utf-8", errors="ignore").read()
            pkg = PACKAGE.search(raw)
            if not pkg:
                continue
            body = strip_noise(raw)
            names = set(DECL.findall(body)) | set(KT_DECL.findall(body)) | {os.path.basename(path).split(".")[0]}
            table.setdefault(pkg.group(1), set()).update(names)
    return table


def imported_elsewhere(raw, cls):
    """True when this file imports a class of that name from a package that is not ours.

    `FontDownloaderJob.kt` imports `org.thoughtcrime.securesms.fonts.Fonts` and calls
    `Fonts.resolveFont`, which is theirs; reading it against our `com.devicehealth.app.Fonts` was
    a false positive that stopped every push. An import decides it, the same way a same-named type
    in the file's own package already does.
    """
    for fq in IMPORT.findall(raw):
        if fq.endswith("." + cls) or fq.endswith("." + cls + ".*"):
            return not fq.startswith(OURS + ".")
    return False


def main():
    # every word that appears in one of our Java classes, per class
    pkgs = package_types()
    words = {}
    for path in sources(".java"):
        raw = open(path, encoding="utf-8", errors="ignore").read()
        pkg = PACKAGE.search(raw)
        if not pkg or not pkg.group(1).startswith(OURS):
            continue
        body = strip_noise(raw)
        for name in DECL.findall(raw):
            entry = words.setdefault(name, {"package": pkg.group(1), "tokens": set()})
            entry["tokens"].update(re.findall(r"[A-Za-z_]\w*", body))

    use = re.compile(r"(?<![\w.$])([A-Z]\w*)\s*\.\s*([A-Za-z_]\w*)")
    allow = allowed()
    bad = 0
    for ext in (".java", ".kt"):
        for path in sources(ext):
            raw = open(path, encoding="utf-8", errors="ignore").read()
            pkg = PACKAGE.search(raw)
            pkg = pkg.group(1) if pkg else ""
            text = strip_noise(raw).replace(OURS + ".", "")
            for m in use.finditer(text):
                cls, member = m.group(1), m.group(2)
                info = words.get(cls)
                if info is None:
                    continue
                if imported_elsewhere(raw, cls):
                    continue
                # a same-named type declared in THIS file's package wins over ours: the Kotlin
                # UploadDependencyGraph in the ported sms package is not our stand-in
                if pkg != info["package"] and cls in pkgs.get(pkg, set()):
                    continue
                if member in SKIP or member in info["tokens"]:
                    continue
                if cls + "." + member in allow:
                    continue
                line = text[:m.start()].count("\n") + 1
                print(f"{os.path.relpath(path, HERE)}:{line}: {cls}.{member} - {member} appears "
                      f"nowhere in {cls}.java, so this is a symbol that was removed and left behind")
                bad += 1

    if bad:
        print(f"\nREFUSING: {bad} reference(s) to a member our own class does not have. javac says "
              f"'cannot find symbol', and the runner build is the one that finds out.")
        return 1

    print(f"check-dangling-members: ok ({len(words)} class(es) of ours, every member named is in its file)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
