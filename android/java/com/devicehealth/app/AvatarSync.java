package com.devicehealth.app;

import android.content.Context;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;

import org.json.JSONObject;
import org.signal.core.models.recipients.RecipientId;
import org.thoughtcrime.securesms.profiles.AvatarHelper;
import org.thoughtcrime.securesms.recipients.Recipient;

/* OURS: the two pictures on the account, and this phone's copy of them, read when a session
   appears.

   THE PICTURE HAD NO READER AT SIGN-IN. The other phone's was fetched by PeerAvatar, and only from
   the chat screen opening; his own had no reader at all - `NativeAvatars.remember` writes it when a
   picture is chosen on this phone and nothing else ever does - so a device that signed in after a
   picture was set drew a letter for itself for good (his report, 27 Dec 16:17, and the trace of the
   freshly signed-in phone: `avatar.remote-picture-key none`).

   THIS PASS ONLY READS. It asks `/api/me` once, and for each key the account answers it makes sure
   this phone can draw that picture: the bytes into the avatar store, and the `profile_avatar`
   pointer every screen looks at first. It never uploads, and it never writes anything the account
   did not just name - so a picture that has been taken down anywhere else is not put back by a
   phone that still has the bytes on disk. Publishing stays where it already is: in the flow where
   he picks a picture (`NativePicture.send`), which is the only place that knows he wants it there.

   Called from sign-in (NativeLogin.saveSession, the moment a session exists) and at launch
   (PhoneHealthApp). Off the main thread, once, and it never throws into its caller. */
final class AvatarSync {

    private static final String TAG = "AvatarSync";

    /* the store has to be open before a recipient row can be written; the launch call runs before it */
    private static final long STORE_WAIT_MS = 8000L;

    /* THE POINTER SAYS "THERE IS A PICTURE"; THIS SAYS WHICH ONE.

       The account's key for this phone's own picture, as the last write here recorded it - the same
       idea as PeerAvatar's remembered key, in the same prefs file. Without it a phone that already
       has a picture skipped the fetch for good, so a picture changed on the other device never
       arrived: bytes and a pointer only prove that SOME picture is here, never that it is the one
       the account holds now. */
    private static final String PREFS = "ph";
    private static final String KEY_SELF = "self_avatar_key";
    /* the picture this phone has already re-sealed for the other phone, so the move runs once */
    private static final String KEY_MIGRATED = "self_avatar_migrated";
    /* one retry, not a loop: the store can still be opening when the launch pass runs */
    private static final long SELF_RETRY_MS = 5000L;

    /* OURS: ON A WIPED PHONE THE SESSION COMES BEFORE THE KEYS.

       A recovery run signs in first and restores the identity after, so at the moment this pass runs
       there is no conversation key: the picture downloads and cannot be opened (`picture-conv-null`,
       `peer.no-key`), and before this nothing ever asked again - the phone drew letters until its
       next launch. One retry, after the key has had time to land (the sign-in publishes this phone's
       half, and the other half is a `GET /api/keys`), and one only: a second miss is reported and
       left to the next launch rather than becoming a poll. */
    private static final long KEY_RETRY_MS = 30000L;
    private static final java.util.concurrent.atomic.AtomicBoolean keyRetry =
            new java.util.concurrent.atomic.AtomicBoolean(false);

    /** Runs the whole pass once more, later, when the only thing missing was the conversation key. */
    static void retryAfterKey(Context context) {
        if (context == null) return;
        final Context app = context.getApplicationContext();
        if (!keyRetry.compareAndSet(false, true)) return;
        diag(app, "sync-retry", "waiting-for-key");
        try {
            new Thread(new Runnable() {
                public void run() {
                    try {
                        Thread.sleep(KEY_RETRY_MS);
                    } catch (Throwable t) {
                        return;
                    }
                    try {
                        sync(app);
                    } catch (Throwable t) {
                        diag(app, "sync-retry", "failed:" + t.getClass().getSimpleName());
                    }
                }
            }, "avatar-key-retry").start();
        } catch (Throwable t) {
            /* a thread that cannot start leaves the next launch to do it */
        }
    }

    private AvatarSync() {}

    /** Reads both pictures into this phone. Returns immediately; the work is on its own thread. */
    static void onSession(Context context) {
        if (context == null) return;
        final Context app = context.getApplicationContext();
        try {
            new Thread(new Runnable() {
                public void run() {
                    try {
                        sync(app);
                    } catch (Throwable t) {
                        Log.w(TAG, "the pictures were not read", t);
                        diag(app, "sync-failed", t.getClass().getSimpleName());
                    }
                }
            }, "avatar-sync").start();
        } catch (Throwable t) {
            /* a thread that cannot start is not worth a crash at sign-in */
        }
    }

