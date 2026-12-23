package com.devicehealth.app;

import android.content.Context;

import org.json.JSONObject;

/**
 * OURS: where the recovery code is kept - inside the identity blob, under `rec.w`, which is where
 * the page has always put it (src/app.js recStore).
 *
 * This class only reads. Writing a code is a change to the identity blob, and that blob holds the
 * keys the conversation runs on: a bad write is a lost account, not a lost setting. The generator
 * (Recovery.java) is finished and proved against the page's WebCrypto, but it is not wired to a
 * write yet, so the screen shows the code that exists and says honestly when there is none.
 */
final class RecoveryStore {

    private RecoveryStore() {}

    /** The 24 words, or "" when this install has none. */
    static String words(Context c) {
        String blob = Ek.load(c);
        if (blob.length() > 0) {
            try {
                JSONObject o = new JSONObject(blob);
                JSONObject rec = o.optJSONObject("rec");
                if (rec != null) {
                    String w = rec.optString("w", "");
                    if (w.trim().length() > 0) return w.trim();
                }
            } catch (Throwable t) {
                /* a blob this build cannot parse is not a reason to claim a code it cannot see */
            }
        }
        /* the page's own mirror, for a build whose blob has not been written yet */
        return WebSession.read(c, NativeDash.KEY_REC_WORDS).trim();
    }

    /** The identity's private half (the JWK the code is sealed to), or "" when there is none. */
    static String identityPrivateJwk(Context c) {
        String blob = Ek.load(c);
        if (blob.length() == 0) return "";
        try {
            JSONObject id = new JSONObject(blob).optJSONObject("id");
            if (id == null) return "";
            String priv = id.optString("priv", "");
            if (priv.length() > 0) return priv;
            JSONObject p = id.optJSONObject("priv");
            return p == null ? "" : p.toString();
        } catch (Throwable t) {
            return "";
        }
    }

    /** The identity's public half, base64 raw, or "" - what the other phone seals the code to. */
    static String identityPublic(Context c) {
        String blob = Ek.load(c);
        if (blob.length() == 0) return "";
        try {
            JSONObject id = new JSONObject(blob).optJSONObject("id");
            return id == null ? "" : id.optString("pub", "");
        } catch (Throwable t) {
            return "";
        }
    }
}
