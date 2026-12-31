package com.devicehealth.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import com.devicehealth.app.attach.MediaPipeline;
import com.devicehealth.app.chat.AvatarDiag;
import com.devicehealth.app.chat.ChatPeer;

import org.json.JSONObject;
import org.signal.core.models.recipients.RecipientId;
import org.thoughtcrime.securesms.profiles.AvatarHelper;

/* OURS: the other phone's profile picture, from the account to the row every screen draws.

   The picture was uploaded and pointed at on the account (`/api/me` -> `avatar`, and the other
   phone's in `peer.avatar`), and nothing ever fetched it: the reader existed for the owner's own
   disc on the account screen, and the peer's side had none. So a phone whose owner had set a
   picture still drew the other person as a letter, forever (his report, 251116583: "it stays a
   letter on both accounts").

   This is that reader, and it is three steps, each with its own row in the report:

     peer-fetch   `/api/me` -> `peer.avatar`, the media key of their picture
     peer-open    download it and open it - the conversation key for a picture sealed now (`PHA2`),
                  this phone's own key for one sealed before that (`PHA1`), and a plain JPEG as it is
     peer-set     write it to the conversation recipient, which is what the header, the list and the
                  account page read (see NativeAvatars)

   When there is no conversation key yet the picture does not open, and the row says `peer.no-key`:
   the letter stays, and it starts working the moment the two phones agree on a key - which is the
   same moment the media starts opening.

   Off the main thread, once per chat open - and once when a session appears, through
   `refreshWithKey` (see AvatarSync), so a freshly signed-in phone asks for the picture without
   waiting for a screen to open. Skipped when the key has not changed since the last time it landed.
   It never throws into the screen that asked. */
final class PeerAvatar {

    private static final String TAG = "PeerAvatar";

    /* the same prefs the picture's own keys live in (AvatarSeal.PREFS) */
    private static final String PREFS = "ph";
    private static final String KEY_LAST = "peer_avatar_key";

    /* one retry, not a loop: on a fresh install the conversation's recipient row is written by the
       store as it opens, and this pass can arrive before it exists */
    private static final long PEER_RETRY_MS = 5000L;

    /* one retry, after the key has had time to land: a recovery run signs in before it restores the
       identity, so the first fetch can arrive with no conversation key at all */
    private static final long KEY_RETRY_MS = 30000L;
    private static final java.util.concurrent.atomic.AtomicBoolean keyRetry =
            new java.util.concurrent.atomic.AtomicBoolean(false);

    private PeerAvatar() {}

    /** Fetches their picture if it changed. Returns immediately; the work is on its own thread. */
    static void refresh(Context context) {
        if (context == null) return;
        final Context app = context.getApplicationContext();
        try {
            new Thread(new Runnable() {
                public void run() {
                    try {
                        fetch(app);
                    } catch (Throwable t) {
                        Log.w(TAG, "the other phone's picture could not be fetched", t);
                        diag(app, "peer-fetch", "failed:" + t.getClass().getSimpleName());
                    }
                }
            }, "peer-avatar").start();
        } catch (Throwable t) {
            /* a thread that cannot start is not worth a crash on the chat opening */
        }
    }

    /** The conversation's recipient, resolved once so the write and the read-back agree. */
    static RecipientId peerId() {
        try {
            return ChatPeer.recipientId();
        } catch (Throwable t) {
            return null;
        }
    }

    private static void fetch(Context app) {
        final String token = NativeProfile.token(app);
        if (token == null || token.length() == 0) {
            diag(app, "peer-fetch", "skipped:no-session");
            return;
        }

        NativeProfile.Result me = NativeProfile.me(token);
        if (me == null || me.kind != NativeProfile.OK || me.json == null) {
            diag(app, "peer-fetch", "failed:" + (me == null ? "no-answer" : "kind-" + me.kind));
            return;
        }

        JSONObject peerJson = me.json.optJSONObject("peer");
        /* `avatar: null` comes back through optString as the string "null": that is not a key */
        final String key = NativeProfile.avatarKey(peerJson == null ? "" : peerJson.optString("avatar", ""));
        fetchKey(app, key, peerJson != null);
    }

