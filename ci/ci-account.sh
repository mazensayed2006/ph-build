#!/usr/bin/env bash
# OURS: an account the run can actually sign in with, made by the run when the stored one cannot.
#
# The secrets PH_CI_USER / PH_CI_PASS are throwaways that get cleaned up (an admin cleanup deletes
# the ci accounts), so a proof that depends on them dies with a 401 that looks like a code fault. On
# 30/12 exactly that happened: the media proof's sign-in answered
#   HTTP 401 {"error":"بيانات الدخول غير صحيحة"}
# and the run carried on to photograph a screen nobody was signed in to.
#
# So: try the stored account over HTTP first, and if it does not sign in, register a fresh one in this
# run. Registration is open on the worker; the account is never printed with its password and never
# written anywhere. A fresh account is also the honest state for a first-install proof.
#
# Sets and exports PH_CI_USER / PH_CI_PASS. Prints one line saying which account it used.
# Env: PH_BASE (the worker origin), PH_CI_USER, PH_CI_PASS.
ci_account(){
  local base="${PH_BASE:-https://phone-health-preview.studentmailmail28.workers.dev}"
  local u="${PH_CI_USER:-}" p="${PH_CI_PASS:-}"
  if [ -n "$u" ] && [ -n "$p" ]; then
    local code
    code=$(curl -sS -o /tmp/ci-login.json -w '%{http_code}' -X POST -H 'content-type: application/json' \
      -d "$(U="$u" P="$p" python3 -c 'import json,os;print(json.dumps({"username":os.environ["U"],"password":os.environ["P"]}))')" \
      "$base/api/login" 2>/dev/null)
    if [ "$code" = "200" ]; then
      echo "account: the stored one signs in ($u)"
      return 0
    fi
    echo "account: the stored account does not sign in (HTTP $code) - registering a fresh one"
  fi
  local name pass
  name="ci-$(date +%H%M%S)-$RANDOM"
  pass="$(head -c 24 /dev/urandom | base64 | tr -d '=+/' | head -c 24)"
  local code tries=0
  # A 403 IS A BURST, NOT A REFUSAL. Three runs registering inside one minute on 31/12 got 403 on the
  # fifth account: the worker was rate-limiting the registrations, not rejecting them. So wait and ask
  # once more, and only then call it a failure - and when it does fail, the run stops with this line
  # instead of driving a phone nobody is signed in to.
  while : ; do
    tries=$((tries + 1))
    # THE CI FLAG COMES FROM A TOKEN, NOT FROM THE NAME. A registered account is an ordinary account
    # unless the caller holds CI_TOKEN: the worker sets users.ci=1 only for a registration that sends
    # x-ci-token (deployed/api.js, the register route), and POST /api/admin/ci-pair refuses any row
    # whose ci is not 1 and whose id is not on its list - 409 not_ci, which is what the offline proof
    # got on 31/12 14:34 with two fresh accounts and nothing wrong with either of them.
    code=$(curl -sS -o /tmp/ci-register.json -w '%{http_code}' -X POST -H 'content-type: application/json' \
      -H "x-ci-token: ${CI_TOKEN:-}" \
      -d "$(U="$name" P="$pass" python3 -c 'import json,os;print(json.dumps({"username":os.environ["U"],"password":os.environ["P"],"displayName":"ci"}))')" \
      "$base/api/register" 2>/dev/null)
    [ "$code" = "200" ] && break
    # A FULL SERVER IS NOT A BURST (Main, 1/1 13:53). Both answer 403, and they mean opposite things:
    # a burst is worth waiting 45 seconds for, a full account cap is worth waiting for never. The
    # worker's own words separate them - /api/register answers
    #   {"error":"اكتمل عدد الحسابات على هذا الخادم"} when COUNT(users) >= MAX_ACCOUNTS
    # - and on 1/1 this script waited out two 45-second rounds against a cap and then reported "no
    # account for this run", which reads like a network hiccup. It is said as CAP, and it stops.
    if [ "$code" = "403" ] && grep -q "اكتمل عدد الحسابات" /tmp/ci-register.json 2>/dev/null; then
      echo "account: CAP - the server is at its account limit (MAX_ACCOUNTS); registering another one cannot succeed until accounts are deleted"
      echo "account: CAP answer: $(head -c 200 /tmp/ci-register.json 2>/dev/null)"
      return 1
    fi
    if [ "$code" = "403" ] && [ "$tries" -lt 3 ]; then
      echo "account: registration answered HTTP 403 - the worker is rate-limiting; waiting 45s (attempt $tries of 3)"
      sleep 45
      continue
    fi
    echo "account: registration answered HTTP $code after $tries attempt(s) - no account for this run"
    return 1
  done
  # THE IDS THIS RUN MADE, SO IT CAN TAKE THEM BACK (Main, 1/1 13:56). Every emulator proof used to
  # leave two accounts behind, and on 1/1 the worker's account cap filled and every proof after it
  # stopped at `account: registration answered HTTP 403`. The run remembers what it made; the trap in
  # each proof hands the same ids back on the way out.
  local made
  made=$(jq -r '.user.id // empty' /tmp/ci-register.json 2>/dev/null)
  if [ -n "$made" ]; then
    printf '%s\n' "$made" >> /tmp/ci-created-ids
    echo "account: this run made id $made (recorded for cleanup)"
  fi
  export PH_CI_USER="$name" PH_CI_PASS="$pass"
  echo "account: registered a fresh one for this run ($name)"
  return 0
}

