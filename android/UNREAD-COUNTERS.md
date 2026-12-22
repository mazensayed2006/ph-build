# Unread: a dot outside, a count inside

The rule, as he set it:

- **The launcher icon gets a dot, never a number.** `setShowBadge(true)` with no `setNumber`. A
  number on the icon would read as a messenger at a glance, and this app is a maintenance tool to
  anyone looking at the home screen. The dot says "something wants attention" and nothing more.
- **Inside the app, each chat carries its own unread count**, and the count goes to zero the moment
  the chat is opened and read.

## What that means for the code

| place | what it shows | how |
| --- | --- | --- |
| the icon | a dot | `NotificationChannel.setShowBadge(true)`, and never `setNumber` on any notification |
| the chat list / the chat row | a count per conversation | the number of messages newer than the last read marker for that conversation |
| opening a chat | that count becomes zero | the read marker moves to the newest message when the thread is on screen |

## How it gets proven

On the emulator, with the app closed:

1. a message arrives → screenshot of the launcher icon showing a **dot** and no digit;
2. open the app → screenshot of the chat row showing the **count**;
3. open the chat → screenshot of the count gone.

A screenshot per state. "It works" without the picture is not the answer.
