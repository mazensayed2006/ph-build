package org.thoughtcrime.securesms.messagerequests;

import androidx.annotation.NonNull;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;

import org.signal.core.models.recipients.RecipientId;
import org.thoughtcrime.securesms.recipients.Recipient;

/**
 * OURS. A stand-in for CalleeMustAcceptMessageRequestViewModel, which this tree does not carry.
 *
 * Theirs answers who is asking to message, so the screen can name them. The shape is theirs; nothing
 * is looked up yet.
 */
public class CalleeMustAcceptMessageRequestViewModel extends ViewModel {

  public @NonNull LiveData<Recipient> getRecipient() { return null; }

  /** Theirs: how the screen hands the recipient id to the view model. */
  public static class Factory implements ViewModelProvider.Factory {

    public Factory(@NonNull RecipientId recipientId) { }

    @Override
    public @NonNull <T extends ViewModel> T create(@NonNull Class<T> modelClass) {
      throw new UnsupportedOperationException("the message request screen keeps no view model yet");
    }
  }
}
