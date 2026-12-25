#!/usr/bin/env python3
"""Registration must not demand a verification session this server never issues.

The app's own entry point finishes setup with no SMS step at all:

    BridgeOnboarding.kt:82   RegistrationRepository.registerAccount(context, null, registrationData)

so the registration request carries neither a `sessionId` nor a `recoveryPassword`. The ported
Signal client refused exactly that, before any bytes left the phone:

    PushServiceSocket.submitRegistrationRequest
      if (sessionId == null && recoveryPassword == null) {
        throw new IllegalArgumentException("Neither Session ID nor Recovery Password provided.");
      }

and the chat showed it as

    The chat is not ready yet (registration: UnknownError)

for every attempt. The bridge's POST /v1/registration never asked for a session id: it takes the
account from the Basic credential, and its own comment says the client's sessionId is accepted and
not checked. So the fix is on the client side, and this refuses the old guard coming back.

It also refuses a body that would carry the two fields as explicit nulls: `@JsonInclude(NON_NULL)`
on RegistrationSessionRequestBody is what makes "absent" mean absent on the wire.

A build that does add a verification step has to change the entry point too; this check would then
fail on purpose, so the two are looked at together.
"""
import re
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
SOCKET = HERE / 'signal-service-port' / 'org' / 'whispersystems' / 'signalservice' / 'internal' / 'push' / 'PushServiceSocket.java'
BODY = HERE / 'signal-service-port' / 'org' / 'whispersystems' / 'signalservice' / 'internal' / 'push' / 'RegistrationSessionRequestBody.kt'

NEITHER = re.compile(r'Neither Session ID nor Recovery Password provided')


def read(path):
    try:
        return path.read_text(encoding='utf-8')
    except OSError as e:
        print('check-registration-nosms: CANNOT CHECK - %s: %s' % (path, e))
        sys.exit(2)


def method_body(text, signature):
    at = text.find(signature)
    if at < 0:
        return None
    depth = 0
    started = False
    for i in range(at, len(text)):
        c = text[i]
        if c == '{':
            depth += 1
            started = True
        elif c == '}':
            depth -= 1
            if started and depth == 0:
                return text[at:i + 1]
    return text[at:]


def main():
    socket = read(SOCKET)
    body = method_body(socket, 'VerifyAccountResponse submitRegistrationRequest(')
    if body is None:
        print('check-registration-nosms: FAIL - submitRegistrationRequest is gone from PushServiceSocket.java')
        print('  the app registers through it; find where the request is built now and re-read this check.')
        return 1

    problems = []

    if NEITHER.search(body):
        line = socket[:socket.find(NEITHER.search(body).group(0))].count('\n') + 1
        problems.append('PushServiceSocket.java:%d refuses a registration with no session id and no recovery password.\n'
                        '    The app registers exactly that way (BridgeOnboarding.kt:82 passes a null session), and the\n'
                        '    bridge does not ask for one. This throws before the request is sent.' % line)

    if 'JsonInclude.Include.NON_NULL' not in read(BODY):
        problems.append('%s lost @JsonInclude(JsonInclude.Include.NON_NULL): the body would carry\n'
                        '    "sessionId": null and "recoveryPassword": null instead of leaving them out.' % BODY.name)

    if problems:
        for p in problems:
            print('check-registration-nosms: FAIL - ' + p)
        return 1

    print('check-registration-nosms: ok - registration without a session id reaches the bridge')
    return 0


if __name__ == '__main__':
    sys.exit(main())
