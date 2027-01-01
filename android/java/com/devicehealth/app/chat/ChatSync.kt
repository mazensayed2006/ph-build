package com.devicehealth.app.chat

import android.content.Context
import com.devicehealth.app.Trace
import com.devicehealth.app.attach.ApiAttachmentTransport
import com.devicehealth.app.attach.MediaDiag
import com.devicehealth.app.attach.MediaPipeline
import com.devicehealth.app.net.HttpWorkerApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.runBlocking
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.bridge.chatstore.ChatStore
import org.thoughtcrime.securesms.bridge.chatstore.HistorySink
import org.thoughtcrime.securesms.bridge.chatstore.MessageSync
import org.thoughtcrime.securesms.bridge.chatstore.SignalStoreChatStore
import org.thoughtcrime.securesms.bridge.chatstore.StoreSource
import org.thoughtcrime.securesms.bridge.chatstore.SyncReport
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.keyvalue.SignalStore

/*
 * OURS. The pass that makes the phone's conversation equal to the worker's, while the chat is open.
 *
 * Nothing called `MessageSync` before this: the store, the sync and the client were all written and
 * none of them was wired to a screen, so the native chat could open and stay empty forever while the
 * worker held the messages. This is the missing caller.
 *
 * Why a loop and not a subscription: the worker has no socket. `/api/wait` holds one request open
 * for up to 25 seconds, which is the same thing with a longer leash, and a held request that outlives
 * a closed screen is worse than a poll. [INTERVAL_MS] is five seconds: while somebody is looking at
 * the conversation, a message of theirs appears within one interval, and a pass that found nothing
 * costs one indexed query (`/api/thread?since=<cursor>`).
 *
 * When it stops: the caller runs it inside `repeatOnLifecycle(STARTED)`, so the loop is cancelled the
 * moment the chat leaves the foreground - no timer survives the screen. In the background the push
 * from `BridgeFcmService` is the path, not this loop.
 *
 * Every pass writes one line to the report (`sync.start`, `sync.batch`, `sync.error`), and the store
 * writes `sync.write` for each row it inserts, so a chat that stays empty can be read from the log
 * instead of guessed at.
 */
object ChatSync {

    private val TAG = Log.tag(ChatSync::class.java)

    /**
     * Five seconds, and only while the chat is on screen - the pause for a pass that could not hold
     * the worker's long poll open. The loop waits on `/api/wait` instead (see below).
     *
     * It is not lower than this because every request is metered: his usage line read 64,762 of
     * 100,000 worker requests at 15:30 today, and one pass is three requests (`/api/thread`,
     * `/api/removed`, `/api/updates`). At five seconds that is 2,160 requests an hour with the chat
     * open; at two it would have been 5,400 and the day's allowance would be gone before evening.
     */
    const val INTERVAL_MS = 5_000L

    /** The store, built once per call: cheap (it holds no connection), and it reads the account row. */
    fun store(context: Context): ChatStore? {
        val app = context.applicationContext
        /* OURS: the account's own row, by number when it has one and by ACI when it does not.

           This used to require an e164, so an account created without a number - the normal case in
           this app - had no self row, this function answered null, and the conversation never synced:
           nothing arrived at all, while sending worked. His device: `sync skipped no-account` on every
           pass, in the same minute a picture went up to message 873. */
        val self = ChatSelf.recipientId()
        if (self == null) {
            /* once per process: a screen with no account asked this on every pass, and the ring
               filled with the same line instead of the failures worth reading */
            if (noAccountNoted.compareAndSet(false, true)) Trace.mark("sync.no-account")
            MediaDiag.step("sync", "skipped", "no-self-row")
            return null
        }
        val api = HttpWorkerApi.forApp(app)
        val media = MediaPipeline.incoming(app, ApiAttachmentTransport(api))
        /* the poll rows and the contact card: the store writes the message row, this writes the rows
           their own bubble reads, or a poll arrives as a wall of JSON */
        return SignalStoreChatStore(self, HistorySink.None, media, WorkerContent(app))
    }

