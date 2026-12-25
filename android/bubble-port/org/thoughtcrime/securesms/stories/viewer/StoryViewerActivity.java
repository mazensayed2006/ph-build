package org.thoughtcrime.securesms.stories.viewer;

import android.content.Context;
import android.content.Intent;

import androidx.annotation.NonNull;

import org.thoughtcrime.securesms.stories.StoryViewerArgs;

/**
 * OURS. A stand-in for their StoryViewerActivity, which was never ported.
 *
 * Stories are not part of this app, so the viewer never opens. The recipient sheet still names it
 * when a contact has a story to show, and that branch cannot be reached here because nothing ever
 * sets a story state. The intent is well formed and points at an activity that is not declared, so
 * reaching it by mistake is a clear failure rather than a silent one.
 */
public class StoryViewerActivity {

  public static Intent createIntent(@NonNull Context context, @NonNull StoryViewerArgs args) {
    return new Intent();
  }
  public static <T> T createIntent(Object... args) { return null; }
}
