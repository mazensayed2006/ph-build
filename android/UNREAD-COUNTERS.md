# Unread: a number on the arrow, a dot on the icon

The app has **one conversation**. There is no chat list, so nothing else carries a count.

- **Inside the chat, the arrow that jumps to the newest message carries the unread count**, and it
  goes when he is at the bottom of the thread. That is Signal's own behaviour, and it is the only
  place a number appears.
- **The launcher icon gets a dot, never a number.** `setShowBadge(true)` and no `setNumber` on any
  notification. A number on the icon reads as a messenger at a glance, and this app is a
  maintenance tool to anyone looking at the home screen.
- **Nowhere else carries a digit.**

This is separate from the tap stopwatch, which is a performance instrument and lives in its own note.

## How it gets proven

On the emulator, with the app closed:

1. a message arrives -> screenshot of the launcher icon showing a **dot**, no digit;
2. open the chat, scrolled up -> screenshot of the **arrow carrying the count**;
3. scroll to the bottom -> screenshot of the count gone.

A screenshot per state. "It works" without the picture is not the answer.