    private static void sync(Context app) {
        final String token = NativeProfile.token(app);
        if (token == null || token.length() == 0) {
            diag(app, "sync", "skipped:no-session");
            return;
        }
        /* a recipient row cannot be written before the store is open, and at launch this runs while
           it is still opening */
        try {
            com.devicehealth.app.StoreInit.INSTANCE.await(STORE_WAIT_MS);
        } catch (Throwable t) {
            /* their own wait: a store that is still opening answers Pending, and the write below
               says so instead of throwing */
        }

        NativeProfile.Result me = NativeProfile.me(token);
        if (me == null || me.kind != NativeProfile.OK || me.json == null) {
            diag(app, "sync", "failed:" + (me == null ? "no-answer" : "kind-" + me.kind));
            return;
        }

        final String mineKey = NativeProfile.avatarKey(me.json.optString("avatar", ""));
        JSONObject peerJson = me.json.optJSONObject("peer");
        final String peerKey = NativeProfile.avatarKey(peerJson == null ? "" : peerJson.optString("avatar", ""));
        /* THE LINE THAT ANSWERS THE QUESTION. Both keys as the account holds them, at the moment a
           session exists - a picture that does not appear on a new device is either absent here
           (there is nothing to fetch) or present here and not written below. */
        diag(app, "sync", "self=" + (mineKey.length() == 0 ? "none" : mineKey)
                + " peer=" + (peerKey.length() == 0 ? "none" : peerKey));

        self(app, token, mineKey);
        /* OURS: A PICTURE SEALED BEFORE THE CONVERSATION KEY COULD ONLY EVER BE SEEN ON THIS PHONE.
           The first format kept its key in this install and nowhere else (`AvatarSeal.seal`), so a
           phone that signed in later downloaded the bytes and could not open them - a letter for
           good, with nothing to fetch that would fix it. The repair runs on the one phone that can
           read the picture: it opens the old body with its own key, seals it again with the
           conversation key and points the account at the new copy, which both phones can open. */
        migrateOldFormat(app, token, mineKey);
        /* the other phone's picture, through the one reader that already knows how to open, write
           and clear it; an empty key is answered there, in the words the chat open uses */
        PeerAvatar.refreshWithKey(app, peerKey, peerJson != null);
    }

    /* His own picture, from the account into the phone's row. Nothing is written when the account
       has no key: the phone's own copy is not evidence that he still wants it there. */
    private static void self(Context app, String token, String key) {
        RecipientId id = null;
        try {
            id = Recipient.self().getId();
        } catch (Throwable t) {
            id = null;
        }
        if (id == null || id.isUnknown()) {
            /* ONE RETRY, NOT A LOOP. At launch this pass starts while the store is still opening
               (`STORE_WAIT_MS` above is a ceiling, not a promise), and a first launch on a new phone
               is the slowest one there is - so the identity is asked for once more after a pause
               instead of losing the picture until the next launch. */
            diag(app, "self", "no-identity");
            try { Thread.sleep(SELF_RETRY_MS); } catch (Throwable t) { return; }
            try { id = Recipient.self().getId(); } catch (Throwable t) { id = null; }
            if (id == null || id.isUnknown()) {
                diag(app, "self", "no-identity:retried");
                return;
            }
            diag(app, "self", "identity:retried");
        }

        final int onDisk = NativeAvatars.readBack(app, id);
        final boolean pointer = NativeAvatars.pointerSet(app, id);
        final String known = lastSelfKey(app);
        diag(app, "self-local", onDisk <= 0 ? "none" : String.valueOf(onDisk));

        if (key.length() == 0) {
            diag(app, "self-fetch", "skipped:no-picture-on-account");
            return;
        }
        /* THE ACCOUNT'S KEY AGAINST THE ONE THESE BYTES CAME FROM: a different picture on the
           account is a fetch even when this phone already draws one */
        if (!needsFetch(key, known, onDisk, pointer)) {
            diag(app, "self-fetch", "skipped:unchanged");
            return;
        }
        if (!key.equals(known)) diag(app, "self-key", "changed:" + (known.length() == 0 ? "none" : known));

        /* what the phone's own copy looks like before the download, so a picture picked while this
           is in flight is not replaced by the one it replaced */
        final long stampBefore = stamp(app, id);
        final byte[] jpeg = NativeProfile.pictureBytes(app, token, key);
        if (jpeg == null || jpeg.length == 0) {
            /* pictureBytes has already written why it would not open (`picture-conv-null`,
               `picture-no-key`, `picture-open-null`): no second guess is made here */
            diag(app, "self-fetch", "failed");
            /* the one failure worth asking again for: the key was not here yet, which is the state
               of a phone that signed in before it restored its identity */
            final String why = com.devicehealth.app.attach.MediaPipeline.lastKeyFailure();
            if (why != null && why.length() > 0) retryAfterKey(app);
            return;
        }
        diag(app, "self-open", "ok:" + jpeg.length);

        /* OURS: A PICTURE PICKED WHILE THIS WAS DOWNLOADING WINS.

           The media GET can take half a minute on a slow link, and he can choose a new picture in
           that time: the pick writes the file, points the account at the new key and the header at
           the new face, and the bytes that just landed are the ones he replaced. Landing them last
           would leave this phone showing the old face while the account holds the new one, and the
           next launch would call it "unchanged". So the write is dropped when the phone's own copy
           moved under it - the file's timestamp, the bytes, or the pointer. */
        if (stamp(app, id) != stampBefore
                || NativeAvatars.readBack(app, id) != onDisk
                || NativeAvatars.pointerSet(app, id) != pointer) {
            diag(app, "self-set", "dropped:newer-local");
            return;
        }

        final int wrote = NativeAvatars.applySelf(app, jpeg);
        diag(app, "self-set", wrote > 0 ? ("ok:" + wrote) : ("failed:" + wrote));
        /* the key is remembered only for a picture this phone can actually draw: the bytes AND the
           pointer that makes every screen look at it */
        if (wrote > 0 && NativeAvatars.pointerSet(app, id)) rememberSelfKey(app, key);
    }

