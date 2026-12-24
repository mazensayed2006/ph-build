package org.thoughtcrime.securesms.video.exo;

import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.TransferListener;

import com.devicehealth.app.Trace;

import org.signal.core.models.database.AttachmentId;
import org.signal.core.util.logging.Log;
import org.thoughtcrime.securesms.attachments.DatabaseAttachment;
import org.thoughtcrime.securesms.database.SignalDatabase;
import org.thoughtcrime.securesms.mms.PartUriParser;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/*
 * OURS only in its history: this used to be a stand-in that returned end-of-input from the first read,
 * so every voice note and every clip played as a zero-byte file - the player opened it, got nothing,
 * and the bubble sat there as if the tap had been lost.
 *
 * A part uri is an attachment id, and this tree reads attachment data in process
 * (`SignalDatabase.attachments().getAttachmentStream(id, offset)`, the same call `PartAuthority` makes),
 * so the data source is the attachment row plus a stream. Their partial-download branches are not
 * ported: a file this app plays is one `WorkerMedia` wrote whole, and a row without data is reported
 * as such instead of being played as silence.
 */
@OptIn(markerClass = UnstableApi.class)
public class PartDataSource implements DataSource {

  private static final String TAG = Log.tag(PartDataSource.class);

  private final @Nullable TransferListener listener;

  private Uri         uri;
  private InputStream inputStream;
  private DataSpec    activeDataSpec;

  public PartDataSource(@Nullable TransferListener listener) {
    this.listener = listener;
  }

  @Override
  public void addTransferListener(@NonNull TransferListener transferListener) {
  }

  @Override
  public long open(@NonNull DataSpec dataSpec) throws IOException {
    this.uri            = dataSpec.uri;
    this.activeDataSpec = dataSpec;

    AttachmentId       attachmentId = new PartUriParser(uri).getPartId();
    DatabaseAttachment attachment   = SignalDatabase.attachments().getAttachment(attachmentId);

    if (attachment == null) {
      Trace.fail("media.open", new IOException("no attachment row"));
      throw new IOException("No attachment row for " + uri);
    }

    if (!attachment.hasData) {
      Trace.fail("media.open", new IOException("no local file"));
      throw new IOException("Attachment " + attachmentId + " has no local file (transfer state " + attachment.transferState + ")");
    }

    this.inputStream = SignalDatabase.attachments().getAttachmentStream(attachmentId, dataSpec.position);

    if (listener != null) {
      listener.onTransferStart(this, dataSpec, false);
    }

    long remaining = attachment.size - dataSpec.position;

    if (remaining <= 0) {
      throw new EOFException("No more data");
    }

    Trace.mark("media.open");

    return remaining;
  }

  @Override
  public int read(@NonNull byte[] buffer, int offset, int readLength) throws IOException {
    int read = inputStream.read(buffer, offset, readLength);

    if (read > 0 && listener != null) {
      listener.onBytesTransferred(this, activeDataSpec, false, read);
    }

    return read;
  }

  @Override
  public @Nullable Uri getUri() {
    return uri;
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
