package android.os;

/**
 * Stub for the host-side javac pass (`check-java-compile.sh`). The real class is on the phone; this
 * only has to exist so a file that asks "am I on the main thread?" compiles off-device.
 */
public class Looper {
  private static final Looper MAIN = new Looper();

  public static Looper myLooper() { return MAIN; }

  public static Looper getMainLooper() { return MAIN; }

  public static void prepare() { }

  public static void loop() { }
}
