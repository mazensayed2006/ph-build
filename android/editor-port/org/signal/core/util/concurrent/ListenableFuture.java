/*
 * Copyright 2024 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.signal.core.util.concurrent;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;

/**
 * Theirs is Guava's ListenableFuture with their own listener shape on top. It extends Guava's so a
 * settable future built here can be handed to the Glide targets, which ask for that type.
 */
public interface ListenableFuture<T> extends Future<T>, com.google.common.util.concurrent.ListenableFuture<T> {
  void addListener(Listener<T> listener);

  public interface Listener<T> {
    public void onSuccess(T result);
    public void onFailure(ExecutionException e);
  }
}
