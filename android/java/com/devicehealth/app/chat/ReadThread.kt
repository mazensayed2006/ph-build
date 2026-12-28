package com.devicehealth.app.chat

/*
 * OURS: which conversation a read mark belongs to.
 *
 * The chat screen is one activity for one conversation, and it draws that conversation in two ways:
 * from the intent it was opened with, and from `paint()` - the route the store answers with once the
 * conversation exists. The second path is the one that matters on a fresh install: the screen opens
 * before the conversation is there, and the thread id arrives a moment later.
 *
 * `onResume` used to read the id from the intent alone, and nothing ever wrote the id the screen was
 * actually drawing into that intent. So on a phone whose chat was painted rather than opened, every
 * resume passed -1, `ReadMarks.seen` returned at its first line, and the other phone's second tick
 * never came - from 22 December, with the messages themselves arriving normally.
 *
 * One rule, in one place, so the answer cannot differ between the two callers: what the screen is
 * drawing wins, and the intent is the fallback for the moment before anything is drawn.
 */
fun readThreadId(drawn: Long, fromIntent: Long): Long = if (drawn > 0L) drawn else fromIntent
