#!/usr/bin/env python3
"""OURS: a `run:` block that is not valid shell, or that hides a backtick, fails the gate and not the release.

Why this exists (30/12): the release step's notes string read

    NOTES="$NOTES"$'\\n\\n'"The crash header reads `sha <x> tree <y>`. x is ..."

and the backticks are command substitution, so the shell tried to run `sha` with `<x` as a redirect.
Nothing caught it at gate time: the compile, the tree check and the unit suite all passed, and the
step only failed after a twenty-minute APK build, in the last step, which is the worst place to find
out. `bash -n` alone does not catch it - `sha <x tree <y` parses as words and redirections - so the
backtick scan is the half that matters here, and the syntax check is the cheap half that catches the
ordinary mistakes.

Two rules, both printed:
  * every `run:` block must pass `bash -n`
  * no `run:` block may contain a backtick, except on a comment line
"""
import subprocess
import sys

try:
    import yaml
except ImportError:  # the runner image usually has it; this keeps the check real if it does not
    subprocess.run([sys.executable, "-m", "pip", "install", "--quiet", "pyyaml"], check=True)
    import yaml

path = sys.argv[1] if len(sys.argv) > 1 else ".github/workflows/gate.yml"
doc = yaml.safe_load(open(path, encoding="utf-8"))

syntax_bad = []
backtick_bad = []
checked = 0

for job_name, job in (doc.get("jobs") or {}).items():
    for step in (job.get("steps") or []):
        run = step.get("run")
        if not isinstance(run, str):
            continue
        checked += 1
        label = "%s / %s" % (job_name, step.get("name") or "?")

        proc = subprocess.run(["bash", "-n"], input=run, capture_output=True, text=True)
        if proc.returncode != 0:
            syntax_bad.append((label, proc.stderr.strip().splitlines()[:3]))

        for number, line in enumerate(run.splitlines(), 1):
            if line.lstrip().startswith("#"):
                continue
            # an escaped backtick is a literal one and cannot open a command substitution
            if "`" in line.replace("\\`", ""):
                backtick_bad.append((label, number, line.strip()[:120]))

if syntax_bad or backtick_bad:
    for label, err in syntax_bad:
        print("SHELL_SYNTAX %s" % label)
        for row in err:
            print("    " + row)
    for label, number, text in backtick_bad:
        print("BACKTICK %s line %d: %s" % (label, number, text))
    print("WORKFLOW_GUARD=FAILED (syntax %d, backticks %d, of %d run blocks)"
          % (len(syntax_bad), len(backtick_bad), checked))
    sys.exit(1)

print("WORKFLOW_GUARD=OK (%d run blocks parse, no backticks)" % checked)
