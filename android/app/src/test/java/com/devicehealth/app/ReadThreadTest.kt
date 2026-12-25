package com.devicehealth.app

import com.devicehealth.app.chat.readThreadId
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Which conversation a read mark belongs to, proved here.
 *
 * The chat screen draws its conversation in two ways, and on a fresh install the second one is the
 * only one that happens: the screen opens with no thread, and `paint()` gives it one a moment later.
 * The read mark used to come from the intent alone, which never carried that id, so every resume
 * passed -1 and `ReadMarks.seen` returned at its first line - the other phone's second tick never
 * came, and nothing about it was visible in the chat.
 */
class ReadThreadTest {

  @Test
  fun theConversationBeingDrawnWins() {
    assertEquals(7L, readThreadId(7L, -1L))
    assertEquals(7L, readThreadId(7L, 7L))
    assertEquals("a painted chat with a stale intent still marks the chat on screen",
      7L, readThreadId(7L, 9L))
  }

  @Test
  fun theIntentIsTheAnswerBeforeAnythingIsDrawn() {
    assertEquals(9L, readThreadId(-1L, 9L))
  }

  @Test
  fun nothingToMarkIsStillNothing() {
    assertEquals(-1L, readThreadId(-1L, -1L))
    assertEquals(0L, readThreadId(0L, 0L))
  }
}