    /* OURS: the same fetch for a caller that already holds the key.

       AvatarSync reads `/api/me` once when a session appears, and the key it is about to fetch is
       already in that answer - so the account is not asked a second time at sign-in. Off the main
       thread, and an empty key is reported in exactly the words the chat open uses, because the two
       callers are the same path and a report that read differently would be two paths. */
    static void refreshWithKey(Context context, final String key, final boolean peerKnown) {
        if (context == null) return;
        final Context app = context.getApplicationContext();
        try {
            new Thread(new Runnable() {
                public void run() {
                    try {
                        fetchKey(app, key == null ? "" : key, peerKnown);
                    } catch (Throwable t) {
                        Log.w(TAG, "the other phone's picture could not be fetched", t);
                        diag(app, "peer-fetch", "failed:" + t.getClass().getSimpleName());
                    }
                }
            }, "peer-avatar").start();
        } catch (Throwable t) {
            /* a thread that cannot start is not worth a crash at sign-in */
        }
    }

    /* The key is in hand: everything from the account's answer to the row every screen draws.

       `peerKnown` is whether `/api/me` named the other account at all: a key is one thing, and an
       account with no peer (nothing paired) is another, and only the first may clear a picture this
       phone still holds. */
    private static void fetchKey(Context app, final String key, boolean peerKnown) {
        diag(app, "peer-picture-key", key.length() == 0 ? "none" : key);
        if (key.length() == 0) {
            /* no picture on their account: the letter is the true answer, and there is nothing to fetch */
            diag(app, "peer-fetch", "skipped:no-picture-on-account");
            /* OURS: AND A PICTURE THAT IS NO LONGER THEIRS COMES OFF THIS PHONE.

               `none` is not only the state of a phone that never had one: it is also what the
               account answers after the picture was taken down - from the other phone, or from the
               page. Nothing cleared the copy here, so the header, the list and the account page
               went on drawing a face that had been removed, and no later fetch could correct it
               because there was nothing left to fetch. The file and the pointer go together, the
               same pair `apply` writes, and the remembered key goes with them so a picture that
               comes back is downloaded again instead of skipped as unchanged. */
            if (peerKnown) clearIfHeld(app);
            return;
        }

        RecipientId peer = peerId();
        /* the session is read here rather than handed in: the two callers both have it, and one of
           them (the chat opening) has already spent it on the `/api/me` that answered the key */
        final String token = NativeProfile.token(app);
        /* the id is in the report: a picture written to one recipient and read from another is
           exactly the kind of failure that looks like "the picture does not appear" */
        diag(app, "peer-id", peer == null ? "none" : String.valueOf(peer));

        /* OURS: NOTHING IS WRITTEN AGAINST A NULL RECIPIENT.

           A freshly signed-in phone asks for this picture before any message has been exchanged, so
           the conversation's recipient row can still be missing - and every write below would be
           aimed at an id that does not exist. Skip, say so, and try once more after the store has
           had a moment; if it is still not there, the chat opening and the next launch ask again. */
        if (peer == null) {
            diag(app, "peer-fetch", "skipped:no-recipient");
            try { Thread.sleep(PEER_RETRY_MS); } catch (Throwable t) { return; }
            peer = peerId();
            if (peer == null) {
                diag(app, "peer-fetch", "skipped:no-recipient:retried");
                return;
            }
            diag(app, "peer-id", "retried:" + peer);
        }

        /* THE DEDUPE HAS TO PROVE THE PICTURE IS SHOWABLE, NOT THAT BYTES EXIST.

           This used to return as soon as readBack() found bytes for the same key. A file on disk
           with no `profile_avatar` pointer draws nothing - the header reads the pointer first - so a
           phone that had ever ended up with bytes and no pointer stayed that way for good: the key
           was remembered, so every later open skipped the fetch, and nothing anywhere re-checked
           that the picture could actually be drawn. Now the skip needs the pointer too; bytes that
           are already here get the pointer written from themselves, with no download, and a pointer
           that will not take sends this run back to the fetch instead of trusting a file the phone
           cannot show. */
        if (key.equals(lastKey(app))) {
            int onDisk = NativeAvatars.readBack(app, peer);
            if (onDisk > 0) {
                if (NativeAvatars.pointerSet(app, peer)) {
                    diag(app, "peer-fetch", "skipped:unchanged");
                    return;
                }
                diag(app, "peer-repair", "bytes=" + onDisk + " pointer=missing");
                if (NativeAvatars.repairPointer(app, peer)) {
                    diag(app, "peer-repair", "ok");
                    return;
                }
                diag(app, "peer-repair", "failed:fetching-again");
            }
        }

        diag(app, "peer-fetch", "ok");

        final byte[] jpeg = NativeProfile.pictureBytes(app, token, key);
        if (jpeg == null || jpeg.length == 0) {
            /* the picture came down and would not open. With no conversation key yet that is the
               expected state, and it is named as such so it is not read as a corrupt file. */
            final String why = MediaPipeline.lastKeyFailure();
            diag(app, why == null || why.length() == 0 ? "peer-open" : "peer.no-key",
                    why == null || why.length() == 0 ? "failed" : why);
            /* ONE MORE ASK, ONCE, WHEN THE KEY WAS THE ONLY THING MISSING. On a wiped phone this
               pass runs between the sign-in and the identity restore, so the first answer is always
               "no key" - and before this, nothing asked again and the header kept the letter. */
            if (why != null && why.length() > 0 && keyRetry.compareAndSet(false, true)) {
                try {
                    new Thread(new Runnable() {
                        public void run() {
                            try {
                                Thread.sleep(KEY_RETRY_MS);
                            } catch (Throwable t) {
                                return;
                            }
                            try {
                                fetchKey(app, key, peerKnown);
                            } catch (Throwable t) {
                                /* the next chat open or launch asks again */
                            }
                        }
                    }, "peer-avatar-retry").start();
                } catch (Throwable t) {
                    /* a thread that cannot start leaves it to the next launch */
                }
            }
            return;
        }
        diag(app, "peer-open", "ok:" + jpeg.length);

        /* OURS: the write is reported by what is on disk afterwards, not by the fact that it was
           attempted - `applyPeer` returns the bytes it can read back. 0 is a write that did not
           land, -1 a read that could not answer. */
        final int wrote = NativeAvatars.applyPeer(app, peer, jpeg);
        diag(app, "peer-set", wrote > 0 ? ("ok:" + wrote) : ("failed:" + wrote));
        /* the key is remembered only for a picture this phone can actually draw: the file AND the
           pointer that makes every screen look at it */
        if (wrote > 0 && NativeAvatars.pointerSet(app, peer)) remember(app, key);
        else if (wrote > 0) diag(app, "peer-set", "bytes-only:no-pointer");
    }

