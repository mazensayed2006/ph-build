package org.thoughtcrime.securesms.longmessage;

import androidx.annotation.NonNull;

import org.thoughtcrime.securesms.database.model.MessageRecord;

/**
 * OURS. A stand-in for LongMessage, which this tree does not carry.
 *
 * Theirs is a message too long for a bubble, kept with the record it came from so the long-message
 * screen can show the whole text and still know who sent it.
 */
public class LongMessage {

  private final MessageRecord messageRecord;

  public LongMessage(@NonNull MessageRecord messageRecord) {
    this.messageRecord = messageRecord;
  }

  public @NonNull MessageRecord getMessageRecord() {
    return messageRecord;
  }

  /** Theirs: the whole text, which is what the long message screen draws. */
  public @NonNull CharSequence getFullBody() {
    return "";
  }
}
