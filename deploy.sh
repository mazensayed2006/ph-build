#!/bin/bash
set -uo pipefail
cd /downloads/phone-health
TF="${TOKEN_FILE:-/home/sandbox/.vault/cf/token}"
if [ ! -f "$TF" ]; then echo "NO_TOKEN_FILE"; exit 3; fi
TOK="$(cat "$TF")"
API=https://api.cloudflare.com/client/v4
H="Authorization: Bearer $TOK"

echo "== verify =="
curl -s -H "$H" $API/user/tokens/verify | jq -c '{ok:.success, status:.result.status}'

echo "== accounts =="
ACC=$(curl -s -H "$H" $API/accounts | jq -r '.result[0].id // empty')
echo "account: $ACC"
[ -z "$ACC" ] && exit 4

echo "== d1 list =="
D1=$(curl -s -H "$H" $API/accounts/$ACC/d1/database | jq -r '.result[]? | select(.name=="phone-health-db") | .uuid' | head -1)
if [ -z "$D1" ]; then
  echo "creating d1..."
  D1=$(curl -s -X POST -H "$H" -H 'content-type: application/json' --data '{"name":"phone-health-db"}' $API/accounts/$ACC/d1/database | jq -r '.result.uuid // empty')
fi
echo "d1: $D1"
[ -z "$D1" ] && exit 5

echo "== r2 =="
curl -s -X PUT -H "$H" $API/accounts/$ACC/r2/buckets/phone-health-media | jq -c '{ok:.success, err:.errors[0].code}'

echo "== meta =="
node make_meta.mjs "$ACC" "$D1" phone-health-media

echo "== the worker about to be uploaded says what it must =="
# OURS: this tree carries a drifted copy of the worker source (src/api.js here has no freeze route at
# all, while the app source does), so a deploy run from it would replace the live worker with an older
# one and silently drop freeze. The artifact is what is checked, not the source: if the built worker
# does not answer /api/freeze, nothing is uploaded.
if ! grep -q '/api/freeze' dist/worker.js 2>/dev/null; then
  echo "REFUSING: dist/worker.js has no /api/freeze - this is not the worker that is live. Nothing uploaded."
  exit 6
fi
echo "freeze route present in dist/worker.js"

echo "== upload worker =="
curl -s -X PUT -H "$H" \
  -F "metadata=@dist/meta.json;type=application/json" \
  -F "worker.js=@dist/worker.js;type=application/javascript+module" \
  $API/accounts/$ACC/workers/scripts/phone-health | jq -c '{ok:.success, id:.result.id, errors:.errors}'

echo "== subdomain =="
curl -s -X POST -H "$H" -H 'content-type: application/json' --data '{"enabled":true,"previews_enabled":false}' \
  $API/accounts/$ACC/workers/scripts/phone-health/subdomain | jq -c '{ok:.success, errors:.errors}'

echo "== schema =="
while IFS= read -r line; do
  [ -z "$line" ] && continue
  curl -s -X POST -H "$H" -H 'content-type: application/json' \
    --data "$(jq -cn --arg s "$line" '{sql:$s}')" \
    $API/accounts/$ACC/d1/database/$D1/query | jq -c '{ok:.success, errors:.errors}'
done < schema.sql

echo "D1_ID=$D1" > .secrets/ids.env
echo "ACC=$ACC" >> .secrets/ids.env
chmod 600 .secrets/ids.env
echo "== ping =="
sleep 3
curl -s -o /dev/null -w 'ping http %{http_code}\n' https://phone-health.studentmailmail28.workers.dev/api/ping
