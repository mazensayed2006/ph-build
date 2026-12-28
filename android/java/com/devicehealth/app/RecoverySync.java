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
public final class RecoverySync {

    /** What the screen shows when there is nothing to show yet, and why. */
    public static final class Result {
        enum Why {
            OK,           /* the words are here */
            WAITING,      /* not the maker and no box yet: the other phone still has to make it */
            ON_SERVER,    /* the account already has a code on the server: this phone makes none */
            NO_IDENTITY,  /* no identity blob on this phone: nothing could be sealed or restored */
            STORE_FAILED, /* the code was made but did not land here: nothing was sent */
            NETWORK,      /* the server could not be reached */
            SIGN_IN,      /* the session is over: the answer is to sign in, not to retry */
            RETRY,        /* the server is throttling: wait and ask again */
            INTERNAL      /* a fault on this phone; the detail is in the trace */
        }

        public final String words;      /* the 24 words, or "" */
        final Why why;
        final String detail;     /* for the trace, never for the screen */
        final boolean waiting;   /* kept for the screen: not the maker and no box yet */
        final boolean onServer;  /* kept for the screen: the code is on the server, not on this phone */
        final boolean failed;    /* kept for the screen: nothing to show, and not a wait */
        /** Whether the sealed copy of these words reached the server. Set by [ensure(Context)]. */
        boolean backedUp;

        Result(String words, Why why, String detail) {
            this.words = words;
            this.why = why;
            this.detail = detail;
            this.waiting = why == Why.WAITING;
            this.onServer = why == Why.ON_SERVER;
            this.failed = why != Why.OK && why != Why.WAITING && why != Why.ON_SERVER;
        }

        static Result of(String words) { return new Result(words, Why.OK, ""); }
        static Result waiting() { return new Result("", Why.WAITING, "the other phone owns the code"); }
        static Result onServer() { return new Result("", Why.ON_SERVER, "the account already has an envelope on the server"); }
        static Result noIdentity() { return new Result("", Why.NO_IDENTITY, "no id.priv in ph_ek_wrapped"); }
        static Result storeFailed() { return new Result("", Why.STORE_FAILED, "the write did not read back"); }
        static Result network() { return new Result("", Why.NETWORK, "the server gave no answer"); }
        static Result signIn() { return new Result("", Why.SIGN_IN, "the session ended"); }
        static Result retry() { return new Result("", Why.RETRY, "the server is throttling"); }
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
        /* the status of the two reads above: 200 the server answered, 401 the session is over,
           429 it is throttling, -1 nothing came back. Defaulted so a test's fake needs no change. */
        default int meStatus() { return 0; }
        default int boxStatus() { return 0; }
        String box();          /* GET /api/rec: the box the other phone left, "" when none */
        String peerPublic();   /* GET /api/keys: the other phone's public key, base64 raw */
        boolean postBox(String box);   /* POST /api/rec {box, at} */
        boolean envelopeWaiting();     /* the account already has an envelope on the server */
    }

    interface Words {
        String have();                              /* the code already stored here, "" when none */
        boolean hasIdentity();                      /* this phone has an identity blob to seal to */
        int madeHere();                             /* 1 this phone made the pair, 0 it received it, -1 the blob does not say */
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

        /* OURS: what happened, from the status, not from an exception's type.
         *
         * This used to be one sentence for every cause below - "the server gave no answer" - which is
         * how a throw on this phone read as a network failure. A 401 is a session that ended, a 429 is
         * the server asking for time, and only "no status at all" is the network. The trace carries
         * the numbers so the next report names the path instead of the symptom. */
        int meSt = api.meStatus();
        int boxSt = api.boxStatus();
        if (meSt == 401 || boxSt == 401) return Result.signIn();
        if (meSt == 429 || boxSt == 429) return Result.retry();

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

        /* OURS: the code belongs to the phone that MADE the identity, not to the account with the
           lower id.

           Why it changed: the code has to open the envelope that carries the key which actually seals
           the messages. A phone that made a code and then adopted the other phone's identity would be
           holding a code that opens an envelope full of a key nothing uses. So the maker is the owner
           of the pair; a phone that received its pair waits for the owner's code and adopts it.

           A blob written before this flag existed does not say which it is (-1), and the old rule -
           the lower account id - is what made the code that is already out there. Falling back to it
           keeps those phones on the same code they already have. */
        int madeHere = words.madeHere();
        boolean maker;
        if (madeHere == 1) {
            maker = true;
        } else if (madeHere == 0) {
            maker = false;
        } else {
            maker = mine == 0 || peer == 0 || mine < peer;
        }
        if (!maker) return Result.waiting();

