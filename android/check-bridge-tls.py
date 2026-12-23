#!/usr/bin/env python3
"""An HTTPS request to the bridge has to succeed against the platform's trust anchors.

The phone failed the handshake with "Trust anchor for certification path not found" while this
box, using the ordinary public roots, gets a valid chain for the same host. That difference is the
whole bug, so this makes the second half of it a check: read the URL the app actually ships with
out of BuildConfig, and make a real HTTPS request to it with the default trust context.

A certificate that does not verify is a failure. No network at all is not: a box without a route
to the internet says so and moves on, because a build must not depend on this one.
"""
import http.client
import re
import socket
import ssl
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
BUILD_CONFIG = HERE / 'glue' / 'org' / 'thoughtcrime' / 'securesms' / 'BuildConfig.kt'

URL = re.compile(r'const\s+val\s+BRIDGE_URL\s*=\s*"([^"]+)"')


def main():
    try:
        text = BUILD_CONFIG.read_text(encoding='utf-8')
    except OSError as e:
        print('check-bridge-tls: CANNOT CHECK - %s: %s' % (BUILD_CONFIG, e))
        return 2

    m = URL.search(text)
    if not m:
        print('check-bridge-tls: FAIL - BuildConfig.kt has no BRIDGE_URL')
        return 1

    url = m.group(1)
    host = url.split('://', 1)[-1].split('/', 1)[0]
    if not url.startswith('https://'):
        print('check-bridge-tls: FAIL - the bridge is not https: %s' % url)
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
    print('check-bridge-tls: ok - %s answers HTTPS %d, chain %s <- %s' %
          (host, response.status, subject.get('commonName', '?'), issuer.get('commonName', '?')))
    return 0


if __name__ == '__main__':
    sys.exit(main())
