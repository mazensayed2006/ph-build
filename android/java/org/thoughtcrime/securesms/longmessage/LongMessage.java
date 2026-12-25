package org.thoughtcrime.securesms.longmessage;

import androidx.annotation.NonNull;

import org.thoughtcrime.securesms.database.model.MessageRecord;

/**
 * OURS. A message too long for a bubble, kept with the record it came from so the long-message
 * screen can show the whole text and still know who sent it, when, and what state it is in.
 *
 * Their class is a thin wrapper around the record for exactly that reason: the screen draws the
 * body at full length and hands the same record to [ConversationItemFooter], so the date, the tick
 * and the timer on that screen are the ones the bubble would have shown.
 */
public class LongMessage {

  private final MessageRecord messageRecord;

  public LongMessage(@NonNull MessageRecord messageRecord) {
    this.messageRecord = messageRecord;
  }

  public @NonNull MessageRecord getMessageRecord() {
    return messageRecord;
  }

  /**
   * The whole text, which is what the long-message screen draws.
   *
   * It was a stand-in that returned an empty string, so the screen opened on a blank bubble with a
   * footer under it: the record was there the whole time and nothing read its body. Their version
   * returns the record's display body; this app has no media placeholder to render, so the body the
   * store holds is the body to show.
   */
  public @NonNull CharSequence getFullBody() {
    return messageRecord.getBody();
  }
}
