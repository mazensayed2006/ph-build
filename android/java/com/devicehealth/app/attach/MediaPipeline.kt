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

    /** Installs the real cipher. A provider that returns [NoCipher] means "not ready yet". */
    @JvmStatic
    fun installCipher(provider: () -> AttachmentCipher) {
        cipherProvider = provider
        com.devicehealth.app.Trace.mark("media.cipher.installed")
    }

    /**
     * The cipher for this file, derived here when nothing installed one.
     *
     * [prepare] is one shot at the chat opening, and anything that goes wrong inside it - the key
     * publish refused, `/api/keys` answering nothing before the session is up - used to leave
     * [NoCipher] in place for the whole session: every voice note and every file then failed at the
     * seal with "no key", while typed words still went out because `BodySeal` derives its own lazily.
     * This derives the same way, on the thread that is already sealing (the uploader, the downloader,
     * never the UI), so a key that arrives late is used by the next send rather than the next launch.
     */
    @JvmStatic
    fun cipher(): AttachmentCipher {
        val held = cipherProvider()
        if (held !== NoCipher) {
            /* THE HELD CIPHER IS NOT FOREVER, AND THIS IS THE BUG THAT COST A NIGHT.
               `prepare()` derives once and installs; nothing ever asked whether the key it installed
               is still the key this conversation has. When the other phone's identity moved, the
               installed cipher went on sealing with the key derived from the public it was built
               with, while every row printed the NEW key both phones agreed on - so the file on the
               worker was sealed with a key nobody could derive again, the receiver reported
               "wrong-key-or-tampered" with the correct key in hand, and the sending phone could only
               open its own file through a kept key from the ring.
               The check is cheap: `forPeer` reads the stored key and returns it only when it is the
               one bound to the peer public in hand, and the peer public itself is TTL-cached. When
               the two disagree the fresh cipher is installed and used for this seal. */
            try {
                val context = app
                val mine = (held as? com.devicehealth.app.MediaCipher)?.keyId()
                val pub = if (context == null) null else peerPublic(context)
                if (context != null && mine != null && !pub.isNullOrEmpty()) {
                    val fresh = com.devicehealth.app.MediaCipher.forPeer(context, pub)
                    if (fresh != null && fresh.keyId() != mine) {
                        com.devicehealth.app.Trace.mark("media.cipher.refreshed " + mine + " -> " + fresh.keyId())
                        installCipher { fresh }
                        return fresh
                    }
                }
            } catch (t: Throwable) {
                /* a check that cannot run must not cost the seal: the held cipher is what we have */
                com.devicehealth.app.Trace.mark("media.cipher.check-failed")
            }
            return held
        }
        return derive() ?: NoCipher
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
        val held = peerCipher(context)?.open(seal, clientId)
        if (held != null) return held

        /* THE KEPT KEY DID NOT OPEN IT, SO DERIVE ONE NOW.
           The conversation key is derived once and kept, which is right until either phone re-mints
           its identity: then the kept key is stale, the file downloads, opens nothing and no row is
           written - the gate's B phone did exactly that (media.download.done, media.key.ready, four
           media.open.failed, media.row.failed in one second, nothing in the thread). A second
           derivation from the identities as they are now is cheap, and if it opens the file it also
           becomes the kept key, with the old one left in the ring for the files already here. */
        val deriveAt = System.currentTimeMillis()
        val fresh = try {
            val pub = peerPublic(context)
            if (pub.isNullOrEmpty()) null else com.devicehealth.app.MediaCipher.forPeerFresh(context, pub)
        } catch (t: Throwable) {
            null
        }
        /* a second derivation is ECDH plus a worker request, not a decrypt: it gets its own line so
           the open span above stays the held-key attempt it is named for */
        com.devicehealth.app.Trace.mark("media.key.derive-in-open " + (System.currentTimeMillis() - deriveAt) + "ms")
        val opened = fresh?.open(seal, clientId)
        if (opened != null) {
            com.devicehealth.app.Trace.mark("media.key.rederived")
            installCipher { fresh }
        }
        return opened
    }

    /** The conversation key: ECDH between the two identity keys, then HKDF (`MediaCipher`). */
    private fun peerCipher(context: Context): AttachmentCipher? {
        return try {
            val pub = peerPublic(context)
            if (pub.isNullOrEmpty()) null else com.devicehealth.app.MediaCipher.forPeer(context, pub)
        } catch (t: Throwable) {
            null
        }
    }

    /* THE OTHER PHONE'S PUBLIC KEY, ASKED FOR ONCE A MINUTE AND NOT ONCE A FILE.

       Opening a file asked `GET /api/keys` every single time, and so did sealing one - a whole round
       trip per picture, per voice note, in each direction. On a phone with a slow link that is the
       delay he feels, and it is paid for a value that only changes when the other phone re-mints its
       identity. One minute is short enough that a re-pair is picked up on the next file and long
       enough that a burst of media costs one request. */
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
        /* only reached on a TTL miss: this is the worker round trip a file pays for once a minute,
           and it is the number that belongs next to the download's `srv` */
        com.devicehealth.app.Trace.mark("media.key.peer " + (System.currentTimeMillis() - fetchAt) + "ms")
        if (!pub.isNullOrEmpty()) {
            peerKey = pub
            peerKeyAt = now
        }
        return pub
    }

    private fun derive(): AttachmentCipher? {
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            com.devicehealth.app.Trace.mark("media.key.main-thread")
            keyFailure = "main-thread"
            return null
        }
        val context = app ?: return null
        return try {
            val pub = peerPublic(context)
            if (pub.isNullOrEmpty()) {
                com.devicehealth.app.Trace.mark("media.key.no-peer")
                keyFailure = "no-peer"
                return null
            }
            /* OURS: the same pin the body obeys. A file is sealed with the same conversation key, so a
               key that moved and was not accepted must not be used here either - the upload waits and
               the row says why, instead of handing the file to a key nobody agreed to. */
            if (com.devicehealth.app.chat.KeyCarrier.peerKeyState(context, pub) !=
                com.devicehealth.app.chat.KeyCarrier.PeerKeyState.OK) {
                com.devicehealth.app.Trace.mark("media.key.changed")
                keyFailure = "key-changed"
                return null
            }
            val made = com.devicehealth.app.MediaCipher.forPeer(context, pub)
            if (made != null) {
                installCipher { made }
                keyFailure = ""
            } else {
                keyFailure = "derive-failed"
            }
            made
        } catch (t: Throwable) {
            com.devicehealth.app.Trace.mark("media.key.call-failed")
            /* A dead session and an absent key both end at the same seal, and the file then says
               "the other phone is not linked" for a phone that is linked and a session that is not.
               The caller asks [lastKeyFailure] and says the true one. */
            keyFailure = if (t is com.devicehealth.app.net.WorkerException.Unauthorized) "unauthorized" else "call-failed"
            null
        }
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
                val api = com.devicehealth.app.net.HttpWorkerApi.forApp(app)
                // main-thread-ok: this runs inside the "media-key" Runnable that prepare() starts, never on the caller's thread
                /* our own key first: the other phone can only derive the conversation key if this
                   phone has published its half. Cheap (one KV put) and safe to repeat. */
                /* Made here when the blob has none: `RecoveryStore` only reads the `id` object, so a
                   phone that has only ever run the native app published nothing at all. */
                val mine = com.devicehealth.app.MediaCipher.identityPublicB64(app)
                if (mine.isNotEmpty()) {
                    /* OURS: the shape of the value this phone is about to publish, and whether the
                       worker will take it.
                       `POST /api/keys` accepts ^[A-Za-z0-9+/=]{40,200}$ and answers 400 to anything
                       else, and a 400 has two causes that look identical in the row below: a value
                       that never went through IdentityKey.publicB64's canonical step, or a blob
                       whose half canonical could not read and returned unchanged. `describe` names
                       the shape and never the key: 88c/65B/point is a publishable point, not-base64
                       is a value the canonical step could not read. */
                    val shape = com.devicehealth.app.PeerPublic.describe(mine)
                    val accepted = mine.matches(Regex("^[A-Za-z0-9+/=]{40,200}$"))
                    MediaDiag.step(
                        "key.publish.shape",
                        if (accepted) "accepted" else "refused",
                        shape
                    )
                    try {
                        // main-thread-ok: this runs inside the "media-key" Runnable that prepare() starts
                        kotlinx.coroutines.runBlocking { api.publishKey(mine) }
                        /* WHAT WAS POSTED, BESIDE WHAT THIS PHONE CALLS ITSELF. The worker serves
                           whatever was published, so a phone holding a peer public that is not the
                           peer's current identity means the publish put the wrong value there - and
                           nothing recorded the value that went out. `posted=` is that value, and
                           `self=` is the same call, so a row where they disagree is a publish that
                           sent something other than this phone's identity. `peer24=` on the receive
                           side is the same public as it came back, so a value mangled in transit or
                           in the store shows as a prefix that does not match. */
                        val posted = com.devicehealth.app.MediaCipher.peerFingerprint(mine)
                        val selfNow = try {
                            com.devicehealth.app.MediaCipher.peerFingerprint(
                                com.devicehealth.app.MediaCipher.identityPublicB64(app))
                        } catch (t: Throwable) { "unreadable" }
                        com.devicehealth.app.Trace.mark("media.prepare.published posted=" + posted + " self=" + selfNow)
                        MediaDiag.step("key.publish", "ok", "posted=" + posted + " self=" + selfNow + " " + shape)
                    } catch (t: Throwable) {
                        /* best effort: the other phone needs this half, but this phone's own cipher only
                           needs theirs - a refused publish must not cost this session its key.
                           The reason carries the HTTP status when there is one: "failed Http" is what
                           this row said while the worker was answering 400 "bad key", and a status is
                           the difference between a refused value and a network that is down. */
                        com.devicehealth.app.Trace.mark("media.prepare.publish-failed")
                        val why = if (t is com.devicehealth.app.net.WorkerException.Http)
                            "Http " + t.status + " " + (t.serverMessage ?: "")
                        else t.javaClass.simpleName
                        MediaDiag.step("key.publish", "failed", (why.trim() + " " + shape).trim())
                    }
                } else {
                    com.devicehealth.app.Trace.mark("media.prepare.no-own-key")
                    MediaDiag.step("key.publish", "skipped", "no-own-key")
                }

                // main-thread-ok: this runs inside the "media-key" Runnable that prepare() starts
                val pub = kotlinx.coroutines.runBlocking { api.peerPublic() }
                /* OURS: the shape of what the worker published, and never the key itself. The
                   derivation failed on this phone with IllegalArgumentException, which is what both
                   the base64 decode and the 65-byte raw-point check throw, and the length and the
                   first two characters are enough to say which one it was: a DER SPKI, an unpadded
                   or URL-safe base64, or a 64-byte x||y with no 0x04 in front. */
                if (pub == null) {
                    MediaDiag.step("key.peer.shape", "none", "")
                } else {
                    MediaDiag.step(
                        "key.peer.shape",
                        "len=" + pub.length,
                        if (pub.length >= 2) pub.substring(0, 2) else "-"
                    )
                }
                if (pub == null) {
                    com.devicehealth.app.Trace.mark("media.prepare.no-key")
                    MediaDiag.step("key.peer", "failed", "no-peer")
                } else {
                    val cipher = com.devicehealth.app.MediaCipher.forPeer(app, pub)
                    if (cipher == null) {
                        com.devicehealth.app.Trace.mark("media.prepare.failed")
                        MediaDiag.step("key.derive", "failed", "derive-failed")
                    } else {
                        installCipher { cipher }
                        MediaDiag.step("key.derive", "ok", "conversation")
                    }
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
