package org.thoughtcrime.securesms.reactions;

import androidx.annotation.NonNull;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;

import org.thoughtcrime.securesms.database.model.MessageId;

import java.util.List;

import io.reactivex.rxjava3.core.Observable;

/**
 * OURS. A stand-in for ReactionsViewModel, which this tree does not carry.
 *
 * Their view model groups the reactions on a message into one count per emoji. The shape is theirs:
 * an Observable of those counts, the removal, and a factory the fragment builds with the repository
 * and the message. The counting itself is not here yet.
 */
public class ReactionsViewModel extends ViewModel {

  public ReactionsViewModel(@NonNull ReactionsRepository repository, @NonNull MessageId messageId) { }

  public @NonNull Observable<List<EmojiCount>> getEmojiCounts() { return Observable.never(); }

  public void removeReactionEmoji() { }

  /** Theirs: how the fragment hands the repository and the message to the view model. */
  public static final class Factory implements ViewModelProvider.Factory {

    public Factory(@NonNull ReactionsRepository repository, @NonNull MessageId messageId) { }

    @Override
    public @NonNull <T extends ViewModel> T create(@NonNull Class<T> modelClass) {
      throw new UnsupportedOperationException("the reactions sheet keeps no view model yet");
    }
  }
}
