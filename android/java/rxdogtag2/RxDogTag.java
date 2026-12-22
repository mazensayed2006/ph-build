package rxdogtag2;

/**
 * OURS. A stand-in for RxDogTag, which this build does not carry.
 *
 * Their app installs it once at startup so an undelivered Rx error reports where the subscription
 * was made. It changes no behaviour of the streams themselves, so the stand-in does nothing.
 */
public final class RxDogTag {

  private RxDogTag() {}

  public static void install() {
  }
  public static <T> T install(Object... args) { return null; }
}
