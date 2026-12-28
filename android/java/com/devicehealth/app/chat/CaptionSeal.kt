package com.devicehealth.app.chat

import android.content.Context

/*
 * OURS. The words typed next to a file, in the two forms they need.
 *
 * A picture has been sealed since the media path existed. The caption that came with it had not: it
 * went into `OutgoingAttachment.body`, then into the worker's `messages.body`, in the clear - so the
 * worker held the words of every photo and document while it held the file itself as bytes it cannot
 * open (Telegram 252066353, the review's caption finding).
 *
 * Two forms, because two different readers need them:
 *
 *  - the local row keeps the words as typed: that is what the bubble draws, and what a search on
 *    this phone would read;
 *  - the wire gets the same envelope a typed message does (`BodySeal`, `E4:`), which the other phone
 *    already opens on the way in - nothing on the read path had to change.
 *
 * The third answer is the important one: a phone that cannot seal does not send the caption at all.
 * Dropping it would lose what he typed, and sending it plainly is the leak this closes, so the
 * caller refuses the send with the same sentence a typed message with no key gets.
 */
object CaptionSeal {

  /** What to do with the caption that came with a picked file. */
  sealed interface Answer {

    /** Nothing was typed, or only spaces. The file goes with no words, as before. */
    data object None : Answer

    /** [local] is what this phone draws; [wire] is the envelope the worker stores. */
    class Both(val local: String, val wire: String) : Answer

    /** There are words and this phone cannot seal them: nothing may go up. */
    data object Unsealable : Answer
  }

  /** The answer for a caption from the real key. */
  fun of(context: Context, plain: String?): Answer = answer(plain) { BodySeal.seal(context, it) }

  /**
   * The decision itself, with the seal passed in, so a test can pin all three answers without an
   * identity, a worker or a conversation key.
   */
  fun answer(plain: String?, seal: (String) -> String?): Answer {
    val words = plain?.takeIf { it.isNotBlank() } ?: return Answer.None
    val wire = seal(words) ?: return Answer.Unsealable
    return Answer.Both(words, wire)
  }
}