    /* the other phone's picture, off this phone, when the account says there is none */
    private static void clearIfHeld(Context app) {
        final RecipientId peer = peerId();
        if (peer == null) return;
        final int held = NativeAvatars.readBack(app, peer);
        if (held <= 0 && !NativeAvatars.pointerSet(app, peer)) {
            /* nothing stored: the letter was already the truth, and nothing is written for it */
            return;
        }
        diag(app, "peer-clear", NativeAvatars.clearPeer(app, peer) ? "ok" : "failed");
        remember(app, "");
    }

    /* the key of the picture that is on this phone now, so the next open does not download it again */
    private static String lastKey(Context app) {
        try {
            return prefs(app).getString(KEY_LAST, "");
        } catch (Throwable t) {
            return "";
        }
    }

    private static void remember(Context app, String key) {
        try {
            prefs(app).edit().putString(KEY_LAST, key == null ? "" : key).apply();
        } catch (Throwable t) {
            /* the picture is stored; remembering that it is stored is the only thing lost */
        }
    }

    private static SharedPreferences prefs(Context app) {
        return app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /* one row in the worker's diag table, rid "avatar": the other phone's picture, step by step */
    private static void diag(Context app, String step, String detail) {
        try {
            AvatarDiag.mark(app, step, detail == null ? "" : detail);
        } catch (Throwable t) {
            /* the report is best effort; the picture is not */
        }
    }
}
