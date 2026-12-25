#!/usr/bin/env python3
"""A build with no zk group parameters must never parse them on the way to a chat.

This build carries none of Signal's zk constants: every URL points at the bridge, and groups and
Signal profiles do not exist here. `BuildConfig.ZKGROUP_SERVER_PUBLIC_PARAMS` is "", and that is
deliberate.

What was not deliberate: `SignalServiceAccountManager.createWithStaticCredentials` parsed those
bytes while it was being constructed, which happens inside
`AccountManagerFactory.createUnauthenticated` - the first thing registration does. Empty bytes are
not a valid `ServerPublicParams`, the native side throws `InvalidInputException`, libsignal's
`FilterExceptions` wraps it, and the chat reported

    The chat is not ready yet (registration: AssertionError: Unexpected checked exception class
    org.signal.libsignal.zkgroup.InvalidInputException)

for every attempt, forever, with no way forward. This refuses the unguarded form coming back.

It says nothing about a build that does carry the parameters: with them present the parse is fine
and the guard passes whatever the code looks like.
"""
import re
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
BUILD_CONFIG = HERE / 'glue' / 'org' / 'thoughtcrime' / 'securesms' / 'BuildConfig.kt'
ACCOUNT = HERE / 'signal-service-port' / 'org' / 'whispersystems' / 'signalservice' / 'api' / 'SignalServiceAccountManager.java'

CONST = re.compile(r'const\s+val\s+ZKGROUP_SERVER_PUBLIC_PARAMS\s*=\s*"([^"]*)"')


def read(path):
    try:
        return path.read_text(encoding='utf-8')
    except OSError as e:
        print('check-zkgroup-params: CANNOT CHECK - %s: %s' % (path, e))
        sys.exit(2)


def main():
    config = read(BUILD_CONFIG)
    m = CONST.search(config)
    if not m:
        print('check-zkgroup-params: CANNOT CHECK - ZKGROUP_SERVER_PUBLIC_PARAMS is not in %s' % BUILD_CONFIG)
        return 2

    params = m.group(1).strip()
    account = read(ACCOUNT)

    if params:
        print('check-zkgroup-params: ok (this build carries the zk group parameters)')
        return 0

    problems = []

    # the constructor must ask before it parses
    if 'hasZkGroupParams(' not in account:
        problems.append('%s: the constructor does not ask hasZkGroupParams() before building groups' % ACCOUNT.name)

    # and the old unconditional line must not be back
    unguarded = re.compile(r'=\s*new\s+GroupsV2Operations\s*\(\s*ClientZkOperations\.create\s*\(')
    for i, line in enumerate(account.splitlines(), 1):
        if unguarded.search(line) and 'hasZkGroupParams' not in line and '?' not in line:
            problems.append('%s:%d parses the zk parameters with no check: %s' % (ACCOUNT.name, i, line.strip()))

    # asking for groups in a build without them must say so, not hand back an object that cannot work
    if 'this build has no zk group parameters' not in account:
        problems.append('%s: getGroupsV2Api() does not say why groups are unavailable' % ACCOUNT.name)

    if problems:
        print('check-zkgroup-params: REFUSED - this build has no zk group parameters, and:')
        for p in problems:
            print('  ' + p)
        return 1

    # the second half of the same family: nothing may parse the parameters while the dependency
    # graph is being built. ClientZkOperations.create used to parse, and registration died inside
    # provideClientZkOperations with "Unexpected checked exception class InvalidInputException".
    zk = HERE / 'signal-service-port' / 'org' / 'whispersystems' / 'signalservice' / 'api' / 'groupsv2' / 'ClientZkOperations.java'
    groups = HERE / 'signal-service-port' / 'org' / 'whispersystems' / 'signalservice' / 'api' / 'groupsv2' / 'GroupsV2Operations.java'
    zk_text = read(zk)
    at = zk_text.find('public static ClientZkOperations create(')
    create = zk_text[at:zk_text.find('}', zk_text.find('{', at)) + 1] if at >= 0 else ''
    if 'new ServerPublicParams' in create:
        print('check-zkgroup-params: FAIL - ClientZkOperations.create parses the parameters again; the')
        print('  dependency graph calls it while the network starts, and an empty blob throws.')
        return 1
    groups_text = read(groups)
    ctor_at = groups_text.find('public GroupsV2Operations(')
    ctor = groups_text[ctor_at:groups_text.find('\n  }', ctor_at)] if ctor_at >= 0 else ''
    if 'getServerPublicParams()' in ctor or 'getProfileOperations()' in ctor or 'getAuthOperations()' in ctor:
        print('check-zkgroup-params: FAIL - GroupsV2Operations resolves the zk objects in its constructor.')
        return 1

    print('check-zkgroup-params: ok (no zk parameters in this build, and nothing parses them on the way to a chat)')
    return 0


if __name__ == '__main__':
    sys.exit(main())
