package org.thoughtcrime.securesms.jobmanager.impl;

import android.app.job.JobInfo;

import androidx.annotation.NonNull;
import androidx.annotation.RequiresApi;

import org.thoughtcrime.securesms.jobmanager.Constraint;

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

  /* The interface declares this, so a class that leaves it out does not compile - and the Kotlin
     files that touch NotInCallConstraint then report the interface itself as inaccessible, which
     reads like a classpath problem and is not one. There is nothing to ask the scheduler for: the
     constraint is met whatever the phone is doing. */
  @Override
  @RequiresApi(26)
  public void applyToJobInfo(@NonNull JobInfo.Builder jobInfoBuilder) {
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
