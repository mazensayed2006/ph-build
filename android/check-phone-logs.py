#!/usr/bin/env python3
"""No phone number may reach a log, a crash report, or an exception message.

A number belongs in the store and on the screen, never in logcat, never in a stack trace, never
in an exception's message. Logcat is readable by anything holding READ_LOGS or a debug bridge, a
crash report leaves the device, and an exception message rides along with both. So a log line, a
`println`, or an exception constructor may not print a phone value.

A phone value is an expression that *is* the number: `e164`, `phoneNumber`, `msisdn`,
`localNumber`, `selfNumber`, `rawNumber`, `formattedNumber`, or an address object printed whole.
A test *about* the number is fine and stays useful: `${e164 != null}`, `${e164s.size}`,
`${number.isNotEmpty()}`, `phone.getType()`. Those are recognised and allowed.

Also checks the Worker: a `console.*` call may not print a number either.

Exit 1 and print every offending line; exit 0 when clean.
"""

import os
import re
import sys

ROOT = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.dirname(ROOT)

SKIP_DIRS = {"build", "parked", "staged", "__pycache__", ".git", "node_modules", "assets"}

# A call that ends up in logcat, a crash report, or a stack trace a person reads.
CALL = re.compile(
    r"(?:\bLog\.[diwevwt]\s*\(|\bprintln\s*\(|\bprintStackTrace\s*\(|\bSystem\.(?:out|err)\.print)",
)

# An exception whose message will be logged, printed, or shipped in a crash report.
THROW = re.compile(r"\bthrow\s+(?:new\s+)?[A-Z][A-Za-z0-9_]*(?:Exception|Error)\s*\(")

# Interpolation bodies: Kotlin `${...}` and `$name`; Java string concatenation.
KT_INTERP = re.compile(r"\$\{([^{}]*)\}|\$([A-Za-z_][A-Za-z0-9_]*)")
JAVA_CONCAT = re.compile(r"\+\s*([A-Za-z_][A-Za-z0-9_.]*(?:\([^()]*\))?)")

# An expression that is the number itself.
PHONE_VALUE = re.compile(
    r"\b(?:e164|E164|phoneNumber|phone_number|phone|msisdn|localNumber|selfNumber|rawNumber|"
    r"formattedNumber|recipientNumber|theirNumber|myNumber|numberToShow|address|Address|"
    r"recipientAddress|theirAddress|peerAddress)\b"
)

# A test about the number, not the number: safe to print.
BOOLEAN_TEST = re.compile(
    r"!=|==|\bnull\b|\.size\b|\.count\b|\.isEmpty\b|\.isNotEmpty\b|\.isBlank\b|\.isNotBlank\b|"
    r"\?:|\btrue\b|\bfalse\b|\.length\b"
)

# A method that reports something about the number without revealing it.
SAFE_METHOD = re.compile(
    r"\s*\.\s*(?:getType|hashCode|equals|size|length|is[A-Z]|toShortString|type|getHostAddress)\s*\("
)


def strip_comments(text):
    """Drop // and /* */ comments, keep string literals: Kotlin interpolation lives inside them."""
    out = []
    i = 0
    n = len(text)
    in_str = None
    while i < n:
        c = text[i]
        if in_str:
            out.append(c)
            if c == "\\" and i + 1 < n:
                out.append(text[i + 1])
                i += 2
                continue
            if c == in_str:
                in_str = None
            i += 1
            continue
        if c in "\"'":
            in_str = c
            out.append(c)
            i += 1
            continue
        if c == "/" and i + 1 < n and text[i + 1] == "/":
            break
        if c == "/" and i + 1 < n and text[i + 1] == "*":
            end = text.find("*/", i + 2)
            i = n if end < 0 else end + 2
            continue
        out.append(c)
        i += 1
    return "".join(out)


def is_phone_value(expr):
    """True when `expr` prints a number rather than something about one."""
    if BOOLEAN_TEST.search(expr):
        return False
    for m in PHONE_VALUE.finditer(expr):
        if SAFE_METHOD.match(expr, m.end()):
            continue
        return True
    return False


def offending_interpolations(code, ext):
    found = []
    if ext == ".kt":
        for m in KT_INTERP.finditer(code):
            body = (m.group(1) or m.group(2) or "").strip()
            if body and is_phone_value(body):
                found.append(body)
    else:
        for m in JAVA_CONCAT.finditer(code):
            body = m.group(1).strip()
            if body and is_phone_value(body):
                found.append(body)
    return found


def scan_file(path):
    ext = os.path.splitext(path)[1]
    if ext not in (".kt", ".java"):
        return []
    try:
        with open(path, encoding="utf-8", errors="replace") as fh:
            lines = fh.read().splitlines()
    except OSError:
        return []

    hits = []
    for idx, raw in enumerate(lines):
        if not (CALL.search(raw) or THROW.search(raw)):
            continue
        # A call can wrap: join the next lines while brackets stay open.
        statement = raw
        depth = raw.count("(") - raw.count(")")
        j = idx + 1
        while depth > 0 and j < len(lines) and j - idx < 12:
            statement += " " + lines[j].strip()
            depth += lines[j].count("(") - lines[j].count(")")
            j += 1
        code = strip_comments(statement)
        exprs = offending_interpolations(code, ext)
        if exprs:
            hits.append((idx + 1, raw.strip(), exprs))
    return hits


def main():
    problems = []
    for base, dirs, files in os.walk(ROOT):
        dirs[:] = [d for d in dirs if d not in SKIP_DIRS]
        for name in files:
            path = os.path.join(base, name)
            for line_no, text, exprs in scan_file(path):
                rel = os.path.relpath(path, os.path.dirname(ROOT))
                problems.append((rel, line_no, text, exprs))

    # The Worker makes the same promise on the other side of the wire.
    worker = os.path.join(REPO, "src")
    if os.path.isdir(worker):
        for name in sorted(os.listdir(worker)):
            if not name.endswith(".js"):
                continue
            with open(os.path.join(worker, name), encoding="utf-8", errors="replace") as fh:
                for idx, raw in enumerate(fh, 1):
                    if not re.search(r"console\.(?:log|warn|error|info|debug|trace)\s*\(", raw):
                        continue
                    for m in re.finditer(r"\$\{([^{}]*)\}", strip_comments(raw)):
                        body = m.group(1).strip()
                        if body and is_phone_value(body):
                            problems.append((f"src/{name}", idx, raw.strip(), [body]))

    if problems:
        print(f"{len(problems)} log or exception line(s) can print a phone number:")
        for rel, line_no, text, exprs in problems:
            print(f"  {rel}:{line_no}: {text}")
            print(f"      carries: {', '.join(exprs)}")
        print("\nDrop the number from the message. The id, the thread and the status stay.")
        return 1
    print("no phone number in any log, crash report or exception message")
    return 0


if __name__ == "__main__":
    sys.exit(main())
