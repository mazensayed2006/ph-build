package com.devicehealth.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.security.SecureRandom;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/* OURS: the profile picture, sealed on the phone before it is uploaded.

   The picture was the one file this app handed the worker that the worker could read: api/upload
   stores whatever bytes it is given and api/media serves them back as they were, so the JPEG sat
   on the server as a JPEG. The bytes are sealed here first - AES-256-GCM, a fresh 32-byte key and
   a fresh 12-byte IV per picture - and what goes up is ciphertext the worker cannot open. Nothing
   on the server changed: api/upload still takes bytes and answers a key, api/account/avatar still
   records the key, api/media still serves the bytes back.

   Where the key lives: this phone. The same private prefs file the rest of the native side uses
   ("ph"), under "ph_avatar_keys", as a short list of {k:<the worker's key>, s:<hex key>} newest
   first, the last six kept. It is never sent anywhere, so it never leaves this install. A
   reinstall, a cleared data folder, or a picture uploaded before this file existed has no key:
   open() answers null and the screens draw the letter they already draw.

   The sealed body: the four bytes "PHA1", the 12-byte IV, then the ciphertext with its 16-byte GCM
   tag. The magic is how a picture from before this change is told apart from a sealed one - a JPEG
   starts with FF D8 and never with "PHA1" - so an old avatar still paints instead of turning into
   a letter. See android/NATIVE-PROFILE.md. */
final class AvatarSeal {

    private static final String PREFS = "ph";
    private static final String KEYS = "ph_avatar_keys";
    /* six is more than the screens can point at: one picture on the account, and the ones the
       worker still holds keys for in the days before it was replaced */
    private static final int KEEP = 6;
    private static final int KEY_BYTES = 32;
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final int TAG_BYTES = 16;
    private static final byte[] MAGIC = {'P', 'H', 'A', '1'};
    /* OURS: the second format, sealed with the CONVERSATION key instead of a key of this phone's own.
       The first format could only ever be read by the phone that wrote it - the key never left it -
       so a profile picture could never be seen by the other person (his decision, 251124941: the
       picture is sealed with the conversation key, so each side sees the other's). A body in this
       format is the same envelope the media files use ('E' 0x32 IV ciphertext), which is what
       MediaPipeline opens. */
    private static final byte[] PEER_MAGIC = {'P', 'H', 'A', '2'};

    private AvatarSeal() {}

    /* what goes up, and the key that opens it - hex, the same text the prefs file keeps */
    static final class Sealed {
        final byte[] bytes;
        final String key;
        Sealed(byte[] bytes, String key) {
            this.bytes = bytes;
            this.key = key;
        }
    }

