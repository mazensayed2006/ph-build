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
  local code
  code=$(curl -sS -o /tmp/ci-register.json -w '%{http_code}' -X POST -H 'content-type: application/json' \
    -d "$(U="$name" P="$pass" python3 -c 'import json,os;print(json.dumps({"username":os.environ["U"],"password":os.environ["P"],"displayName":"ci"}))')" \
    "$base/api/register" 2>/dev/null)
  if [ "$code" != "200" ]; then
    echo "account: registration answered HTTP $code - no account for this run"
    return 1
  fi
  export PH_CI_USER="$name" PH_CI_PASS="$pass"
  echo "account: registered a fresh one for this run ($name)"
  return 0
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
