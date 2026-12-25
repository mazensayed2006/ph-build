package org.thoughtcrime.securesms;

/* the new registration module is not in this app; every registration route goes to our own screen */


import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;

import androidx.annotation.IdRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import org.signal.core.util.AppForegroundObserver;
import org.signal.core.util.logging.Log;
import org.signal.core.util.tracing.Tracer;
import org.thoughtcrime.securesms.clockskew.ClockSkewActivity;
import org.thoughtcrime.securesms.clockskew.ClockSkewDetector;
import org.thoughtcrime.securesms.dependencies.AppDependencies;
import org.thoughtcrime.securesms.keyvalue.SignalStore;
import org.thoughtcrime.securesms.push.SignalServiceNetworkAccess;
import org.thoughtcrime.securesms.service.KeyCachingService;
import org.thoughtcrime.securesms.util.AppStartup;

import java.util.Locale;

public abstract class PassphraseRequiredActivity extends BaseActivity implements MasterSecretListener {
  private static final String TAG = Log.tag(PassphraseRequiredActivity.class);

  public static final String LOCALE_EXTRA      = "locale_extra";
  public static final String NEXT_INTENT_EXTRA = "next_intent";

  private static final int STATE_NORMAL     = 0;
  private static final int STATE_CLOCK_SKEW = 1;

  private SignalServiceNetworkAccess networkAccess;
  private BroadcastReceiver          clearKeyReceiver;

  @Override
  protected final void onCreate(Bundle savedInstanceState) {
    Tracer.getInstance().start(Log.tag(getClass()) + "#onCreate()");
    AppStartup.getInstance().onCriticalRenderEventStart();
    this.networkAccess = AppDependencies.getSignalServiceNetworkAccess();
    onPreCreate();

    routeApplicationState();

    super.onCreate(savedInstanceState);

    if (!isFinishing()) {
      initializeClearKeyReceiver();
      onCreate(savedInstanceState, true);
    }

    AppStartup.getInstance().onCriticalRenderEventEnd();
    Tracer.getInstance().end(Log.tag(getClass()) + "#onCreate()");
  }

  protected void onPreCreate() {}

  /** Theirs: hands the unlocked secret to the screen once the passphrase is right. */
  protected void setMasterSecret(org.thoughtcrime.securesms.crypto.MasterSecret masterSecret) {}

  /** Theirs: what a screen clears on the way out. */
  protected void cleanup() {}
  protected void onCreate(Bundle savedInstanceState, boolean ready) {}

  @Override
  protected void onDestroy() {
    super.onDestroy();
    removeClearKeyReceiver(this);
  }

  @Override
  public void onMasterSecretCleared() {
    Log.d(TAG, "onMasterSecretCleared()");
    if (AppForegroundObserver.isForegrounded()) routeApplicationState();
    else                                        finish();
  }

  protected <T extends Fragment> T initFragment(@IdRes int target,
                                                @NonNull T fragment)
  {
    return initFragment(target, fragment, null);
  }

  protected <T extends Fragment> T initFragment(@IdRes int target,
                                                @NonNull T fragment,
                                                @Nullable Locale locale)
  {
    return initFragment(target, fragment, locale, null);
  }

  protected <T extends Fragment> T initFragment(@IdRes int target,
                                                @NonNull T fragment,
                                                @Nullable Locale locale,
                                                @Nullable Bundle extras)
  {
    Bundle args = new Bundle();
    args.putSerializable(LOCALE_EXTRA, locale);

    if (extras != null) {
      args.putAll(extras);
    }

    fragment.setArguments(args);
    getSupportFragmentManager().beginTransaction()
                               .replace(target, fragment)
                               .commitAllowingStateLoss();
    return fragment;
  }

  /**
   * OURS: the state machine Signal's screens share, cut down to the one state this app has.
   *
   * Their version decides between "create a passphrase", "prompt for it", "welcome to push",
   * "finish registering", "set your profile name", "create your PIN", transfer, restore and
   * change-number, and starts the matching screen. None of those states can be true in this app:
   * it has no Signal passphrase (nothing here ever calls MasterSecretUtil.generateMasterSecret, so
   * its first branch, "!isPassphraseInitialized", was true on every device), no Signal
   * registration, no profile-name step, no SVR PIN, no device transfer. The app's own sign-in
   * (NativeLogin) and its own PIN (PinStore/PinActivity) are what gate the screens, and they run
   * before any of these is opened.
   *
   * Keeping their machine meant every screen that inherits this class opened
   * PassphraseCreateActivity - a screen this tree does not carry and the manifest never named -
   * so the tap threw ActivityNotFoundException before the screen drew anything. That is the crash
   * he hit on Settings -> color & wallpaper, from ChatWallpaperActivity.onCreate. The same thing
   * was waiting behind the welcome-to-push, profile-name, PIN and migration branches, each of them
   * a route to a screen that is not here.
   *
   * What is left is the one state that is real: a clock far enough off that the bridge refuses the
   * request. That screen is declared in the manifest, so it opens.
   */
  private void routeApplicationState() {
    final int applicationState = getApplicationState();
    Intent    intent           = getIntentForState(applicationState);
    if (intent != null) {
      Log.d(TAG, "routeApplicationState(), intent: " + intent.getComponent());
      startActivity(intent);
      finish();
    }
  }

  private @Nullable Intent getIntentForState(int state) {
    Log.d(TAG, "routeApplicationState(), state: " + state);

    if (state == STATE_CLOCK_SKEW) {
      return ClockSkewActivity.createIntent(this);
    }

    return null;
  }

  private int getApplicationState() {
    if (ClockSkewDetector.INSTANCE.isDetected() && getClass() != ClockSkewActivity.class) {
      return STATE_CLOCK_SKEW;
    }

    return STATE_NORMAL;
  }

  private void initializeClearKeyReceiver() {
    this.clearKeyReceiver = new BroadcastReceiver() {
      @Override
      public void onReceive(Context context, Intent intent) {
        Log.i(TAG, "onReceive() for clear key event. PasswordDisabled: " + SignalStore.settings().getPassphraseDisabled() + ", ScreenLock: " + SignalStore.settings().getScreenLockEnabled());
        if (SignalStore.settings().getScreenLockEnabled() || !SignalStore.settings().getPassphraseDisabled()) {
          onMasterSecretCleared();
        }
      }
    };

    IntentFilter filter = new IntentFilter(KeyCachingService.CLEAR_KEY_EVENT);
    ContextCompat.registerReceiver(this, clearKeyReceiver, filter, KeyCachingService.KEY_PERMISSION, null, ContextCompat.RECEIVER_NOT_EXPORTED);
  }

  private void removeClearKeyReceiver(Context context) {
    if (clearKeyReceiver != null) {
      context.unregisterReceiver(clearKeyReceiver);
      clearKeyReceiver = null;
    }
  }

  /**
   * Puts an extra in {@code intent} so that {@code nextIntent} will be shown after it.
   */
  public static @NonNull Intent chainIntent(@NonNull Intent intent, @NonNull Intent nextIntent) {
    intent.putExtra(NEXT_INTENT_EXTRA, nextIntent);
    return intent;
  }
}
