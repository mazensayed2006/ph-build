package com.devicehealth.app;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.AlgorithmParameters;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.security.spec.ECPoint;
import java.security.spec.ECPrivateKeySpec;
import java.security.spec.ECPublicKeySpec;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;

import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * OURS: the recovery code, in Java, byte for byte what src/app.js does in WebCrypto.
 *
 * The code is 24 words from a 2048-word list, and it travels to the other phone sealed:
 *
 *   - the sender makes an ephemeral P-256 key pair, does ECDH with the recipient's public key,
 *     runs HKDF-SHA256 over the shared secret (salt = 32 zero bytes, info = "ph-rec-code"), and
 *     encrypts the words with AES-256-GCM under a 12-byte random IV;
 *   - the box is the JSON the page writes: {"e": <ephemeral public, raw base64>,
 *     "iv": <base64>, "d": <ciphertext||tag, base64>}.
 *
 * This class has no Android dependency on purpose: the JVM test in app/src/test proves it opens a
 * box that Node's WebCrypto made and that Node opens a box it made, so a code written by the page
 * and a code written here are the same code. One byte of drift (the salt, the info string, the
 * base64 flavour, the tag length) would make a sealed code unopenable, and that is an account
 * nobody can recover - which is why it is proved rather than assumed.
 *
 * The word list is app/assets/recovery-words.txt, the same 2048 words the page ships.
 */
final class Recovery {

    static final String INFO = "ph-rec-code";
    static final int WORD_COUNT = 24;
    static final int LIST_SIZE = 2048;
    static final int ENTROPY_BYTES = 32;

    private Recovery() {}

    /* ---------- the list ---------- */

    static List<String> readList(InputStream in) throws Exception {
        List<String> out = new ArrayList<>(LIST_SIZE);
        BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        try {
            String line;
            while ((line = r.readLine()) != null) {
                String w = line.trim();
                if (w.length() > 0) out.add(w);
            }
        } finally {
            r.close();
        }
        if (out.size() != LIST_SIZE) {
            throw new IllegalStateException("the word list has " + out.size() + " words, not " + LIST_SIZE);
        }
        return out;
    }

    /* ---------- the code ---------- */

    /**
     * 24 words from 32 random bytes, the BIP-39 construction: the 256 bits of entropy followed by an
     * 8-bit SHA-256 checksum, read 11 bits at a time.
     *
     * It used to be 48 random bytes, one word per two bytes (`((hi << 8) | lo) % 2048`, the page's
     * own arithmetic) - which carries no checksum at all, so the code this app showed failed
     * `PaperCode.isValid` in the recovery service and enrolment refused it with "recovery code fails
     * its own checksum" (defect register #5). One generator now: the same construction the glue
     * verifies, and the same one the restore path stretches. A code already written on paper keeps
     * working - see `PaperCode.isWellFormed`.
     */
    static String newCode(List<String> list, SecureRandom rnd) {
        byte[] entropy = new byte[ENTROPY_BYTES];
        rnd.nextBytes(entropy);
        return wordsOf(entropy, list);
    }

    /** The BIP-39 words for 32 bytes of entropy: 264 bits, twenty-four groups of eleven. */
    static String wordsOf(byte[] entropy, List<String> list) {
        if (entropy == null || entropy.length != ENTROPY_BYTES) {
            throw new IllegalArgumentException("entropy must be " + ENTROPY_BYTES + " bytes");
        }
        byte[] checksum;
        try {
            checksum = java.security.MessageDigest.getInstance("SHA-256").digest(entropy);
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }

        StringBuilder bits = new StringBuilder(264);
        for (byte b : entropy) bits.append(bits8(b));
        bits.append(bits8(checksum[0]));

        StringBuilder out = new StringBuilder();
        for (int i = 0; i < WORD_COUNT; i++) {
            if (i > 0) out.append(' ');
            out.append(list.get(Integer.parseInt(bits.substring(i * 11, i * 11 + 11), 2)));
        }
        return out.toString();
    }

    /** One byte as eight characters of 0 and 1, leading zeros kept. */
    private static String bits8(byte b) {
        StringBuilder s = new StringBuilder(8);
        for (int bit = 7; bit >= 0; bit--) s.append(((b >> bit) & 1) == 1 ? '1' : '0');
        return s.toString();
    }

    /* ---------- sealing ---------- */

