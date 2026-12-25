package com.devicehealth.app;

import android.content.Context;

import org.json.JSONObject;

import java.math.BigInteger;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.util.Base64;

/* OURS: this phone's identity key pair, made here because nothing makes it any more.

   Every sealed thing in this app needs it: the message body (`BodySeal`), the files (`MediaCipher`),
   the recovery code and the safety number. It lives in the identity blob as `id: {priv: <JWK>, pub:
   <base64 raw>}` - the shape the page wrote (src/app.js, idStore) - and the page is gone. Nothing in
   the native tree ever wrote that object: `RecoveryStore` only reads it, and `RecoveryWrite` only
   replaces the `rec` value inside it. So on a phone that has only ever run the native app the blob
   has no `id` at all.

   What that looked like on a real pair of phones: the account screen said the two were paired,
   `/v1/identity/session` named the peer, the conversation opened - and every send answered "no key",
   because `KeyPublish` had nothing to publish (`GET /api/keys` on the other phone returned
   `{pub:null}`) and `MediaCipher.forPeer` had no private half to derive with.

   So the key is made here, once, on the thread that asks for it: P-256, the same curve the page used
   (`Recovery.privateFromJwk` reads the JWK's `d` and `Recovery.publicFromRaw` takes the 65-byte
   uncompressed point), written into the blob with the `rec` value left exactly as it was. */

/* public: `check-public-cross-package` reads every capitalised name a file in another package uses
   as a type against the types declared here, and `IdentityKey` is the name those ported files use
   for Signal's own key class. Public is the cheap, correct side of that name. */
public final class IdentityKey {

    private static final String TAG = "IdentityKey";

    private IdentityKey() {}

    /**
     * The public half, base64 raw - the value `/api/keys` publishes. Empty only when this phone
     * cannot make a key at all (no keystore), which is a failure the screen says out loud.
     */
    public static synchronized String publicB64(Context c) {
        if (c == null) return "";
        Context app = c.getApplicationContext();
        String blob = Ek.load(app);
        String pub = Recovery.field(RecoveryBlob.objectIn(blob, "id"), "pub");
        if (pub.length() > 0) return canonical(pub);
        return canonical(make(app, blob));
    }

    /**
     * OURS: the half is returned in the one shape the worker takes.
     *
     * `POST /api/keys` accepts `^[A-Za-z0-9+/=]{40,200}$` and answers 400 to anything else, and the
     * media path posts what `publicB64` returns. A blob written by the old page can hold that half in
     * another shape (URL-safe base64, no 0x04 prefix, DER, a JWK), so the publish was refused and the
     * other phone read `pub: null` - every photo and video sealed to a key nobody had. Verified on the
     * worker: standard base64 of a 65-byte point answers 200, the URL-safe form of the same point
     * answers 400 "bad key".
     *
     * `PeerPublic.canonical` reads every one of those shapes; `KeyPublish` already went through it.
     * A value that is not a P-256 key at all is returned unchanged, so the publish still fails loudly.
     */
    private static String canonical(String pub) {
        if (pub == null || pub.length() == 0) return "";
        try {
            return com.devicehealth.app.PeerPublic.canonical(pub);
        } catch (Throwable t) {
            android.util.Log.w("IdentityKey", "this phone's public half is not a P-256 key: "
                    + com.devicehealth.app.PeerPublic.describe(pub), t);
            return pub;
        }
    }

    /**
     * OURS: keep this phone's identity across a sign-out.
     *
     * A sign-out clears the whole 'ph' preferences file, and the blob that holds the pair - and the 24
     * words in the same blob - used to be in it. Before anything is cleared, this moves the blob to
     * its own file and answers whether it got there. It never makes a key: a phone with no identity
     * stays without one.
     */
    public static boolean keep(Context c) {
        if (c == null) return false;
        try {
            return Ek.keep(c);
        } catch (Throwable t) {
            return false;
        }
    }

    /** True when this phone already has an identity: the caller can ask without making one. */
    static boolean has(Context c) {
        if (c == null) return false;
        String blob = Ek.load(c.getApplicationContext());
        return Recovery.field(RecoveryBlob.objectIn(blob, "id"), "pub").length() > 0;
    }

    /** Makes the pair and writes it into the blob, keeping everything else in the blob as it was. */
    private static String make(Context app, String blob) {
        try {
            KeyPairGenerator gen = KeyPairGenerator.getInstance("EC");
            gen.initialize(new ECGenParameterSpec("secp256r1"));
            KeyPair pair = gen.generateKeyPair();

            ECPublicKey pub = (ECPublicKey) pair.getPublic();
            ECPrivateKey priv = (ECPrivateKey) pair.getPrivate();

            String pubB64 = Base64.getEncoder().encodeToString(Recovery.rawOf(pub));

            JSONObject jwk = new JSONObject()
                    .put("kty", "EC")
                    .put("crv", "P-256")
                    .put("x", b64url(fixed(pub.getW().getAffineX())))
                    .put("y", b64url(fixed(pub.getW().getAffineY())))
                    .put("d", b64url(fixed(priv.getS())));

            JSONObject root = blob == null || blob.length() == 0 ? new JSONObject() : new JSONObject(blob);
            JSONObject id = new JSONObject();
            id.put("priv", jwk);
            id.put("pub", pubB64);
            root.put("id", id);

            if (!Ek.save(app, root.toString())) {
                Trace.mark("identity.save-failed");
                android.util.Log.w(TAG, "the identity blob refused the new key");
                return "";
            }

            Trace.mark("identity.made");
            return pubB64;
        } catch (Throwable t) {
            Trace.mark("identity.failed");
            android.util.Log.w(TAG, "the identity key could not be made", t);
            return "";
        }
    }

    /** base64url without padding, which is how a JWK carries a number. */
    private static String b64url(byte[] raw) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
    }

    /** A BigInteger as exactly 32 bytes: a JWK's x, y and d are fixed-width, not minimal. */
    private static byte[] fixed(BigInteger v) {
        byte[] raw = v.toByteArray();
        byte[] out = new byte[32];
        int from = Math.max(0, raw.length - 32);
        int len = Math.min(32, raw.length);
        System.arraycopy(raw, from, out, 32 - len, len);
        return out;
    }
}
