package org.thoughtcrime.securesms.video.exo;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.datasource.BaseDataSource;
import androidx.media3.datasource.DataSpec;

/**
 * OURS. A stand-in for ChunkedDataSource, which this tree does not carry.
 *
 * The video player's data source picks between these by URI and reads through them, so each one has
 * to be a media3 DataSource. None of them opens anything here yet.
 */
public class ChunkedDataSource extends BaseDataSource {

  public ChunkedDataSource(Object... args) {
    super(true);
  }

  @Override
  public long open(@NonNull DataSpec dataSpec) {
    return 0;
  }

  @Override
  public int read(@NonNull byte[] buffer, int offset, int readLength) {
    return -1;                        // end of input: nothing is opened yet
  }

  @Override
  public void close() { }

  @Override
  public @Nullable android.net.Uri getUri() {
    return null;
  }
}
