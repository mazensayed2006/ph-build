#!/usr/bin/env python3
"""A JSON null must not become the four letters "null".

org.json turns JSONObject.NULL into a String whose text is "null", so `optString("e164", "")` on
`{"e164": null}` answers "null" - not "". The worker answers `number: null` for an account that has
no number (his decision, 225083161), the glue read it as "null", it became the Basic username of the
registration, and the bridge answered

    400 {"error":"number required as basic-auth username"}

which the ported client reports as `InvalidRegistrationSessionIdException` - a name that sends you
looking for a session id that was never the problem. The session id, the TLS chain and the worker
were all fine; the username was the string "null".

Every read of a field the worker can answer as null has to go through isNull first. This refuses the
unguarded form coming back.
"""
import re
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
GLUE = HERE / 'glue' / 'org' / 'thoughtcrime' / 'securesms' / 'bridge'

# the fields the worker is documented to answer as null, and what that means at the call site
NULLABLE = {
    'e164': 'an account or peer with no number',
    'number': 'an account with no number (225083161)',
    'password': 'a response that carries no password',
}

OPT = re.compile(r'\.optString\(\s*"([a-zA-Z0-9_]+)"')


def main():
    problems = []
    files = sorted(p for p in GLUE.glob('*.kt'))
    if not files:
        print('check-json-nulls: CANNOT CHECK - no Kotlin files under %s' % GLUE)
        return 2

    for path in files:
        for number, line in enumerate(path.read_text(encoding='utf-8').splitlines(), 1):
            for key in OPT.findall(line):
                if key not in NULLABLE:
                    continue
                if '.isNull("%s")' % key in line or "isNull(\"%s\")" % key in line:
                    continue
                problems.append('%s:%d reads "%s" with optString and no isNull guard. A JSON null there\n'
                                '    answers the string "null" - %s - and that string has already been\n'
                                '    sent as a Basic username once.' % (path.name, number, key, NULLABLE[key]))

    if problems:
        for p in problems:
            print('check-json-nulls: FAIL - ' + p)
        return 1

    print('check-json-nulls: ok - every nullable field is read as a null')
    return 0


if __name__ == '__main__':
    sys.exit(main())
