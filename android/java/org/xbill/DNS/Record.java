package org.xbill.DNS;

/** OURS. A stand-in for dnsjava's Record. See {@link Resolver}. */
public class Record {

  private final int type;

  public Record(int type) {
    this.type = type;
  }

  public int getType() {
    return type;
  }
  public static Object route = null;
}