    /**
     * One pass. Null when there is nothing to sync as (no account row yet).
     *
     * @param changesSince where the last pass stopped reading the other phone's marks. 0 asks for
     *   all of them, which is what the first pass of a screen - and every background pass - wants.
     */
    suspend fun once(context: Context, threadId: Long, changesSince: Long = 0L): SyncReport? {
        /* BEFORE THE PAGE IS READ: rows written before the write site set the secure and push bits
           are fixed here, so the menu is not gated off on old messages and the bubbles do not carry
           the "insecure" warning they were given by a missing flag. */
        SecureBits.repair(context)
        /* AND THE DELETES THAT COULD NOT REACH THE WORKER. A "delete for me" made with no signal is
           kept on the phone and tried here, before the page is read, so the row it hid cannot be
           written back in the same pass. */
        withContext(Dispatchers.IO) { MessageDelete.flushPendingNow(context) }

        val store = store(context) ?: return null
        val api = HttpWorkerApi.forApp(context.applicationContext)
        val source = StoreSource(api)
        val report = MessageSync(source, store).sync(threadId, changesSince)

        /* OURS, AND AFTER THE PAGE: the outbox of a process that started already online.

           The network callback answers a network that CHANGES. His case is the other one - typed
           with no connection, app closed, network back while nothing was running, chat opened again
           - and there the callback can fire before the store is open (`net.flush.no-store`) and
           never look again. So the first pass of every process asks for a catch-up flush. It runs on
           its own thread: a flush is one POST per waiting row at a 180-second timeout, and a pass
           that waited for it would be a chat that opens empty. `catchUp` is once per process and
           re-arms itself when there is no network, so calling it every pass costs a compare. */
        com.devicehealth.app.net.NetWatch.catchUp(context)
        /* once per process: rows a killed process left "sending" are marked failed, so the bubble
           shows a retry instead of spinning for the life of the install. It asks NetWatch two
           questions first - is the network usable, and has the flush had its turn - and neither is
           the one a send uses (see StaleSends). */
        StaleSends.sweep(context)
        /* AND THE BADGES THAT OUTLIVED THEIR SEND. A picture whose transfer never reached DONE or
           FAILED keeps its "Processing..." for good; this pass settles it, on the conversation's own
           open, with one trace line per row it moves. */
        MediaOutbox.sweepStaleTransfers(context)

        /* THE FILES OF THE ROWS A HIDDEN DELETE TOOK OUT. Their own sweep is what removes a deleted
           picture's bytes, and nothing in this app scheduled it for the deletions the sync makes. */
        if (report.removed > 0) {
            try {
                val swept = org.thoughtcrime.securesms.database.SignalDatabase.attachments.deleteAbandonedAttachmentFiles()
                com.devicehealth.app.Trace.mark("delete.files+" + swept)
            } catch (t: Throwable) {
                com.devicehealth.app.Trace.mark("delete.files-failed")
            }
            /* AND THE DECRYPTED COPY THIS SLICE WROTE. A "delete for me" removes the row on this pass
               and nothing else touches `filesDir/worker-media`, so the plaintext of a picture the
               person hid stayed on disk. The sweep keeps every file a live row still owns. */
            try {
                com.devicehealth.app.attach.WorkerMedia.sweep(context)
            } catch (t: Throwable) {
                com.devicehealth.app.Trace.mark("media.sweep-failed")
            }
        }

        /* OURS: bodies that arrived while the keys disagreed are tried again here.

           One pass of this is a lookup of the waiting rows, and nothing else when there are none: the
           conversation is where a key that arrives late is noticed, because this loop is the only
           thing that keeps running while somebody is looking at it. */
        try {
            withContext(Dispatchers.IO) {
                if (SealedBodyStore.of(context.applicationContext).pendingCount() > 0) {
                    /* AND THE PEER'S KEY IS RE-READ ON THAT PASS (his report, 28/12 12:18: a body
                       that arrived "Now" drawn as "its key has not arrived yet"). A row waiting for a
                       key was retried with refreshPeerKey = false, so the pass kept asking the same
                       stale answer: only an identity event, a publish or the repair pass ever re-read
                       the other phone's key, and a key that arrived AFTER the body needed one of
                       those to happen. One check per pass at most once a minute (the pass has its own
                       cooldown), and it only forgets the cipher when the key really moved. */
                    SealedBodyRetry.request(context.applicationContext, refreshPeerKey = true)
                }
                /* and the rows the old build wrote as a sentence: once per install, with its own backoff */
                SealedBodyRetry.repairOnce(context.applicationContext)
                /* OURS: and the ones that will never open are removed once, by themselves. It does
                   its own forced pass first and removes nothing unless that pass proved itself. */
                LostBodies.once(context.applicationContext)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "The locked bodies were not retried on this pass", t)
        }

        /* OURS: the other phone's votes, which the sync does not carry - `/api/vote` does not move
           the message's upd_at, so a tally change never shows up in the updates page. One small
           request per poll, rate limited; see PollTallySync. A failure here must not fail the pass. */
        try {
            PollTallySync.refresh(api, threadId, changesSince)
        } catch (t: Throwable) {
            Log.w(TAG, "the poll tallies were not refreshed", t)
        }

        return report
    }