    /** The box the page writes, sealed to [peerPubB64] (the other phone's raw P-256 public key). */
    static String seal(String peerPubB64, String words, SecureRandom rnd) throws Exception {
        KeyPairGenerator gen = KeyPairGenerator.getInstance("EC");
        gen.initialize(new ECGenParameterSpec("secp256r1"), rnd);
        KeyPair eph = gen.generateKeyPair();

        byte[] shared = agree(eph.getPrivate(), publicFromRaw(Base64.getDecoder().decode(peerPubB64)));
        byte[] key = hkdfSha256(shared, new byte[32], INFO.getBytes(StandardCharsets.UTF_8), 32);

        byte[] iv = new byte[12];
        rnd.nextBytes(iv);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, iv));
        byte[] ct = c.doFinal(words.getBytes(StandardCharsets.UTF_8));

        Base64.Encoder b64 = Base64.getEncoder();
        return "{\"e\":\"" + b64.encodeToString(rawOf(eph.getPublic()))
                + "\",\"iv\":\"" + b64.encodeToString(iv)
                + "\",\"d\":\"" + b64.encodeToString(ct) + "\"}";
    }

    /**
     * The words out of a box, or "" when it does not open for this key. [idPrivJwk] is the identity
     * blob's `id.priv` (the P-256 JWK the page keeps), because that is the key the other phone
     * sealed to: /api/keys answers its public half.
     */
    static String open(String boxJson, String idPrivJwk) {
        try {
            String e = field(boxJson, "e");
            String iv = field(boxJson, "iv");
            String d = field(boxJson, "d");
            if (e.length() == 0 || iv.length() == 0 || d.length() == 0) return "";

            Base64.Decoder b64 = Base64.getDecoder();
            PrivateKey mine = privateFromJwk(idPrivJwk);
            byte[] shared = agree(mine, publicFromRaw(b64.decode(e)));
            byte[] key = hkdfSha256(shared, new byte[32], INFO.getBytes(StandardCharsets.UTF_8), 32);

            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, b64.decode(iv)));
            return new String(c.doFinal(b64.decode(d)), StandardCharsets.UTF_8);
        } catch (Throwable t) {
            return "";
        }
    }

    /* ---------- the primitives, exactly as WebCrypto runs them ---------- */

    private static byte[] agree(PrivateKey mine, PublicKey theirs) throws Exception {
        KeyAgreement ka = KeyAgreement.getInstance("ECDH");
        ka.init(mine);
        ka.doPhase(theirs, true);
        return ka.generateSecret();
    }

    /** RFC 5869 with SHA-256, one block: enough for a 256-bit key. */
    static byte[] hkdfSha256(byte[] ikm, byte[] salt, byte[] info, int length) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(salt, "HmacSHA256"));
        byte[] prk = mac.doFinal(ikm);
        mac.init(new SecretKeySpec(prk, "HmacSHA256"));
        mac.update(info);
        mac.update((byte) 0x01);
        byte[] t = mac.doFinal();
        if (length == t.length) return t;
        byte[] out = new byte[length];
        System.arraycopy(t, 0, out, 0, length);
        return out;
    }

    static ECParameterSpec p256() throws Exception {
        AlgorithmParameters p = AlgorithmParameters.getInstance("EC");
        p.init(new ECGenParameterSpec("secp256r1"));
        return p.getParameterSpec(ECParameterSpec.class);
    }

    /** WebCrypto's `exportKey('raw')`: 0x04 || X(32) || Y(32). */
    static byte[] rawOf(PublicKey k) throws Exception {
        ECPoint w = ((java.security.interfaces.ECPublicKey) k).getW();
        byte[] out = new byte[65];
        out[0] = 0x04;
        System.arraycopy(fixed(w.getAffineX(), 32), 0, out, 1, 32);
        System.arraycopy(fixed(w.getAffineY(), 32), 0, out, 33, 32);
        return out;
    }

    static PublicKey publicFromRaw(byte[] raw) throws Exception {
        if (raw.length != 65 || raw[0] != 0x04) throw new IllegalArgumentException("not a raw P-256 point");
        BigInteger x = new BigInteger(1, Arrays.copyOfRange(raw, 1, 33));
        BigInteger y = new BigInteger(1, Arrays.copyOfRange(raw, 33, 65));
        return KeyFactory.getInstance("EC").generatePublic(new ECPublicKeySpec(new ECPoint(x, y), p256()));
    }

    /** A JWK's private half (`{"kty":"EC","crv":"P-256","d":"…","x":"…","y":"…"}`), as the page keeps it. */
    static PrivateKey privateFromJwk(String jwk) throws Exception {
        String d = field(jwk, "d");
        if (d.length() == 0) throw new IllegalArgumentException("the JWK has no d");
        BigInteger s = new BigInteger(1, Base64.getUrlDecoder().decode(padB64Url(d)));
        return KeyFactory.getInstance("EC").generatePrivate(new ECPrivateKeySpec(s, p256()));
    }

    /** PKCS#8, for a key that was stored that way rather than as a JWK. */
    static PrivateKey privateFromPkcs8(byte[] der) throws Exception {
        return KeyFactory.getInstance("EC").generatePrivate(new PKCS8EncodedKeySpec(der));
    }

    private static byte[] fixed(BigInteger v, int size) {
        byte[] raw = v.toByteArray();
        byte[] out = new byte[size];
        int from = Math.max(0, raw.length - size);
        int len = Math.min(size, raw.length);
        System.arraycopy(raw, from, out, size - len, len);
        return out;
    }

    private static String padB64Url(String s) {
        int rem = s.length() % 4;
        if (rem == 2) return s + "==";
        if (rem == 3) return s + "=";
        return s;
    }

    /**
     * One string field out of a small JSON object, or "". Written by hand because this class runs in
     * a JVM test as well as on the phone, where org.json is a stub: the objects here have exactly
     * the shapes above and nothing nested.
     */
    static String field(String json, String name) {
        if (json == null) return "";
        String needle = "\"" + name + "\"";
        int at = json.indexOf(needle);
        if (at < 0) return "";
        int colon = json.indexOf(':', at + needle.length());
        if (colon < 0) return "";
        int q1 = json.indexOf('"', colon + 1);
        if (q1 < 0) return "";
        /* the closing quote is the first one that is not ESCAPED. Android's org.json writes a
           forward slash as `\/`, so a base64 value with a `/` in it comes back with a backslash in
           front of every one of them - and a scanner that stops at the first quote and does not
           unescape hands the caller a value that is longer than it should be. */
        int i = q1 + 1;
        while (i < json.length() && json.charAt(i) != '"') {
            i += json.charAt(i) == '\\' ? 2 : 1;
        }
        if (i >= json.length()) return "";
        return unescape(json.substring(q1 + 1, i));
    }

    /**
     * OURS: the escapes a JSON string can carry, undone.
     *
     * The blob is written by `JSONObject.toString()`, and Android's implementation escapes `/` as
     * `\/`. Nothing else in this app writes JSON by hand, so those are the escapes that appear - but
     * the identity's public half is base64, where `/` is an ordinary character, and every one of them
     * was coming back with an extra backslash: 88 characters became 89 or 90 depending on how many
     * slashes the point had, which is not a base64 length at all and made the publish refuse
     * (`pub:89c/not-base64`, `pub:90c/not-base64`, 26 Dec).
     */
    private static String unescape(String s) {
        if (s.indexOf('\\') < 0) return s;
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c != '\\' || i + 1 >= s.length()) {
                b.append(c);
                continue;
            }
            char next = s.charAt(++i);
            switch (next) {
                case 'n': b.append('\n'); break;
                case 'r': b.append('\r'); break;
                case 't': b.append('\t'); break;
                case 'b': b.append('\b'); break;
                case 'f': b.append('\f'); break;
                case 'u':
                    if (i + 4 < s.length()) {
                        try {
                            b.append((char) Integer.parseInt(s.substring(i + 1, i + 5), 16));
                            i += 4;
                        } catch (NumberFormatException e) {
                            b.append("\\u");
                        }
                    } else {
                        b.append("\\u");
                    }
                    break;
                default: b.append(next); break;
            }
        }
        return b.toString();
    }

    /* ---------- a small helper the screens use ---------- */

    /** The 24 words split for display: the page shows them in two columns of numbered cells. */
    static List<String> split(String words) {
        List<String> out = new ArrayList<>();
        if (words == null) return out;
        for (String w : words.trim().split("\\s+")) if (w.length() > 0) out.add(w);
        return out;
    }

    static byte[] readAll(InputStream in) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        in.close();
        return bos.toByteArray();
    }
}
