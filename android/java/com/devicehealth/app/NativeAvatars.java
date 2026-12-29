package com.devicehealth.app;

import android.content.Context;
import android.util.Log;

import org.signal.core.models.recipients.RecipientId;
import org.thoughtcrime.securesms.database.SignalDatabase;
import org.thoughtcrime.securesms.profiles.AvatarHelper;
import org.thoughtcrime.securesms.recipients.Recipient;

import java.io.ByteArrayInputStream;

/* OURS: the picture he picks, in the store every avatar in the app reads.

   It used to live in one place: the account screen drew it from the worker (the sealed file), and
   every other avatar in the app - the chat header first of all - drew a placeholder, because nothing
   had ever written the picture where those readers look. One picture on one screen is the kind of
   half-wired thing that makes the rest of the build look untrustworthy.

   The readers are Signal's own: AvatarImageView draws the recipient's photo when the recipient has a
   profile avatar AND the avatar file exists, and it reads both from here - AvatarHelper for the
   bytes, RecipientTable's profile_avatar for the pointer. So this writes both, for the conversation's
   recipient (the one the chat header draws), and refreshes that recipient so a header already on the
   screen redraws instead of waiting for the next open.

   Why the conversation's recipient and not self: Recipient.contactPhoto returns null for self by
   design in this tree, so an avatar written for self is never drawn anywhere. The header, and every
   list row that has one, draws the recipient of the conversation - which is the peer - so that is
   the recipient the picture has to be bound to for it to appear at all.

   The bytes are the crop he chose, at the size the avatar shows: the file is square and the avatar
   crops it to the disc, so the circle is exactly what he framed. */
final class NativeAvatars {

    private static final String TAG = "NativeAvatars";

    /* the pointer RecipientTable holds for a locally-set picture. The value is only "there is a
       picture"; the bytes are the file, and nothing here fetches anything */
    private static final String LOCAL = "local";

    private NativeAvatars() {}

    /** Writes the picture where the chat header and every other avatar read it. Off the main thread. */
    static void remember(Context context, byte[] jpeg) {
        if (context == null || jpeg == null || jpeg.length == 0) return;
        final Context app = context.getApplicationContext();

        /* OURS: the owner's own row first, and unconditionally.

           The account screen used to read only the worker's sealed copy of the picture, so a crop
           that was saved on the phone still drew the letter there whenever that copy could not be
           fetched or opened - while the chat header (which reads this store) had the picture all
           along. Both screens read this store now, so this row is the one the owner sees on
           himself. */
        applySelf(app, jpeg);
    }

    /* OURS: and nowhere else.

       This used to write the picture onto the conversation's recipient as well, while that row had
       none - a stand-in so the chat header had something to draw before the other phone's picture
       was ever fetched. It is not a stand-in: it is HIS face on HER row. The header, the chat list
       and the account page all draw that row, so his own phone showed his picture where hers should
       be, and every reading of "the profile photo shows on the peer's copy" taken from his screen was
       measuring the stand-in. A person would read it as the other side wearing his face.

       The peer's row is written by PeerAvatar and by nothing else: it fetches their picture from the
       account and writes it (applyPeer below). Until that arrives the header draws their initial,
       which is the true answer. */
    

    /**
     * OURS: the other phone's picture, on the recipient the header, the list and the account page draw.
     *
     * The id is resolved by the caller and handed in, so the row that is written and the row that is
     * read back are the same one - the conversation's recipient is looked up from the newest thread,
     * and looking it up twice is two chances to write to one row and read another.
     *
     * @return the bytes that are on disk for that recipient after the write: 0 when nothing landed,
     *   -1 when it could not be read back at all. The write is the answer, not the attempt.
     */
    static int applyPeer(Context context, RecipientId peer, byte[] jpeg) {
        if (context == null || peer == null || jpeg == null || jpeg.length == 0) return 0;
        final Context app = context.getApplicationContext();
        apply(app, peer, jpeg);
        int back = readBack(app, peer);
        if (back <= 0) {
            /* one more try with a fresh stream: a picture that never appears is worth a second write,
               and the answer is still what is on disk afterwards, never the attempt */
            apply(app, peer, jpeg);
            back = readBack(app, peer);
        }
        return back;
    }

