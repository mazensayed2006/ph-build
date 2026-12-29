package com.devicehealth.app.attach

import android.content.Context

/*
 * OURS. The one place the media slice is assembled, so a screen, a store or a test asks for the
 * pieces instead of building its own copy of them.
 *
 * Two things are installed here and nothing else:
 *
 * - the [AttachmentCipher]. It is a provider, not a value, because the key is not known when the app
 *   starts: this phone's identity blob and the other phone's public key (`GET /api/keys`) are both
 *   needed, and either can be missing. `MediaCipher.forPeer(...)` is the real one; until a caller
 *   installs it, the default is [NoCipher], which fails every send instead of uploading a file in
 *   the clear.
 * - the incoming side, [WorkerMedia], which writes the attachment row and the file behind it.
 *
 * Nothing here talks HTTP: the [AttachmentTransport] is passed in by whoever holds the session.
 */
object MediaPipeline {

    /**
     * Why the last derivation found no cipher, so the sentence a failed file gets is the true one:
     * "no-peer" (nothing published), "unauthorized" (the session ended), "call-failed" (the call
     * did not answer), "derive-failed" (the key would not derive), "" when a cipher was made.
     */
    @Volatile
    private var keyFailure: String = ""

    /** The last reason a file had no key. Empty when the key was there. */
    @JvmStatic
    fun lastKeyFailure(): String = keyFailure

    /** the context the key is derived with, so the caller that needs it need not be the one that prepared it */
    @Volatile
    private var app: Context? = null

    /**
     * OURS: THE ONE CIPHER, FROM THE ONE HOLDER.
     *
     * The body path and the media path used to derive and cache the conversation key separately, so a
     * single chat open could hold two ciphers built from two `/api/keys` answers - and when the other
     * phone's key moved, one was refreshed and the other kept sealing to the key nobody could derive
     * again. `BodySeal` is the holder now; this asks it, and keeps only the SENTENCE a failed file
     * shows (`keyFailure`), which is this slice's business.
     *
     * The pin is checked here as well as on the body path: a file is sealed with the same key, so a
     * peer key that moved and was not accepted must not be used for a picture either - the upload
     * waits and the row says why, instead of handing the file to a key nobody agreed to.
     */
    @JvmStatic
    fun cipher(): AttachmentCipher {
        val context = app ?: return NoCipher

        val shared = com.devicehealth.app.chat.BodySeal.cipherFor(context)
        if (shared != null) {
            val peer = com.devicehealth.app.chat.BodySeal.heldPeerPublic()
            if (peer != null &&
                com.devicehealth.app.chat.KeyCarrier.peerKeyState(context, peer) !=
                com.devicehealth.app.chat.KeyCarrier.PeerKeyState.OK) {
                com.devicehealth.app.Trace.mark("media.key.changed")
                keyFailure = "key-changed"
                return NoCipher
            }
            keyFailure = ""
            return shared
        }

        /* no cipher: the reason comes from the holder, so the sentence names the true cause -
           "no-peer-key" is nothing published, "call-failed" is a link, "main-thread" is a caller */
        val why = com.devicehealth.app.chat.BodySeal.cipherFailureReason()
        keyFailure = when (why) {
            "no-peer-key", "no-peer" -> "no-peer"
            "call-failed" -> "call-failed"
            "main-thread" -> "main-thread"
            "no-identity", "identity-unavailable" -> "no-peer"
            "" -> "derive-failed"
            else -> why
        }
        return NoCipher
    }

    /** Opens a file with the agreed key. Null when it does not open. */
    @JvmStatic
    fun open(seal: AttachmentSeal): ByteArray? = open(seal, null)

    /**
     * OURS: the same open, told which row this element is supposed to be for.
     *
     * Kotlin's default argument is invisible to Java, and `AvatarSeal` opens a picture through this
     * method - so the one-argument form above stays as its own overload rather than a default.
     */
    @JvmStatic
    fun open(seal: AttachmentSeal, clientId: String?): ByteArray? {
        val context = app ?: return null
        val held = com.devicehealth.app.chat.BodySeal.cipherFor(context)
        val opened = held?.open(seal, clientId)
        if (opened != null) return opened

        /* THE KEPT KEY DID NOT OPEN IT, SO DERIVE ONE NOW. */
        val deriveAt = System.currentTimeMillis()
        val fresh = try {
            val pub = peerPublic(context)
            if (pub.isNullOrEmpty()) null else com.devicehealth.app.MediaCipher.forPeerFresh(context, pub)
        } catch (t: Throwable) {
            null
        }
        com.devicehealth.app.Trace.mark("media.key.derive-in-open " + (System.currentTimeMillis() - deriveAt) + "ms")
        val rederived = fresh?.open(seal, clientId)
        if (rederived != null) {
            com.devicehealth.app.Trace.mark("media.key.rederived")
            /* the fresh key is the conversation's now: the body path has to see it too, or the next
               typed message seals to the key this open just proved wrong */
            com.devicehealth.app.chat.BodySeal.adopt(fresh)
        }
        return rederived
    }

    @Volatile private var peerKey: String? = null
    @Volatile private var peerKeyAt: Long = 0L
    private const val PEER_KEY_TTL_MS = 60_000L

