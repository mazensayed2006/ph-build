#!/usr/bin/env python3
"""Nothing that talks to the bridge may be told to trust Signal's own certificate store.

The app's first request to its own server died at the handshake:

    registration: UnknownError - PushNetworkException: javax.net.ssl.SSLHandshakeException:
    java.security.cert.CertPathValidatorException: Trust anchor for certification path not found.

The cause was not the domain. Every Signal URL in this build is the bridge
(BuildConfig.SIGNAL_URL = BRIDGE_URL), and the client was handed
`SignalServiceTrustStore`, which loads `res/raw/whisper.store`: a 1601-byte keystore
holding exactly one anchor, "signal-messenger-ca", subject "Signal Messenger, LLC".
Our host chains to Let's Encrypt, so no anchor in that file can match it.

The bridge's URLs therefore pass a null trust store, which
BlacklistingTrustManager.createFor turns into the platform's own anchors, and the
Signal REST client does the same. This refuses either one being wired back to the
Signal store, which would put every bridge request back at that handshake failure.
"""
import re
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
NETWORK_ACCESS = HERE / 'bubble-port' / 'org' / 'thoughtcrime' / 'securesms' / 'push' / 'SignalServiceNetworkAccess.kt'
BLACKLIST = HERE / 'signal-service-port' / 'org' / 'whispersystems' / 'signalservice' / 'internal' / 'util' / 'BlacklistingTrustManager.java'
URL_EXT = HERE / 'signal-service-port' / 'org' / 'whispersystems' / 'signalservice' / 'api' / 'SignalUrlExtensions.kt'
DEPS = HERE / 'dependencies-port' / 'org' / 'thoughtcrime' / 'securesms' / 'dependencies' / 'NetworkDependenciesModule.kt'
STORE_CLASS = 'SignalServiceTrustStore'


def read(path):
    try:
        return path.read_text(encoding='utf-8')
    except OSError as e:
        print('check-bridge-trust: CANNOT CHECK - %s: %s' % (path, e))
        sys.exit(2)


def block(text, start, end):
    at = text.find(start)
    if at < 0:
        return ''
    stop = text.find(end, at)
    return text[at:] if stop < 0 else text[at:stop]


def main():
    problems = []

    net = read(NETWORK_ACCESS)
    config = block(net, 'val uncensoredConfiguration', 'censored = false')
    if not config:
        problems.append('%s: uncensoredConfiguration is gone; find where the bridge URLs are built now.'
                        % NETWORK_ACCESS.name)
    else:
        for line in config.splitlines():
            if 'Url(' in line and 'bridgeTrustStore' not in line:
                problems.append('%s: a bridge URL is built without bridgeTrustStore:\n      %s'
                                % (NETWORK_ACCESS.name, line.strip()))
        if 'bridgeTrustStore: TrustStore? = null' not in net:
            problems.append('%s: bridgeTrustStore is not a null TrustStore. The platform anchors are what\n'
                            '    a public chain validates against; Signal\'s store holds only signal-messenger-ca.'
                            % NETWORK_ACCESS.name)

    for name, text in (('SignalServiceNetworkAccess.kt', net), ('NetworkDependenciesModule.kt', read(DEPS))):
        if STORE_CLASS in text:
            problems.append('%s names %s again: that store trusts one CA, signal-messenger-ca, and every\n'
                            '    request to the bridge would fail the handshake as it did on the phone.'
                            % (name, STORE_CLASS))

    blacklist = read(BLACKLIST)
    create_for = block(blacklist, 'public static TrustManager[] createFor(', 'public static BlacklistingTrustManager createForDefaultTrustStore()')
    if '@Nullable TrustStore trustStore' not in create_for:
        problems.append('%s: createFor no longer accepts a null trust store, so a bridge URL that passes\n'
                        '    null cannot be built at all.' % BLACKLIST.name)
    elif 'createForDefaultTrustStoreWithBridgeRoots()' not in create_for:
        problems.append('%s: a null trust store no longer reaches the platform anchors plus the bundled\n'
                        '    roots, which is the only path a phone with a thin store has.' % BLACKLIST.name)

    if 'BRIDGE_ROOTS_PEM' not in blacklist or 'BEGIN CERTIFICATE' not in blacklist:
        problems.append('%s: BRIDGE_ROOTS_PEM is gone or empty; a phone whose store lacks the anchor for\n'
                        '    our chain then fails the handshake with nothing to fall back on.' % BLACKLIST.name)
    elif 'class UnionTrustManager' not in blacklist:
        problems.append('%s: no union of the platform anchors and the bundled roots; one of the two is\n'
                        '    not being consulted.' % BLACKLIST.name)

    svr2 = HERE / 'core-network-port' / 'org' / 'signal' / 'network' / 'config' / 'SignalSvr2Url.kt'
    if 'trustStore: TrustStore?' not in read(svr2):
        problems.append('%s: the svr2 URL takes a non-null TrustStore, so a null bridge store is a type error\n'
                        '    at compileReleaseKotlin (it was, once).' % svr2.name)

    deps_text = read(DEPS)
    if 'Array<TrustManager>' not in deps_text:
        problems.append('%s: the default trust manager is a single object, not an array; sslContext.init and\n'
                        '    trustManagers[0] need an Array<TrustManager> (this cost a build too).' % DEPS.name)

    if 'trustStore: TrustStore?' not in read(URL_EXT):
        problems.append('%s: createTlsSocketFactory takes a non-null TrustStore; a null bridge store would\n'
                        '    throw Kotlin\'s parameter check before OkHttp is even built.' % URL_EXT.name)

    if problems:
        for p in problems:
            print('check-bridge-trust: FAIL - ' + p)
        return 1

    print('check-bridge-trust: ok - the bridge is trusted by the platform anchors, and nothing else')
    return 0


if __name__ == '__main__':
    sys.exit(main())