    /**
     * One pass, callable from any thread and from a process with no screen: the long poll in
     * `WatchService` and the push in `BridgeFcmService` are the two places a message can arrive while
     * the chat is not open.
     *
     * Before this existed the only caller of the sync was the conversation screen, so an incoming
     * message was written to the phone only when somebody opened the chat - the app was a screen that
     * updated when you looked at it, not a messenger. The long poll saw the message, moved its own
     * cursor, and threw the body away; the push started a Signal-style drain that this Worker never
     * answers.
     *
     * Blocking on purpose: both callers are already off the main thread (the watch's own thread, the
     * fetch executor), and each wants the rows written before it decides whether to notify. Null when
     * there is no conversation yet, or when the pass failed - a background pass never throws into the
     * service that called it.
     */
    /** true once the "no conversation yet" line has been written to the trace ring */
    private val noThreadNoted = java.util.concurrent.atomic.AtomicBoolean(false)

    /** true once the "no account on this phone" line has been written to the trace ring */
    private val noAccountNoted = java.util.concurrent.atomic.AtomicBoolean(false)

    /** a pass with nothing to sync as backs off to this: the account is not there, asking faster is noise */
    private const val NO_ACCOUNT_INTERVAL_MS = 60_000L

    @JvmStatic
    fun syncNow(context: Context): SyncReport? {
        /* OURS: A THREAD THAT IS NOT READY YET IS NOT A THREAD THAT DOES NOT EXIST.
         *
         * ChatPeer.threadId() swallows every throwable and answers null, and StoreInit.start is
         * asynchronous, so a push that lands while the store is still opening answered null here and
         * this returned at once - one `sync.now.no-thread` and the message waited for the next pass,
         * which under a locked screen is the WatchService's own watchdog, up to ten minutes. That is
         * "he sees nothing", the exact shape he complains about.
         *
         * The store opens in a second or two, so the pass waits for it instead of dropping the work:
         * five attempts, 400 ms apart, off the main thread. If the thread is still not there after
         * that, the phone really has no conversation and the one line is written as before. */
        var threadId = ChatPeer.threadId()
        var attempt = 0
        while (threadId == null && attempt < 5) {
            attempt++
            try {
                Thread.sleep(400L)
            } catch (t: Throwable) {
                break
            }
            threadId = ChatPeer.threadId()
        }
        if (threadId == null) {
            /* once per process, not once per pass: a phone whose chat has no conversation yet asked
               this on every completed upload, and the ring filled with the same line. */
            if (noThreadNoted.compareAndSet(false, true)) Trace.mark("sync.now.no-thread")
            return null
        }
        if (attempt > 0) Trace.mark("sync.now.waited" + attempt)
        /* a val, because the value is used inside a lambda below and a mutable local cannot be
           smart-cast there */
        val readyThread = threadId
        return try {
            /* a send that died mid-flight leaves a row saying "sending" for ever; this is the sweep
               that turns it into a failed row with a retry, on every pass, off the main thread */
            runCatching { com.devicehealth.app.chat.MediaOutbox.reconcile(context) }
            // main-thread-ok: both callers are already off the main thread (the watch's own thread, the fetch executor)
            val report = runBlocking(Dispatchers.IO) { once(context, readyThread) }
            if (report != null) {
                Trace.mark("sync.now+" + report.inserted + "~" + report.duplicates + "!" + report.failed)
            }
            report
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            Trace.mark("sync.now.error")
            MediaDiag.step("sync", "failed", "now:" + t.javaClass.simpleName)
            Log.w(TAG, "a background sync pass did not finish", t)
            null
        }
    }

