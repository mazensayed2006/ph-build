package org.thoughtcrime.securesms.jobmanager.impl;

import androidx.annotation.NonNull;

/*
 * OURS, not theirs. Their version asks the live call service whether a call is connected, and this app has
 * no calls at all. The class and its one static entry point stay because the media attachment code asks
 * "can I send this now" through it, and the honest answer in an app without calls is always yes.
 */
public final class NotInCallConstraint implements Constraint {

  public static final String KEY = "NotInCallConstraint";

  private NotInCallConstraint() {}

  @Override
  public boolean isMet() {
    return isNotInConnectedCall();
  }

  @Override
  public @NonNull String getFactoryKey() {
    return KEY;
  }

  public static boolean isNotInConnectedCall() {
    return true;
  }

  /** The factory the job manager registers under [KEY]. */
  public static final class Factory implements Constraint.Factory<NotInCallConstraint> {
    @Override
    public @NonNull NotInCallConstraint create() {
      return new NotInCallConstraint();
    }
  }
}
