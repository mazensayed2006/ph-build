package org.thoughtcrime.securesms.glide;

import androidx.annotation.NonNull;

import com.bumptech.glide.Priority;
import com.bumptech.glide.load.DataSource;
import com.bumptech.glide.load.data.DataFetcher;

import java.io.IOException;
import java.io.InputStream;

/**
 * OURS. A stand-in for ChunkedImageUrlFetcher, which this tree does not carry.
 *
 * Glide asks this for the bytes behind a chunked image URL, so it has to be a DataFetcher of an
 * input stream. Nothing is fetched here yet.
 */
public class ChunkedImageUrlFetcher implements DataFetcher<InputStream> {

  public ChunkedImageUrlFetcher() { }

  public ChunkedImageUrlFetcher(Object... args) { }

  @Override
  public void loadData(@NonNull Priority priority, @NonNull DataCallback<? super InputStream> callback) {
    callback.onLoadFailed(new IOException("chunked image loading is not carried over"));
  }

  @Override
  public void cleanup() { }

  @Override
  public void cancel() { }

  @Override
  public @NonNull Class<InputStream> getDataClass() {
    return InputStream.class;
  }

  @Override
  public @NonNull DataSource getDataSource() {
    return DataSource.REMOTE;
  }
}
