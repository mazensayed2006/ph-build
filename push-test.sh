#!/bin/bash
# Deploy a throwaway copy of the worker on its own database and its own media bucket, so a test
# account never sits in the same rows as a real one. Nothing here can reach the production
# database: the two ids are arguments, and the name is different.
set -uo pipefail
cd /downloads/phone-health
NAME="${NAME:-phone-health-test}"
D1="${1:-}"
KV="${2:-}"
if [ -z "$D1" ] || [ -z "$KV" ]; then
  echo "usage: ./push-test.sh <d1-database-id> <kv-namespace-id>"
  echo "  create both first (dashboard: Workers & Pages -> D1 -> Create database,"
  echo "  and Storage -> KV -> Create namespace). They hold test accounts only and are"
  echo "  deleted when the test is done."
  exit 2
fi
TF=/home/sandbox/.vault/cloudflare-deploy-token-70d9d4/password
TOK="$(cat "$TF")"
ACC=c95b42cb34739f7cf4a5f676045e5dc1
API=https://api.cloudflare.com/client/v4
H="Authorization: Bearer $TOK"
node check.mjs || { echo "== publish blocked by check =="; exit 3; }
# 4 = the account cap on this deployment only, and TEST_DEPLOY=1 is what binds TEST_MODE, which is
# the only thing that makes /api/admin/purge-test answer anything but 403.
MAX_ACCOUNTS=4 TEST_DEPLOY=1 node make_meta.mjs "$ACC" "$D1" "$KV" 4 || exit 2
echo "== upload $NAME =="
curl -s -X PUT -H "$H" \
  -F "metadata=@dist/meta.json;type=application/json" \
  -F "worker.js=@dist/worker.js;type=application/javascript+module" \
  $API/accounts/$ACC/workers/scripts/$NAME | python3 -c "import sys,json;d=json.load(sys.stdin);print('ok' if d.get('success') else d)"
echo "== subdomain =="
curl -s -X POST -H "$H" -H 'content-type: application/json' --data '{"enabled":true,"previews_enabled":false}' \
  $API/accounts/$ACC/workers/scripts/$NAME/subdomain | head -c 120
echo
sleep 4
echo "== ping =="
curl -s -m 20 "https://$NAME.studentmailmail28.workers.dev/api/ping"; echo
echo "== the admin key this deployment answers to is the same one in .secrets/admin.txt =="
