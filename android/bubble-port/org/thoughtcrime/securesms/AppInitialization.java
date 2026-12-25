package org.thoughtcrime.securesms;

import android.content.Context;

/**
 * OURS. Their first-launch hooks.
 *
 * Their version seeds an avatar, a default conversation length and the rest of the first-run
 * state. This app has one conversation and no address book, so both hooks do nothing; they stay
 * because ApplicationContext calls them and a missing class is a build error, not a quiet no-op.
 */
public final class AppInitialization {

  private AppInitialization() { }

  public static void onFirstEverAppLaunch(Context context) { }

  public static void onRepairFirstEverAppLaunch(Context context) { }
}
