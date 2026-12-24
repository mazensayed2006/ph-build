#!/usr/bin/env python3
"""A ported singleton that has to be initialized, and nobody initializes it.

The whole Signal layer is a set of `object`s whose dependencies arrive through an `init(...)`-shaped
call: `SignalStore.init`, `RemoteConfig.initDependencies`, `PartAuthorityUris.init`. In their app one
`ApplicationContext.onCreate` makes every one of those calls. This app does not use that class - it
has `PhoneHealthApp` - so a call that is missing there is missing everywhere, and the failure shows up
much later as a crash with no visible relation to its cause:

  registration: UninitializedPropertyAccessException: lateinit property dependencies has not been initialized

That was `RemoteConfig`: `AccountManagerFactory` reads `RemoteConfig.okHttpAutomaticRetry()` and
`RemoteConfig.groupLimits()` on the way into registration, and `RemoteConfig.initDependencies(...)`
was only ever called from `ApplicationContext.java`, which this app never runs.

What this refuses: an `object` that declares a `lateinit var`, has a function that assigns that field
(its initializer), and whose initializer is never called from the code this app actually runs
(`java/com/devicehealth/app/`, or `dependencies-port/`, whose `AppDependencies.init` our app calls).

What it does not do: it cannot see the order of two initializers, only that each one is called. Order
is a review question; this is the "never called at all" question.

A field assigned at first use rather than by an initializer (a cache) is not this guard's business and
is skipped. An entry that is genuinely initialized somewhere else goes in
check-singleton-init-allow.txt with the reason, one `Object.field  file:line  why` line each.
"""
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = HERE
START_DIRS = [
    os.path.join(ROOT, "java", "com", "devicehealth", "app"),
    os.path.join(ROOT, "dependencies-port"),
]
ALLOW = os.path.join(HERE, "check-singleton-init-allow.txt")

OBJ_RE = re.compile(r"(?m)^[ \t]*(?:public |internal )?object\s+([A-Za-z_][A-Za-z0-9_]*)")
FIELD_RE = re.compile(r"(?m)^[ \t]*(?:private |internal |public )?lateinit\s+var\s+([A-Za-z_][A-Za-z0-9_]*)")
FUN_RE = re.compile(
    r"(?m)^[ \t]*(?:@[A-Za-z_][A-Za-z0-9_]*(?:\([^)\n]*\))?[ \t]*\n[ \t]*)*"
    r"(?:public |private |internal |protected )?(?:suspend )?fun\s+(?:<[^>]*>\s*)?([A-Za-z_][A-Za-z0-9_]*)\s*\("
)


def compiled_dirs():
    """The source dirs the build actually compiles, read from android/app/build.gradle.

    Only these matter: the port keeps unused copies of some classes in source sets that are not on
    the compile path (`staged/`, for one), and a guard that reports those is noise.
    """
    gradle = os.path.join(ROOT, "app", "build.gradle")
    dirs = []
    try:
        with open(gradle, encoding="utf-8", errors="replace") as fh:
            text = fh.read()
        m = re.search(r"java\.srcDirs\s*=\s*\[([^\]]*)\]", text)
        if m:
            for item in re.findall(r"'([^']+)'", m.group(1)):
                p = os.path.normpath(os.path.join(ROOT, "app", item))
                if os.path.isdir(p):
                    dirs.append(p)
    except OSError:
        pass
    return dirs or [ROOT]


def kt_files(roots):
    for root in roots:
        for base, dirs, files in os.walk(root):
            dirs[:] = [d for d in dirs if d not in ("build", ".git", "test", "androidTest")]
            for name in files:
                if name.endswith(".kt"):
                    yield os.path.join(base, name)


def block(text, open_index):
    """The text between the brace at open_index and its matching close brace."""
    depth = 0
    i = open_index
    while i < len(text):
        c = text[i]
        if c == "{":
            depth += 1
        elif c == "}":
            depth -= 1
            if depth == 0:
                return text[open_index + 1:i]
        i += 1
    return text[open_index + 1:]


