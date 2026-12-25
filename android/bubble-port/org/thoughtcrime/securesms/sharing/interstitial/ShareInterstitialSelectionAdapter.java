package org.thoughtcrime.securesms.sharing.interstitial;

import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import org.thoughtcrime.securesms.recipients.Recipient;

import java.util.List;

/**
 * OURS. A stand-in for ShareInterstitialSelectionAdapter, which this tree does not carry.
 *
 * The strip of people a share is going to. It is a real adapter so the recycler accepts it, and it
 * takes the list the way theirs does; no row is drawn yet.
 */
public class ShareInterstitialSelectionAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

  public void submitList(@NonNull List<Recipient> recipients, @NonNull Runnable onCommit) { }

  @Override
  public @NonNull RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
    throw new UnsupportedOperationException("the share sheet draws no recipients yet");
  }

  @Override
  public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) { }

  @Override
  public int getItemCount() { return 0; }
}
