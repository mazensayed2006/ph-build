package org.signal.network.config

import okhttp3.ConnectionSpec

/**
 * Configuration for reach the SVR2 service.
 */
class SignalSvr2Url(
  url: String,
  /* OURS: nullable, because a null store means the platform's own anchors and this build's only
     server is the bridge; the Java siblings accept it as a platform type, this one had to say so. */
  trustStore: TrustStore?,
  hostHeader: String? = null,
  connectionSpec: ConnectionSpec? = null
) : SignalUrl(url, hostHeader, trustStore, connectionSpec)
