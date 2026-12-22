package org.thoughtcrime.securesms.mediaoverview;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;

import org.thoughtcrime.securesms.database.loaders.MediaLoader;

/**
 * OURS. A stand-in for MediaOverviewPageFragment, which this tree does not carry.
 *
 * One pager page of the media overview: theirs lists the media of one type and can either follow the
 * toolbar's grid setting or stay on the detail list. The page itself is not drawn here yet.
 */
public class MediaOverviewPageFragment extends Fragment {

  /** Whether a page follows the toolbar's grid switch or is pinned to one layout. */
  public enum GridMode {
    FOLLOW_MODEL,
    FIXED_DETAIL
  }

  public static @NonNull Fragment newInstance(long threadId,
                                              @NonNull MediaLoader.MediaType mediaType,
                                              @NonNull GridMode gridMode)
  {
    return new MediaOverviewPageFragment();
  }
}
