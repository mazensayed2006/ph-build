#!/usr/bin/env python3
"""An HTTPS request to the bridge has to succeed against the anchors this app actually uses.

The phone failed the handshake with "Trust anchor for certification path not found" while a box with
the ordinary public roots gets a valid chain for the same host. That difference is the whole bug, so
this makes both halves of it a check:

1. A real HTTPS request to the URL the APK ships with (read out of BuildConfig), against the default
   trust context - the same public roots the platform store holds.
2. The chain the host actually serves, against the roots this app bundles in
   BlacklistingTrustManager.BRIDGE_ROOTS_PEM: one of those has to be able to anchor that chain, or
   the bundle is decoration and a phone with a thin store has nothing to fall back on.

A certificate that does not verify is a failure. No network at all is not: a box without a route to
the internet says so and moves on, because a build must not depend on this one.
"""
import http.client
import re
import shutil
import socket
import ssl
import subprocess
import sys
import tempfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
BUILD_CONFIG = HERE / 'glue' / 'org' / 'thoughtcrime' / 'securesms' / 'BuildConfig.kt'
BLACKLIST = HERE / 'signal-service-port' / 'org' / 'whispersystems' / 'signalservice' / 'internal' / 'util' / 'BlacklistingTrustManager.java'

URL = re.compile(r'const\s+val\s+BRIDGE_URL\s*=\s*"([^"]+)"')
PEM_BLOCK = re.compile(r'-----BEGIN CERTIFICATE-----.*?-----END CERTIFICATE-----', re.S)
JAVA_STRING = re.compile(r'"((?:[^"\\]|\\.)*)"')


def read(path):
    try:
        return path.read_text(encoding='utf-8')
    except OSError as e:
        print('check-bridge-tls: CANNOT CHECK - %s: %s' % (path, e))
        sys.exit(2)


def bundled_roots():
    """The PEM certificates in BRIDGE_ROOTS_PEM, rebuilt from the Java string literals."""
    text = read(BLACKLIST)
    at = text.find('BRIDGE_ROOTS_PEM')
    if at < 0:
        return []
    end = text.find('};', at)
    body = text[at:end if end > 0 else len(text)]
    joined = ''.join(
        part.replace('\\n', '\n').replace('\\"', '"')
        for part in JAVA_STRING.findall(body)
    )
    return PEM_BLOCK.findall(joined)


def name(pem):
    with tempfile.NamedTemporaryFile('w', suffix='.pem', delete=False) as f:
        f.write(pem if pem.endswith('\n') else pem + '\n')
        path = f.name
    try:
        out = subprocess.run(['openssl', 'x509', '-in', path, '-noout', '-subject', '-issuer'],
                             capture_output=True, text=True).stdout.strip()
        return out
    finally:
        Path(path).unlink(missing_ok=True)


def dn(pem, what):
    out = name(pem)
    for line in out.splitlines():
        if line.startswith(what + '='):
            return line[len(what) + 1:].strip()
    return ''


def served_chain(host):
    out = subprocess.run(['openssl', 's_client', '-connect', '%s:443' % host, '-servername', host, '-showcerts'],
                         input='', capture_output=True, text=True, timeout=25).stdout
    return PEM_BLOCK.findall(out)


def main():
    url = URL.search(read(BUILD_CONFIG))
    if not url:
        print('check-bridge-tls: FAIL - BuildConfig.kt has no BRIDGE_URL')
        return 1

    url = url.group(1)
    if not url.startswith('https://'):
        print('check-bridge-tls: FAIL - the bridge is not https: %s' % url)
        return 1
    host = url.split('://', 1)[-1].split('/', 1)[0]

    roots = bundled_roots()
    if not roots:
        print('check-bridge-tls: FAIL - BlacklistingTrustManager ships no roots, so a phone whose store '
              'lacks the anchor has nothing to fall back on')
        return 1

    context = ssl.create_default_context()
    try:
        conn = http.client.HTTPSConnection(host, 443, timeout=12, context=context)
        conn.request('GET', '/', headers={'user-agent': 'phone-health-check'})
        response = conn.getresponse()
        response.read(1)
        cert = conn.sock.getpeercert()
        conn.close()
    except ssl.SSLCertVerificationError as e:
        print('check-bridge-tls: FAIL - the certificate at %s does not verify: %s' % (host, e))
        return 1
    except (socket.gaierror, socket.timeout, TimeoutError, ConnectionError) as e:
        print('check-bridge-tls: skipped - no route to %s from this box (%s)' % (host, type(e).__name__))
        return 0
    except ssl.SSLError as e:
        print('check-bridge-tls: FAIL - the handshake with %s failed: %s' % (host, e))
        return 1

    subject = dict(x[0] for x in cert.get('subject', []))
    issuer = dict(x[0] for x in cert.get('issuer', []))
    line = 'check-bridge-tls: ok - %s answers HTTPS %d, leaf %s <- %s' % (
        host, response.status, subject.get('commonName', '?'), issuer.get('commonName', '?'))

    if not shutil.which('openssl'):
        print(line + ' (openssl is not on this box: the bundled roots were not compared with the chain)')
        return 0

    chain = served_chain(host)
    if not chain:
        print(line + ' (the served chain could not be read: the bundled roots were not compared)')
        return 0

    root_subjects = {dn(pem, 'subject') for pem in roots}
    anchors = {dn(pem, 'issuer') for pem in chain}
    if not (root_subjects & anchors):
        print('check-bridge-tls: FAIL - the chain served by %s is issued by none of the bundled roots.' % host)
        print('  served issuers: %s' % sorted(a for a in anchors if a))
        print('  bundled roots:  %s' % sorted(s for s in root_subjects if s))
        print('  add the root this chain needs to BRIDGE_ROOTS_PEM, or a phone with a thin store cannot reach us.')
        return 1

    print(line + ', anchored by %s' % sorted(root_subjects & anchors)[0])
    return 0


if __name__ == '__main__':
    sys.exit(main())
