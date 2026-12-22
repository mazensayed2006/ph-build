package org.signal.aesgcmprovider;

/**
 * OURS. The AES/GCM provider their app installs into java.security.
 *
 * Theirs adds the algorithm to the platform's provider list; this one carries the name and nothing
 * else, because the platform already has AES/GCM. What matters is the type: Security.insertProviderAt
 * takes a java.security.Provider, so this has to be one.
 */
public class AesGcmProvider extends java.security.Provider {

  public AesGcmProvider() {
    super("AesGcmProvider", "1.0", "ours: the platform provider already carries AES/GCM");
  }
}
