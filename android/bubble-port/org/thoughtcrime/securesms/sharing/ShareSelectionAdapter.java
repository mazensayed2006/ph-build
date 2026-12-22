package org.thoughtcrime.securesms.sharing;

import org.thoughtcrime.securesms.R;
import org.thoughtcrime.securesms.util.adapter.mapping.MappingAdapter;

/**
 * OURS. The strip of people a share is going to. Theirs maps the model to the row that draws one
 * person; that row is not ported yet, so the mapping is registered with a factory that builds nothing.
 */
public class ShareSelectionAdapter extends MappingAdapter {
  public ShareSelectionAdapter() {
    registerFactory(ShareSelectionMappingModel.class,
                    ShareSelectionViewHolder.createFactory(R.layout.share_contact_selection_item));
  }

  /** OURS: the row factory their mapping registers. */
  public static class ShareSelectionViewHolder {

    public static org.thoughtcrime.securesms.util.adapter.mapping.Factory<ShareSelectionMappingModel> createFactory(int layout) {
      return null;
    }
  }
}
