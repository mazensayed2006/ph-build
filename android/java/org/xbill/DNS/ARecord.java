package org.xbill.DNS;

import java.net.InetAddress;

/** OURS. A stand-in for dnsjava's ARecord. See {@link Resolver}. */
public class ARecord extends Record {

  private final InetAddress address;

  public ARecord(InetAddress address) {
    super(Type.A);
    this.address = address;
  }

  public InetAddress getAddress() {
    return address;
  }
}
