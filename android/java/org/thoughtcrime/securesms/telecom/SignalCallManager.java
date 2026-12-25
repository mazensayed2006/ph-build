package org.thoughtcrime.securesms.telecom;

import android.os.ResultReceiver;

/**
 * OURS. A stand-in for SignalCallManager, which this tree does not carry.
 *
 * Calls are not in this build: the app has no calling screen and no call service. The composer and
 * the link preview ask whether a call is running before they play or open something, so the answer
 * is "no" and the two starters do nothing.
 */
public class SignalCallManager {

  public void isCallActive(ResultReceiver receiver) { }

  public void startOutgoingAudioCall(Object recipient) { }

  public void startPreJoinCall(Object... args) { }

  public SignalCallLinkManager getCallLinkManager() { return new SignalCallLinkManager(); }
}
