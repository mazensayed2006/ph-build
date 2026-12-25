package com.devicehealth.app;

import android.content.Context;
import android.util.Log;

import com.devicehealth.app.chat.ChatPeer;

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
        RecipientId peer = null;
        try {
            peer = ChatPeer.recipientId();
        } catch (Throwable t) {
            Log.w(TAG, "could not read the conversation's recipient", t);
        }
        if (peer == null) {
            /* nothing is paired yet: the picture is on the account, and the header has no recipient
               to draw it for until the conversation exists */
            Log.w(TAG, "no conversation recipient yet: the picture stays on the account");
            return;
        }
        apply(app, peer, jpeg);
    }

    private static void apply(Context app, RecipientId id, byte[] jpeg) {
        try {
            /* the file first: the pointer is only read as "there is a picture" when the file is there */
            AvatarHelper.setAvatar(app, id, new ByteArrayInputStream(jpeg));
            SignalDatabase.recipients().setProfileAvatar(id, LOCAL, true);
            Recipient.live(id).refresh();
        } catch (Throwable t) {
            Log.w(TAG, "the picture did not reach the avatar store", t);
        }
    }
}