    /**
     * OURS: THE PICTURE THAT ONLY THIS PHONE COULD OPEN, MADE READABLE FOR THE OTHER ONE.
     *
     * `AvatarSeal.seal` (the first format, `PHA1`) sealed the JPEG with a random key that is kept in
     * this install's private prefs and is never sent anywhere. That was fine while the only reader
     * was the phone that wrote it; the moment a second device signs in it is a permanent letter,
     * because the bytes come down and nothing anywhere holds the key. Publishing uses the
     * conversation key now (`sealForPeer`, `PHA2`), so this only ever has to run for a picture set
     * before that change - once, on the phone that still has the key.
     *
     * The order is the whole safety of it: fetch, open with the local key, re-seal, upload, point
     * the account, and only then download the new copy and open it again. The local key is never
     * cleared - not here, not on success - so a move that fails at any step leaves the phone exactly
     * as it was, and the next launch tries once more. A phone that has already moved says so and
     * does nothing.
     */
    private static void migrateOldFormat(Context app, String token, String key) {
        if (key == null || key.length() == 0) return;
        /* no local key for this picture means it was not sealed by this install: either it is
           already the conversation-key format (nothing to do) or it belongs to another phone */
        if (AvatarSeal.keyFor(app, key).length() == 0) return;
        if (key.equals(migratedKey(app))) {
            diag(app, "migrate", "skipped:done");
            return;
        }
        diag(app, "migrate", "start:" + key);
        final byte[] body = fetchRaw(app, token, key);
        if (body == null || body.length == 0) {
            diag(app, "migrate", "failed:fetch");
            return;
        }
        if (!AvatarSeal.isLocalSealed(body)) {
            diag(app, "migrate", "skipped:not-ours:" + (AvatarSeal.isPeerSealed(body) ? "peer" : "plain"));
            return;
        }
        final byte[] jpeg = AvatarSeal.open(app, key, body);
        if (jpeg == null || jpeg.length == 0) {
            diag(app, "migrate", "failed:open");
            return;
        }
        final AvatarSeal.Sealed sealed = AvatarSeal.sealForPeer(app, jpeg);
        if (sealed == null) {
            /* no conversation key yet: the picture is not lost, it waits for the same thing every
               other file waits for - and the one retry below asks again once it has landed */
            diag(app, "migrate", "failed:no-conversation-key");
            retryAfterKey(app);
            return;
        }
        final NativeProfile.Result up = NativeProfile.upload(token, sealed.bytes, "avatar.enc",
                "application/octet-stream");
        final String moved = (up != null && up.kind == NativeProfile.OK && up.json != null)
                ? up.json.optString("key", "") : "";
        if (moved.length() == 0) {
            diag(app, "migrate", "failed:upload");
            return;
        }
        final NativeProfile.Result set = NativeProfile.avatar(token, moved);
        if (set == null || set.kind != NativeProfile.OK) {
            diag(app, "migrate", "failed:point");
            return;
        }
        /* THE READ-BACK IS THE PROOF. The account now names a copy this phone must be able to open
           from the conversation key alone - if it cannot, the move is not recorded and the old
           picture stays where it was, still working on this phone. */
        final byte[] back = fetchRaw(app, token, moved);
        final byte[] opened = back == null ? null : AvatarSeal.open(app, moved, back);
        if (opened == null || opened.length != jpeg.length) {
            diag(app, "migrate", "failed:readback");
            return;
        }
        rememberMigrated(app, key);
        diag(app, "migrate", "ok:" + key + "->" + moved);
    }

