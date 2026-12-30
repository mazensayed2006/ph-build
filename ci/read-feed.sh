#!/usr/bin/env bash
# OURS: read the production feed, for the questions only the feed can answer.
#
# The SRE reads /api/errors; this is the same read from CI, where the diag key already lives as a
# secret. Read-only: it makes one GET and prints rows. It never writes, never deletes and never
# prints the key - only the length of what the secret holds, so a truncated or empty secret is
# visible without the value reaching a log.
#
# PH_FEED_FILTER  a jq filter applied to the rows array (default: stalls and slow main-thread work)
# PH_FEED_LIMIT   how many rows to ask for (default 400)
# PH_FEED_URL     the worker origin, defaults to the live one
set -uo pipefail

BASE="${PH_FEED_URL:-https://phone-health-preview.studentmailmail28.workers.dev}"
LIMIT="${PH_FEED_LIMIT:-400}"
FILTER="${PH_FEED_FILTER:-}"

if [ -z "${DIAG_KEY:-}" ]; then
  echo "FEED=SKIPPED (DIAG_KEY is not in this job; it is a GitHub secret, never a file)"
  exit 0
fi
echo "the secret holds ${#DIAG_KEY} characters"

CODE=$(curl -sS -o /tmp/feed.json -w '%{http_code}' -H 'User-Agent: okhttp/4.12.0' \
       -H "x-key: $DIAG_KEY" "$BASE/api/errors?limit=$LIMIT" 2>/tmp/feed-err.txt) || CODE="000"
echo "GET $BASE/api/errors?limit=$LIMIT with x-key -> HTTP $CODE $(head -c 200 /tmp/feed-err.txt 2>/dev/null)"
if [ "$CODE" != "200" ]; then
  echo "not 200: $(head -c 400 /tmp/feed.json 2>/dev/null)"
  exit 1
fi

echo "rows: $(jq -r '.rows | length' /tmp/feed.json 2>/dev/null)"

if [ -n "$FILTER" ]; then
  jq -r "$FILTER" /tmp/feed.json
else
  # THE STALLS AND THE SLOW MARKS, with the work that was running when they happened. A row carries
  # `entries`, each with a type, a message and (for a stall) the stack of the main thread at the time.
  jq -r '
    .rows[]?
    | . as $r
    | ((.entries | if type == "string" then fromjson? else . end) // [])[]
    | select(((.type // "") + " " + (.message // "")) | test("stall|slow|blocked"; "i"))
    | [ ($r.device // "?"),
        ($r.ts // .ts // 0 | tostring),
        ((.message // "") | .[0:220]),
        ((.frames // []) | .[0:6] | join(" << "))
      ] | @tsv' /tmp/feed.json 2>/dev/null | tail -60
fi
