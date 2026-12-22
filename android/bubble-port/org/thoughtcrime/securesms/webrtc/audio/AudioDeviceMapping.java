package org.thoughtcrime.securesms.webrtc.audio;

import android.media.AudioDeviceInfo;

/**
 * OURS. Their mapping from the platform's device type to the names the audio shim compares.
 *
 * The types are the ones the shim asks about: a speaker, the earpiece, and bluetooth. Anything
 * else answers the earpiece, which is what a phone falls back to when nothing is plugged in.
 */
public final class AudioDeviceMapping {

  private AudioDeviceMapping() { }

  public static SignalAudioManager.AudioDevice fromPlatformType(int type) {
    switch (type) {
      case AudioDeviceInfo.TYPE_BUILTIN_SPEAKER:
        return SignalAudioManager.AudioDevice.SPEAKER_PHONE;
      case AudioDeviceInfo.TYPE_BLUETOOTH_A2DP:
      case AudioDeviceInfo.TYPE_BLUETOOTH_SCO:
        return SignalAudioManager.AudioDevice.BLUETOOTH;
      default:
        return SignalAudioManager.AudioDevice.EARPIECE;
    }
  }
}
