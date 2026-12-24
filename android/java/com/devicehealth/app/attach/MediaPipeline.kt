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

    /** The incoming half: one message's media, downloaded, opened, and written as their attachment row. */
    fun incoming(context: Context, transport: AttachmentTransport): WorkerMedia =
        WorkerMedia(context.applicationContext, transport, ::cipher)
}
