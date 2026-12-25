#!/usr/bin/env python3
"""Refuse a Java file that names a type it never imported.

A build failed on `Toast.makeText(...)` in MainActivity.java: the import was missing, javac said
`cannot find symbol: variable Toast`, and the runner paid for a full build to find out.
check-java-compile.sh cannot see it - the stubs in java-stubs/ cover the thirteen files that
compile cleanly against them, and MainActivity needs far more of Android than that.

So this reads the app's own Java the way javac does, for one rule only: an identifier that starts
with a capital and is used as a type (`Toast.makeText`, `Toast.LENGTH_SHORT`) must be reachable -
imported, declared in the same file, in the same package, in java.lang, or a generated class.

Nothing here is a type checker. It answers one question, and it answers it the same way the compiler
does: is this name in scope at all.
"""
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
JAVA = os.path.join(HERE, "java")

# java.lang, imported by every file without a line saying so
JAVA_LANG = {
    "AbstractMethodError", "Appendable", "ArithmeticException", "ArrayIndexOutOfBoundsException",
    "ArrayStoreException", "AssertionError", "AutoCloseable", "Boolean", "BootstrapMethodError",
    "Byte", "Character", "CharSequence", "Class", "ClassCastException", "ClassLoader",
    "ClassNotFoundException", "ClassValue", "CloneNotSupportedException", "Cloneable", "Comparable",
    "Compiler", "Deprecated", "Double", "Enum", "EnumConstantNotPresentException", "Error",
    "Exception", "ExceptionInInitializerError", "Float", "FunctionalInterface", "IllegalAccessError",
    "IllegalAccessException", "IllegalArgumentException", "IllegalMonitorStateException",
    "IllegalStateException", "IllegalThreadStateException", "IncompatibleClassChangeError",
    "IndexOutOfBoundsException", "InheritableThreadLocal", "InstantiationError",
    "InstantiationException", "Integer", "InternalError", "InterruptedException", "Iterable",
    "LinkageError", "Long", "Math", "NegativeArraySizeException", "NoClassDefFoundError",
    "NoSuchFieldError", "NoSuchFieldException", "NoSuchMethodError", "NoSuchMethodException",
    "NullPointerException", "Number", "NumberFormatException", "Object", "OutOfMemoryError",
    "Override", "Package", "Process", "ProcessBuilder", "Readable", "Record", "ReflectiveOperationException",
    "Runnable", "Runtime", "RuntimeException", "SafeVarargs", "SecurityException", "SecurityManager",
    "Short", "StackOverflowError", "StackTraceElement", "StrictMath", "String", "StringBuffer",
    "StringBuilder", "StringIndexOutOfBoundsException", "SuppressWarnings", "System", "Thread",
    "ThreadDeath", "ThreadGroup", "ThreadLocal", "Throwable", "TypeNotPresentException",
    "UnsupportedClassVersionError", "UnsupportedOperationException", "VerifyError", "VirtualMachineError",
    "Void",
}

# written by the build, not by a file in this tree
GENERATED = {"R", "BuildConfig"}

ALLOW = os.path.join(HERE, "unimported-types-allow.txt")


def allowed():
    """name -> reason, for the few names that are in scope without an import"""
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


IMPORT = re.compile(r"^\s*import\s+(?:static\s+)?([\w.]+)\s*;", re.M)
PACKAGE = re.compile(r"^\s*package\s+([\w.]+)\s*;?", re.M)
TYPE_DECL = re.compile(r"\b(?:class|interface|enum|record|@interface)\s+([A-Z]\w*)")
# a capitalised name used as a type: `Name.member`, `Name.CONSTANT`, `Name[]`, `new Name(`
USE = re.compile(r"(?<![\w.$])([A-Z]\w*)\s*\.\s*[A-Za-z_$]")


def files(ext=".java"):
    out = []
    for root, dirs, names in os.walk(JAVA):
        dirs[:] = [d for d in dirs if d != "build"]
        for n in names:
            if n.endswith(ext):
                out.append(os.path.join(root, n))
    return sorted(out)


KT_DECL = re.compile(r"^(?:@\w+\s*)?(?:(?:public|internal|private|abstract|open|final|data|sealed|annotation|value|inline|enum)\s+)*(?:class|object|interface)\s+([A-Z]\w*)", re.M)


def package_types():
    """package name -> every top-level type declared in it, Java and Kotlin alike."""
    table = {}
    for path in files():
        text = open(path, encoding="utf-8", errors="ignore").read()
        m = PACKAGE.search(text)
        if not m:
            continue
        table.setdefault(m.group(1), set()).add(os.path.basename(path)[:-5])
    for path in files(".kt"):
        text = open(path, encoding="utf-8", errors="ignore").read()
        m = PACKAGE.search(text)
        if not m:
            continue
        for name in KT_DECL.findall(text):
            table.setdefault(m.group(1), set()).add(name)
    return table


def strip_noise(text):
    """comments and literals removed, one character at a time.

    A regex cannot do this: an apostrophe inside a comment paired with one a hundred lines later
    and deleted everything between them, which is how the first version of this check passed a file
    that would not compile. A scanner cannot run away.
    """
    out = []
    i = 0
    n = len(text)
    state = None          # None | "line" | "block" | "str" | "chr"
    while i < n:
        c = text[i]
        nxt = text[i + 1] if i + 1 < n else ""
        if state is None:
            if c == "/" and nxt == "/":
                state = "line"
                i += 2
                continue
            if c == "/" and nxt == "*":
                state = "block"
                i += 2
                continue
            if c == '"':
                state = "str"
                out.append(" ")
                i += 1
                continue
            if c == "'":
                state = "chr"
                out.append(" ")
                i += 1
                continue
            out.append(c)
            i += 1
            continue
        if state == "line":
            if c == "\n":
                state = None
                out.append("\n")
            i += 1
            continue
        if state == "block":
            if c == "*" and nxt == "/":
                state = None
                i += 2
                continue
            if c == "\n":
                out.append("\n")
            i += 1
            continue
        # inside a string or a character literal
        if c == "\\":
            i += 2
            continue
        if (state == "str" and c == '"') or (state == "chr" and c == "'"):
            state = None
        i += 1
    return "".join(out)


def main():
    pkgs = package_types()
    allow = allowed()
    bad = 0
    for path in files():
        raw = open(path, encoding="utf-8", errors="ignore").read()
        text = strip_noise(raw)
        pkg = PACKAGE.search(raw)
        pkg = pkg.group(1) if pkg else ""
        imported = set()
        for name in IMPORT.findall(raw):
            imported.add(name.split(".")[-1])
        declared = set(TYPE_DECL.findall(text))
        same_pkg = pkgs.get(pkg, set())
        known = imported | declared | same_pkg | JAVA_LANG | GENERATED

        for m in USE.finditer(text):
            name = m.group(1)
            # an ALL-CAPS name is a constant, not a type: MODE_SETUP.ordinal() needs no import
            if name.isupper():
                continue
            if name in known or name in allow:
                continue
            line = text[:m.start()].count("\n") + 1
            print(f"{os.path.relpath(path, HERE)}:{line}: {name} is used as a type and never imported")
            bad += 1

    if bad:
        print(f"\nREFUSING: {bad} name(s) a Java file uses as a type without importing it. javac "
              f"says 'cannot find symbol', and the runner build is the one that finds out.")
        return 1

    print(f"check-unimported-types: ok ({len(files())} file(s), every capitalised name in scope)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
