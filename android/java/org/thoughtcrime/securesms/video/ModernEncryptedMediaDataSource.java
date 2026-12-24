package org.thoughtcrime.securesms.video;

import android.media.MediaDataSource;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.signal.core.util.crypto.AttachmentSecret;
import org.signal.core.util.crypto.ModernDecryptingPartInputStream;
import org.thoughtcrime.securesms.video.videoconverter.mediadatasource.InputStreamMediaDataSource;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;

/*
 * OURS only in its history: this used to be a stand-in that reported end of stream and a size of zero,
 * so the media framework saw an empty file. That is why a voice note had no waveform and no length -
 * the wave form generator reads the clip through this, failed, and the bubble stayed blank - and why
 * the encrypted-at-rest path of the player had nothing to read.
 *
 * It is their class now. "Modern" means the key has a random part supplied by the row.
 */
final class ModernEncryptedMediaDataSource extends InputStreamMediaDataSource {

  private final AttachmentSecret attachmentSecret;
  private final File             mediaFile;
  private final byte[]           random;
  private final long             length;

  ModernEncryptedMediaDataSource(@NonNull AttachmentSecret attachmentSecret, @NonNull File mediaFile, @Nullable byte[] random, long length) {
    this.attachmentSecret = attachmentSecret;
    this.mediaFile        = mediaFile;
    this.random           = random;
    this.length           = length;
  }

  @Override
  public long getSize() {
    return length;
  }

  @NonNull
  public InputStream createInputStream(long position) throws IOException {
    if (random == null) {
      return ModernDecryptingPartInputStream.createFor(attachmentSecret, mediaFile, position);
    } else {
      return ModernDecryptingPartInputStream.createFor(attachmentSecret, random, mediaFile, position);
    }
  }
}