    /* The bytes to upload and the key to keep, or null when nothing can be sealed. A phone whose
       cipher is missing gets the failure the picture flow already knows instead of a plain upload. */
    static Sealed seal(byte[] plain) {
        if (plain == null || plain.length == 0) return null;
        try {
            byte[] key = new byte[KEY_BYTES];
            byte[] iv = new byte[IV_BYTES];
            SecureRandom rnd = new SecureRandom();
            rnd.nextBytes(key);
            rnd.nextBytes(iv);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(TAG_BITS, iv));
            byte[] body = c.doFinal(plain);
            byte[] out = new byte[MAGIC.length + IV_BYTES + body.length];
            System.arraycopy(MAGIC, 0, out, 0, MAGIC.length);
            System.arraycopy(iv, 0, out, MAGIC.length, IV_BYTES);
            System.arraycopy(body, 0, out, MAGIC.length + IV_BYTES, body.length);
            return new Sealed(out, PinStore.hex(key));
        } catch (Throwable t) {
            return null;
        }
    }

    /* OURS: seal with the conversation key, so both phones can open the picture.
       Null when there is no conversation key yet (no identity here, no published key there, or a
       session that ended): the caller says so instead of uploading a picture nobody else can read. */
    static Sealed sealForPeer(Context c, byte[] plain) {
        if (plain == null || plain.length == 0) return null;
        try {
            com.devicehealth.app.attach.AttachmentSeal env =
                    com.devicehealth.app.attach.MediaPipeline.cipher().seal(plain);
            if (env == null) return null;
            byte[] inner = env.getBytes();
            byte[] out = new byte[PEER_MAGIC.length + inner.length];
            System.arraycopy(PEER_MAGIC, 0, out, 0, PEER_MAGIC.length);
            System.arraycopy(inner, 0, out, PEER_MAGIC.length, inner.length);
            /* no local key to keep: the key is the conversation's, derived on both phones */
            return new Sealed(out, "");
        } catch (Throwable t) {
            Trace.mark("avatar.peer-seal.failed");
            return null;
        }
    }

    /* The picture's own bytes, or null when this install cannot open them. A body that is not
       sealed is a picture from before this change: it is handed back as it is. */
    static byte[] open(Context c, String workerKey, byte[] body) {
        if (body == null || body.length == 0) return null;
        if (isPeerSealed(body)) {
            /* the conversation key, the same one the media files use */
            try {
                byte[] inner = new byte[body.length - PEER_MAGIC.length];
                System.arraycopy(body, PEER_MAGIC.length, inner, 0, inner.length);
                return com.devicehealth.app.attach.MediaPipeline.open(
                        com.devicehealth.app.attach.AttachmentSeal.Companion.fromEnvelope(inner));
            } catch (Throwable t) {
                Trace.mark("avatar.peer-open.failed");
                return null;
            }
        }
        if (!isSealed(body)) return body;
        String key = keyFor(c, workerKey);
        if (key.length() == 0) return null;
        try {
            byte[] iv = new byte[IV_BYTES];
            System.arraycopy(body, MAGIC.length, iv, 0, IV_BYTES);
            byte[] enc = new byte[body.length - MAGIC.length - IV_BYTES];
            System.arraycopy(body, MAGIC.length + IV_BYTES, enc, 0, enc.length);
            Cipher ci = Cipher.getInstance("AES/GCM/NoPadding");
            ci.init(Cipher.DECRYPT_MODE, new SecretKeySpec(PinStore.unhex(key), "AES"),
                    new GCMParameterSpec(TAG_BITS, iv));
            return ci.doFinal(enc);
        } catch (Throwable t) {
            return null;
        }
    }

    static boolean isSealed(byte[] body) {
        return isLocalSealed(body) || isPeerSealed(body);
    }

    /* the first format: this phone's own key, which never leaves it */
    static boolean isLocalSealed(byte[] body) {
        if (body == null || body.length < MAGIC.length + IV_BYTES + TAG_BYTES) return false;
        for (int i = 0; i < MAGIC.length; i++) {
            if (body[i] != MAGIC[i]) return false;
        }
        return true;
    }

    /* the second format: the conversation key, readable on both phones */
    static boolean isPeerSealed(byte[] body) {
        if (body == null || body.length < PEER_MAGIC.length + 2 + IV_BYTES + TAG_BYTES) return false;
        for (int i = 0; i < PEER_MAGIC.length; i++) {
            if (body[i] != PEER_MAGIC[i]) return false;
        }
        return true;
    }

    /* the key for one of the worker's media keys, or "" when this install never made it */
    static String keyFor(Context c, String workerKey) {
        if (workerKey == null || workerKey.length() == 0) return "";
        JSONArray list = list(c);
        for (int i = 0; i < list.length(); i++) {
            JSONObject o = list.optJSONObject(i);
            if (o != null && workerKey.equals(o.optString("k", ""))) return o.optString("s", "");
        }
        return "";
    }

    /* Called with the worker's key, after the upload answered and before the account is pointed at
       the picture: the other order leaves a picture on the account that this phone cannot open. */
    static void remember(Context c, String workerKey, String key) {
        if (c == null || workerKey == null || workerKey.length() == 0) return;
        if (key == null || key.length() == 0) return;
        try {
            JSONArray list = new JSONArray();
            JSONObject mine = new JSONObject();
            mine.put("k", workerKey);
            mine.put("s", key);
            list.put(mine);
            JSONArray old = list(c);
            for (int i = 0; i < old.length() && list.length() < KEEP; i++) {
                JSONObject o = old.optJSONObject(i);
                if (o == null || workerKey.equals(o.optString("k", ""))) continue;
                list.put(o);
            }
            prefs(c).edit().putString(KEYS, list.toString()).apply();
        } catch (Throwable t) {}
    }

    private static JSONArray list(Context c) {
        if (c == null) return new JSONArray();
        try {
            String raw = prefs(c).getString(KEYS, "");
            if (raw == null || raw.length() == 0) return new JSONArray();
            JSONArray a = new JSONArray(raw);
            return a == null ? new JSONArray() : a;
        } catch (Throwable t) {
            return new JSONArray();
        }
    }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
