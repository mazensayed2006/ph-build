package org.thoughtcrime.securesms.components.voice;

/**
 * OURS. A stand-in for VoiceNotePlayerCallback, which this tree does not carry.
 *
 * Named by a file that was ported, so it has to exist for the build to get past it. It has no
 * members yet: the next build names the ones the call sites use.
 */
public class VoiceNotePlayerCallback {
  public VoiceNotePlayerCallback(Object... args) { }

  public Object loadMoreVoiceNotes() { return null; }
}
