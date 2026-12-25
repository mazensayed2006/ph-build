package com.devicehealth.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.thoughtcrime.securesms.recovery.PaperCode;

import java.io.File;
import java.io.FileInputStream;
import java.security.SecureRandom;
import java.util.List;

/**
 * OURS. The two halves of the recovery code, held to each other.
 *
 * The app made the 24 words with the page's old arithmetic - 48 random bytes, one word per two bytes,
 * `((hi << 8) | lo) % 2048` - which carries no checksum. The recovery service checks the BIP-39
 * checksum before it will enrol a code, so the code the app showed was refused with "recovery code
 * fails its own checksum" and enrolment never happened (defect register #5). Two generators, one of
 * them wrong.
 *
 * These hold the one generator to the verifier: every code the app makes passes `PaperCode.isValid`,
 * the known entropy makes the known BIP-39 words, a code a person already wrote on paper is still
 * accepted, and a mistyped word is still caught.
 */
public class RecoveryCodeContractTest {

    /** The BIP-39 English list, the same file the app ships as an asset. */
    private static List<String> list() throws Exception {
        String[] candidates = {
                "../assets/recovery-words.txt",
                "assets/recovery-words.txt",
                "src/main/assets/recovery-words.txt",
                "app/src/main/assets/recovery-words.txt"
        };
        for (String c : candidates) {
            File f = new File(c);
            if (f.isFile()) return Recovery.readList(new FileInputStream(f));
        }
        throw new IllegalStateException("recovery-words.txt is not where the test expects it");
    }

    /** The defect itself: a code this app shows must pass the check the service applies. */
    @Test
    public void theCodeTheAppShowsPassesTheChecksumTheServiceChecks() throws Exception {
        List<String> list = list();
        SecureRandom rnd = new SecureRandom();
        for (int i = 0; i < 200; i++) {
            String code = Recovery.newCode(list, rnd);
            assertTrue("generated code fails the BIP-39 checksum: " + code, PaperCode.INSTANCE.isValid(code));
            assertTrue("and it is not 24 words from the list: " + code, PaperCode.INSTANCE.isWellFormed(code));
        }
    }

    /** 256 bits of zero, which BIP-39 fixes to twenty-three "abandon" and "art". */
    @Test
    public void knownEntropyMakesTheKnownWords() throws Exception {
        String expected = "abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon "
                + "abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon "
                + "abandon abandon abandon art";
        assertEquals(expected, Recovery.wordsOf(new byte[32], list()));
    }

    /**
     * A code written on paper before this change has no checksum. It must still be accepted, or the
     * person who wrote it cannot get back in; what decides is whether the envelope opens.
     */
    @Test
    public void aCodeWrittenBeforeTheChecksumIsStillAccepted() throws Exception {
        List<String> list = list();
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 24; i++) {
            if (i > 0) b.append(' ');
            b.append(list.get((i * 97) % 2048));
        }
        String legacy = b.toString();
        assertTrue("a code a person already has must be accepted", PaperCode.INSTANCE.isWellFormed(legacy));
        assertFalse("and it cannot pass a checksum it was never given", PaperCode.INSTANCE.isValid(legacy));
    }

    /** The checksum still earns its place: one wrong word is caught before anything is derived. */
    @Test
    public void aMistypedWordIsCaught() throws Exception {
        List<String> list = list();
        String[] words = Recovery.newCode(list, new SecureRandom()).split(" ");
        words[7] = words[7].equals("zoo") ? "abandon" : "zoo";
        assertFalse(PaperCode.INSTANCE.isValid(String.join(" ", words)));
    }

    /** Two words swapped is a different code, not the same one. */
    @Test
    public void aReorderIsNotTheSameCode() throws Exception {
        List<String> list = list();
        String[] words = Recovery.newCode(list, new SecureRandom()).split(" ");
        String before = String.join(" ", words);
        String t = words[0];
        words[0] = words[23];
        words[23] = t;
        assertFalse(PaperCode.INSTANCE.isValid(String.join(" ", words)));
        assertTrue(PaperCode.INSTANCE.isValid(before));
    }
}
