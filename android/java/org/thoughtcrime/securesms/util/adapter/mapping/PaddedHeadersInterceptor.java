package org.thoughtcrime.securesms.util.adapter.mapping;

/**
 * OURS. A stand-in for PaddedHeadersInterceptor, which this tree does not carry.
 *
 * Named by a file that was ported, so it has to exist for the build to get past it. Members are
 * added as the call sites name them; nothing here does any work.
 */
public class PaddedHeadersInterceptor implements okhttp3.Interceptor {

  @Override
  public @androidx.annotation.NonNull okhttp3.Response intercept(@androidx.annotation.NonNull okhttp3.Interceptor.Chain chain) throws java.io.IOException {
    return chain.proceed(chain.request());
  }

  public PaddedHeadersInterceptor() { }

  public PaddedHeadersInterceptor(Object... args) { }
}
