package org.thoughtcrime.securesms.video;

import android.media.MediaDataSource;

import androidx.annotation.NonNull;

import org.signal.core.util.Util;
import org.signal.core.util.crypto.AttachmentSecret;
import org.signal.core.util.crypto.ClassicDecryptingPartInputStream;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;

/*
 * OURS only in its history: a stand-in that reported end of stream, so anything read through it looked
 * like an empty file. This is their class now: the classic variant, where the key has no random part
 * and the whole file is one cipher stream, read from `position` by skipping the decrypted prefix.
 */
final class ClassicEncryptedMediaDataSource extends MediaDataSource {

  private final AttachmentSecret attachmentSecret;
  private final File             mediaFile;
  private final long             length;

  ClassicEncryptedMediaDataSource(@NonNull AttachmentSecret attachmentSecret, @NonNull File mediaFile, long length) {
    this.attachmentSecret = attachmentSecret;
    this.mediaFile        = mediaFile;
    this.length           = length;
  }

  @Override
  public int readAt(long position, byte[] bytes, int offset, int length) throws IOException {
    try (InputStream inputStream = ClassicDecryptingPartInputStream.createFor(attachmentSecret, mediaFile)) {
      byte[] buffer          = new byte[4096];
      long   headerRemaining = position;

      while (headerRemaining > 0) {
        int read = inputStream.read(buffer, 0, Util.toIntExact(Math.min((long) buffer.length, headerRemaining)));

        if (read == -1) return -1;

        headerRemaining -= read;
      }

      return inputStream.read(bytes, offset, length);
    }
  }

  @Override
  public long getSize() {
    return length;
  }

  @Override
  public void close() {}
}
