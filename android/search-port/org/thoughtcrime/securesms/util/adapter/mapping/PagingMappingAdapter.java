package org.thoughtcrime.securesms.util.adapter.mapping;

import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.signal.paging.PagingController;
import org.signal.core.ui.util.ViewUtil;

/**
 * A specialized {@link MappingAdapter} backed by a {@link PagingController}.
 */
public class PagingMappingAdapter<Key> extends MappingAdapter {

  private PagingController<Key> pagingController;

  public PagingMappingAdapter() {
    this(1, ViewUtil.dpToPx(100));
  }

  public PagingMappingAdapter(int placeHolderWidth, int placeHolderHeight) {
    registerFactory(Placeholder.class, parent -> {
      View view = new FrameLayout(parent.getContext());
      view.setLayoutParams(new FrameLayout.LayoutParams(placeHolderWidth, placeHolderHeight));
      return new MappingViewHolder.SimpleViewHolder<>(view);
    });
  }

  public void setPagingController(@Nullable PagingController<Key> pagingController) {
    this.pagingController = pagingController;
  }

  @Override
  public @Nullable MappingModel<?> getItem(int position) {
    if (pagingController != null) {
      pagingController.onDataNeededAroundIndex(position);
    }

    if (position >= 0 && position < super.getCurrentList().size()) {
      return super.getItem(position);
    } else {
      return null;
    }
  }

  public boolean isAvailableAround(int position) {
    int start = position - 10;
    int end   = position + 10;

    if (isRangeAvailable(start, end)) {
      return true;
    } else {
      getItem(position);
      return false;
    }
  }

  protected final boolean isRangeAvailable(int start, int end) {
    if (end <= start || start >= getItemCount() || end <= 0) {
      return false;
    }

    int clampedStart = Math.max(0, start);
    int clampedEnd   = Math.min(getItemCount(), end);

    for (int i = clampedStart; i < clampedEnd; i++) {
      if (super.getItem(i) == null) {
        return false;
      }
    }

    return true;
  }

  /**
   * OURS (30/12): THE VIEW TYPE DOES NOT ASK FOR DATA.
   *
   * `getItem` issues `onDataNeededAroundIndex` so that binding a row near the edge of the loaded
   * window pages the next one in. `getItemViewType` called `getItem`, so the list asked for a page
   * every time it resolved a type - which happens for far more positions than are ever bound, on the
   * main thread, inside layout. It is one of the stacks MainThreadWatch caught at 1.5-2.0s.
   *
   * The type only needs to know whether an item is there and what class it is, so this reads it
   * without the request. The request still happens where it was meant to: on bind, through `getItem`.
   */
  private @Nullable MappingModel<?> peekItem(int position) {
    if (position >= 0 && position < super.getCurrentList().size()) {
      return super.getItem(position);
    }
    return null;
  }

  @Override
  public int getItemViewType(int position) {
    MappingModel<?> item = peekItem(position);
    if (item == null) {
      //noinspection ConstantConditions
      return itemTypes.get(Placeholder.class);
    }

    Integer type = itemTypes.get(item.getClass());
    if (type != null) {
      return type;
    }
    throw new AssertionError("No view holder factory for type: " + item.getClass());
  }

  public boolean hasItem(int position) {
    return getItem(position) != null;
  }

  protected static class Placeholder implements MappingModel<Placeholder> {
    @Override
    public boolean areItemsTheSame(@NonNull Placeholder newItem) {
      return false;
    }

    @Override
    public boolean areContentsTheSame(@NonNull Placeholder newItem) {
      return false;
    }
  }
}
