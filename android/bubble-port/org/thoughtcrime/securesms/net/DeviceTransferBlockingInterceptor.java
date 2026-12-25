package org.thoughtcrime.securesms.net;

import androidx.annotation.NonNull;

import org.signal.core.util.concurrent.SignalExecutors;
import org.signal.core.util.logging.Log;
import org.thoughtcrime.securesms.dependencies.AppDependencies;
import org.thoughtcrime.securesms.keyvalue.SignalStore;

import java.io.IOException;

import okhttp3.Interceptor;
import okhttp3.Protocol;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Provide a way to block network access while performing a device transfer.
 */
public final class DeviceTransferBlockingInterceptor implements Interceptor {

  private static final String TAG = Log.tag(DeviceTransferBlockingInterceptor.class);

  private static final DeviceTransferBlockingInterceptor INSTANCE = new DeviceTransferBlockingInterceptor();

  /**
   * OURS: the transfer flag, read on first use rather than when this class is loaded.
   *
   * Their version is a Dagger singleton built when the network module is built, long after the store
   * is open. This port made it a static field whose initializer reads
   * `SignalStore.misc().isOldDeviceTransferLocked()` - so loading the class reads the key/value store,
   * and the class is loaded by the first screen of the process:
   *
   *   PassphraseRequiredActivity.onCreate -> AppDependencies.getSignalServiceNetworkAccess()
   *     -> new SignalServiceNetworkAccess() -> DeviceTransferBlockingInterceptor.getInstance()
   *     -> <clinit> -> new DeviceTransferBlockingInterceptor() -> SignalStore.misc() -> instance!! NPE
   *
   * `SignalStore.misc` is `instance!!`, and `instance` is set by `SignalStore.init`, which this app
   * runs on a background thread (StoreInit) so the first page opens immediately. On a cold start the
   * screen therefore reads the store before it exists: NullPointerException inside a static
   * initializer, which the JVM then never retries - every later load throws NoClassDefFoundError
   * ("Could not initialize class DeviceTransferBlockingInterceptor") and every request through the
   * network access fails for the rest of the process. The app has to be force-stopped.
   *
   * A null here means "not read yet". The read happens on the first request instead, by which time
   * the store is open, and a store that still refuses the read is treated as "no transfer in
   * progress" - which is what it means: nothing has started a transfer.
   */
  private volatile Boolean blockNetworking;

  public static DeviceTransferBlockingInterceptor getInstance() {
    return INSTANCE;
  }

  public DeviceTransferBlockingInterceptor() { }

  private boolean shouldBlockNetwork() {
    Boolean current = blockNetworking;
    if (current == null) {
      current = readTransferFlag();
      blockNetworking = current;
    }
    return current;
  }

  private static boolean readTransferFlag() {
    try {
      return SignalStore.misc().isOldDeviceTransferLocked();
    } catch (Throwable t) {
      Log.w(TAG, "The device-transfer flag is not readable; assuming no transfer is in progress.", t);
      return false;
    }
  }

  @Override
  public @NonNull Response intercept(@NonNull Chain chain) throws IOException {
    if (!shouldBlockNetwork()) {
      return chain.proceed(chain.request());
    }

    Log.w(TAG, "Preventing request because in transfer mode.");
    return new Response.Builder().request(chain.request())
                                 .protocol(Protocol.HTTP_1_1)
                                 .receivedResponseAtMillis(System.currentTimeMillis())
                                 .message("")
                                 .body(ResponseBody.create(null, ""))
                                 .code(555)
                                 .build();
  }

  public boolean isBlockingNetwork() {
    return shouldBlockNetwork();
  }

  public void blockNetwork() {
    blockNetworking = true;
    AppDependencies.resetNetwork();
  }

  public void unblockNetwork() {
    blockNetworking = false;
    AppDependencies.resetNetwork();
  }
}
