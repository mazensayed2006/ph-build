package org.thoughtcrime.securesms.longmessage;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;

import java.util.Optional;

/**
 * OURS. A stand-in for LongMessageViewModel, which this tree does not carry.
 *
 * Theirs loads the whole message behind the "read more" row. The shape is theirs - a live optional
 * message and a factory carrying what the screen knows - and nothing is loaded yet.
 */
public class LongMessageViewModel extends ViewModel {

  public @NonNull LiveData<Optional<LongMessage>> getMessage() { return null; }

  /** Theirs: how the screen hands the application, repository, message and type to the view model. */
  public static class Factory implements ViewModelProvider.Factory {

    public Factory(@NonNull Application application,
                   @NonNull LongMessageRepository repository,
                   long messageId,
                   boolean isMms) { }

    @Override
    public @NonNull <T extends ViewModel> T create(@NonNull Class<T> modelClass) {
      throw new UnsupportedOperationException("the long message screen keeps no view model yet");
    }
  }
}