def line_of(text, index):
    return text.count("\n", 0, index) + 1


def assigns(body, field):
    return re.search(r"(?<![=!<>])\b" + re.escape(field) + r"\s*=(?!=)", body) is not None


def objects_in(text):
    """[(name, body, line)] for each object whose body this can find."""
    out = []
    for m in OBJ_RE.finditer(text):
        brace = text.find("{", m.end())
        if brace == -1:
            continue
        out.append((m.group(1), block(text, brace), line_of(text, m.start())))
    return out


def top_level_fields(body):
    """The lateinit fields declared directly in the object, not in a function inside it."""
    fields = []
    depth = 0
    for line in body.split("\n"):
        if depth == 0:
            fm = FIELD_RE.match(line)
            if fm:
                fields.append(fm.group(1))
        depth += line.count("{") - line.count("}")
    return fields


def initializers(body, fields):
    """{field: [function names that assign it, directly or by calling the one that does]}."""
    result = {f: [] for f in fields}
    functions = []
    for fm in FUN_RE.finditer(body):
        brace = body.find("{", fm.end())
        if brace == -1:
            continue
        functions.append((fm.group(1), block(body, brace)))
    for f in fields:
        direct = [name for name, fbody in functions if assigns(fbody, f)]
        # `install(app)` that only calls `init(app, provider)` still counts as the way in
        indirect = [name for name, fbody in functions
                    if any(re.search(r"\b" + re.escape(d) + r"\s*\(", fbody) for d in direct)]
        result[f] = direct + indirect
    return result


def startup_source():
    chunks = []
    for d in START_DIRS:
        for base, _, files in os.walk(d):
            for name in files:
                if name.endswith((".kt", ".java")):
                    with open(os.path.join(base, name), encoding="utf-8", errors="replace") as fh:
                        chunks.append(fh.read())
    return "\n".join(chunks)


def load_allow():
    allowed = {}
    if not os.path.exists(ALLOW):
        return allowed
    with open(ALLOW, encoding="utf-8") as fh:
        for line in fh:
            line = line.strip()
            if not line or line.startswith("#"):
                continue
            parts = line.split(None, 2)
            if len(parts) >= 2:
                allowed[parts[0]] = parts[2] if len(parts) > 2 else ""
    return allowed


def main():
    startup = startup_source()
    allowed = load_allow()
    problems = []
    checked = 0
    for path in sorted(set(kt_files(compiled_dirs()))):
        with open(path, encoding="utf-8", errors="replace") as fh:
            text = fh.read()
        if "lateinit" not in text or "object" not in text:
            continue
        for obj, body, line in objects_in(text):
            fields = top_level_fields(body)
            if not fields:
                continue
            inits = initializers(body, fields)
            for field in fields:
                names = inits[field]
                if not names:
                    continue  # assigned at use time (a cache), not through an initializer call
                checked += 1
                if any(re.search(r"\b" + re.escape(obj) + r"\s*\.\s*" + re.escape(fn) + r"\s*\(", startup)
                       for fn in names):
                    continue
                if obj + "." + field in allowed:
                    continue
                problems.append((obj, field, names, path, line))
    if problems:
        print("check-singleton-init: %d ported singleton(s) nothing in this app initializes" % len(problems))
        for obj, field, names, path, line in problems:
            print("  %s.%s  needs %s.%s(...)  (%s:%d)"
                  % (obj, field, obj, names[0], os.path.relpath(path, ROOT), line))
        print("  Add the call to PhoneHealthApp.onCreate (or StoreInit), or list the entry in")
        print("  android/check-singleton-init-allow.txt with the reason it is initialized elsewhere.")
        return 1
    print("check-singleton-init: ok (%d initialized singleton field(s), every initializer called)" % checked)
    return 0


if __name__ == "__main__":
    sys.exit(main())
