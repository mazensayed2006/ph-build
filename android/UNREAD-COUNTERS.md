# Unread: a dot outside, a dot inside, and no numbers anywhere

The app has **one conversation**. There is no chat list, so there is no per-chat count to keep.

- **The launcher icon gets a dot, never a number.** `setShowBadge(true)` and no `setNumber` on any
  notification. A number on the icon reads as a messenger at a glance, and this app is a
  maintenance tool to anyone looking at the home screen.
- **The conversation carries a dot too**, on the row that opens it, while a message is unread.
- **Both go away when he opens the conversation.**

There is no digit anywhere in either place. This is separate from the tap stopwatch, which is a
performance instrument and lives in its own note.

## How it gets proven

On the emulator, with the app closed:

1. a message arrives -> screenshot of the launcher icon showing a **dot**, no digit;
2. open the app -> screenshot of the conversation row showing its **dot**;
3. open the conversation -> screenshot of both dots gone.

A screenshot per state. "It works" without the picture is not the answer.
