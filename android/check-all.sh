#!/usr/bin/env bash
# Everything that has to be true before a push to this repo. Four failures have each cost a
# four-minute CI run: a duplicate resource, a class declared in two layers, a forwarder with no
# resource, and a resource with no forwarder. None of them takes a second to check.
set -u
cd "$(dirname "$0")" || exit 1
fail=0
run() {
  echo "--- $*"
  "$@" || fail=1
}
python3 add-r-forwarders.py --apply >/tmp/arf.log 2>&1 || { echo "add-r-forwarders failed"; cat /tmp/arf.log; fail=1; }
grep -q '^0 total' /tmp/arf.log || { echo "forwarders added; review them:"; cat /tmp/arf.log; }
run python3 prune-r-forwarders.py glue/org/thoughtcrime/securesms/R.kt glue/org/signal/core/ui/R.kt glue/org/signal/appsettings/R.kt glue/org/signal/mediakeyboard/R.kt glue/org/signal/mediasend/R.kt glue/org/signal/mediaviewer/R.kt glue/org/signal/registration/R.kt glue/org/signal/signallogin/R.kt --apply
run python3 check-nav-destinations.py
run python3 check-res-dups.py
run python3 check-dup-classes.py
if [ "$fail" -ne 0 ]; then
  echo "STOP: fix the above before pushing."
  exit 1
fi
echo "all checks passed."
