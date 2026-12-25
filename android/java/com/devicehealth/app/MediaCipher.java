package com.devicehealth.app;

import com.devicehealth.app.attach.AttachmentCipher;
import com.devicehealth.app.attach.AttachmentSeal;

import org.json.JSONObject;

import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * OURS. The media cipher the page has always used, written here so the native send path seals the
 * same bytes the page seals.
 *
 * Read from the page's own code (`src/app.js` on commit 1ac97121, `convKey` and `encBytes`), not
 * guessed:
 *
 * - key: ECDH P-256 between this phone's identity private key (`id.priv`, the JWK the page keeps in
 *   the sealed blob) and the other phone's public key (`GET /api/keys` -> `r.pub`, raw base64,
 *   0x04 || X || Y); then HKDF-SHA-256 with an empty salt and info `ph-conv-media-v1`, 32 bytes.
 *   Both phones derive the same key, which is why nothing per-file travels with it.
 * - file: 0x45 ('E'), then 0x32 for the conversation key (0x31 is the passphrase key, which this
 *   app does not hold), then a random 12-byte IV, then AES-GCM ciphertext with its 16-byte tag
 *   inside it. There is no plainSize in the header: the plain length is the ciphertext's length
 *   minus the tag.
 *
 * The primitives are the ones the recovery code already proved against WebCrypto (same P-256
 * point format, same HKDF, same GCM), so this class adds no second implementation of them: it only
 * adds the one info string and the media envelope.
 *
 * A file with no envelope header is passed through untouched, which is the page's own rule for
 * bytes that were stored before the envelope existed.
 */
public final class MediaCipher implements AttachmentCipher {

    /** `convKey` in the page: HKDF-SHA-256, empty salt, this info. */
    static final String INFO = "ph-conv-media-v1";

    private static final int TAG_BYTES = 16;

    private final byte[] key;
    private final SecureRandom random = new SecureRandom();

    public MediaCipher(byte[] key) {
        this.key = key;
    }

    /**
     * The cipher for the one conversation this install has, or null when this phone has no identity
     * blob yet (nothing is linked) or the worker did not hand back the other phone's key. Null is
     * the pipeline's "no key": a send fails instead of uploading a file in the clear.
     *
     * @param peerPublicRawB64 `GET /api/keys` -> `r.pub`: raw base64 of the other phone's P-256 point.
     */
    public static MediaCipher forPeer(android.content.Context c, String peerPublicRawB64) {
        try {
            String priv = RecoveryStore.identityPrivateJwk(c);
            if (priv == null || priv.length() == 0) {
                Trace.mark("media.key.none");
                return null;
            }
            if (peerPublicRawB64 == null || peerPublicRawB64.length() == 0) {
                Trace.mark("media.key.no-peer");
                return null;
            }
            byte[] shared = shared(priv, peerPublicRawB64);
            byte[] k = Recovery.hkdfSha256(shared, new byte[32], INFO.getBytes("UTF-8"), 32);
            Trace.mark("media.key.ready");
            return new MediaCipher(k);
        } catch (Throwable t) {
            /* the reason is in the report, the key is not */
            Trace.mark("media.key.failed");
            return null;
        }
    }

    /** ECDH between this phone's identity key and the other phone's, as the page derives it. */
    static byte[] shared(String privateJwk, String peerPublicRawB64) throws Exception {
        PrivateKey mine = Recovery.privateFromJwk(privateJwk);
        PublicKey theirs = Recovery.publicFromRaw(Base64.getDecoder().decode(peerPublicRawB64));
        return agree(mine, theirs);
    }

    /**
     * The one primitive that is not reachable from here: `Recovery.agree` is private, and it is three
     * lines of `KeyAgreement` that the recovery code already proves against WebCrypto. Kept here
     * rather than widening another file's surface.
     */
    private static byte[] agree(PrivateKey mine, PublicKey theirs) throws Exception {
        javax.crypto.KeyAgreement ka = javax.crypto.KeyAgreement.getInstance("ECDH");
        ka.init(mine);
        ka.doPhase(theirs, true);
        return ka.generateSecret();
    }

    /**
     * This phone's identity public key, base64 raw - the half the other phone seals to. It is the
     * same value the recovery code and the safety number are built from, and the one `/api/keys`
     * publishes (`KeyPublish`).
     */
    public static String identityPublicB64(android.content.Context c) {
        /* Made here when this phone has none. The blob's `id` object was written by the page, and the
           page is gone: a phone that has only run the native app had no identity at all, so nothing
           was published to /api/keys and the other side sealed to nothing. */
        return IdentityKey.publicB64(c);
    }

