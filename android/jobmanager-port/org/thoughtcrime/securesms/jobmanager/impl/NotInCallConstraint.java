package org.thoughtcrime.securesms.jobmanager.impl;

/*
 * OURS, not theirs. Their version asks the live call service whether a call is connected, and this app has
 * no calls at all. The class and its one static entry point stay because the media attachment code asks
 * "can I send this now" through it, and the honest answer in an app without calls is always yes.
 */
public final class NotInCallConstraint {

  private NotInCallConstraint() {}

  public static boolean isNotInConnectedCall() {
    return true;
  }
}
