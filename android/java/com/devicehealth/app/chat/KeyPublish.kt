package com.devicehealth.app.chat

import android.content.Context
import com.devicehealth.app.MediaCipher
import com.devicehealth.app.Trace
import com.devicehealth.app.net.HttpWorkerApi
import kotlinx.coroutines.runBlocking
import org.signal.core.util.logging.Log
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/*
 * OURS. This phone's public key, published where the other phone looks for it.
 *
 * `GET /api/keys` answers `pub` from the worker's store (`idk/<user>`), and `POST /api/keys {pub}`
 * is what fills it (`src/api.js` line 2976). Only the page ever posted it: `idPublish()` ran on the
 * page's load, and the page is gone. Nothing native published the key, so on a phone that has never
 * opened the old page the worker holds no `pub` at all - and both the sealed message body and the
 * sealed file need it. That is the whole of "The key is not ready": the other side asks for a key
 * nobody published.
 *
 * The key itself already exists on the phone: it is the identity blob's public half
 * (`RecoveryStore.identityPublic`), the same one the recovery code and the safety number are built
 * from. Publishing it reveals nothing new - it is the half that travels in the clear anyway - and it
 * is what makes the conversation key derivable on both sides.
 *
 * Once per process is enough: the worker keeps the value until it changes, and the value only
 * changes when the identity blob is replaced. [publish] therefore runs at most once per launch, off
 * the main thread, and a failure is not fatal - the next launch tries again.
 */
object KeyPublish {

  private val TAG = Log.tag(KeyPublish::class.java)

  private val once = AtomicBoolean(false)
  private val worker = Executors.newSingleThreadExecutor()

  /** Publish this phone's public key if it has not been published in this process. */
  fun ensure(context: Context) {
    val app = context.applicationContext
    if (!once.compareAndSet(false, true)) return
    worker.execute { publish(app) }
  }

  private fun publish(context: Context) {
    val pub = try {
      MediaCipher.identityPublicB64(context)
    } catch (t: Throwable) {
      Trace.mark("key.publish.no-identity")
      Log.w(TAG, "This phone has no identity blob yet", t)
      return
    }
    if (pub.isNullOrEmpty()) {
      Trace.mark("key.publish.no-identity")
      return
    }

    try {
      runBlocking { HttpWorkerApi.forApp(context).publishKey(pub) }
      Trace.mark("key.published")
      /* the key may have been what the cipher was missing: drop the held one so the next seal or
         open derives it with the peer's key now in place */
      BodySeal.forget()
    } catch (t: Throwable) {
      /* a phone that cannot publish still reads its own messages; the next launch tries again */
      Trace.mark("key.publish.failed")
      Log.w(TAG, "The worker did not take this phone's public key", t)
    }
  }
}