    /**
     * OURS: the conversation key derived from the password, as this install holds it, or null.
     *
     * It lives in the same wrapped blob the identity does (`Ek`), one per install, so two accounts on
     * this phone read the same key and a phone that signs in later derives it again from the same
     * password. Null means this install has never seen a password: everything then falls back to the
     * agreed key, which is how the messages already on the worker stay readable.
     */
    public static byte[] convKey(android.content.Context c) {
        if (c == null) return null;
        try {
            String blob = Ek.load(c.getApplicationContext());
            if (blob == null || blob.length() == 0) return null;
            String encoded = new JSONObject(blob).optString("conv", "");
            if (encoded.length() == 0) return null;
            return android.util.Base64.decode(encoded, android.util.Base64.NO_WRAP);
        } catch (Throwable t) {
            return null;
        }
    }

    /** Keeps the derived key in the blob, leaving the identity pair and the recovery words alone. */
    public static boolean storeConvKey(android.content.Context c, byte[] key) {
        if (c == null || key == null || key.length == 0) return false;
        try {
            android.content.Context app = c.getApplicationContext();
            String blob = Ek.load(app);
            JSONObject root = blob == null || blob.length() == 0 ? new JSONObject() : new JSONObject(blob);
            root.put("conv", android.util.Base64.encodeToString(key, android.util.Base64.NO_WRAP));
            return Ek.save(app, root.toString());
        } catch (Throwable t) {
            Trace.mark("conv.key.save-failed");
            return false;
        }
    }

    /** The cipher for the derived key, or null when this install holds none. */
    public static MediaCipher forDevice(android.content.Context c) {
        byte[] key = convKey(c);
        if (key == null || key.length == 0) return null;
        return new MediaCipher(key);
    }

    /** The 32-byte conversation key, for a caller that wants to keep it rather than hold a cipher. */
    public static byte[] conversationKey(String privateJwk, String peerPublicRawB64) throws Exception {
        return Recovery.hkdfSha256(shared(privateJwk, peerPublicRawB64), new byte[32], INFO.getBytes("UTF-8"), 32);
    }

    @Override
    public AttachmentSeal seal(byte[] plain) {
        if (plain == null || plain.length == 0) return null;
        try {
            byte[] iv = new byte[AttachmentSeal.IV];
            random.nextBytes(iv);

            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, iv));
            byte[] ct = c.doFinal(plain);

            byte[] out = new byte[2 + AttachmentSeal.IV + ct.length];
            out[0] = (byte) AttachmentSeal.HEADER;
            out[1] = (byte) AttachmentSeal.TAG_CONVERSATION;
            System.arraycopy(iv, 0, out, 2, AttachmentSeal.IV);
            System.arraycopy(ct, 0, out, 2 + AttachmentSeal.IV, ct.length);

            Trace.mark("media.seal");
            return new AttachmentSeal(out, AttachmentSeal.ALG_CONVERSATION, iv, plain.length);
        } catch (Throwable t) {
            Trace.mark("media.seal.failed");
            return null;
        }
    }

    @Override
    public byte[] open(AttachmentSeal seal) {
        if (seal == null || seal.getBytes() == null || seal.getBytes().length == 0) return null;
        byte[] bytes = seal.getBytes();

        boolean header = bytes.length > 2 + AttachmentSeal.IV
                && (bytes[0] & 0xff) == AttachmentSeal.HEADER
                && ((bytes[1] & 0xff) == AttachmentSeal.TAG_PASSPHRASE
                    || (bytes[1] & 0xff) == AttachmentSeal.TAG_CONVERSATION);

        if (!header) {
            /* not ours: the page passes it through untouched, and so does this */
            Trace.mark("media.open.plain");
            return bytes;
        }

        if ((bytes[1] & 0xff) == AttachmentSeal.TAG_PASSPHRASE) {
            /* sealed with the passphrase key, which lives in the page, not here */
            Trace.mark("media.open.ek");
            return null;
        }

        try {
            byte[] iv = new byte[AttachmentSeal.IV];
            System.arraycopy(bytes, 2, iv, 0, AttachmentSeal.IV);
            int ctFrom = 2 + AttachmentSeal.IV;
            int ctLength = bytes.length - ctFrom;
            if (ctLength <= TAG_BYTES) {
                Trace.mark("media.open.short");
                return null;
            }
            byte[] ct = new byte[ctLength];
            System.arraycopy(bytes, ctFrom, ct, 0, ctLength);

            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, iv));
            byte[] plain = c.doFinal(ct);
            Trace.mark("media.open");
            return plain;
        } catch (Throwable t) {
            /* a wrong key and a tampered file look the same here; neither is shown as a picture */
            Trace.mark("media.open.failed");
            return null;
        }
    }
}
