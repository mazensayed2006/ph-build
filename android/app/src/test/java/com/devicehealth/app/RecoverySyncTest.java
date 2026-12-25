package com.devicehealth.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.io.FileInputStream;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;

/**
 * Who makes the recovery code, proved instead of claimed.
 *
 * The rule is the page's (src/app.js recEnsure): the phone whose account id is lower makes it. These
 * tests hold the four things that rule has to guarantee:
 *
 *   1. the lower id makes the code and leaves a box for the other phone;
 *   2. the higher id makes nothing and writes nothing - it waits;
 *   3. a box the other phone left is opened, not replaced by a second code;
 *   4. a write that does not land leaves this phone exactly as it was, and nothing is sent;
 *   5. a phone with no identity says so and makes nothing, instead of making a code it could never
 *      seal and letting the screen blame the network for it.
 */
public class RecoverySyncTest {

    private static final String JWK = "{\"key_ops\":[\"deriveBits\"],\"ext\":true,\"kty\":\"EC\",\"x\":\"oCadMwRoMfB7cHo9jhwqAsQzoyw3zLFLliIoj3-XsYM\",\"y\":\"0v52VuViWikPWzozZ4QugbqbruqBRhNWrlMiSulgV1I\",\"crv\":\"P-256\",\"d\":\"yI3i85ksrvOFlFemSoL70yftT3JWy8czme93wsMbdCM\"}";
    private static final String PUB_RAW = "BKAmnTMEaDHwe3B6PY4cKgLEM6MsN8yxS5YiKI9/l7GD0v52VuViWikPWzozZ4QugbqbruqBRhNWrlMiSulgV1I=";
    private static final String WORDS = "abandon ability able about above absent absorb abstract absurd abuse access accident account accuse achieve acid acoustic acquire across act action actor";

    /** A phone that answers what the test says, and counts what was asked of it. */
    private static final class Phone implements RecoverySync.Api, RecoverySync.Words {
        String me = "";
        String box = "";
        String pub = "";
        String have = "";
        boolean keepWorks = true;
        boolean hasIdentity = true;
        /** -1 keeps the blob silent, which is what a pair written before the flag existed says. */
        int made = -1;

        String stored = "";
        int keeps = 0;
        int posts = 0;
        int meCalls = 0;
        String posted = "";

        public String me() { meCalls++; return me; }
        public String box() { return box; }
        public String peerPublic() { return pub; }
        public boolean postBox(String b) { posts++; posted = b; return true; }
        /** true = the account already has an envelope on the server, so this phone makes no code. */
        boolean envelopeWaiting = false;
        public boolean envelopeWaiting() { return envelopeWaiting; }

        public String have() { return have; }
        public boolean hasIdentity() { return hasIdentity; }
        public int madeHere() { return made; }
        public String privateJwk() { return JWK; }
        public boolean keep(String words, long at) {
            keeps++;
            if (!keepWorks) return false;
            stored = words;
            have = words;
            return true;
        }
    }

    private static List<String> list() throws Exception {
        for (String c : new String[]{"../assets/recovery-words.txt", "assets/recovery-words.txt",
                "src/main/assets/recovery-words.txt", "app/src/main/assets/recovery-words.txt"}) {
            File f = new File(c);
            if (f.isFile()) return Recovery.readList(new FileInputStream(f));
        }
        throw new IllegalStateException("recovery-words.txt not found next to the module");
    }

    @Test
    public void theLowerIdMakesTheCodeAndLeavesABox() throws Exception {
        Phone p = new Phone();
        p.me = "{\"user\":{\"id\":7},\"peer\":{\"id\":9}}";
        p.pub = PUB_RAW;

        RecoverySync.Result r = RecoverySync.ensure(p, p, list(), new SecureRandom());

        assertTrue("the lower id made a code", r.words.length() > 0);
        assertEquals("24 words", 24, r.words.split(" ").length);
        assertEquals("it was stored once", 1, p.keeps);
        assertEquals("and stored as the same words", r.words, p.stored);
        assertEquals("a box was left for the other phone", 1, p.posts);
        assertTrue("the box is the page's shape", p.posted.contains("\"e\"") && p.posted.contains("\"iv\"") && p.posted.contains("\"d\""));
        assertEquals("and it opens for the other phone", r.words, Recovery.open(p.posted, JWK));
    }

    @Test
    public void theHigherIdMakesNothingAndWaits() throws Exception {
        Phone p = new Phone();
        p.me = "{\"user\":{\"id\":9},\"peer\":{\"id\":7}}";
        p.pub = PUB_RAW;

        RecoverySync.Result r = RecoverySync.ensure(p, p, list(), new SecureRandom());

        assertTrue("it waits for the other phone", r.waiting);
        assertEquals("no code", "", r.words);
        assertEquals("zero writes", 0, p.keeps);
        assertEquals("nothing posted", 0, p.posts);
        assertEquals("nothing stored", "", p.stored);
    }

    @Test
    public void aBoxFromTheOtherPhoneIsOpenedNotRemade() throws Exception {
        Phone p = new Phone();
        p.me = "{\"user\":{\"id\":9},\"peer\":{\"id\":7}}";
        p.box = Recovery.seal(PUB_RAW, WORDS, new SecureRandom());

        RecoverySync.Result r = RecoverySync.ensure(p, p, list(), new SecureRandom());

        assertEquals("the words the maker put in the box", WORDS, r.words);
        assertEquals("kept once", 1, p.keeps);
        assertEquals("nothing made here", 0, p.posts);
        assertFalse("not waiting any more", r.waiting);
    }

