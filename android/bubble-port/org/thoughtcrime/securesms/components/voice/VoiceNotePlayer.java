package org.thoughtcrime.securesms.components.voice;

/**
 * OURS. A stand-in for VoiceNotePlayer, which this tree does not carry.
 *
 * Named by a file that was ported, so it has to exist for the build to get past it. It has no
 * members yet: the next build names the ones the call sites use.
 */
public class VoiceNotePlayer {
  public VoiceNotePlayer(Object... args) { }

  public void addListener(Object a0) { }

  public void clearMediaItems() { }

  public Object getCurrentMediaItem() { return null; }

  public Object getCurrentMediaItemIndex() { return null; }

  public Object getMediaItemAt(int a0) { return null; }

  public Object getMediaItemCount() { return null; }

  public Object getPlayWhenReady() { return null; }

  public Object getPlaybackParameters() { return null; }

  public Object getPlaybackState() { return null; }

  public void release() { }

  public void removeMediaItem(int a0) { }

  public Object seekTo(int a0, int a1) { return null; }

  public void setPlayWhenReady(boolean a0) { }

  public void setPlaybackParameters(Object a0) { }

  public void stop() { }
}