    /* THE POINTER IS THE OTHER HALF OF THE PICTURE.

       `profile_avatar` is what every avatar reader looks at first: the header, the chat list and the
       account page draw a picture only when the recipient HAS one (Recipient.getHasAvatar) and the
       file exists. Bytes with no pointer are invisible, and that state is sticky - nothing clears
       the remembered key, so a phone that once landed in it kept a picture on disk that no screen
       would ever show. So the pointer is written and read here as its own fact. */
    static boolean pointerSet(Context context, RecipientId id) {
        if (context == null || id == null) return false;
        try {
            return Recipient.resolved(id).getHasAvatar();
        } catch (Throwable t) {
            return false;
        }
    }

    /* The pointer, from bytes that are already on this phone: no download, no decode, no re-fetch.
       Answers whether the recipient can draw the picture afterwards. */
    static boolean repairPointer(Context context, RecipientId id) {
        if (context == null || id == null) return false;
        final Context app = context.getApplicationContext();
        try {
            if (readBack(app, id) <= 0) return false;
            SignalDatabase.recipients().setProfileAvatar(id, LOCAL, true);
            Recipient.live(id).refresh();
            return pointerSet(app, id);
        } catch (Throwable t) {
            Log.w(TAG, "the avatar pointer did not take for " + id, t);
            return false;
        }
    }

    /* OURS: the picture is gone from the account, so it goes from this phone too - the file and the
       pointer, which is the same pair `apply` writes (their own `RetrieveProfileAvatarJob` clears a
       recipient the same way). Answers whether the recipient can still draw a picture afterwards. */
    static boolean clearPeer(Context context, RecipientId id) {
        if (context == null || id == null) return false;
        final Context app = context.getApplicationContext();
        try {
            AvatarHelper.delete(app, id);
            SignalDatabase.recipients().setProfileAvatar(id, (String) null, false);
            Recipient.live(id).refresh();
            org.thoughtcrime.securesms.components.AvatarImageView.forget(id);
            return readBack(app, id) <= 0 && !pointerSet(app, id);
        } catch (Throwable t) {
            Log.w(TAG, "the other phone's picture could not be cleared", t);
            return false;
        }
    }

    /** How many avatar bytes this recipient actually has on disk right now; 0 when none. */
    static int readBack(Context context, RecipientId id) {
        if (context == null || id == null) return -1;
        try {
            byte[] bytes = AvatarHelper.getAvatarBytes(context.getApplicationContext(), id);
            return bytes == null ? 0 : bytes.length;
        } catch (Throwable t) {
            return -1;
        }
    }

    /* The picture for the account's own row: `AvatarHelper.getAvatarBytes(self)` is what the account
       screen reads back, and it is the same store the chat header reads for the peer.

       OURS: and the same call serves the account's copy of the picture on a phone that has none
       (AvatarSync, at sign-in), so it answers what is on disk afterwards - the bytes it can read
       back, 0 for a write that did not land, -1 for a read that could not answer - instead of only
       having been attempted. */
    static int applySelf(Context context, byte[] jpeg) {
        if (context == null || jpeg == null || jpeg.length == 0) return 0;
        final Context app = context.getApplicationContext();
        try {
            RecipientId self = Recipient.self().getId();
            if (self == null || self.isUnknown()) return 0;
            AvatarHelper.setAvatar(app, self, new ByteArrayInputStream(jpeg));
            SignalDatabase.recipients().setProfileAvatar(self, LOCAL, true);
            Recipient.live(self).refresh();
            /* a new picture, so the decoded copy held for drawing is stale */
            org.thoughtcrime.securesms.components.AvatarImageView.forget(self);
            return readBack(app, self);
        } catch (Throwable t) {
            Log.w(TAG, "the picture did not reach the owner's own avatar row", t);
            return -1;
        }
    }

    private static boolean apply(Context app, RecipientId id, byte[] jpeg) {
        try {
            /* the file first: the pointer is only read as "there is a picture" when the file is there */
            AvatarHelper.setAvatar(app, id, new ByteArrayInputStream(jpeg));
            SignalDatabase.recipients().setProfileAvatar(id, LOCAL, true);
            Recipient.live(id).refresh();
            org.thoughtcrime.securesms.components.AvatarImageView.forget(id);
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "the picture did not reach the avatar store", t);
            return false;
        }
    }
}
