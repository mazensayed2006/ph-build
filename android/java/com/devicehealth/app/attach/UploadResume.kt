package com.devicehealth.app.attach

import java.util.concurrent.ConcurrentHashMap

/**
 * OURS. Where a piece-by-piece upload had got to, so a retry carries on instead of starting again.
 *
 * A picture goes up as 2 MB pieces (`/api/up/init`, one PUT per piece, `/api/up/done`), and the
 * worker already keeps what it received: `/api/up/state?id=…` lists the pieces it holds. What was
 * missing was the client remembering the upload's id between attempts - every retry asked for a new
 * id and started at piece one, so a send that stalled part-way (his u:36, 15:58) threw away everything
 * that had already landed and had to be picked again.
 *
 * The id is kept per message, in memory, for the life of the process: the case that matters is the
 * retry button on a failed bubble, which happens in the same process. A process that dies mid-upload
 * starts the file again, which is honest and costs one upload.
 */
object UploadResume {

  private val ids = ConcurrentHashMap<String, String>()

  @JvmStatic
  fun id(key: String?): String? = if (key.isNullOrEmpty()) null else ids[key]

  @JvmStatic
  fun put(key: String?, uploadId: String) {
    if (key.isNullOrEmpty() || uploadId.isEmpty()) return
    ids[key] = uploadId
  }

  @JvmStatic
  fun clear(key: String?) {
    if (key.isNullOrEmpty()) return
    ids.remove(key)
  }
}
