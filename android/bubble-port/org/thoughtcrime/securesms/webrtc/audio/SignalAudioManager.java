package org.thoughtcrime.securesms.webrtc.audio;

/**
 * OURS. The device names their audio stack sorts a call's sound into.
 *
 * Calls were cut from this app, but the voice note player still asks this file's neighbours which
 * device the sound is going to, and those neighbours name the enum. So the enum stays, and the
 * class holds nothing else.
 */
public final class SignalAudioManager {

  private SignalAudioManager() { }

  public enum AudioDevice {
    EARPIECE,
    SPEAKER_PHONE,
    BLUETOOTH
  }
}