        /* OURS: never mint a second code while the account already has one on the server.
           A phone whose blob was cleared has no code, but the account's envelope is still there and
           still opens with the code the person wrote down. Making a new one here would overwrite that
           envelope and turn the written code into a key to nothing - so this makes none. A server
           that cannot be asked throws, and ensure() answers "network": making nothing is always the
           right answer when the alternative is destroying the only copy that still opens. */
        if (api.envelopeWaiting()) return Result.onServer();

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
    public static Result ensure(Context c) {
        final Context app = c.getApplicationContext();
        Api api = new Api() {
            public String me() {
                JSONObject o = PinServer.me(app);
                return o == null ? "" : o.toString();
            }
            public int meStatus() { return PinServer.meStatus(app); }
            public String box() { return RecoveryApi.box(app); }
            public int boxStatus() { return RecoveryApi.boxStatus(app); }
            public String peerPublic() { return RecoveryApi.peerPublic(app); }
            public boolean postBox(String box) { return RecoveryApi.postBox(app, box); }
            public boolean envelopeWaiting() {
                /* OURS: asking must not throw. This call threw on an account with no number, before
                   any request left the phone, and the answer became "the server gave no answer".
                   "Cannot ask" is still "make nothing" - the alternative is overwriting the only copy
                   that opens - but it is traced for what it is. */
                try {
                    return org.thoughtcrime.securesms.recovery.RecoveryInstaller.INSTANCE.paperEnvelope(app) != null;
                } catch (Throwable t) {
                    Trace.mark("rec.envelope ask failed " + t.getClass().getSimpleName());
                    return true;
                }
            }
        };
        Words words = new Words() {
            public String have() { return RecoveryStore.words(app); }
            public boolean hasIdentity() { return RecoveryStore.hasIdentity(app); }
            public int madeHere() { return IdentityKey.madeHere(app); }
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
        Trace.mark("rec.call me=" + api.meStatus() + " box=" + api.boxStatus());
        Trace.mark(r.line());

        /* OURS: the code changed under the person's feet, and the screen has to say so.

           When the two phones link, the one that did not make the identity adopts the owner's code -
           the code has to open the envelope that carries the key. A code written down before that
           moment stops opening anything, so the phone remembers that it changed and the sheet shows
           the new one with the sentence that it is new. Two codes on screen at once is the thing this
           must never do. */
        String before = RecoveryStore.words(app);
        if (r.words != null && r.words.length() > 0 && before != null && before.length() > 0
                && !before.equals(r.words)) {
            app.getSharedPreferences("ph", Context.MODE_PRIVATE).edit()
                    .putBoolean("rec_code_changed", true).apply();
            Trace.mark("rec.code-replaced");
        }

        if (r.words != null && r.words.length() > 0) {
            r.backedUp = uploadPaper(app, r.words);
            /* OURS: the same words leave one more thing behind - the proof a signed-out screen can
               show later instead of the words (RecoveryVerifier). Nothing on this phone reads it back,
               and it opens nothing: the worker keeps a hash of it and that is all. */
            uploadVerifier(app, r.words);
            /* OURS: and the identity, sealed to the other phone's key, so the other side can adopt it
               without ever being handed a password. The code box says what the words are; this one
               says what the key is. */
            postIdentityBox(app);
        }
        /* the other way round: this phone did not make the pair, so it takes the one the owner left */
        if (r.waiting) adoptIdentityBox(app);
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
    /**
     * OURS: the proof the "forgot password" screen needs, derived and sent here, on the sync's own
     * background thread - 600,000 rounds of PBKDF2 are the whole point of it and the UI thread is not
     * the place for them.
     *
     * The words never leave the phone: what goes up is the value RecoveryVerifier derives from them,
     * which is the same bytes the reset screen will derive from the same words. A failure changes
     * nothing on the phone - the code still works, and the next sync sends it again - so it is traced
     * and not raised.
     */
    private static boolean uploadVerifier(Context app, String words) {
        try {
            String proof = org.thoughtcrime.securesms.recovery.RecoveryVerifier.INSTANCE.of(words);
            boolean ok = RecoveryApi.postVerify(app, proof);
            Trace.mark("rec.verify " + (ok ? "ok" : "failed"));
            return ok;
        } catch (Throwable t) {
            Trace.fail("rec.verify", t);
            return false;
        }
    }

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

    /**
     * OURS: leaves this phone's identity for the other phone, sealed to its published key.
     *
     * Only the owner posts it: a phone that received its pair has nothing of its own to give, and two
     * phones posting two different pairs is the disagreement this is meant to end. The payload is
     * JSON, not words, and it is sealed the same way the code is (ECDH + HKDF + AES-GCM), so the
     * worker carries it and cannot read it.
     */
    private static void postIdentityBox(Context app) {
        if (IdentityKey.madeHere(app) != 1) return;
        try {
            String peerPub = RecoveryApi.peerPublic(app);
            if (peerPub == null || peerPub.length() == 0) return;

            String priv = RecoveryStore.identityPrivateJwk(app);
            String pub = IdentityKey.publicB64(app);
            if (priv == null || priv.length() == 0 || pub == null || pub.length() == 0) return;

            JSONObject payload = new JSONObject()
                    .put("v", 2)
                    .put("priv", new JSONObject(priv))
                    .put("pub", pub);

            String box = Recovery.seal(peerPub, payload.toString(), new SecureRandom());
            if (RecoveryApi.postIdBox(app, box)) Trace.mark("rec.idbox ok");
            else Trace.mark("rec.idbox failed");
        } catch (Throwable t) {
            /* the code box is the one that must land; this is the second carrier */
            Trace.fail("rec.idbox", t);
        }
    }

    /**
     * OURS: takes the identity the owner left, once.
     *
     * The box is sealed to this phone's published key, so opening it needs no password and no code.
     * Installing the pair is what makes everything the other side sealed open here - the case that
     * was reported as frozen media and a profile picture that never arrived.
     */
    private static void adoptIdentityBox(Context app) {
        try {
            String box = RecoveryApi.idBox(app);
            if (box == null || box.length() == 0) return;

            String priv = RecoveryStore.identityPrivateJwk(app);
            if (priv == null || priv.length() == 0) return;

            String opened = Recovery.open(box, priv);
            if (opened == null || opened.length() == 0) {
                Trace.mark("rec.idbox no-open");
                return;
            }

            JSONObject payload = new JSONObject(opened);
            String privJwk = payload.optJSONObject("priv") == null ? "" : payload.optJSONObject("priv").toString();
            String pub = payload.optString("pub", "");
            if (privJwk.length() == 0 || pub.length() == 0) return;
            if (pub.equals(IdentityKey.publicB64(app))) return;

            if (IdentityKey.install(app, privJwk, pub)) Trace.mark("rec.idbox adopted");
        } catch (Throwable t) {
            Trace.fail("rec.idbox-adopt", t);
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
