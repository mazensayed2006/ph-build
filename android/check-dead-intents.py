#!/usr/bin/env python3
"""An entry point that hands back an empty Intent is a button that does nothing.

`MediaSendLauncher` is how the conversation asks for media: camera, gallery, editor. For a while every
one of those returned `Intent()` - no component, no action - because their media-send screens are not
in this tree. `startActivity` on that either throws or opens nothing, so the attach button was dead
and the code looked deliberate.

Now each entry point points at `OurMediaSendActivity`, which opens this app's own camera or picker and
answers in the shape the conversation reads. Two entry points stay empty on purpose, because the flow
they name does not exist in this app at all (multi-recipient share, stories), and they are listed
below with that reason.

Exit 1 and name the function; exit 0 when every entry point goes somewhere.
"""

import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
LAUNCHER = os.path.join(
  HERE, "bubble-port", "org", "thoughtcrime", "securesms", "mediasend", "MediaSendLauncher.kt"
)
TARGET = os.path.join(HERE, "java", "com", "devicehealth", "app", "OurMediaSendActivity.kt")

# The two entry points that name a flow this app does not have. Everything else must go somewhere.
ALLOWED_EMPTY = {
  "share": "a multi-recipient send has no place in a one-to-one app",
  "addToGroupStory": "this app has no stories",
}

FUN = re.compile(r"^  (?:@JvmStatic\s*\n\s*)?fun ([A-Za-z0-9_]+)\s*\(", re.M)
EMPTY_RETURN = re.compile(r"^\s*return\s+Intent\(\)\s*$", re.M)


def functions(text):
  """Every function name with the body that follows it, by brace matching from its opening brace."""
  out = {}
  for match in FUN.finditer(text):
    name = match.group(1)
    brace = text.find("{", match.end())
    if brace == -1:
      continue
    depth = 0
    i = brace
    while i < len(text):
      if text[i] == "{":
        depth += 1
      elif text[i] == "}":
        depth -= 1
        if depth == 0:
          break
      i += 1
    out[name] = text[brace:i + 1]
  return out


def main():
  problems = []

  if not os.path.exists(TARGET):
    problems.append("OurMediaSendActivity.kt is missing: the launcher has nothing to point at")

  try:
    with open(LAUNCHER, encoding="utf-8") as handle:
      text = handle.read()
  except OSError:
    print("check-dead-intents: MediaSendLauncher.kt is missing")
    return 1

  for name, body in functions(text).items():
    if not EMPTY_RETURN.search(body):
      continue
    if name in ALLOWED_EMPTY:
      continue
    problems.append(
      "MediaSendLauncher.%s returns an empty Intent: the caller gets nothing to open" % name
    )

  if problems:
    for problem in problems:
      print(problem)
    print("%d dead entry point(s): every media entry point must open a screen." % len(problems))
    return 1

  print("media entry points all open a screen (share and addToGroupStory stay empty on purpose).")
  return 0


if __name__ == "__main__":
  sys.exit(main())
