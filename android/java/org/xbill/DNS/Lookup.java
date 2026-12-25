package org.xbill.DNS;

/**
 * OURS. A stand-in for dnsjava's Lookup. See {@link Resolver}.
 *
 * {@link #run()} answers with no records, which is what a resolver that finds nothing reports. The
 * caller treats that as "no address" and moves on.
 */
public class Lookup {

  public Lookup(String hostname) {
  }

  public void setResolver(Resolver resolver) {
  }

  public void setHostsFileParser(Object parser) {
  }

  public Record[] run() {
    return null;
  }
  public Lookup(Object... args) { }
}
