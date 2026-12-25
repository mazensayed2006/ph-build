package org.thoughtcrime.securesms.longmessage;

import androidx.annotation.NonNull;

import org.thoughtcrime.securesms.database.SignalDatabase;
import org.thoughtcrime.securesms.database.model.MessageRecord;

import java.util.Optional;

/**
 * OURS. The one lookup the long-message screen needs: the message behind the "read more" row.
 *
 * It was an empty stand-in with two constructors and no methods, so the screen had nothing to ask
 * and the view model could only throw. Their version reads the message out of the store by id; this
 * tree has one merged message table, so the id is enough and the `isMms` flag their signature
 * carries has nothing left to choose between.
 */
public class LongMessageRepository {

  public LongMessageRepository() { }

  public LongMessageRepository(Object... args) { }

  /**
   * The message, or empty when the store no longer holds it - deleted on either side, expired, or a
   * row this build never wrote. The screen shows "unable to find message" for empty rather than
   * crashing, which is the branch it already has.
   */
  public @NonNull Optional<LongMessage> getMessage(long messageId) {
    MessageRecord record = SignalDatabase.messages().getMessageRecordOrNull(messageId);

    if (record == null) {
      return Optional.empty();
    }

    return Optional.of(new LongMessage(record));
  }
}
