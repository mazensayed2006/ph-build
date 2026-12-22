package org.thoughtcrime.securesms.sharing.interstitial;

import androidx.annotation.NonNull;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;

import org.thoughtcrime.securesms.linkpreview.LinkPreview;
import org.thoughtcrime.securesms.recipients.Recipient;
import org.thoughtcrime.securesms.sharing.MultiShareSender;

import java.util.List;
import java.util.function.Consumer;

/**
 * OURS. A stand-in for ShareInterstitialViewModel, which this tree does not carry.
 *
 * Theirs holds the people a share is going to, the draft text and the link preview, and sends when
 * the sheet is confirmed. The shape is theirs; nothing is sent from here yet.
 */
public class ShareInterstitialViewModel extends ViewModel {

  public @NonNull LiveData<List<Recipient>> getRecipients() { return null; }

  public @NonNull LiveData<Boolean> hasDraftText() { return null; }

  public void onDraftTextChanged(@NonNull String text) { }

  public void onLinkPreviewChanged(LinkPreview linkPreview) { }

  public void send(@NonNull Consumer<MultiShareSender.MultiShareSendResultCollection> results) { }

  /** Theirs: how the sheet hands the share arguments to the view model. */
  public static class Factory implements ViewModelProvider.Factory {

    public Factory(Object... args) { }

    @Override
    public @NonNull <T extends ViewModel> T create(@NonNull Class<T> modelClass) {
      throw new UnsupportedOperationException("the share sheet keeps no view model yet");
    }
  }
}
