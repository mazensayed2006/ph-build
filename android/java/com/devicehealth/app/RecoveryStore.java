package com.devicehealth.app;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * OURS: where the recovery code is kept - inside the identity blob, under `rec.w`, which is where
 * the page has always put it (src/app.js recStore).
 *
 * Reading is free. Writing goes through [RecoveryWrite], which refuses to overwrite a code that is
 * already there, keeps a copy of the blob first, and puts the copy back when the read-back does not
 * match. Nothing here writes `id.priv` or `id.pub`: [RecoveryBlob] only replaces the `rec` value.
 */
public final class RecoveryStore {

    private RecoveryStore() {}

    /** The 24 words, or "" when this install has none. */
    public static String words(Context c) {
        String inBlob = RecoveryBlob.wordsIn(Ek.load(c));
        if (inBlob.length() > 0) return inBlob;
        /* the page's own mirror, for a build whose blob has not been written yet */
        return WebSession.read(c, NativeDash.KEY_REC_WORDS).trim();
    }

    /**
     * Whether this phone has an identity at all: `ph_ek_wrapped` exists, and the `id` inside it has
     * the private half the code is sealed to. A code made without one is sealed to nothing, and a
     * screen that offers to make one anyway can only ever fail - so it is asked before anything is
     * made, and the screen says "not set up yet" instead of blaming the network.
     */
    /**
     * Public because the key paths outside this package ask it before they look for a key: the
     * question "does this phone have an identity at all" must be answerable without minting one, and
     * `IdentityKey.publicB64` - the other way to ask - makes a pair when the answer is no.
     */
    public static boolean hasIdentity(Context c) {
        String blob = Ek.load(c);
        if (blob.length() == 0) return false;
        if (RecoveryBlob.objectIn(blob, "id").length() == 0) return false;
        return identityPrivateJwk(c).length() > 0;
    }

    /** The identity's private half as the JWK the page keeps (a nested object), or "". */
    public static String identityPrivateJwk(Context c) {
        String id = RecoveryBlob.objectIn(Ek.load(c), "id");
        return RecoveryBlob.objectIn(id, "priv");
    }

    /** The identity's public half, base64 raw - what the other phone seals the code to. */
    public static String identityPublic(Context c) {
        return Recovery.field(RecoveryBlob.objectIn(Ek.load(c), "id"), "pub");
    }

    /**
     * Stores the code, or changes nothing at all. True only when the read-back holds the same words.
     * Called off the UI thread: it re-reads the blob from storage.
     */
    static boolean storeWords(Context c, String words, long at) {
        final Context app = c.getApplicationContext();
        final SharedPreferences pref = app.getSharedPreferences("ph", Context.MODE_PRIVATE);
        RecoveryWrite.Store store = new RecoveryWrite.Store() {
            public String get(String key) {
                /* OURS: the blob has its own file now, so the undo copy is taken from there. Reading
                   the preferences key instead would find nothing, and every save would answer "nothing
                   was changed" while the code never landed. */
                if (RecoveryWrite.BLOB.equals(key)) return Ek.wrapped(app);
                String v = pref.getString(key, "");
                return v == null ? "" : v;
            }
            public boolean put(String key, String value) {
                if (RecoveryWrite.BLOB.equals(key)) return Ek.putWrapped(app, value);
                return pref.edit().putString(key, value).commit();
            }
            public boolean putPlain(String plain) {
                /* the wrapped copy is the keystore's, not the preferences' */
                return Ek.save(app, plain);
            }
        };
        RecoveryWrite.ReadBack back = new RecoveryWrite.ReadBack() {
            public String plain() { return Ek.load(app); }
        };
        return RecoveryWrite.save(store, Ek.load(app), words, at, back);
    }
}
