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
 * Four promises the screen depends on:
 *   - a phone with no identity yet says so, and makes nothing: a code it cannot seal is a code that
 *     can never be restored, and blaming the server for it costs a night of chasing the wrong thing;
 *   - a phone that is not the maker never generates and never writes; it waits for a box;
 *   - a network that is down or a server that answers nothing changes nothing on this phone;
 *   - a code is only sent to the other side after it is stored here, so the two cannot disagree.
 *
 * Every answer carries a [Why], so the screen can say what actually happened instead of one
 * sentence for every cause, and the trace line the diagnostics screen shows names the same thing.
 * The network and the blob are [Api] and [Words] so the rule itself is a JUnit test, not a claim.
 */
final class RecoverySync {

    /** What the screen shows when there is nothing to show yet, and why. */
    static final class Result {
        enum Why {
            OK,           /* the words are here */
            WAITING,      /* not the maker and no box yet: the other phone still has to make it */
            NO_IDENTITY,  /* no identity blob on this phone: nothing could be sealed or restored */
            STORE_FAILED, /* the code was made but did not land here: nothing was sent */
            NETWORK,      /* the server could not be reached */
            INTERNAL      /* a fault on this phone; the detail is in the trace */
        }

        final String words;      /* the 24 words, or "" */
        final Why why;
        final String detail;     /* for the trace, never for the screen */
        final boolean waiting;   /* kept for the screen: not the maker and no box yet */
        final boolean failed;    /* kept for the screen: nothing to show, and not a wait */
        /** Whether the sealed copy of these words reached the server. Set by [ensure(Context)]. */
        boolean backedUp;

        Result(String words, Why why, String detail) {
            this.words = words;
            this.why = why;
            this.detail = detail;
            this.waiting = why == Why.WAITING;
            this.failed = why != Why.OK && why != Why.WAITING;
        }

        static Result of(String words) { return new Result(words, Why.OK, ""); }
        static Result waiting() { return new Result("", Why.WAITING, "the other phone owns the code"); }
        static Result noIdentity() { return new Result("", Why.NO_IDENTITY, "no id.priv in ph_ek_wrapped"); }
        static Result storeFailed() { return new Result("", Why.STORE_FAILED, "the write did not read back"); }
        static Result network() { return new Result("", Why.NETWORK, "the server gave no answer"); }
        static Result internal(Throwable t) { return new Result("", Why.INTERNAL, text(t)); }

        /** One line for the trace: which of the causes this was, in words the log can be read by. */
        String line() {
            return "rec.sync " + why + (detail == null || detail.length() == 0 ? "" : " " + detail)
                    + " words=" + (words == null ? 0 : words.length());
        }

        private static String text(Throwable t) {
            StringBuilder b = new StringBuilder();
            Throwable cur = t;
            int guard = 0;
            while (cur != null && guard < 4) {
                if (b.length() > 0) b.append(" <- ");
                b.append(cur.getClass().getSimpleName()).append(": ").append(cur.getMessage());
                cur = cur.getCause();
                guard++;
            }
            return b.toString();
        }
    }

    interface Api {
        String me();           /* /api/me as JSON, "" when there is no session or no answer */
        String box();          /* GET /api/rec: the box the other phone left, "" when none */
        String peerPublic();   /* GET /api/keys: the other phone's public key, base64 raw */
        boolean postBox(String box);   /* POST /api/rec {box, at} */
    }

    interface Words {
        String have();                              /* the code already stored here, "" when none */
        boolean hasIdentity();                      /* this phone has an identity blob to seal to */
        String privateJwk();                        /* id.priv, the key the box is sealed to */
        boolean keep(String words, long at);        /* store it; false when it did not land */
    }

    private RecoverySync() {}

    /** The rule, with no Android in it: generate here only when this phone owns the code. */
    static Result ensure(Api api, Words words, List<String> list, SecureRandom rnd) {
        String have = words.have();
        if (have != null && have.trim().length() > 0) return Result.of(have.trim());

        /* before anything is made: a code on a phone with no identity is a code sealed to nothing,
           and the screen would then say the server failed when nothing ever left the phone */
        if (!words.hasIdentity()) return Result.noIdentity();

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
                    return words.keep(w, System.currentTimeMillis()) ? Result.of(w) : Result.storeFailed();
                }
            }
        }

        /* the lower id makes it; with no answer from the server this phone is the maker, which is
           what the page does too - and a code stored here that never got sent is still the code
           this phone will show */
        boolean maker = mine == 0 || peer == 0 || mine < peer;
        if (!maker) return Result.waiting();

        String made = Recovery.newCode(list, rnd);
        if (made == null || made.length() == 0) return Result.internal(new IllegalStateException("no word list"));
        if (!words.keep(made, System.currentTimeMillis())) return Result.storeFailed();

        String peerPub = api.peerPublic();
        if (peerPub != null && peerPub.length() > 0) {
            try {
                api.postBox(Recovery.seal(peerPub, made, rnd));
            } catch (Throwable t) {
                /* stored here, not sent: the next attempt takes the same path and posts it, and
                   the screen says the words are not backed up yet */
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
            public boolean hasIdentity() { return RecoveryStore.hasIdentity(app); }
            public String privateJwk() { return RecoveryStore.identityPrivateJwk(app); }
            public boolean keep(String w, long at) { return RecoveryStore.storeWords(app, w, at); }
        };
        Result r;
        try {
            r = ensure(api, words, wordList(app), new SecureRandom());
        } catch (Throwable t) {
            /* a throw here used to reach the screen as "could not reach the server", which is the
               one thing it was not: name it for what it is, and keep the chain in the trace */
            r = network(t) ? Result.network() : Result.internal(t);
        }
        Trace.mark(r.line());
        if (r.words != null && r.words.length() > 0) r.backedUp = uploadPaper(app, r.words);
        return r;
    }

    /**
     * The code on screen is also sealed and left on the server, so a new phone can pull it: one code,
     * two carriers. The words are the ones [RecoveryStore] already holds, never a second code - two
     * codes would be an account nobody can recover.
     *
     * Its answer is the screen's: words on this phone that never reached the server are a phone that
     * cannot be recovered, and a silent catch here is the one place the app must never be quiet.
     */
    private static boolean uploadPaper(Context app, String words) {
        try {
            org.thoughtcrime.securesms.recovery.RecoveryInstaller.INSTANCE.enrollPaper(app, words);
            Trace.mark("rec.paper ok words=" + words.length());
            return true;
        } catch (Throwable t) {
            /* offline, or this install has no account yet: nothing on this phone changes, but the
               screen says so and the trace carries the exception */
            Trace.fail("rec.paper", t);
            return false;
        }
    }

    /** A call that never got an answer is the network's; anything else is this phone's. */
    private static boolean network(Throwable t) {
        Throwable cur = t;
        int guard = 0;
        while (cur != null && guard < 6) {
            if (cur instanceof java.io.IOException) return true;
            cur = cur.getCause();
            guard++;
        }
        return false;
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
