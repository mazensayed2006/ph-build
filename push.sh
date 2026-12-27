#!/bin/bash
# REFUSED BY DEFAULT: this tree's src/api.js is a drifted copy of the worker that runs on
# phone-health-preview. It has no /api/freeze route and no frozen_at at all, so a deploy from here
# would 404 the freeze switch and leave the read tick writing while a person believes presence is off.
# The single source of truth for the worker is the artifact that is actually serving, kept in the
# phone-health repo under server/deployed/ (api.js + webauthn.mjs). Deploy from there, or copy that
# file over src/api.js here first. PH_ALLOW_DRIFTED_DEPLOY=1 overrides, and only after one of those.
if [ "${PH_ALLOW_DRIFTED_DEPLOY:-0}" != "1" ]; then
  echo "== refused: this tree's worker source is not the deployed worker =="
  echo "   source of truth: phone-health repo, server/deployed/api.js (+ webauthn.mjs)"
  echo "   this tree: $(wc -c < src/api.js) bytes, freeze route matches: $(grep -c 'api/freeze' src/api.js 2>/dev/null || true)"
  echo "   set PH_ALLOW_DRIFTED_DEPLOY=1 to override"
  exit 3
fi
set -uo pipefail
cd /downloads/phone-health
NAME="${1:-phone-health-preview}"
TF=/home/sandbox/.vault/cloudflare-deploy-token-70d9d4/password
TOK="$(cat "$TF")"
ACC=c95b42cb34739f7cf4a5f676045e5dc1
D1=80ff17ef-b36f-4fe4-be5c-17b98d8f7948
KV=7352a1c597624d59b3dfacd2082b2ea1
API=https://api.cloudflare.com/client/v4
H="Authorization: Bearer $TOK"
node check.mjs || { echo "== publish blocked by check =="; exit 3; }
node make_meta.mjs "$ACC" "$D1" "$KV" || exit 2
echo "== upload $NAME =="
curl -s -X PUT -H "$H" \
  -F "metadata=@dist/meta.json;type=application/json" \
  -F "worker.js=@dist/worker.js;type=application/javascript+module" \
  $API/accounts/$ACC/workers/scripts/$NAME | python3 -c "import sys,json;d=json.load(sys.stdin);print('ok' if d.get('success') else d)"
echo "== secrets =="
python3 - "$ACC" "$NAME" "$TOK" <<'PY'
import json,sys,urllib.request
acc,name,tok=sys.argv[1],sys.argv[2],sys.argv[3]
sec=json.load(open('/downloads/phone-health/.secrets/vapid.json'))
adm=open('/downloads/phone-health/.secrets/admin.txt').read().strip()
for nm,val in [('VAPID_PRIVATE', json.dumps(sec['privateJwk'])), ('ADMIN_KEY', adm)]:
    req=urllib.request.Request(f'https://api.cloudflare.com/client/v4/accounts/{acc}/workers/scripts/{name}/secrets',
        data=json.dumps({'name':nm,'type':'secret_text','text':val}).encode(), method='PUT',
        headers={'Authorization':'Bearer '+tok,'content-type':'application/json'})
    try:
        r=urllib.request.urlopen(req); print(nm, json.load(r)['success'])
    except Exception as e: print(nm,'ERR',e)
PY
echo "== subdomain =="
curl -s -X POST -H "$H" -H 'content-type: application/json' --data '{"enabled":true,"previews_enabled":false}' \
  $API/accounts/$ACC/workers/scripts/$NAME/subdomain | head -c 120
echo
sleep 4
echo "== ping =="
curl -s -m 20 "https://$NAME.studentmailmail28.workers.dev/api/ping"; echo
