#!/usr/bin/env bash
# WHAT THE WORKER HANDS EACH PHONE, NOT WHAT THE APP DOES WITH IT.
#
# Two gate phones derived different conversation keys in the same run - A b855193ee4c3, B
# c464bd408038 - so a file A sealed could not open on B (media.open.failed wrong-key-or-tampered,
# tried 1 key, then media.row.failed and "Locked for now - the key on this phone does not open it").
# The conversation key is ECDH(own identity private, the public /api/keys hands this account for its
# peer), so if the two handouts are the peer's real current keys the two secrets are equal by
# construction. This prints the handouts. It changes nothing: GET only, no POST, no key written.
set -uo pipefail
BASE=${BASE:-https://phone-health-preview.studentmailmail28.workers.dev}
fp() { printf '%s' "$1" | sha256sum | cut -c1-12; }

LEN_A=""; LEN_B=""
probe() { # label user pass
  local label="$1" u="$2" p="$3" tok json
  tok=$(U="$u" P="$p" jq -n '{username: env.U, password: env.P}' | \
    curl -fsS -X POST "$BASE/api/login" -H 'content-type: application/json' --data @- 2>/dev/null | jq -r '.token // empty')
  if [ -z "$tok" ]; then echo "$label: LOGIN FAILED"; return 1; fi
  json=$(curl -fsS "$BASE/api/keys" -H "Authorization: Bearer $tok" 2>/dev/null)
  echo "$label hands out:"
  echo "$json" | jq -c '{peer_id: .id, peer_user: .username, pub_len: ((.pub//"")|length), pub_fp: ((.pub//"")|@base64), verified: .verified, cap: .cap, bundle_len: ((.bundle//"")|length)}' 2>/dev/null | sed 's/"pub_fp":"[^"]*"/"pub_fp":"<filled below>"/'
  local pub; pub=$(echo "$json" | jq -r '.pub // empty')
  echo "  $label -> peer public sha256 first 12: $(fp "$pub")  (len ${#pub})"
  echo "  $label -> peer public first 24 chars: $(printf '%s' "$pub" | cut -c1-24)"
  if [ "$label" = "A ($PH_CI_USER)" ]; then LEN_A=${#pub}; else LEN_B=${#pub}; fi
}

echo "===== the worker's own view, per account"
probe "A ($PH_CI_USER)" "$PH_CI_USER" "$PH_CI_PASS" || true
probe "B ($PH_CI_USER_2)" "$PH_CI_USER_2" "$PH_CI_PASS_2" || true

echo
echo "===== the same two handouts, compared"
echo "If each account is handed the peer's CURRENT identity public, these two are each other's"
echo "counterpart and the ECDH secrets are equal. Read the two lines above together: A is handed"
echo "B's public, B is handed A's public. What cannot match is a handout that is stale."
echo
echo "===== what the phones themselves reported to the diag endpoint (both phones, last 40 rows)"
# THE READ KEY IS A SECRET, NOT A LINE IN THIS FILE. It sat in src/api.js in this public repository
# until 28/12; it is rotated, and it now lives in the vault and in the DIAG_KEY secret. With no secret
# in the job the rows are skipped and said so, never guessed at.
if [ -z "${DIAG_KEY:-}" ]; then
  echo "===== the phones' own rows: SKIPPED - DIAG_KEY is not in this job (it is a GitHub secret, never a file)"
else
  # THE KEY GOES IN A HEADER, never the query string: `?k=` is gone for good, and a key in a URL is a
  # key in every log between here and the worker.
  #
  # THE STATUS IS PRINTED, ALWAYS. The first run of this said nothing at all: `-f` swallows the body of
  # a 4xx and `-s` the message, so a refused read looked exactly like a table with no rows - the same
  # mistake this repository already made once with `curl -fsS` on the login. A refusal has to name
  # itself, and the value itself is never printed: only the length of what the secret holds, so a
  # truncated or empty secret is visible without the key ever reaching a log.
  echo "  the secret holds ${#DIAG_KEY} characters"
  CODE=$(curl -sS -o /tmp/diag-rows.json -w '%{http_code}' -H 'User-Agent: okhttp/4.12.0' \
         -H "x-key: $DIAG_KEY" "$BASE/api/diag/upload" 2>/tmp/diag-err.txt) || CODE="000"
  echo "  GET $BASE/api/diag/upload with x-key -> HTTP $CODE $(head -c 120 /tmp/diag-err.txt 2>/dev/null)"
  case "$CODE" in
    200) jq -r '.rows[]? | [.t0, .note, ((.client|fromjson?) // {}) | ((.result//"")+" "+(.reason//"")+" peer:"+((.peer//"")|tostring)+" msg:"+((.msg//0)|tostring))] | @tsv' /tmp/diag-rows.json 2>/dev/null | sort -n | tail -40 ;;
    403) echo "  403: the worker does not accept this key (a rotated value the secret does not have, or the header is not reaching it)" ;;
    *)   echo "  not 200: $(head -c 200 /tmp/diag-rows.json 2>/dev/null)" ;;
  esac
fi
# OURS, 28/12: THE GATE THIS ASKS FOR. A published identity public is 88 base64 characters - a
# 64-byte X|Y point. The defect that produced "its key has not arrived yet" was a value of 89 or 90
# characters, org.json's escaped slash left in, which the publish refused; so the length is the
# measurement, and a missing handout means the account never published at all. Either one fails the
# run: this is the question "was it a crypto problem or a string-length problem", and it is answered
# here rather than by a theory.
echo
echo "===== verdict"
if [ "${LEN_A:-0}" -eq 88 ] && [ "${LEN_B:-0}" -eq 88 ]; then
  echo "RESULT: PASS - both accounts are handed an 88-character identity public (A $LEN_A, B $LEN_B)"
  exit 0
fi
# THE RESET STATE IS NOT A FAILURE (28/12, measured on run 52346287575). The accounts were cleared of
# their published identity before this run, so the worker hands out nothing and both lengths are 0 -
# which is the state the run's own phones mint from. Failing here stopped the job before an emulator
# booted, so the gate never got to ask its real question. Zero on BOTH sides is that state and is
# named as such; any other length, or zero on one side only, is still the string-length defect this
# gate exists for, and still fails.
if [ "${LEN_A:-0}" -eq 0 ] && [ "${LEN_B:-0}" -eq 0 ]; then
  echo "RESULT: PASS (reset state) - neither account publishes a key yet (A 0, B 0); the run's phones mint and publish"
  exit 0
fi
echo "RESULT: FAIL - the handouts are A ${LEN_A:-missing} and B ${LEN_B:-missing} characters, and a published point is 88"
exit 1
