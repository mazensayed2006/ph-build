package com.devicehealth.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.io.FileInputStream;
import java.util.List;

/**
 * The recovery code is a sealed 24-word code, and the page writes it with WebCrypto. This proves the
 * Java port is the same code, with vectors made by Node's WebCrypto (the same primitive the page
 * uses), so a code sealed on one side opens on the other:
 *
 *   1. a box Node sealed for a known key opens here with the words Node put in it;
 *   2. a box this class seals opens with the same words when it is opened here;
 *   3. the wrong key opens nothing;
 *   4. 32 known bytes make the known 24 BIP-39 words.
 */
public class RecoveryTest {

    private static final String JWK = "{\"key_ops\":[\"deriveBits\"],\"ext\":true,\"kty\":\"EC\",\"x\":\"oCadMwRoMfB7cHo9jhwqAsQzoyw3zLFLliIoj3-XsYM\",\"y\":\"0v52VuViWikPWzozZ4QugbqbruqBRhNWrlMiSulgV1I\",\"crv\":\"P-256\",\"d\":\"yI3i85ksrvOFlFemSoL70yftT3JWy8czme93wsMbdCM\"}";
    private static final String PUB_RAW = "BKAmnTMEaDHwe3B6PY4cKgLEM6MsN8yxS5YiKI9/l7GD0v52VuViWikPWzozZ4QugbqbruqBRhNWrlMiSulgV1I=";
    private static final String BOX = "{\"e\":\"BE3Zdr8hcaSgZbvobqmXr9nn42w8uaItWUhB34UMu1nivdUg+2CADsKjmvX8aRjI90RYMkelimJ9C+REchPH70o=\",\"iv\":\"AQIDBAUGBwgJCgsM\",\"d\":\"kDRLFWlKJ9xsvtRz+crUeTqBYqBJ6xDhQaBZC9vW8R/AMxk7irYo4tE/rdG4U0piKNXztaGKOAiuezbylCcISBt9293ES1Gu1zT6HSnxMHFs7QjjENDRTVhKh7euS/6o/Tkx5IH5ynI0lV9Qigix76a8mwbQbrOZ7opWkeyRugDMc1R3QYvFYH4/fFK9fGVddHdCRTtMtMQIJT6spgxuZDwKPDuGV1FCBg==\"}";
    private static final String WORDS = "abandon ability able about above absent absorb abstract absurd abuse access accident account accuse achieve acid acoustic acquire across act action actor";
    private static final String OTHER_JWK = "{\"key_ops\":[\"deriveBits\"],\"ext\":true,\"kty\":\"EC\",\"x\":\"GJ3ywU5bui9F8yYpkOUF93DV72j7hPefgDxN-oW5Bxo\",\"y\":\"T6Iee-5heXVnkx6_PGP7a6QD6LzINo2Mq7_vln0izy4\",\"crv\":\"P-256\",\"d\":\"DfSk7NuHeQRg7AlcVyeiJi3F9fvPCVfVZ-KT1AigBZk\"}";

    @Test
    public void aBoxNodeSealedOpensHere() {
        assertEquals(WORDS, Recovery.open(BOX, JWK));
    }

    @Test
    public void aBoxSealedHereOpensHere() throws Exception {
        String box = Recovery.seal(PUB_RAW, WORDS, new java.security.SecureRandom());
        assertTrue("the box is the page's shape: e, iv, d",
                box.startsWith("{\"e\":\"") && box.contains("\",\"iv\":\"") && box.contains("\",\"d\":\""));
        assertEquals(WORDS, Recovery.open(box, JWK));
    }

    @Test
    public void theWrongKeyOpensNothing() {
        assertEquals("", Recovery.open(BOX, OTHER_JWK));
        assertEquals("", Recovery.open("not json", JWK));
        assertEquals("", Recovery.open(BOX, ""));
    }

    @Test
    public void knownBytesMakeTheKnownWords() throws Exception {
        /* 32 bytes of zero entropy, which BIP-39 fixes: twenty-three "abandon" and "art". The generator
           used to take 48 bytes and the page's `((hi << 8) | lo) % 2048`, which carries no checksum and
           was refused by the recovery service (register #5); see RecoveryCodeContractTest. */
        assertEquals("abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon " +
                        "abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon " +
                        "abandon abandon abandon art",
                Recovery.wordsOf(new byte[32], list()));
    }

    @Test
    public void aNewCodeIsTwentyFourWordsFromTheList() throws Exception {
        List<String> list = list();
        String code = Recovery.newCode(list, new java.security.SecureRandom());
        String[] words = code.split(" ");
        assertEquals(24, words.length);
        for (String w : words) assertTrue("'" + w + "' is not in the list", list.contains(w));
        assertNotEquals(code, Recovery.newCode(list, new java.security.SecureRandom()));
    }

    @Test
    public void theListIsThePageList() throws Exception {
        assertEquals(2048, list().size());
        assertEquals("abandon", list().get(0));
        assertEquals("zoo", list().get(2047));
    }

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
        throw new IllegalStateException("recovery-words.txt was not found next to the test");
    }
}
