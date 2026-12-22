package org.thoughtcrime.securesms.reactions;

import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.List;

/**
 * OURS. A stand-in for ReactionViewPagerAdapter, which this tree does not carry.
 *
 * It is a real adapter so the pager accepts it, and it answers the four calls the reactions sheet
 * makes: one count per tab, a list to show, the position that may scroll, and the click that removes
 * the reaction. Their own adapter draws a recipient list per tab from layouts this tree has not
 * ported; nothing here draws anything yet.
 */
public class ReactionViewPagerAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

  /** Theirs: the click that takes the reaction off the message. */
  public interface EventListener {
    void onClick();
  }

  public ReactionViewPagerAdapter(@NonNull EventListener listener, boolean isGroupTerminated) { }

  public EmojiCount getEmojiCount(int position) { return null; }

  public void enableNestedScrollingForPosition(int position) { }

  public void submitList(List<EmojiCount> counts) { }

  @Override
  public @NonNull RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
    throw new UnsupportedOperationException("the reactions sheet has no rows of its own yet");
  }

  @Override
  public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) { }

  @Override
  public int getItemCount() { return 0; }
}
