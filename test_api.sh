#!/bin/bash
set -uo pipefail
B=https://phone-health-preview.studentmailmail28.workers.dev
j() { python3 -c "import sys,json;d=json.load(sys.stdin);print($1)"; }
echo "== register u1 =="
R1=$(curl -s -X POST -H 'content-type: application/json' --data '{"username":"test1","password":"testpass1234","displayName":"T1"}' $B/api/register)
T1=$(echo "$R1" | j "d['token']")
echo "u1 token len ${#T1}"
R2=$(curl -s -X POST -H 'content-type: application/json' --data '{"username":"test2","password":"testpass5678","displayName":"T2"}' $B/api/register)
T2=$(echo "$R2" | j "d['token']")
echo "u2 token len ${#T2}"
echo "== third register (should fail 403) =="
curl -s -X POST -H 'content-type: application/json' --data '{"username":"test3","password":"testpass9999"}' $B/api/register
echo
echo "== login u1 =="
L1=$(curl -s -X POST -H 'content-type: application/json' --data '{"username":"test1","password":"testpass1234"}' $B/api/login)
T1=$(echo "$L1" | j "d['token']")
echo "login ok token len ${#T1}"
echo "== send text u1->u2 =="
curl -s -X POST -H "Authorization: Bearer $T1" -H 'content-type: application/json' --data '{"kind":"text","body":"hello from device one","clientId":"c1"}' $B/api/send | head -c 400
echo
echo "== u2 thread =="
curl -s -H "Authorization: Bearer $T2" "$B/api/thread?since=0" | head -c 500
echo
echo "== upload png as u1 =="
UP=$(curl -s -X POST -H "Authorization: Bearer $T1" -H 'content-type: image/png' --data-binary @src/icons/icon-192.png "$B/api/upload")
echo "$UP" | head -c 200
KEY=$(echo "$UP" | j "d['key']")
echo
echo "== send image msg =="
curl -s -X POST -H "Authorization: Bearer $T1" -H 'content-type: application/json' --data "{\"kind\":\"image\",\"mediaKey\":\"$KEY\",\"mediaType\":\"image/png\",\"mediaSize\":123}" $B/api/send | head -c 300
echo
echo "== u2 fetch media size =="
curl -s -H "Authorization: Bearer $T2" "$B/api/media/$KEY?t=$T2" -o /tmp/dl.png -w 'http %{http_code} bytes %{size_download}\n'
echo "== compare =="
cmp -s /tmp/dl.png src/icons/icon-192.png && echo "BYTES MATCH" || echo "BYTES DIFFER"
echo "== range request =="
curl -s -H "Authorization: Bearer $T2" -H 'Range: bytes=0-99' "$B/api/media/$KEY?t=$T2" -o /tmp/dl2.png -w 'http %{http_code} bytes %{size_download}\n'
echo "== unauth media =="
curl -s -o /dev/null -w 'http %{http_code}\n' "$B/api/media/$KEY"
echo "== push key =="
curl -s $B/api/push/key | head -c 120
echo
echo "== thread u1 since 2 =="
curl -s -H "Authorization: Bearer $T1" "$B/api/thread?since=2" | head -c 300
echo
