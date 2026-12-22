package org.thoughtcrime.securesms.util.adapter.mapping;

import android.view.ViewGroup;

import androidx.annotation.NonNull;

public interface Factory<T extends MappingModel<T>> {
  @NonNull MappingViewHolder<T> createViewHolder(@NonNull ViewGroup parent);

  /** OURS: the interceptor the factory wraps a call with */
  public static class PaddedHeadersInterceptor {
    public PaddedHeadersInterceptor() { }
    public PaddedHeadersInterceptor(Object... args) { }
  }
}