    @Test
    public void aWriteThatDoesNotLandSendsNothing() throws Exception {
        Phone p = new Phone();
        p.me = "{\"user\":{\"id\":7},\"peer\":{\"id\":9}}";
        p.pub = PUB_RAW;
        p.keepWorks = false;

        RecoverySync.Result r = RecoverySync.ensure(p, p, list(), new SecureRandom());

        assertTrue("the screen is told it failed", r.failed);
        assertEquals("nothing kept", "", p.stored);
        assertEquals("nothing posted, so the two phones cannot disagree", 0, p.posts);
    }

    @Test
    public void aCodeOnTheServerIsNeverReplacedByASecondOne() throws Exception {
        Phone p = new Phone();
        p.me = "{\"user\":{\"id\":7},\"peer\":{\"id\":9}}";
        p.pub = PUB_RAW;
        p.envelopeWaiting = true;

        RecoverySync.Result r = RecoverySync.ensure(p, p, list(), new SecureRandom());

        assertEquals("named for what it is", RecoverySync.Result.Why.ON_SERVER, r.why);
        assertEquals("no second code was made", "", r.words);
        assertEquals("nothing written", 0, p.keeps);
        assertEquals("nothing sent", 0, p.posts);
        assertFalse("not a failure the screen blames anyone for", r.failed);
        assertFalse("not a wait", r.waiting);
    }

    @Test
    public void noIdentityRefusesInsteadOfBlamingTheNetwork() throws Exception {
        Phone p = new Phone();
        p.hasIdentity = false;
        p.me = "{\"user\":{\"id\":7},\"peer\":{\"id\":9}}";
        p.pub = PUB_RAW;

        RecoverySync.Result r = RecoverySync.ensure(p, p, list(), new SecureRandom());

        assertEquals("named for what it is", RecoverySync.Result.Why.NO_IDENTITY, r.why);
        assertTrue("nothing to show, and it is a failure", r.failed);
        assertFalse("not a wait", r.waiting);
        assertEquals("no code was made", "", r.words);
        assertEquals("nothing written", 0, p.keeps);
        assertEquals("nothing sent", 0, p.posts);
        assertEquals("and the server was not even asked", 0, p.meCalls);
    }

    @Test
    public void aWriteThatDoesNotLandSaysSoAndNotOffline() throws Exception {
        Phone p = new Phone();
        p.me = "{\"user\":{\"id\":7},\"peer\":{\"id\":9}}";
        p.pub = PUB_RAW;
        p.keepWorks = false;

        RecoverySync.Result r = RecoverySync.ensure(p, p, list(), new SecureRandom());

        assertEquals("the write failed, not the server", RecoverySync.Result.Why.STORE_FAILED, r.why);
    }

    /**
     * OURS: the code belongs to the phone that made the identity, not to the lower account id.
     *
     * The code has to open the envelope that carries the key which actually seals the messages, so a
     * phone that adopted the other phone's pair must never make a code of its own.
     */
    @Test
    public void thePhoneThatMadeThePairMakesTheCodeEvenWithTheHigherId() throws Exception {
        Phone p = new Phone();
        p.me = "{\"user\":{\"id\":9},\"peer\":{\"id\":7}}";
        p.pub = PUB_RAW;
        p.made = 1;

        RecoverySync.Result r = RecoverySync.ensure(p, p, list(), new SecureRandom());

        assertEquals(RecoverySync.Result.Why.OK, r.why);
        assertTrue("the owner makes the code whatever its id is", r.words.length() > 0);
        assertTrue("and leaves it for the other phone", p.posts == 1);
    }

    @Test
    public void aPhoneThatReceivedThePairNeverMakesACode() throws Exception {
        Phone p = new Phone();
        p.me = "{\"user\":{\"id\":7},\"peer\":{\"id\":9}}";
        p.pub = PUB_RAW;
        p.made = 0;

        RecoverySync.Result r = RecoverySync.ensure(p, p, list(), new SecureRandom());

        assertEquals("it waits for the owner's code", RecoverySync.Result.Why.WAITING, r.why);
        assertEquals("nothing was written", 0, p.keeps);
        assertEquals("and nothing was sent", 0, p.posts);
    }

    @Test
    public void aCodeAlreadyHereIsReturnedWithoutAskingTheServer() throws Exception {
        Phone p = new Phone();
        p.have = WORDS;

        RecoverySync.Result r = RecoverySync.ensure(p, p, list(), new SecureRandom());

        assertEquals(WORDS, r.words);
        assertEquals("no call to the server", 0, p.meCalls);
        assertEquals("zero writes", 0, p.keeps);
    }

    @Test
    public void aServerThatAnswersNothingDoesNotCrashOrWriteTwice() throws Exception {
        Phone p = new Phone();   /* me "", box "", pub "" - every call failed */
        RecoverySync.Result r = RecoverySync.ensure(p, p, list(), new SecureRandom());

        assertTrue("a code is still made, as the page does when the ids are unknown", r.words.length() > 0);
        assertEquals("stored once", 1, p.keeps);
        assertEquals("nothing posted without a peer key", 0, p.posts);

        /* and the second open of the screen reads what is there instead of making another */
        RecoverySync.Result again = RecoverySync.ensure(p, p, list(), new SecureRandom());
        assertEquals("the same code", r.words, again.words);
        assertEquals("still one write", 1, p.keeps);
    }
}
