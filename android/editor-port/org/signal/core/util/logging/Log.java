package org.signal.core.util.logging;

import android.util.Log;

/** Their logger's shape, on top of android.util.Log. Ours: core:util is not in this app. */
public final class Log {
  public static String tag(Class<?> c) { return c.getSimpleName(); }
  public static void d(String tag, String msg) { android.util.Log.d(tag, msg); }
  public static void i(String tag, String msg) { android.util.Log.i(tag, msg); }
  public static void w(String tag, String msg) { android.util.Log.w(tag, msg); }
  public static void e(String tag, String msg) { android.util.Log.e(tag, msg); }
  public static void e(String tag, String msg, Throwable t) { android.util.Log.e(tag, msg, t); }
}
