package org.thoughtcrime.securesms.maps;

/**
 * OURS. A stand-in for LocationRetriever, which this tree does not carry.
 *
 * Named by a file that was ported, so it has to exist for the build to get past it. Members are
 * added as the call sites name them; nothing here does any work.
 */
public class LocationRetriever {

  public LocationRetriever() { }

  public LocationRetriever(Object... args) { }

  /** Theirs: where a fix lands. */
  public interface Listener {
    void onLocationReceived(android.location.Location location);
  }

  /** Theirs: what happens when no fix arrives. */
  public interface FailureListener {
    void onFailure();
  }

  public LocationRetriever(android.content.Context context,
                           Object permissionAwareActivity,
                           @androidx.annotation.NonNull Listener listener,
                           @androidx.annotation.NonNull FailureListener failureListener) { }
}