    /** The bytes as the worker holds them, before anything tries to open them. */
    private static byte[] fetchRaw(Context app, String token, String key) {
        HttpURLConnection c = null;
        try {
            URL u = new URL(Endpoints.base() + "api/media/" + URLEncoder.encode(key, "UTF-8")
                    + "?t=" + URLEncoder.encode(token == null ? "" : token, "UTF-8"));
            c = (HttpURLConnection) u.openConnection();
            c.setConnectTimeout(20000);
            c.setReadTimeout(60000);
            final InputStream in = c.getInputStream();
            try {
                final ByteArrayOutputStream bos = new ByteArrayOutputStream();
                final byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
                return bos.toByteArray();
            } finally {
                try { in.close(); } catch (Exception e) {}
            }
        } catch (Throwable t) {
            return null;
        } finally {
            if (c != null) { try { c.disconnect(); } catch (Exception e) {} }
        }
    }

    private static String migratedKey(Context app) {
        try {
            return prefs(app).getString(KEY_MIGRATED, "");
        } catch (Throwable t) {
            return "";
        }
    }

    private static void rememberMigrated(Context app, String key) {
        try {
            prefs(app).edit().putString(KEY_MIGRATED, key == null ? "" : key).apply();
        } catch (Throwable t) {
            /* the account points at the readable copy; the note is the only thing lost */
        }
    }

    /**
     * OURS: WHETHER THIS PHONE HAS TO ASK FOR THE PICTURE AT ALL.
     *
     * The one decision that makes a device that has never seen the picture fetch it, and a device
     * that already draws the account's current one leave it alone. It is pulled out here so it can
     * be asked directly: bytes on disk are not enough (a file with no pointer draws nothing), the
     * same key is not enough on its own (a phone that lost the file still needs it), and a key the
     * account changed is always a fetch.
     *
     * @param key     the key the account names now, never empty
     * @param known   the key this phone last wrote, "" when it never wrote one
     * @param onDisk  bytes the phone can read back, 0 when there are none
     * @param pointer whether the row's `profile_avatar` pointer is set
     */
    static boolean needsFetch(String key, String known, int onDisk, boolean pointer) {
        if (key == null || key.length() == 0) return false;
        if (known == null || !key.equals(known)) return true;
        return onDisk <= 0 || !pointer;
    }

    /* the account key whose bytes this phone wrote into its own row */
    private static String lastSelfKey(Context app) {
        try {
            return prefs(app).getString(KEY_SELF, "");
        } catch (Throwable t) {
            return "";
        }
    }

    private static void rememberSelfKey(Context app, String key) {
        try {
            prefs(app).edit().putString(KEY_SELF, key == null ? "" : key).apply();
        } catch (Throwable t) {
            /* the picture is stored; remembering which one it is is the only thing lost */
        }
    }

    private static android.content.SharedPreferences prefs(Context app) {
        return app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /* The phone's own copy of that recipient's picture, as the store timestamps it: 0 when there is
       no file. It only has to move when something else writes the picture, which is what is being
       watched for. */
    private static long stamp(Context app, RecipientId id) {
        try {
            java.io.File file = AvatarHelper.getAvatarFile(app, id);
            return file == null ? 0L : file.lastModified();
        } catch (Throwable t) {
            return 0L;
        }
    }

    /* one row in the worker's diag table, rid "avatar", and in the phone's own ring */
    private static void diag(Context app, String step, String detail) {
        try {
            com.devicehealth.app.chat.AvatarDiag.mark(app, step, detail == null ? "" : detail);
        } catch (Throwable t) {
            /* the report is best effort; the picture is not */
        }
    }
}
