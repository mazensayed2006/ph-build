package org.thoughtcrime.securesms.groups.ui;

/**
 * OURS. A stand-in for RemoveFromGroupDialog, which this tree does not carry.
 *
 * Named by a file that was ported, so it has to exist for the build to get past it. It has no
 * members yet: the next build names the ones the call sites use.
 */
public class RemoveFromGroupDialog {
  public static void show(android.content.Context activity,
                          androidx.lifecycle.Lifecycle lifecycle,
                          String displayName,
                          String groupTitle,
                          boolean linkActive,
                          boolean isAdmin,
                          @androidx.annotation.NonNull java.util.function.Consumer<Boolean> onRemove) { }
}
