/**
 * Copyright (C) 2014-2016 Open Whisper Systems
 *
 * Licensed according to the LICENSE file in this repository.
 */

package org.whispersystems.signalservice.internal.util;

import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.VisibleForTesting;
import org.signal.core.util.CryptoUtil;
import org.signal.core.util.Hex;
import org.signal.network.config.TrustStore;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.KeyStoreException;
import java.security.NoSuchAlgorithmException;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Set;

import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;

import kotlin.Pair;

/**
 * Trust manager that defers to a system X509 trust manager, and
 * additionally rejects certificates if they have a blacklisted serial or public key.
 *
 * @author Moxie Marlinspike
 */
public class BlacklistingTrustManager implements X509TrustManager {

  private static final List<Pair<String, BigInteger>> BLACKLIST = new LinkedList<Pair<String, BigInteger>>() {{
    add(new Pair<>("Open Whisper Systems", new BigInteger("4098")));
  }};

  /**
   * SHA-256 hashes of the SubjectPublicKeyInfo for the eight compromised eMudhra intermediates.
   *
   * We blacklist the public keys rather than the individual certificates to break both known trust
   * chains (and also, conservatively, any as-of-yet undiscovered chains) at once.
   *
   * See Mozilla's incident report at https://bugzilla.mozilla.org/show_bug.cgi?id=2083449 and its guidance for trust
   * store operators at https://groups.google.com/a/mozilla.org/g/dev-security-policy/c/0R3XLJL6FuE
   */
  @VisibleForTesting
  static final Set<String> BLACKLISTED_PUBLIC_KEY_SHA256 = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
      "ebed6475c2c2d80fcb199f3fe8dd6e6b3ce60b77eb15d4e42c3dec0c6f5b5105",
      "43bffa19d6ef651451f6841e019931e96f6f2eaeff28ab4b6f1ce4576de2717b",
      "e0254c7fcdc265e2f0f8a428dabb75ab4ae039b4872d62f5ee57f0877d5a8a41",
      "49dd353dc2b919a3770645117d0e60c16115e7d1bc259eefe734b00ea434fe5f",
      "63ecefee431d49523bc1136c4e72d0206a477086caf606cd5cf025686c109cf8",
      "5c0660a2b164910d8ff589c18e14552e9e0ec237dcefe2cb736d41a4811f81a0",
      "ec4ffa1ad0ac88081314b7aaffef6a91f97cd57291bb5ba686c5415f5eb4f6b6",
      "92c063d67e8f14db71d288e11266ffdaf69cbf115f7bab14f3bc2f68d25e0e30"
  )));

  public static BlacklistingTrustManager createFor(TrustManager[] trustManagers) {
    for (TrustManager trustManager : trustManagers) {
      if (trustManager instanceof X509TrustManager) {
        return new BlacklistingTrustManager((X509TrustManager) trustManager);
      }
    }

    throw new AssertionError("No X509 Trust Managers!");
  }

  /**
   * Creates a blacklisting trust manager backed by the platform's default trust store.
   */
  public static BlacklistingTrustManager createForDefaultTrustStore() {
    try {
      TrustManagerFactory trustManagerFactory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
      trustManagerFactory.init((KeyStore) null);

      return BlacklistingTrustManager.createFor(trustManagerFactory.getTrustManagers());
    } catch (KeyStoreException | NoSuchAlgorithmException e) {
      throw new AssertionError(e);
    }
  }

  /**
   * OURS: the roots our own domain chains to, shipped beside the platform's.
   *
   * The bridge's certificate is issued by Let's Encrypt and its chain ends at ISRG Root X1 (with
   * ISRG Root X2 cross-signed by it). Every Android since 7.1.1 carries X1, so the platform store is
   * normally enough and the plain system trust manager is what validates the chain. These two are
   * carried anyway, because a phone whose store is missing or has disabled them fails the handshake
   * with "Trust anchor for certification path not found" and has no other way out - the app's only
   * server is the bridge. They are extra anchors, never a replacement: the platform's list stays
   * first, and a chain that verifies against it never reaches these.
   *
   * `check-bridge-tls.py` compares this list with the chain the host actually serves.
   */
  private static final String[] BRIDGE_ROOTS_PEM = {
    /* ISRG Root X1 */
      "-----BEGIN CERTIFICATE-----\n" +
      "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\n" +
      "-----END CERTIFICATE-----\n",
    /* ISRG Root X2 */
          "-----BEGIN CERTIFICATE-----\n" +
      "MIICGzCCAaGgAwIBAgIQQdKd0XLq7qeAwSxs6S+HUjAKBggqhkjOPQQDAzBPMQsw\n" +
      "CQYDVQQGEwJVUzEpMCcGA1UEChMgSW50ZXJuZXQgU2VjdXJpdHkgUmVzZWFyY2gg\n" +
      "R3JvdXAxFTATBgNVBAMTDElTUkcgUm9vdCBYMjAeFw0yMDA5MDQwMDAwMDBaFw00\n" +
      "MDA5MTcxNjAwMDBaME8xCzAJBgNVBAYTAlVTMSkwJwYDVQQKEyBJbnRlcm5ldCBT\n" +
      "ZWN1cml0eSBSZXNlYXJjaCBHcm91cDEVMBMGA1UEAxMMSVNSRyBSb290IFgyMHYw\n" +
      "EAYHKoZIzj0CAQYFK4EEACIDYgAEzZvVn4CDCuwJSvMWSj5cz3es3mcFDR0HttwW\n" +
      "+1qLFNvicWDEukWVEYmO6gbf9yoWHKS5xcUy4APgHoIYOIvXRdgKam7mAHf7AlF9\n" +
      "ItgKbppbd9/w+kHsOdx1ymgHDB/qo0IwQDAOBgNVHQ8BAf8EBAMCAQYwDwYDVR0T\n" +
      "AQH/BAUwAwEB/zAdBgNVHQ4EFgQUfEKWrt5LSDv6kviejM9ti6lyN5UwCgYIKoZI\n" +
      "zj0EAwMDaAAwZQIwe3lORlCEwkSHRhtFcP9Ymd70/aTSVaYgLXTWNLxBo1BfASdW\n" +
      "tL4ndQavEi51mI38AjEAi/V3bNTIZargCyzuFJ0nN6T5U6VR5CmD1/iQMVtCnwr1\n" +
      "/q4AaOeMSQ+2b1tbFfLn\n" +
      "-----END CERTIFICATE-----\n"
  };

  private static BlacklistingTrustManager createForDefaultTrustStoreWithBridgeRoots() {
    BlacklistingTrustManager system = createForDefaultTrustStore();
    X509TrustManager          extra  = bridgeRoots();

    if (extra == null) {
      return system;
    }

    return new BlacklistingTrustManager(new UnionTrustManager(system, extra));
  }

  /** The bundled roots as a trust manager, or null if they cannot be read (which must not fail TLS). */
  private static X509TrustManager bridgeRoots() {
    try {
      KeyStore           keyStore = KeyStore.getInstance(KeyStore.getDefaultType());
      CertificateFactory factory  = CertificateFactory.getInstance("X.509");

      keyStore.load(null, null);

      int i = 0;
      for (String pem : BRIDGE_ROOTS_PEM) {
        for (Certificate certificate : factory.generateCertificates(new ByteArrayInputStream(pem.getBytes(StandardCharsets.UTF_8)))) {
          keyStore.setCertificateEntry("bridge-root-" + (i++), certificate);
        }
      }

      TrustManagerFactory trustManagerFactory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
      trustManagerFactory.init(keyStore);

      for (TrustManager trustManager : trustManagerFactory.getTrustManagers()) {
        if (trustManager instanceof X509TrustManager) {
          return (X509TrustManager) trustManager;
        }
      }

      return null;
    } catch (Exception e) {
      return null;
    }
  }

  /** The platform's anchors first, then the bundled roots; a chain either accepts is trusted. */
  private static final class UnionTrustManager implements X509TrustManager {

    private final X509TrustManager primary;
    private final X509TrustManager secondary;

    private UnionTrustManager(X509TrustManager primary, X509TrustManager secondary) {
      this.primary   = primary;
      this.secondary = secondary;
    }

    @Override
    public void checkClientTrusted(X509Certificate[] chain, String authType) throws CertificateException {
      primary.checkClientTrusted(chain, authType);
    }

    @Override
    public void checkServerTrusted(X509Certificate[] chain, String authType) throws CertificateException {
      try {
        primary.checkServerTrusted(chain, authType);
      } catch (CertificateException e) {
        secondary.checkServerTrusted(chain, authType);
      }
    }

    @Override
    public X509Certificate[] getAcceptedIssuers() {
      X509Certificate[] first  = primary.getAcceptedIssuers();
      X509Certificate[] second = secondary.getAcceptedIssuers();

      if (first == null)  first  = new X509Certificate[0];
      if (second == null) second = new X509Certificate[0];

      X509Certificate[] all = Arrays.copyOf(first, first.length + second.length);
      System.arraycopy(second, 0, all, first.length, second.length);
      return all;
    }
  }

  /**
   * OURS: a null trust store means the platform's own trust anchors, plus the two roots this app
   * ships for its own domain. Signal's bundled store holds a single anchor of its own, and a bridge
   * request through it fails at the handshake with "Trust anchor for certification path not found".
   */
  public static TrustManager[] createFor(@Nullable TrustStore trustStore) {
    if (trustStore == null) {
      return new TrustManager[] { createForDefaultTrustStoreWithBridgeRoots() };
    }

    try {
      InputStream keyStoreInputStream = trustStore.getKeyStoreInputStream();
      KeyStore    keyStore            = KeyStore.getInstance("BKS");

      keyStore.load(keyStoreInputStream, trustStore.getKeyStorePassword().toCharArray());

      TrustManagerFactory trustManagerFactory = TrustManagerFactory.getInstance("X509");
      trustManagerFactory.init(keyStore);

      return new TrustManager[] { BlacklistingTrustManager.createFor(trustManagerFactory.getTrustManagers()) };
    } catch (KeyStoreException | CertificateException | IOException | NoSuchAlgorithmException e) {
      throw new AssertionError(e);
    }
  }

  private final X509TrustManager trustManager;

  public BlacklistingTrustManager(X509TrustManager trustManager) {
    this.trustManager = trustManager;
  }

  @Override
  public void checkClientTrusted(X509Certificate[] chain, String authType)
      throws CertificateException
  {
    trustManager.checkClientTrusted(chain, authType);
  }

  @Override
  public void checkServerTrusted(X509Certificate[] chain, String authType)
      throws CertificateException
  {
    for (X509Certificate certificate : chain) {
      String publicKeySha256 = Hex.toStringCondensed(CryptoUtil.sha256(certificate.getPublicKey().getEncoded()));
      if (BLACKLISTED_PUBLIC_KEY_SHA256.contains(publicKeySha256)) {
        throw new CertificateException("Blacklisted public key: " + publicKeySha256);
      }

      for (Pair<String, BigInteger> blacklistedSerial : BLACKLIST) {
        if (certificate.getIssuerDN().getName().equals(blacklistedSerial.getFirst()) &&
            certificate.getSerialNumber().equals(blacklistedSerial.getSecond()))
        {
          throw new CertificateException("Blacklisted Serial: " + certificate.getSerialNumber());
        }
      }
    }

    trustManager.checkServerTrusted(chain, authType);
  }

  @Override
  public X509Certificate[] getAcceptedIssuers() {
    return trustManager.getAcceptedIssuers();
  }
}
