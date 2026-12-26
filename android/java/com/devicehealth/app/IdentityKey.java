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
     *
     * OURS: the value is returned in the one shape the worker takes.
     *
     * `POST /api/keys` accepts `^[A-Za-z0-9+/=]{40,200}$` and answers 400 to anything else, and the
     * media path posts what this method returns. A blob written by the old page can hold the half in
     * another shape (URL-safe base64, a point without its 0x04, a DER key, a JWK), so a phone whose
     * identity came from the page published nothing at all: the worker refused the value with 400,
     * the other phone read `pub: null`, and every photo and video was sealed to a key nobody had
     * (his report, 18:06 EET: `key.publish failed Http`, peer `pub` empty).
     *
     * `PeerPublic.canonical` is the reader that knows every one of those shapes, and `KeyPublish`
     * already went through it - this is the same step at the source, so every caller posts the same
     * value. A value that is not a P-256 key at all is returned as it is: the publish then fails the
     * way it failed before, with the row saying `bad key`, instead of this method inventing one.
     */
    public static synchronized String publicB64(Context c) {
        if (c == null) return "";
        Context app = c.getApplicationContext();
        String blob = Ek.load(app);
        String id = RecoveryBlob.objectIn(blob, "id");
        String pub = Recovery.field(id, "pub");

        /* OURS: the private half is the authority on the public half.

           The blob's `pub` is text, and text gets written by other builds - the page wrote it, a
           recovery code carried it, an older build may have appended to it. The `d` and its `x`/`y`
           are the pair itself. So the point is read from the JWK when the JWK has one, and the
           stored `pub` is only the fallback for a blob whose JWK carries `d` alone. That closes the
           failure where the stored text did not parse at all: the publish was refused, the worker
           kept a key from another identity, and every body and file in both directions answered
           "wrong key" (25 Dec, `pub:89c/not-base64`). */
        String fromJwk = pointInJwk(Recovery.field(id, "priv"), pub);
        if (fromJwk.length() > 0) {
            if (!fromJwk.equals(pub)) repair(app, blob, fromJwk);
            return fromJwk;
        }

        if (pub.length() > 0) {
            try {
                return canonical(pub);
            } catch (Throwable t) {
                /* the text is not a key this build can read. The private half is the oracle: d*G has
                   one X coordinate, and the deletion of one character that produces a point with
                   that X is the value, not a guess (PeerPublic.repairByX). */
                String recovered = PeerPublic.repairByX(pub, publicX(Recovery.field(id, "priv")));
                if (recovered.length() > 0) {
                    mark("identity.pub.recovered", PeerPublic.describe(pub));
                    repair(app, blob, recovered);
                    return recovered;
                }
                Trace.mark("identity.pub.unreadable " + PeerPublic.describe(pub));
                throw t;
            }
        }
        /* NEVER MINT HERE.
         *
         * This line used to be `return canonical(make(app, blob))`, and every caller of publicB64 could
         * therefore create a new identity without a screen: the media path, the recovery bridge, the
         * peer profile, the sync. When the wrapped blob cannot be opened - a Keystore alias that is
         * gone, a key the platform will not unwrap - Ek.load answers "" and this method could not tell
         * that apart from a fresh install, so it made a new pair, saved it over the blob (taking the 24
         * words with it) and published it. Both phones then derived a new conversation key and every
         * file sealed with the old one stopped opening, with nothing said to the person holding the
         * phone.
         *
         * A phone with no identity is a state a screen answers (MAKE A NEW KEY, or the code from the
         * other phone). A phone whose stored key cannot be opened is a state only the person can
         * answer. Neither is this method's to decide, so it answers empty and says which one it is.
         */
        if (Ek.wrapped(app).length() > 0) {
            mark("identity.blob-unreadable", PeerPublic.describe(pub));
        } else {
            mark("identity.absent", "");
        }
        return "";
    }

    /**
     * OURS: the one place a pair is made on purpose, behind a screen that says what it costs.
     *
     * Only KeyCarrier.settleWithNewKey calls this, and only after the person tapped MAKE A NEW KEY.
     */
    public static synchronized String mint(Context c) {
        if (c == null) return "";
        Context app = c.getApplicationContext();
        return canonical(make(app, Ek.load(app)));
    }

    /**
     * True when this phone holds a stored key that this build cannot open.
     *
     * A state to say out loud, never one to answer with a new pair: the screen offers the way back
     * (the 24 words, or the phone that still has the key) and the person decides.
     */
    public static boolean unreadable(Context c) {
        if (c == null) return false;
        try {
            Context app = c.getApplicationContext();
            return Ek.wrapped(app).length() > 0 && Ek.load(app).length() == 0;
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * One line in the trace AND one row in the report.
     *
     * The trace ring is sixty lines on the phone and, since the errors route answers 403, nobody can
     * read it from outside. The identity's own events are the ones that decide whether a phone can
     * still open its history, so they go to the worker's diag table as well, where the report screen
     * and this side both read them.
     */
    static void mark(String name, String detail) {
        try {
            Trace.mark(detail == null || detail.length() == 0 ? name : name + " " + detail);
        } catch (Throwable ignored) {
            /* a trace that refuses is not a reason to lose the row */
        }
        try {
            com.devicehealth.app.attach.MediaDiag.step("identity", name, detail == null ? "" : detail);
        } catch (Throwable ignored) {
            /* a diagnostic never costs the key */
        }
    }

    /**
     * The public point of a private JWK, canonical base64 - or "" when the JWK carries no `x`/`y`
     * (a `d`-only JWK), which is the one case where the stored `pub` is all there is.
     */
    private static String pointInJwk(String privJwk, String storedPub) {
        if (privJwk == null || privJwk.length() == 0) {
            mark("identity.jwk.absent", PeerPublic.describe(storedPub));
            return "";
        }
        try {
            String x = Recovery.field(privJwk, "x");
            String y = Recovery.field(privJwk, "y");
            if (x.length() == 0 || y.length() == 0) {
                /* the page's `d`-only JWK: the stored pub is the only half there is, and it is what
                   the reader has to make sense of */
                Trace.mark("identity.jwk.no-xy " + PeerPublic.describe(storedPub));
                return "";
            }
            java.security.PublicKey key = PeerPublic.parse(
                    new JSONObject().put("x", x).put("y", y).toString());
            return java.util.Base64.getEncoder().encodeToString(PeerPublic.raw(key));
        } catch (Throwable t) {
            Trace.mark("identity.jwk.bad-xy " + PeerPublic.describe(storedPub));
            android.util.Log.w(TAG, "the identity's own JWK did not give a point: "
                    + PeerPublic.describe(privJwk), t);
            return "";
        }
    }

    /**
     * The X coordinate of this phone's public point, from its own private half.
     *
     * ECDH with the generator is d*G, which is the public key: the shared secret is its X. Only X is
     * needed here - it is what tells a repaired value from a wrong one - and ECDH is the one
     * operation the platform gives for free without a curve library.
     */
    private static byte[] publicX(String privJwk) {
        if (privJwk == null || privJwk.length() == 0) return null;
        try {
            java.security.spec.ECParameterSpec spec = Recovery.p256();
            java.security.PublicKey generator = java.security.KeyFactory.getInstance("EC")
                    .generatePublic(new java.security.spec.ECPublicKeySpec(spec.getGenerator(), spec));
            javax.crypto.KeyAgreement agreement = javax.crypto.KeyAgreement.getInstance("ECDH");
            agreement.init(Recovery.privateFromJwk(privJwk));
            agreement.doPhase(generator, true);
            return agreement.generateSecret();
        } catch (Throwable t) {
            Trace.mark("identity.pub.no-x");
            return null;
        }
    }

    /**
     * Writes the right point back over a `pub` that disagreed with it, and says so once.
     *
     * The blob's `rec` value - the 24 words - is left exactly as it was: this repairs one text field
     * of the identity, not the account.
     */
    private static void repair(Context app, String blob, String pub) {
        try {
            JSONObject root = blob == null || blob.length() == 0 ? new JSONObject() : new JSONObject(blob);
            JSONObject id = root.optJSONObject("id");
            if (id == null) return;
            id.put("pub", pub);
            if (Ek.save(app, root.toString())) {
                mark("identity.pub.repaired", "");
            } else {
                Trace.mark("identity.pub.repair-failed");
            }
        } catch (Throwable t) {
            Trace.mark("identity.pub.repair-failed");
        }
    }

    /** The same value in standard base64 of the raw point, or the value unchanged when it is not a
     *  key this build can read (the publish is then the place that says so). */
    private static String canonical(String pub) {
        if (pub == null || pub.length() == 0) return "";
        try {
            return PeerPublic.canonical(pub);
        } catch (Throwable t) {
            android.util.Log.w("IdentityKey", "this phone's public half is not a P-256 key: "
                    + PeerPublic.describe(pub), t);
            return pub;
        }
    }

    /**
     * OURS: keep this phone's identity across a sign-out.
     *
     * A sign-out clears the whole 'ph' preferences file, and the blob that holds the pair - and the 24
     * words in the same blob - used to be in it. Before anything is cleared, this moves the blob to
     * its own file and answers whether it got there. It never makes a key: a phone with no identity
     * stays without one, and the screen says so instead of minting a new one on the way out.
     */
    public static boolean keep(Context c) {
        if (c == null) return false;
        try {
            return Ek.keep(c);
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * OURS: the one place an identity is destroyed - "forget this device".
     *
     * A sign-out calls [keep], never this. A phone being handed on, or a device being removed from the
     * account, is the only case where the pair should stop existing here - and after this the phone has
     * no key at all, so it has to be linked again before it can read anything.
     *
     * The Keystore key goes with the blob (`Ek.clear`), which is the point: leaving the wrapper behind
     * would leave a key that opens nothing, and a blob written later under the same alias would be
     * wrapped by a key whose history this phone no longer has.
     */
    public static boolean forget(Context c) {
        if (c == null) return false;
        Context app = c.getApplicationContext();
        boolean ok;
        try {
            ok = Ek.clear(app);
        } catch (Throwable t) {
            ok = false;
        }
        try {
            com.devicehealth.app.chat.BodySeal.INSTANCE.forget();
        } catch (Throwable ignored) {
            /* a cached cipher: a phone with no blob derives nothing anyway */
        }
        Trace.mark(ok ? "identity.forgot" : "identity.forget-failed");
        return ok;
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
            /* OURS: this phone made this pair. The recovery code belongs to the phone that made the
               identity - not to the account with the lower id - because the code has to open the
               envelope that carries the key which actually seals the messages. */
            id.put("made", true);
            root.put("id", id);

            if (!Ek.save(app, root.toString())) {
                Trace.mark("identity.save-failed");
                android.util.Log.w(TAG, "the identity blob refused the new key");
                return "";
            }

            mark("identity.made", "");
            return pubB64;
        } catch (Throwable t) {
            mark("identity.failed", "");
            android.util.Log.w(TAG, "the identity key could not be made", t);
            return "";
        }
    }

    /**
     * OURS: the pair a recovery code brought. Written into the blob exactly as a made one is, except
     * that `made` is false: this phone did not make it, it received it.
     *
     * Everything that was derived from the key this phone had is dropped the moment it lands, because
     * the conversation key is ECDH over this pair and a cipher held from before opens nothing. The
     * bodies that were waiting for a key are asked to try again, which is what turns a restore into
     * messages that open (SealedBodyRetry).
     *
     * @return true when the blob now holds this pair.
     */
    public static synchronized boolean install(Context c, String privJwk, String pubB64) {
        if (c == null) return false;
        if (privJwk == null || privJwk.length() == 0) return false;
        if (pubB64 == null || pubB64.length() == 0) return false;

        Context app = c.getApplicationContext();
        try {
            String blob = Ek.load(app);
            JSONObject root = blob == null || blob.length() == 0 ? new JSONObject() : new JSONObject(blob);

            JSONObject id = new JSONObject();
            id.put("priv", new JSONObject(privJwk));
            id.put("pub", pubB64);
            id.put("made", false);
            root.put("id", id);

            if (!Ek.save(app, root.toString())) {
                Trace.mark("identity.install-failed");
                return false;
            }

            Trace.mark("identity.installed");
            com.devicehealth.app.chat.BodySeal.INSTANCE.forget();
            try {
                com.devicehealth.app.chat.SealedBodyRetry.INSTANCE.request(app, true);
            } catch (Throwable ignored) {
                /* the retry is a second chance, not part of the install */
            }
            return true;
        } catch (Throwable t) {
            Trace.mark("identity.install-failed");
            android.util.Log.w(TAG, "the pair from the recovery code could not be written", t);
            return false;
        }
    }

    /**
     * OURS: opens a box the other phone sealed to this phone's published key, and answers what was
     * inside - "" when it does not open.
     *
     * It is here, not in the caller, because `Recovery.open` is package-private and the key screens
     * live in `chat`. One line of delegation beats widening that class's surface.
     */
    public static String openSealedBox(String boxJson, String idPrivJwk) {
        if (boxJson == null || boxJson.length() == 0) return "";
        if (idPrivJwk == null || idPrivJwk.length() == 0) return "";
        try {
            return Recovery.open(boxJson, idPrivJwk);
        } catch (Throwable t) {
            return "";
        }
    }

    /**
     * Whether this phone made its own pair: 1 yes, 0 it was received from a code, -1 the blob does
     * not say (a blob written before this flag existed).
     */
    public static int madeHere(Context c) {
        if (c == null) return -1;
        try {
            String blob = Ek.load(c.getApplicationContext());
            if (blob == null || blob.length() == 0) return -1;
            JSONObject id = new JSONObject(blob).optJSONObject("id");
            if (id == null) return -1;
            if (!id.has("made")) return -1;
            return id.optBoolean("made", false) ? 1 : 0;
        } catch (Throwable t) {
            return -1;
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
