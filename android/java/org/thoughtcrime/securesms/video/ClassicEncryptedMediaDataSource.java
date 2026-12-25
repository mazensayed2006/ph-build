package org.thoughtcrime.securesms.video;

import android.media.MediaDataSource;

/**
 * OURS. A stand-in for ClassicEncryptedMediaDataSource, which this tree does not carry.
 *
 * The player reads an encrypted clip through this, so it has to be a MediaDataSource. Nothing is
 * decrypted here yet: every read reports end of stream.
 */
public class ClassicEncryptedMediaDataSource extends MediaDataSource {

  public ClassicEncryptedMediaDataSource() { }

  public ClassicEncryptedMediaDataSource(Object... args) { }

  @Override
  public int readAt(long position, byte[] buffer, int offset, int size) {
    return -1;
  }

  @Override
  public long getSize() {
    return 0;
  }

  @Override
  public void close() { }
}
