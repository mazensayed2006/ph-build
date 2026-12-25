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

    @Volatile
    private var cipherProvider: () -> AttachmentCipher = { NoCipher }

    /** Installs the real cipher. A provider that returns [NoCipher] means "not ready yet". */
    fun installCipher(provider: () -> AttachmentCipher) {
        cipherProvider = provider
        com.devicehealth.app.Trace.mark("media.cipher.installed")
    }

    fun cipher(): AttachmentCipher = cipherProvider()

    /**
     * Derives the conversation key from this phone's identity blob and the other phone's public key
     * (`GET /api/keys`) and installs it. Off the main thread: it is one network call and one ECDH.
     *
     * Called when the chat opens, and safe to call again: a phone that had no key yet (nothing
     * published, no session) simply tries again next time instead of caching the failure.
     */
    fun prepare(context: Context) {
        val app = context.applicationContext
        val work = Runnable {
            try {
                com.devicehealth.app.Trace.mark("media.prepare")
                val api = com.devicehealth.app.net.HttpWorkerApi.forApp(app)
                // main-thread-ok: this runs inside the "media-key" Runnable that prepare() starts, never on the caller's thread
                /* our own key first: the other phone can only derive the conversation key if this
                   phone has published its half. Cheap (one KV put) and safe to repeat. */
                val mine = com.devicehealth.app.RecoveryStore.identityPublic(app)
                if (mine.isNotEmpty()) {
                    // main-thread-ok: this runs inside the "media-key" Runnable that prepare() starts
                    kotlinx.coroutines.runBlocking { api.publishKey(mine) }
                    com.devicehealth.app.Trace.mark("media.prepare.published")
                } else {
                    com.devicehealth.app.Trace.mark("media.prepare.no-own-key")
                }

                // main-thread-ok: this runs inside the "media-key" Runnable that prepare() starts
                val pub = kotlinx.coroutines.runBlocking { api.peerPublic() }
                if (pub == null) {
                    com.devicehealth.app.Trace.mark("media.prepare.no-key")
                } else {
                    val cipher = com.devicehealth.app.MediaCipher.forPeer(app, pub)
                    if (cipher == null) {
                        com.devicehealth.app.Trace.mark("media.prepare.failed")
                    } else {
                        installCipher { cipher }
                    }
                }
            } catch (t: Throwable) {
                com.devicehealth.app.Trace.mark("media.prepare.failed")
            }
        }
        Thread(work, "media-key").start()
    }

    /** The incoming half: one message's media, downloaded, opened, and written as their attachment row. */
    fun incoming(context: Context, transport: AttachmentTransport): WorkerMedia =
        WorkerMedia(context.applicationContext, transport, ::cipher)

    /**
     * The outgoing half, one instance for the whole app: the uploader keeps a live job per file, so a
     * retry and a cancel reach the transfer that is already running. The cipher is delegated, not
     * captured, because the key can be installed after the first picture is picked.
     */
    @Volatile
    private var uploader: AttachmentUploader? = null

    fun outgoing(context: Context): AttachmentUploader {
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

    /** answers with whatever cipher is installed now, so a key that arrives later still counts. */
    private object DelegatingCipher : AttachmentCipher {
        override fun seal(plain: ByteArray): AttachmentSeal? = cipher().seal(plain)
        override fun open(seal: AttachmentSeal): ByteArray? = cipher().open(seal)
    }
}
