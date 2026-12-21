package org.thoughtcrime.securesms.dependencies

/*
 * OURS, not theirs.
 *
 * Their AppDependencies is their dependency-injection root, 628 lines, wired to their whole app.
 * Their editor fragment touches exactly three members of it: getApplication() at :564 and
 * getBlobs() at :777 and :791. Those three are answered here, and nothing else. The same pattern as
 * SignalStore: their file is not ported, the answers their code asks for are supplied.
 */

import android.app.Application
import android.content.Context

object AppDependencies {

  @Volatile private var application: Application? = null

  @JvmStatic
  fun install(app: Application) { application = app }

  @JvmStatic
  fun getApplication(): Application =
    application ?: throw IllegalStateException("AppDependencies.getApplication before install")

  /* Their blob store: only used by the save-and-send path in their fragment, which our editor does
     not take - the rendered picture comes back to the chat as a file. Any call here is a bug in the
     wiring, so it says so instead of pretending. */
  @JvmStatic
  fun getBlobs(): Nothing = throw UnsupportedOperationException("their blob store is not part of this app")
}
