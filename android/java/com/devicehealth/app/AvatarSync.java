package com.devicehealth.app;

import android.content.Context;
import android.util.Log;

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
            diag(app, "self", "no-identity");
            return;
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
        if (key.equals(known) && onDisk > 0 && pointer) {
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