# GIVE THE ACCOUNTS BACK, BY ID, AND ONLY THE ONES THIS RUN MADE.
#
# It posts the ids it recorded to POST /api/admin/ci-cleanup - the route the worker was asked for on
# 1/1, which deletes only names matching ^ci- and refuses 5 and 6 and any account paired with a
# non-CI one. Nothing here names an account it did not create: the file is written by ci_account in
# this same job, and it is emptied on success so a second call does nothing.
#
# A MISSING ROUTE IS SAID IN ONE LINE, not retried: on a worker without it the accounts stay, and the
# next run will stop at CAP - which is the truth, and better than a silent leak.
ci_cleanup_registered(){
  local base="${PH_BASE:-https://phone-health-preview.studentmailmail28.workers.dev}"
  local f=/tmp/ci-created-ids code ids
  if [ ! -s "$f" ]; then
    echo "cleanup: nothing to delete - this run registered no account"
    return 0
  fi
  ids=$(sort -u "$f" | paste -sd, -)
  if [ -z "${ADMIN_KEY:-}" ]; then
    echo "cleanup: ADMIN_KEY is not set, so the accounts this run registered stay: [$ids]"
    return 1
  fi
  code=$(curl -sS -o /tmp/ci-cleanup.json -w '%{http_code}' -X POST -H "x-key: $ADMIN_KEY" \
    -H 'content-type: application/json' -d "{\"ids\":[$ids]}" "$base/api/admin/ci-cleanup" 2>/dev/null)
  echo "cleanup: POST /api/admin/ci-cleanup ids=[$ids] -> HTTP $code"
  case "$code" in
    200)
      echo "cleanup: $(head -c 400 /tmp/ci-cleanup.json 2>/dev/null)"
      rm -f "$f"
      return 0 ;;
    404)
      echo "cleanup: the ci-cleanup route is not on this worker yet, so the accounts this run registered stay: [$ids]"
      return 1 ;;
    *)
      echo "cleanup: $(head -c 400 /tmp/ci-cleanup.json 2>/dev/null)"
      return 1 ;;
  esac
}

# THE PROOFS THAT MUST START FROM NOTHING USE THIS. ci_account prefers the stored account, and that
# account has been installed on emulators before - so a proof whose whole point is "an account that
# has never been on a phone" cannot use it. This always registers, and leaves the account where the
# next step of the same job can pick it up (/tmp/ci-account.env, outside every artifact glob).
ci_account_fresh(){
  PH_CI_USER=""; PH_CI_PASS=""
  ci_account || return 1
  printf 'export PH_CI_USER=%s\nexport PH_CI_PASS=%s\n' "$PH_CI_USER" "$PH_CI_PASS" > /tmp/ci-account.env
  chmod 600 /tmp/ci-account.env
  return 0
}

# DOES THIS ACCOUNT SIGN IN AT ALL? One HTTP call, seconds.
#
# The UI loop that drives the door and the chat gives a phone minutes before it gives up - 506 and 992
# seconds in the run on 31/12 - and that time is spent whether the account is alive or not. A dead
# account answers 401 here, so the run stops in seconds and says why, instead of spending sixteen
# minutes reaching for a chat that was never going to open.
ci_account_login_ok(){
  local u=${1:-} p=${2:-} base="${PH_BASE:-https://phone-health-preview.studentmailmail28.workers.dev}" code
  [ -n "$u" ] && [ -n "$p" ] || return 1
  code=$(curl -sS -o /tmp/ci-login-probe.json -w '%{http_code}' -X POST -H 'content-type: application/json' \
    -d "$(U="$u" P="$p" python3 -c 'import json,os;print(json.dumps({"username":os.environ["U"],"password":os.environ["P"]}))')" \
    "$base/api/login" 2>/dev/null)
  echo "account: POST /api/login for $u -> HTTP $code"
  [ "$code" = "200" ]
}

# THE PAIR IS LINKED, EXPLICITLY, BEFORE A PHONE IS DRIVEN.
#
# Two accounts made by a run are not linked to each other, and the chat says so: "No one is linked
# yet - send an invite code to the other phone, or type the code you were given". Waiting does not
# make that link: on 31/12 the gate waited 62 seconds on both phones and read the empty state as a
# failure of the app, which it was not. The worker has the step - POST /api/admin/ci-pair, the same
# call admin-ops mode=pair makes - so the run makes it here and the chat has a peer when it opens.
#   ci_link_pair <account a> <account b>
ci_link_pair(){
  local a=${1:-} b=${2:-} base="${PH_BASE:-https://phone-health-preview.studentmailmail28.workers.dev}" code
  if [ -z "$a" ] || [ -z "$b" ]; then echo "link: no two accounts to link"; return 1; fi
  if [ -z "${ADMIN_KEY:-}" ]; then echo "link: ADMIN_KEY is not set, so the pair cannot be linked"; return 1; fi
  code=$(curl -sS -o /tmp/ci-pair.json -w '%{http_code}' -X POST -H "x-key: $ADMIN_KEY" \
    -H 'content-type: application/json' -d "$(A="$a" B="$b" python3 -c 'import json,os;print(json.dumps({"a":os.environ["A"],"b":os.environ["B"]}))')" \
    "$base/api/admin/ci-pair" 2>/dev/null)
  echo "link: POST /api/admin/ci-pair $a $b -> HTTP $code $(head -c 200 /tmp/ci-pair.json 2>/dev/null)"
  [ "$code" = "200" ]
}
