package org.thoughtcrime.securesms.blocked;

import androidx.annotation.NonNull;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;

import org.thoughtcrime.securesms.recipients.Recipient;
import org.signal.core.models.recipients.RecipientId;

import io.reactivex.rxjava3.core.Observable;

/**
 * OURS. A stand-in for BlockedUsersViewModel, which this tree does not carry.
 *
 * Named by a file that was ported, so it has to exist for the build to get past it. The members
 * below are the ones the call sites name and no more: the screen reads a stream of events, asks to
 * block an account it already knows, and asks to block a bare number. Nothing here blocks anyone -
 * the real work is in the repository, and this screen is not on the first version's path.
 */
public class BlockedUsersViewModel extends ViewModel {

  public Observable<Event> getEvents() {
    return Observable.empty();
  }

  public void block(@NonNull RecipientId id) {
  }

  public void createAndBlock(@NonNull String number) {
  }

  public static class Factory implements ViewModelProvider.Factory {

    private final Object repository;

    public Factory(@NonNull Object repository) {
      this.repository = repository;
    }

    @SuppressWarnings("unchecked")
    @NonNull
    @Override
    public <T extends ViewModel> T create(@NonNull Class<T> modelClass) {
      return (T) new BlockedUsersViewModel();
    }
  }

  public static class Event {

    public enum EventType {
      BLOCK_SUCCEEDED,
      BLOCK_FAILED,
      UNBLOCK_SUCCEEDED
    }

    @NonNull
    public Recipient getRecipient() {
      return null;
    }

    @NonNull
    public String getNumber() {
      return "";
    }

    @NonNull
    public EventType getEventType() {
      return EventType.BLOCK_SUCCEEDED;
    }
  }
}
