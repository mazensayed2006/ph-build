package org.signal.mediasend

/*
 * OURS, not theirs.
 *
 * Their app module provides the MediaInputFactory implementation; their lib/video only declares the
 * interface. This is that implementation and nothing else: a MediaInput whose extractor reads the Uri
 * through the app's ContentResolver. It is reached only by a transcode, which this build never starts.
 */

import android.content.Context
import android.media.MediaExtractor
import android.net.Uri
import org.thoughtcrime.securesms.video.interfaces.MediaInput
import org.thoughtcrime.securesms.video.interfaces.MediaInputFactory
import java.io.IOException

object OurMediaInputFactory : MediaInputFactory {
  override fun createForUri(context: Context, uri: Uri): MediaInput = object : MediaInput {
    override fun createExtractor(): MediaExtractor {
      return MediaExtractor().apply { setDataSource(context, uri, null) }
    }

    override fun hasSameInput(other: MediaInput): Boolean = false

    @Throws(IOException::class)
    override fun close() = Unit
  }
}
