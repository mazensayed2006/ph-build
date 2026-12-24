package org.thoughtcrime.securesms.video.exo;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.TransferListener;

import com.devicehealth.app.Trace;

import org.thoughtcrime.securesms.dependencies.AppDependencies;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/*
 * OURS only in its history: this used to be a stand-in that returned end-of-input from the first read.
 *
 * A blob uri is a draft the recorder is still writing or has just written (`BlobProvider`), which is
 * what a voice note is while it is being reviewed in the composer - so this is the data source behind
 * "listen to the note before sending it".
 */
@OptIn(markerClass = UnstableApi.class)
public class BlobDataSource implements DataSource {

  private final @NonNull  Context          context;
  private final @Nullable TransferListener listener;

  private DataSpec    dataSpec;
  private InputStream inputStream;

  public BlobDataSource(@NonNull Context context, @Nullable TransferListener listener) {
    this.context  = context.getApplicationContext();
    this.listener = listener;
  }

  @Override
  public void addTransferListener(@NonNull TransferListener transferListener) {
  }

  @Override
  public long open(@NonNull DataSpec dataSpec) throws IOException {
    this.dataSpec    = dataSpec;
    this.inputStream = AppDependencies.getBlobs().getStream(context, dataSpec.uri, dataSpec.position);

    if (listener != null) {
      listener.onTransferStart(this, dataSpec, false);
    }

    long size = unwrapLong(AppDependencies.getBlobs().getFileSize(dataSpec.uri));
    if (size == 0) {
      size = AppDependencies.getBlobs().calculateFileSize(context, dataSpec.uri);
    }

    if (size - dataSpec.position <= 0) {
      Trace.fail("media.open", new EOFException("no blob data"));
      throw new EOFException("No more data");
    }

    Trace.mark("media.open.blob");

    return size - dataSpec.position;
  }

  private long unwrapLong(@Nullable Long boxed) {
    return boxed == null ? 0L : boxed;
  }

  @Override
  public int read(@NonNull byte[] buffer, int offset, int readLength) throws IOException {
    int read = inputStream.read(buffer, offset, readLength);

    if (read > 0 && listener != null) {
      listener.onBytesTransferred(this, dataSpec, false, read);
    }

    return read;
  }

  @Override
  public @Nullable Uri getUri() {
    return dataSpec.uri;
  }

  @Override
  public @NonNull Map<String, List<String>> getResponseHeaders() {
    return Collections.emptyMap();
  }

  @Override
  public void close() throws IOException {
    if (inputStream != null) {
      inputStream.close();
    }
  }
}
