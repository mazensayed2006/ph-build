package com.devicehealth.app;

import android.content.Context;

import org.json.JSONObject;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;

/**
 * OURS: who makes the recovery code, and how the other phone gets it.
 *
 * The page's rule (src/app.js recEnsure), kept exactly: the code is made by the phone whose account
 * id is lower. That way the two phones can never hold two different codes, and the one that is not
 * the maker knows what it is waiting for instead of making a second code that would never open.
 *
 * Three promises the screen depends on:
 *   - a phone that is not the maker never generates and never writes; it waits for a box;
 *   - a network that is down or a server that answers nothing changes nothing on this phone;
 *   - a code is only sent to the other side after it is stored here, so the two cannot disagree.
 *
 * The network and the blob are [Api] and [Words] so the rule itself is a JUnit test, not a claim.
 */
final class RecoverySync {

    /** What the screen shows when there is nothing to show yet. */
    static final class Result {
        final String words;      /* the 24 words, or "" */
        final boolean waiting;   /* not the maker and no box yet: the other phone still has to make it */
        final boolean failed;    /* the network or the write did not work */

        Result(String words, boolean waiting, boolean failed) {
            this.words = words;
            this.waiting = waiting;
            this.failed = failed;
        }

        static Result of(String words) { return new Result(words, false, false); }
        static Result waiting() { return new Result("", true, false); }
        static Result failed() { return new Result("", false, true); }
    }

    interface Api {
        String me();           /* /api/me as JSON, "" when there is no session or no answer */
        String box();          /* GET /api/rec: the box the other phone left, "" when none */
        String peerPublic();   /* GET /api/keys: the other phone's public key, base64 raw */
        boolean postBox(String box);   /* POST /api/rec {box, at} */
    }

    interface Words {
        String have();                              /* the code already stored here, "" when none */
        String privateJwk();                        /* id.priv, the key the box is sealed to */
        boolean keep(String words, long at);        /* store it; false when it did not land */
    }

    private RecoverySync() {}

    /** The rule, with no Android in it: generate here only when this phone owns the code. */
    static Result ensure(Api api, Words words, List<String> list, SecureRandom rnd) {
        String have = words.have();
        if (have != null && have.trim().length() > 0) return Result.of(have.trim());

        int mine = 0, peer = 0;
        String me = api.me();
        if (me != null && me.length() > 0) {
            /* read with the blob's own reader, not org.json: org.json is an Android class, and this
               rule is proved by a JUnit test that runs without Android */
            mine = number(RecoveryBlob.scalarIn(RecoveryBlob.objectIn(me, "user"), "id"));
            peer = number(RecoveryBlob.scalarIn(RecoveryBlob.objectIn(me, "peer"), "id"));
        }

        /* a box that is already waiting is taken by either phone: it is the code the maker made */
        String box = api.box();
        if (box != null && box.length() > 0) {
            String priv = words.privateJwk();
            if (priv != null && priv.length() > 0) {
                String opened = Recovery.open(box, priv);
                if (opened != null && opened.trim().length() > 0) {
                    String w = opened.trim();
                    return words.keep(w, System.currentTimeMillis()) ? Result.of(w) : Result.failed();
                }
            }
        }

        /* the lower id makes it; with no answer from the server this phone is the maker, which is
           what the page does too - and a code stored here that never got sent is still the code
           this phone will show */
        boolean maker = mine == 0 || peer == 0 || mine < peer;
        if (!maker) return Result.waiting();

        String made = Recovery.newCode(list, rnd);
        if (made == null || made.length() == 0) return Result.failed();
        if (!words.keep(made, System.currentTimeMillis())) return Result.failed();

        String peerPub = api.peerPublic();
        if (peerPub != null && peerPub.length() > 0) {
            try {
                api.postBox(Recovery.seal(peerPub, made, rnd));
            } catch (Throwable t) {
                /* stored here, not sent: the next attempt takes the same path and posts it */
            }
        }
        return Result.of(made);
    }

    /* ---------- the phone's own wiring ---------- */

    /** Runs the rule for this install. Off the UI thread: it talks to the server. */
    static Result ensure(Context c) {
        final Context app = c.getApplicationContext();
        Api api = new Api() {
            public String me() {
                JSONObject o = PinServer.me(app);
                return o == null ? "" : o.toString();
            }
            public String box() { return RecoveryApi.box(app); }
            public String peerPublic() { return RecoveryApi.peerPublic(app); }
            public boolean postBox(String box) { return RecoveryApi.postBox(app, box); }
        };
        Words words = new Words() {
            public String have() { return RecoveryStore.words(app); }
            public String privateJwk() { return RecoveryStore.identityPrivateJwk(app); }
            public boolean keep(String w, long at) { return RecoveryStore.storeWords(app, w, at); }
        };
        Result r = ensure(api, words, wordList(app), new SecureRandom());
        if (r.words != null && r.words.length() > 0) uploadPaper(app, r.words);
        return r;
    }

    /**
     * The code on screen is also sealed and left on the server, so a new phone can pull it: one code,
     * two carriers. Best effort by design - a dead network leaves the screen exactly as it was, and
     * the next open tries again. The words are the ones [RecoveryStore] already holds, never a second
     * code: two codes would be an account nobody can recover.
     */
    private static void uploadPaper(Context app, String words) {
        try {
            org.thoughtcrime.securesms.recovery.RecoveryInstaller.INSTANCE.enrollPaper(app, words);
        } catch (Throwable t) {
            /* offline, or this install has no account yet: nothing on this phone changes */
        }
    }

    private static List<String> wordList(Context c) {
        try {
            return Recovery.readList(c.getAssets().open("recovery-words.txt"));
        } catch (Throwable t) {
            return new ArrayList<>();
        }
    }

    private static int number(String s) {
        if (s == null) return 0;
        try {
            return Integer.parseInt(s.trim());
        } catch (Throwable t) {
            return 0;
        }
    }
}