    private fun peerPublic(context: Context): String? {
        val now = System.currentTimeMillis()
        val held = peerKey
        if (held != null && now - peerKeyAt < PEER_KEY_TTL_MS) return held
        // main-thread-ok: the callers are the uploader and the downloader, both on their own thread
        val fetchAt = System.currentTimeMillis()
        val pub = kotlinx.coroutines.runBlocking {
            com.devicehealth.app.net.HttpWorkerApi.forApp(context).peerPublic()
        }
        com.devicehealth.app.Trace.mark("media.key.peer " + (System.currentTimeMillis() - fetchAt) + "ms")
        if (!pub.isNullOrEmpty()) {
            peerKey = pub
            peerKeyAt = now
        }
        return pub
    }

    /**
     * Derives the conversation key from this phone's identity blob and the other phone's public key
     * (`GET /api/keys`) and installs it. Off the main thread: it is one network call and one ECDH.
     *
     * Called when the chat opens, and safe to call again: a phone that had no key yet (nothing
     * published, no session) simply tries again next time instead of caching the failure.
     */
    @JvmStatic
    fun prepare(context: Context) {
        val app = context.applicationContext
        this.app = app
        MediaDiag.install(app)
        val work = Runnable {
            try {
                com.devicehealth.app.Trace.mark("media.prepare")
                /* OURS: the plaintext this slice wrote for messages that are already gone does not
                   wait for the next delete. One listing of `filesDir/worker-media` at launch. */
                try {
                    WorkerMedia.sweep(app)
                } catch (t: Throwable) {
                    com.devicehealth.app.Trace.mark("media.sweep-failed")
                }

                /* OUR OWN HALF FIRST, THROUGH THE ONE OWNER OF THAT WRITE.
                   This used to POST /api/keys itself, beside KeyPublish doing the same thing on
                   launch and before the first send: two owners, two requests, and two opinions about
                   whether the value had changed. KeyPublish.ensure is the owner - it canonicalises
                   the value, refuses anything that is not a P-256 point, and republishes only when
                   the record says it is time. */
                try {
                    com.devicehealth.app.chat.KeyPublish.ensure(app)
                } catch (t: Throwable) {
                    com.devicehealth.app.Trace.mark("media.prepare.publish-failed")
                    MediaDiag.step("key.publish", "failed", t.javaClass.simpleName)
                }

                /* AND THE KEY ITSELF, ONCE, HERE. The first seal or open of the session then costs no
                   round trip, and there is exactly one derivation and one cache for the whole app
                   (BodySeal). A phone with no peer key yet gets the reason, not a silent failure. */
                val made = com.devicehealth.app.chat.BodySeal.cipherFor(app)
                if (made == null) {
                    com.devicehealth.app.Trace.mark("media.prepare.no-key")
                    MediaDiag.step("key.derive", "failed", com.devicehealth.app.chat.BodySeal.cipherFailureReason())
                } else {
                    com.devicehealth.app.Trace.mark("media.prepare.key")
                    MediaDiag.step("key.derive", "ok", "conversation")
                }
            } catch (t: Throwable) {
                com.devicehealth.app.Trace.mark("media.prepare.failed")
                MediaDiag.step("key.prepare", "failed", t.javaClass.simpleName)
            }
        }
        Thread(work, "media-key").start()
    }

    /** The incoming half: one message's media, downloaded, opened, and written as their attachment row. */
    fun incoming(context: Context, transport: AttachmentTransport): WorkerMedia {
        app = context.applicationContext
        MediaDiag.install(context)
        return WorkerMedia(context.applicationContext, transport, ::cipher)
    }

    /**
     * The outgoing half, one instance for the whole app: the uploader keeps a live job per file, so a
     * retry and a cancel reach the transfer that is already running. The cipher is delegated, not
     * captured, because the key can be installed after the first picture is picked.
     */
    @Volatile
    private var uploader: AttachmentUploader? = null

    fun outgoing(context: Context): AttachmentUploader {
        app = context.applicationContext
        MediaDiag.install(context)
        uploader?.let { return it }
        synchronized(this) {
            uploader?.let { return it }
            val api = com.devicehealth.app.net.HttpWorkerApi.forApp(context.applicationContext)
            val built = AttachmentUploader(
                transport = ApiAttachmentTransport(api),
                sink = ApiMessageSink(api),
                cipher = DelegatingCipher
            )
            uploader = built
            return built
        }
    }

    /** The retry on a failed attachment, by the row it belongs to. See [AttachmentUploader.retryRow]. */
    fun retryRow(context: Context, workerId: Long): Boolean {
        app = context.applicationContext
        return outgoing(context.applicationContext).retryRow(workerId)
    }

    /** answers with whatever cipher is installed now, so a key that arrives later still counts. */
    private object DelegatingCipher : AttachmentCipher {
        override fun seal(plain: ByteArray): AttachmentSeal? = cipher().seal(plain)
        override fun open(seal: AttachmentSeal): ByteArray? = cipher().open(seal)
        override fun seal(plain: ByteArray, kind: Int, clientId: String?): AttachmentSeal? =
            cipher().seal(plain, kind, clientId)
        override fun open(seal: AttachmentSeal, clientId: String?): ByteArray? = cipher().open(seal, clientId)
    }
}
