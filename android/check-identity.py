#!/usr/bin/env python3
"""The chat's identity comes from the server session, never from the build, and a mismatch never wipes.

BRIDGE-IDENTITY-CONTRACT.md §0 and §6. The bug this guard exists for is small and quiet: the APK
carried `BuildConfig.BRIDGE_ACI/PNI/E164`, all three empty, so `ChatEntry` took the chat's identity
from a constant that named nobody and the native conversation could not open - and the day someone
fills one in, every install of that APK runs as one person. The second bug is worse than a closed
chat: a store holding an account that is not the linked one, "fixed" by clearing it.

So this refuses, by name and line:

  1. any ACI / PNI / e164 constant in the build (`BRIDGE_ACI`, `BRIDGE_PNI`, `BRIDGE_E164`);
  2. a chat entry that does not ask the server (`BridgeIdentityFlow.resolve`), or that still asks
     `whoami` for the peer;
  3. a seeder without `IdentityMismatch`, or a seeder that calls `setRegistered(false)` - that flag
     clears the store's credentials, which is the wipe the contract forbids (§6.4);
  4. a secret in a log line in the identity files: the account password, the app session token, the
     aci, the pni or the e164, interpolated or concatenated into a `Log.*` call (§5.3).

Exit 1 and print every offending line; exit 0 when clean.
"""

import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
SKIP_DIRS = {"build", "parked", "staged", "__pycache__", ".git", "node_modules", "assets"}

BRIDGE = os.path.join(HERE, "glue", "org", "thoughtcrime", "securesms", "bridge")
CHAT_ENTRY = os.path.join(BRIDGE, "ChatEntry.kt")
SEEDER = os.path.join(BRIDGE, "BridgeSession.kt")

# The files that touch the identity, the proof, or the store's account.
IDENTITY_FILES = [
  os.path.join(BRIDGE, "BridgeIdentity.kt"),
  CHAT_ENTRY,
  SEEDER,
  os.path.join(BRIDGE, "SignalStoreAccountSeedTarget.kt"),
]

BUILD_IDENTITY = re.compile(r"\bBRIDGE_(?:ACI|PNI|E164)\b")

# A log call, and the body it prints: the call's own line plus up to two continuation lines.
LOG_CALL = re.compile(r"\bLog\.[diwevwt]\s*\(")

# A secret interpolated ("$password", "${e164}") or concatenated ("+ password") into a log line.
SECRET_NAME = r"(?:password|servicePassword|token|e164|aci|pni|proof)"
SECRET_IN_LOG = re.compile(
  r"\$\{?\s*" + SECRET_NAME + r"\b" +
  r"|\+\s*" + SECRET_NAME + r"\b" +
  r"|" + SECRET_NAME + r"\s*\+"
)

WIPE = re.compile(r"\bsetRegistered\s*\(\s*false\s*\)")


def sources():
  for root, dirs, files in os.walk(HERE):
    dirs[:] = [d for d in dirs if d not in SKIP_DIRS]
    for name in files:
      if name.endswith(".kt") or name.endswith(".java"):
        yield os.path.join(root, name)


def read(path):
  try:
    with open(path, encoding="utf-8") as handle:
      return handle.read()
  except OSError:
    return ""


BLOCK_COMMENT = re.compile(r"/\*.*?\*/", re.S)


def code_only(text):
  """The text with comments blanked out, line numbers kept: a comment is not a call.

  Block comments become spaces of the same length, so every later line number still points at the
  line it names; a `//` tail is cut at the comment, which is all this guard needs to see.
  """
  blanked = BLOCK_COMMENT.sub(lambda m: re.sub(r"[^\n]", " ", m.group(0)), text)
  return "\n".join(line.split("//")[0] for line in blanked.split("\n"))


def main():
  problems = []

  # 1. no identity in the build
  for path in sources():
    for number, line in enumerate(read(path).splitlines(), 1):
      if BUILD_IDENTITY.search(line):
        problems.append((
          path, number,
          "the chat's identity is a constant in the build; it comes from /v1/identity/session"
        ))

  # 2. the chat entry asks the server, and does not take the peer from whoami
  entry = read(CHAT_ENTRY)
  if not entry:
    problems.append((CHAT_ENTRY, 0, "the chat entry is missing"))
  else:
    if "BridgeIdentityFlow.resolve" not in entry:
      problems.append((CHAT_ENTRY, 0, "the chat entry does not ask the server who this chat is"))
    if "BridgeSession.verify" in entry:
      problems.append((CHAT_ENTRY, 0, "the chat entry still takes its answer from whoami"))
    for needle in ("isOpenable", "Identity.Revoked", "openPage"):
      if needle not in entry:
        problems.append((CHAT_ENTRY, 0, "the chat entry lost `%s`" % needle))

  # 3. the seeder refuses a mismatch and never clears the store
  seeder = read(SEEDER)
  if not seeder:
    problems.append((SEEDER, 0, "the seeder file is missing"))
  else:
    if "IdentityMismatch" not in seeder:
      problems.append((SEEDER, 0, "the seeder cannot answer IdentityMismatch"))
    for number, line in enumerate(code_only(seeder).splitlines(), 1):
      if WIPE.search(line):
        problems.append((SEEDER, number, "the seeder clears the store: a mismatch is not a wipe"))

  # 4. no secret in a log line, in the files that hold one
  for path in IDENTITY_FILES:
    lines = code_only(read(path)).splitlines()
    for number, line in enumerate(lines, 1):
      if not LOG_CALL.search(line):
        continue
      body = " ".join(lines[number - 1:number + 2])
      match = SECRET_IN_LOG.search(body)
      if match:
        problems.append((path, number, "a log line prints `%s`" % match.group(0).strip()))

  if problems:
    for path, number, why in problems:
      where = os.path.relpath(path, HERE)
      print("%s:%d: %s" % (where, number, why))
    print("%d problem(s): the identity is the session's, and a mismatch is not a wipe." % len(problems))
    return 1

  print("identity checks passed: the identity is the session's, a mismatch writes nothing.")
  return 0


if __name__ == "__main__":
  sys.exit(main())
