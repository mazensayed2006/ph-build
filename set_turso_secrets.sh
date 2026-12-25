#!/bin/bash
# Point the worker at Turso. usage: ./set_turso_secrets.sh <tursoUrl> <tokenFile> [workerName]
set -uo pipefail
URL_IN="${1:?turso url}"
TOKFILE="${2:?token file}"
NAME="${3:-phone-health-preview}"
TF=/home/sandbox/.vault/cloudflare-deploy-token-70d9d4/password
TOK="$(cat "$TF")"
ACC=c95b42cb34739f7cf4a5f676045e5dc1
API=https://api.cloudflare.com/client/v4
python3 - "$ACC" "$NAME" "$TOK" "$URL_IN" "$TOKFILE" <<'PY'
import json, sys, urllib.request
acc, name, tok, url, tokfile = sys.argv[1:6]
secret = open(tokfile).read().strip()
if not secret:
    print('token file is empty'); sys.exit(2)
if url.startswith('libsql://'):
    url = 'https://' + url[len('libsql://'):]
for nm, val in [('TURSO_URL', url), ('TURSO_TOKEN', secret)]:
    req = urllib.request.Request(
        f'https://api.cloudflare.com/client/v4/accounts/{acc}/workers/scripts/{name}/secrets',
        data=json.dumps({'name': nm, 'type': 'secret_text', 'text': val}).encode(),
        method='PUT',
        headers={'Authorization': 'Bearer ' + tok, 'content-type': 'application/json'})
    try:
        r = urllib.request.urlopen(req); print(nm, json.load(r).get('success'))
    except Exception as e:
        print(nm, 'ERR', e)
print('worker now reads and writes on', url)
PY
