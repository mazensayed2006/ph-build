package org.thoughtcrime.securesms.giph.mp4;

/**
 * OURS. A stand-in for GiphyMp4Repository, which this tree does not carry.
 *
 * Named by a file that was ported, so it has to exist for the build to get past it. It has no
 * members yet: the next build names the ones the call sites use.
 */
public class GiphyMp4Repository {
  public GiphyMp4Repository(Object... args) { }

  public void saveToBlob(@androidx.annotation.NonNull org.thoughtcrime.securesms.giph.model.GiphyImage image,
                         @androidx.annotation.NonNull java.util.function.Consumer<org.thoughtcrime.securesms.giph.mp4.GiphyMp4SaveResult> callback) { }
}
