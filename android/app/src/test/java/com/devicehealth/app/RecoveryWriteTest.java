package com.devicehealth.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.io.FileInputStream;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The write side of the recovery code, proved here instead of on the phone.
 *
 * The blob holds the keys the conversation runs on, so the write has four promises, and each one is
 * a test: a code that is already there is never overwritten; the old blob is kept before anything
 * changes; the new blob is read back and compared; a read-back that does not match puts the old blob
 * back byte for byte. Plus: the code that was written is the code that opens the box.
 *
 * The store here is a map instead of SharedPreferences - that is the only difference from the phone.
 */
public class RecoveryWriteTest {

    private static final String JWK = "{\"key_ops\":[\"deriveBits\"],\"ext\":true,\"kty\":\"EC\",\"x\":\"oCadMwRoMfB7cHo9jhwqAsQzoyw3zLFLliIoj3-XsYM\",\"y\":\"0v52VuViWikPWzozZ4QugbqbruqBRhNWrlMiSulgV1I\",\"crv\":\"P-256\",\"d\":\"yI3i85ksrvOFlFemSoL70yftT3JWy8czme93wsMbdCM\"}";
    private static final String PUB_RAW = "BKAmnTMEaDHwe3B6PY4cKgLEM6MsN8yxS5YiKI9/l7GD0v52VuViWikPWzozZ4QugbqbruqBRhNWrlMiSulgV1I=";
    private static final String WORDS = "abandon ability able about above absent absorb abstract absurd abuse access accident account accuse achieve acid acoustic acquire across act action actor";
    private static final String OTHER = "zoo zone zero youth young yard year yellow you zebra zinc wise word work world worth wrap write wrong yard year young";

    /* a blob shaped like the page's: the keys, a session field, and a note with braces in a string */
    private static final String BLOB = "{\"v\":2,\"ek\":\"AAAABBBBCCCC\",\"id\":{\"priv\":" + JWK
            + ",\"pub\":\"" + PUB_RAW + "\",\"at\":1766000000000},\"sig\":{\"priv\":" + JWK
            + ",\"pub\":\"" + PUB_RAW + "\"},\"note\":\"a } inside a string, and a , too\"}";

    /**
     * A stand-in for SharedPreferences AND the keystore: the stored value is wrapped and the plain
     * blob is a different thing, exactly as on the phone. Modelling the two as one string is what hid
     * a write that put plain JSON where the reader expects `iv:ciphertext`.
     */
    private static final class Fake implements RecoveryWrite.Store, RecoveryWrite.ReadBack {
        final Map<String, String> map = new HashMap<>();
        String plainBlob;
        int writes = 0;
        String nextReadBack;   /* when set, the read-back returns this instead of what is stored */

        Fake(String blob) { plainBlob = blob; map.put(RecoveryWrite.BLOB, "wrapped"); }

        public String get(String key) { String v = map.get(key); return v == null ? "" : v; }
        public boolean put(String key, String value) { writes++; map.put(key, value); return true; }
        public boolean putPlain(String plain) {
            writes++;
            plainBlob = plain;
            map.put(RecoveryWrite.BLOB, "wrapped");
            return true;
        }
        public String plain() { return nextReadBack != null ? nextReadBack : plainBlob; }
    }

    @Test
    public void aCodeThatIsAlreadyThereIsNotOverwritten() {
        Fake f = new Fake(RecoveryBlob.withWords(BLOB, WORDS, 1));
        String before = f.plain();
        assertFalse("a second code is not written over the first",
                RecoveryWrite.save(f, before, OTHER, 2, f));
        assertEquals("zero writes", 0, f.writes);
        assertEquals("the blob is untouched", before, f.plain());
    }

    @Test
    public void theCodeIsWrittenAndKept() {
        Fake f = new Fake(BLOB);
        String before = f.get(RecoveryWrite.BLOB);
        assertTrue(RecoveryWrite.save(f, f.plain(), WORDS, 1766000000000L, f));
        assertEquals("the code is in the blob", WORDS, RecoveryBlob.wordsIn(f.plain()));
        assertEquals("the old blob is kept, byte for byte", before, f.get(RecoveryWrite.BACKUP));
        assertEquals("one write to the blob and one to the copy", 2, f.writes);
    }

