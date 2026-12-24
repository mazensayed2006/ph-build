package org.xbill.DNS;

/**
 * OURS. A stand-in for dnsjava's Resolver, which this build does not carry.
 *
 * The one caller asks a named DNS server for a host's addresses, and it is only reached when the
 * app is pointed at its own resolver. This build talks to one host, so the stand-in answers
 * nothing and the caller falls back to the platform resolver.
 */
public interface Resolver {
}
