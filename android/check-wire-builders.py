#!/usr/bin/env python3
"""Refuse a call to a proto builder method that the generated code does not have.

Wire generates the Kotlin API for every message in `protowire/app/Database.proto`, and it escapes
names that are Kotlin keywords: the field `file` becomes `file_`. A call written from the .proto
instead of from the generated class (`Wallpaper.Builder().file(...)`) is a compile error that only
the build finds, seven minutes at the end of the queue. This finds it here instead.

How it reads a file: the generated sources are parsed into classes by indentation
(`Wallpaper` -> `Wallpaper.Builder`, `Wallpaper.File.Builder`), each with its own method names. In
the files we write, a statement is read whole - a chain broken over several lines is one statement -
and every `.name(...)` call is attributed to the builder it is really called on: the one whose chain
it sits in (`Wallpaper.Builder().singleColor(...)`, and after a nested call has closed,
`.dimLevelInDarkTheme(...)` is still the outer builder's) or the one bound to a name
(`val b = Wallpaper.Builder()` then `b.colors(...)`). The name must be in that class.

A name is only checked when the file imports it from `...databaseprotos`, so `okhttp3.Request` or
our own `Recipient` are never compared against a proto that happens to share the name.

What it does not check: a builder passed as an argument or held in a field. Those are rare here, and
the guard says nothing about them rather than guessing.

The generated sources come from a build; with no `app/build/generated/source/wire` this skips and
says so, like the other guards that need build output.
"""
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
WIRE = os.path.join(HERE, 'app', 'build', 'generated', 'source', 'wire')
OURS = [
    os.path.join(HERE, 'java', 'com', 'devicehealth', 'app'),
    os.path.join(HERE, 'glue', 'org', 'thoughtcrime', 'securesms', 'bridge'),
]

CLASS = re.compile(r'^(\s*)public class (\w+)\b')
FUN = re.compile(r'^(\s*)public fun (\w+)\s*\(')
IMPORT = re.compile(r'^\s*import\s+([\w.]+)(?:\.\*)?\s*$')
BUILDER = re.compile(r'\b(\w+(?:\.\w+)*)\.Builder\(\)')
BIND = re.compile(r'\b(?:val|Builder)\s+(\w+)\s*=\s*(?:new\s+)?(\w+)\.Builder\(\)')
CALL = re.compile(r'\.(\w+)\s*\(')


def generated():
    """{'Wallpaper.Builder': {'singleColor', ...}, ...} from the Wire output."""
    classes = {}
    if not os.path.isdir(WIRE):
        return classes
    for root, _, files in os.walk(WIRE):
        for name in sorted(files):
            if not name.endswith('.kt'):
                continue
            stack = []
            for line in open(os.path.join(root, name), encoding='utf-8', errors='replace'):
                found = CLASS.match(line)
                if found:
                    indent = len(found.group(1))
                    while stack and stack[-1][0] >= indent:
                        stack.pop()
                    stack.append((indent, found.group(2)))
                    path = '.'.join(part for _, part in stack)
                    classes.setdefault(path, set()).update({'build', 'copy', 'equals', 'hashCode', 'toString'})
                    continue
                method = FUN.match(line)
                if method and stack:
                    classes.setdefault('.'.join(part for _, part in stack), set()).add(method.group(2))
    return classes


def imports(path):
    """The proto names this file imports, and the names it imports from anywhere else."""
    proto, other = set(), set()
    for line in open(path, encoding='utf-8', errors='replace'):
        found = IMPORT.match(line)
        if not found:
            continue
        full = found.group(1)
        simple = full.rsplit('.', 1)[-1]
        if '.databaseprotos.' in full:
            proto.add(simple)
        else:
            other.add(simple)
    return proto, other


def statements(lines):
    """(first line number, text): a chain broken over several lines is one statement."""
    buffer, start, depth = [], 0, 0
    for number, line in enumerate(lines, 1):
        if not buffer:
            start = number
        buffer.append(line)
        depth += line.count('(') - line.count(')')
        joined = ' '.join(part.strip() for part in buffer)
        following = ''
        for later in lines[number:]:
            if later.strip():
                following = later.strip()
                break
        if depth > 0 or joined.rstrip().endswith(('.', '(', ',', '=', '&&', '||')) or following.startswith('.'):
            continue
        yield start, joined
        buffer, depth = [], 0
    if buffer:
        yield start, ' '.join(part.strip() for part in buffer)


def check(path, api):
    """Every builder call in this file, attributed to the builder it is really called on."""
    proto, other = imports(path)
    if not proto:
        return []
    problems = []
    bound = {}
    lines = open(path, encoding='utf-8', errors='replace').read().splitlines()

    for start_line, statement in statements(lines):
        for variable, root in BIND.findall(statement):
            if root in proto and root not in other:
                bound[variable] = root + '.Builder'

        builders = [(m.start(), m.end(), m.group(1) + '.Builder') for m in BUILDER.finditer(statement)
                    if m.group(1).split('.')[0] in proto and m.group(1).split('.')[0] not in other]

        markers = []
        depth = 0
        position = 0
        while position < len(statement):
            opening = next((b for b in builders if b[0] == position), None)
            if opening is not None:
                markers.append((depth, opening[2]))
                position = opening[1]
                continue

            char = statement[position]
            if char == '(':
                depth += 1
            elif char == ')':
                depth -= 1
                while markers and markers[-1][0] > depth:
                    markers.pop()
            elif char == '.':
                call = CALL.match(statement[position:])
                if call:
                    method = call.group(1)
                    receiver = None
                    head = re.search(r'(\w+)\s*$', statement[:position])
                    if head and head.group(1) in bound:
                        receiver = bound[head.group(1)]
                    if receiver is None and markers and markers[-1][0] == depth:
                        receiver = markers[-1][1]
                    if receiver in api and method != 'Builder' and method not in api[receiver]:
                        problems.append('%s:%d  %s.%s(...) is not in the generated %s'
                                        % (os.path.relpath(path, HERE), start_line, receiver, method, receiver))
            position += 1
    return problems


def main():
    api = generated()
    if not api:
        print('check-wire-builders: no generated wire sources (app/build/generated/source/wire); '
              'nothing to check against - run a build first')
        return 0
    problems = []
    for base in OURS:
        for root, _, files in os.walk(base):
            for name in sorted(files):
                if name.endswith('.kt') or name.endswith('.java'):
                    problems.extend(check(os.path.join(root, name), api))
    if problems:
        print('check-wire-builders: %d call(s) the generated code does not have' % len(problems))
        for line in problems[:40]:
            print('  ' + line)
        print('read the method name from app/build/generated/source/wire, not from the .proto')
        return 1
    print('check-wire-builders: ok (%d generated class(es), every builder call resolves)' % len(api))
    return 0


if __name__ == '__main__':
    sys.exit(main())