    @Test
    public void aReadBackThatDoesNotMatchPutsTheOldBlobBack() {
        Fake f = new Fake(BLOB);
        String before = f.get(RecoveryWrite.BLOB);
        f.nextReadBack = RecoveryBlob.withWords(BLOB, OTHER, 3);   /* storage hands back the wrong code */
        assertFalse("a write that does not land is a failure", RecoveryWrite.save(f, f.plain(), WORDS, 4, f));
        assertEquals("the old blob is back, byte for byte", before, f.get(RecoveryWrite.BLOB));
    }

    @Test
    public void nothingButTheCodeChanges() {
        String after = RecoveryBlob.withWords(BLOB, WORDS, 1766000000000L);
        assertNotNull(after);
        assertEquals("the identity is the same bytes", RecoveryBlob.objectIn(BLOB, "id"), RecoveryBlob.objectIn(after, "id"));
        assertEquals("the signing key is the same bytes", RecoveryBlob.objectIn(BLOB, "sig"), RecoveryBlob.objectIn(after, "sig"));
        assertEquals("the note with braces in it survives", "a } inside a string, and a , too", Recovery.field(after, "note"));
        assertTrue("the head of the blob is untouched", after.startsWith("{\"v\":2,\"ek\":\"AAAABBBBCCCC\","));
        assertEquals("the code is the only new thing", WORDS, RecoveryBlob.wordsIn(after));
        assertEquals("one rec, not two", 1, count(after, "\"rec\""));
        assertEquals("the id private key is still the JWK", JWK, RecoveryBlob.objectIn(RecoveryBlob.objectIn(after, "id"), "priv"));
    }

    @Test
    public void aSecondWriteReplacesInsteadOfAdding() {
        String once = RecoveryBlob.withWords(BLOB, WORDS, 1);
        String twice = RecoveryBlob.withWords(once, OTHER, 2);
        assertEquals("one rec, not two", 1, count(twice, "\"rec\""));
        assertEquals(OTHER, RecoveryBlob.wordsIn(twice));
    }

    @Test
    public void aBlobThatIsNotAnObjectIsRefused() {
        assertNull(RecoveryBlob.withWords("not json", WORDS, 1));
        assertNull(RecoveryBlob.withWords("", WORDS, 1));
        assertNull(RecoveryBlob.withWords(BLOB, "", 1));
        Fake f = new Fake("not json");
        assertFalse(RecoveryWrite.save(f, "not json", WORDS, 1, f));
        assertEquals("zero writes", 0, f.writes);
        assertEquals("", RecoveryBlob.wordsIn("not json"));
    }

    @Test
    public void theCodeThatIsWrittenIsTheCodeThatOpensTheBox() throws Exception {
        List<String> list = words();
        String made = Recovery.newCode(list, new SecureRandom());
        assertEquals("24 words", 24, made.split(" ").length);

        Fake f = new Fake(BLOB);
        assertTrue(RecoveryWrite.save(f, f.plain(), made, 1766000000000L, f));

        String stored = RecoveryBlob.wordsIn(f.plain());
        assertEquals("what is stored is what was made", made, stored);

        String box = Recovery.seal(PUB_RAW, stored, new SecureRandom());
        assertEquals("and it opens with the key it was sealed to", stored, Recovery.open(box, JWK));
    }

    /* ---------- helpers ---------- */

    private static int count(String s, String needle) {
        int n = 0, at = 0;
        while ((at = s.indexOf(needle, at)) >= 0) { n++; at += needle.length(); }
        return n;
    }

    private static List<String> words() throws Exception {
        for (String c : new String[]{"../assets/recovery-words.txt", "assets/recovery-words.txt",
                "src/main/assets/recovery-words.txt", "app/src/main/assets/recovery-words.txt"}) {
            File f = new File(c);
            if (f.isFile()) return Recovery.readList(new FileInputStream(f));
        }
        throw new IllegalStateException("recovery-words.txt not found next to the module");
    }
}
