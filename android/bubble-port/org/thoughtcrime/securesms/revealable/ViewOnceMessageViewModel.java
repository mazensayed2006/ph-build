package org.thoughtcrime.securesms.revealable;

import androidx.annotation.NonNull;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;

import org.thoughtcrime.securesms.database.model.MessageRecord;

import java.util.Optional;

/**
 * OURS. A stand-in for ViewOnceMessageViewModel, which this tree does not carry.
 *
 * Theirs answers whether the one-time message is still there to open, which the screen uses to show
 * the picture or to close itself. The shape is theirs; nothing is looked up yet.
 */
public class ViewOnceMessageViewModel extends ViewModel {

  public @NonNull LiveData<Optional<MessageRecord>> getMessage() { return null; }

  /** Theirs: how the screen hands the message id and the repository to the view model. */
  public static class Factory implements ViewModelProvider.Factory {

    public Factory(long messageId, @NonNull ViewOnceMessageRepository repository) { }

    @Override
    public @NonNull <T extends ViewModel> T create(@NonNull Class<T> modelClass) {
      throw new UnsupportedOperationException("the one-time message screen keeps no view model yet");
    }
  }
}