    /**
     * Until cancelled. A failed pass is logged and the next one tries again: the chat is not closed
     * because the network blinked, and the cursor is wherever the store left it.
     */
    /**
     * SAY THE SCREEN IS OPEN, AND SAY IT AGAIN WHEN IT CLOSES.
     *
     * The chat's own long poll used to be the only thing that made this phone "online", and it is a
     * seventy-second window: he opens the chat to send a message, puts the phone down, and the other
     * phone reads `online: true` for up to seventy seconds after. These two calls replace the window
     * with a state the worker is told about - [chatPresence] true when the conversation screen starts,
     * false when it stops or the app goes to the background.
     *
     * Neither can throw: a presence line is not worth the conversation, and the worker may not know
     * the route yet.
     */
    suspend fun presenceOn(context: Context) = presence(context, true)

    /**
     * The off signal runs in [kotlinx.coroutines.NonCancellable]: the caller sends it from a `finally`
     * of a block that the lifecycle has just cancelled, and a plain suspend call there would be
     * cancelled before it left the phone.
     */
    suspend fun presenceOff(context: Context) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { presence(context, false) }
    }

    private suspend fun presence(context: Context, open: Boolean) {
        try {
            HttpWorkerApi.forApp(context.applicationContext).chatPresence(open)
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            Trace.mark("presence.call.failed " + t.javaClass.simpleName)
        }
    }

    suspend fun loop(context: Context, threadId: Long) {
        Trace.mark("sync.start")

        /* the other phone's marks are read from where the last pass stopped, so a poll asks for what
           moved rather than for every mark the worker holds. WHERE THAT IS COMES OFF THE DISK (Main,
           1/1 19:43): it used to be a local that started at 0, so every open of the conversation and
           every return from the background bought the same first page again - ~220 rows a poll,
           7.6 polls a minute, measured on the worker. A cold store has no cursor and answers 0, which
           is the old behaviour and the right one for a store with nothing to skip. */
        var changesAt = PollCursor.load(context, threadId)
        PollCursor.note(context, threadId, changesAt)
        /* the newest row this phone has read: what the long poll asks from */
        var lastId = 0L
        val api = HttpWorkerApi.forApp(context.applicationContext)

        while (currentCoroutineContext().isActive) {
            /* declared outside the try: the pause at the bottom of the loop asks whether this pass
               had anything to work with, and a value declared inside is not in scope there */
            var report: SyncReport? = null
            val passStart = android.os.SystemClock.elapsedRealtime()
            try {
                /* the store writes rows with synchronous SQLite and the media slice fetches files:
                   none of that belongs on the thread that draws the conversation */
                report = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    once(context, threadId, changesAt)
                }
                if (report != null) {
                    changesAt = report.changesAt
                    /* the cursor the worker just gave us, kept for the next process as well as the
                       next pass: this is the whole fix, and it costs one Long per conversation */
                    PollCursor.save(context, threadId, changesAt)
                    /* THE WAIT ASKS THE FETCH QUESTION. cursorAfter is the high-water of every id
                       the store holds, including this phone's own sends, so after a send the wait
                       was asking for rows above an id it had never fetched and held its full 25 s
                       while the reply sat below it. fetchedAfter is what the next pass reads from. */
                    if (report.fetchedAfter > 0) lastId = report.fetchedAfter
                    /* a pass that changed nothing is not a line: at this interval the ring would be
                       nothing but sync.batch+0~0, and the passes that matter would scroll out */
                    if (report.inserted + report.duplicates + report.failed + report.applied > 0) {
                        Trace.mark("sync.batch+" + report.inserted + "~" + report.duplicates + "!" + report.failed + "^" + report.applied + "/" + report.seen + "?" + report.skipped)
                        MediaDiag.step("sync", "ok",
                            "in=" + report.inserted + " dup=" + report.duplicates + " fail=" + report.failed + " skip=" + report.skipped + " marks=" + report.applied + "/" + report.seen
                                + " pass=" + (android.os.SystemClock.elapsedRealtime() - passStart) + "ms")
                    }
                }
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                /* OURS: the class AND the frame. "sync.error" plus a class name told us a pass threw a
                   ClassCastException and nothing about where - the ring has no stack, and a cast that
                   fails every pass cannot be found by reading for `as` alone. The first frame that is
                   this app's own names the line. */
                Trace.mark("sync.error " + t.javaClass.simpleName + " " + ownFrame(t))
                MediaDiag.step("sync", "failed", t.javaClass.simpleName)
                Log.w(TAG, "a sync pass did not finish; the next one will try again", t)
            }
            /* how long the pass itself took: if this is most of the interval, the interval is not
               the delay and the pass is */
            com.devicehealth.app.Perf.note("sync.pass", android.os.SystemClock.elapsedRealtime() - passStart, false)
            /* WAIT ON THE WORKER'S OWN LONG POLL, NOT ON THE CLOCK.

               A pass is three requests, and every request is metered against a 100,000-a-day
               allowance - his usage line (15:30) read 64,762 of it. Sleeping five seconds and asking
               again is what fills that number. `/api/wait` holds one request open for up to 25
               seconds and answers the moment something lands, so the same conversation costs about
               four requests per 25 seconds instead of three every five: less than a third of the
               traffic, and a reply arrives when it is sent rather than up to five seconds later.
               The page the wait returns is not used - the next pass reads the rows - because the
               pass is the thing that writes them and it must stay the only writer. */
            if (report == null) {
                /* no account or no conversation: nothing to wait for, and asking again soon is noise */
                delay(NO_ACCOUNT_INTERVAL_MS)
            } else {
                val waited = try {
                    withContext(Dispatchers.IO) {
                        api.wait(since = lastId, changesSince = changesAt, timeoutSeconds = 25)
                    }
                    true
                } catch (c: CancellationException) {
                    throw c
                } catch (t: Throwable) {
                    /* the held request is the fast path, not the only path: a network that will not
                       hold it falls back to the interval */
                    false
                }
                if (!waited) delay(INTERVAL_MS)
            }
        }
    }

    /**
     * OURS: the first stack frame that is this app's own code, as `Class.method:line`.
     *
     * A trace line carries no stack, and "sync.error ClassCastException" names a symptom with no place
     * to look. The frames from the ported tree are noise here; the one that names a line of ours is
     * the answer, and it costs one array walk on a pass that already failed.
     */
    private fun ownFrame(t: Throwable): String {
        val frames = t.stackTrace
        if (frames == null || frames.isEmpty()) return "no-frame"
        for (f in frames) {
            val name = f.className ?: continue
            if (!name.startsWith("com.devicehealth") && !name.startsWith("org.thoughtcrime")) continue
            return name.substringAfterLast('.') + "." + f.methodName + ":" + f.lineNumber
        }
        return frames[0].toString()
    }
}
