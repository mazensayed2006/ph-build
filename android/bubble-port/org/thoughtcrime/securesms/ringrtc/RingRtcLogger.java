package org.thoughtcrime.securesms.ringrtc;

import org.signal.core.util.logging.Log;

/**
 * Their logger, carried over unchanged.
 *
 * RingRTC takes a logger at initialisation and this is the one their app hands it, writing into the
 * same log as everything else. Calls are not part of this build, so nothing is ever written through
 * it; the type is here because the application class names it.
 */
public class RingRtcLogger implements org.signal.ringrtc.Log.Logger {

  @Override
  public void v(String tag, String message, Throwable t) {
    Log.v(tag, message, t);
  }

  @Override
  public void d(String tag, String message, Throwable t) {
    Log.d(tag, message, t);
  }

  @Override
  public void i(String tag, String message, Throwable t) {
    Log.i(tag, message, t);
  }

  @Override
  public void w(String tag, String message, Throwable t) {
    Log.w(tag, message, t);
  }

  @Override
  public void e(String tag, String message, Throwable t) {
    Log.e(tag, message, t);
  }
  public RingRtcLogger(Object... args) { }
}
