package com.devicehealth.app;

import java.math.BigInteger;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.spec.ECPoint;
import java.security.spec.ECPublicKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

/**
 * OURS. The other phone's public key, from whatever `GET /api/keys` answered with.
 *
 * `MediaCipher.forPeer` used to decode `pub` as standard base64 and insist on exactly 65 bytes
 * starting 0x04. Anything else was an `IllegalArgumentException` out of `Base64.getDecoder()` or a
 * bare "not a raw P-256 point", and the caller only saw the exception's class name - so a phone
 * stopped being able to seal or open a single file and the diagnostics said
 * `key failed IllegalArgumentException`, which names nothing (Telegram 13:43Z, the flip).
 *
 * The value is a public key: it travels in the clear, both phones publish it, and the worker stores
 * it as a string. What shape it arrives in is not this phone's to choose, so every shape that can
 * plausibly come back is read here:
 *
 *  - base64, standard or URL-safe, padded or not, with whitespace or newlines (a value that has been
 *    through a bucket and back is text with whatever the store added);
 *  - 65 bytes, uncompressed point (0x04 | X | Y) - what this build publishes;
 *  - 64 bytes, X | Y with no prefix;
 *  - 33 bytes, compressed point (0x02/0x03 | X);
 *  - DER, SubjectPublicKeyInfo (starts 0x30) - what `KeyPair.getPublic().getEncoded()` gives;
 *  - a JSON object: `{"pub": "..."}`, `{"key": "..."}`, or a JWK's `{"x": "...", "y": "..."}`.
 *
 * What it will not do is guess: a value that is none of those throws with the length and the first
 * byte in the message, and [describe] puts the same facts in the diagnostics row, so the next time
 * this breaks the row says which shape arrived instead of which exception was thrown.
 */
public final class PeerPublic {

    private PeerPublic() {}

    /* P-256's field prime and curve constant, for reading a compressed point back. */
    private static final BigInteger P =
            new BigInteger("ffffffff00000001000000000000000000000000ffffffffffffffffffffffff", 16);
    private static final BigInteger A = P.subtract(BigInteger.valueOf(3));
    private static final BigInteger B =
            new BigInteger("5ac635d8aa3a93e7b3ebbd55769886bc651d06b0cc53b0f63bce3c3e27d2604b", 16);

    /** The peer's key, or an exception that says what arrived instead. */
    public static PublicKey parse(String wire) throws Exception {
        String s = clean(wire);
        if (s.length() == 0) throw new IllegalArgumentException("empty");

        if (s.charAt(0) == '{') {
            String inner = Recovery.field(s, "pub");
            if (inner.length() == 0) inner = Recovery.field(s, "key");
            if (inner.length() > 0) return parse(inner);

            String x = Recovery.field(s, "x");
            String y = Recovery.field(s, "y");
            if (x.length() == 0 || y.length() == 0) {
                throw new IllegalArgumentException("a JSON object with no pub, key or x/y");
            }
            return point(new BigInteger(1, bytes(x)), new BigInteger(1, bytes(y)));
        }

        try {
            return fromBytes(bytes(s));
        } catch (Throwable first) {
            /* OURS: junk on the END is dropped, then the whole remainder has to decode to a shape
               this class knows (65-byte uncompressed, 64-byte X|Y, 33-byte compressed).

               This is the case the phone actually has. `pub:89c/not-base64` is 88 characters of
               base64 with one character after it, and 88 characters is a **64-byte X|Y point** (the
               page wrote the point without its 0x04) or a 65-byte point WITH its padding. Trimming
               the end and decoding the whole thing reads both, and it is strictly safer than the mime
               decoder that did this before: that one skipped characters ANYWHERE, so a blob corrupted
               in the middle decoded to a different valid point. Here only the end is dropped, and the
               point still has to be on the curve - a truncated point is not, and `point()` refuses
               it. */
            String trimmed = trimEnd(s);
            if (!trimmed.equals(s)) {
                try {
                    return fromBytes(bytes(trimmed));
                } catch (Throwable ignored) {
                    /* not that shape either; the prefix scan below is the last thing tried */
                }
            }
            /* A value with junk on the end whose point is longer than the trimmed length could
               reach: the report's `pub:89c` and `pub:91c`. Only a prefix that is exactly a 65-byte
               uncompressed point counts here. */
            PublicKey found = longestPrefix(s);
            if (found != null) return found;
            throw first;
        }
    }

    /** The string without the characters after its last base64 one: `...xyz!!` -> `...xyz`. */
    private static String trimEnd(String s) {
        int end = s.length();
        while (end > 0 && !isBase64(s.charAt(end - 1))) end--;
        return s.substring(0, end);
    }

    private static boolean isBase64(char c) {
        return (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
                || c == '+' || c == '/' || c == '=' || c == '-' || c == '_';
    }

    /**
     * The longest prefix of [s] that is an uncompressed P-256 point, or null. Only used when the whole
     * string does not read.
     *
     * It insists on exactly 65 bytes starting 0x04, and not on the other shapes [fromBytes] takes: a
     * shorter prefix can decode to 64 bytes, which [fromBytes] would read as X | Y and which would be
     * a different key - and a phone that published the wrong key would seal everything to a key it
     * does not hold.
     */
    private static PublicKey longestPrefix(String s) {
        /* OURS: down to 60 characters, not to 88.
           A 65-byte point is 88 characters in base64 WITH its padding and 87 WITHOUT, and a blob can
           hold either. The floor used to be 88, so an unpadded point with anything after it could not
           be recovered at all: 87 + two characters is 89, `bytes()` refuses the whole string, the scan
           tried 88 (which decodes to 66 bytes, not 65) and stopped. On a phone that is not a cosmetic
           failure - `IdentityKey.publicB64` then throws, `KeyPublish` never posts, and the worker
           keeps a key that is not this phone's, so nothing sealed in either direction opens
           (`pub:89c/not-base64` in the log, 25 Dec 22:29). The rule that keeps a wrong key out is
           unchanged: a prefix counts only when it decodes to exactly 65 bytes starting 0x04 and is a
           point on the curve. */
        for (int len = s.length() - 1; len >= 60; len--) {
            try {
                byte[] raw = bytes(s.substring(0, len));
                if (raw.length == 65 && raw[0] == 0x04) return fromBytes(raw);
            } catch (Throwable ignored) {
                /* one character shorter */
            }
        }
        return null;
    }

    /** The same reading, once the string is already bytes. */
    public static PublicKey fromBytes(byte[] raw) throws Exception {
        if (raw == null || raw.length == 0) throw new IllegalArgumentException("empty");

        if (raw.length == 65 && raw[0] == 0x04) {
            return point(coordinate(raw, 1), coordinate(raw, 33));
        }
        if (raw.length == 64) {
            /* X | Y with the 0x04 left off, which is what a raw export without the prefix gives */
            return point(coordinate(raw, 0), coordinate(raw, 32));
        }
        if (raw.length == 33 && (raw[0] == 0x02 || raw[0] == 0x03)) {
            return compressed(raw);
        }
        if (raw[0] == 0x30) {
            /* SubjectPublicKeyInfo: the JDK's own encoding of a public key */
            return KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(raw));
        }
        throw new IllegalArgumentException(
                "not a P-256 public key: " + raw.length + " bytes, first 0x" + hex(raw[0]));
    }

    /**
     * The value to publish: the one shape both phones have always read, whatever this phone's blob
     * happened to hold.
     *
     * A blob written by the old page can carry its public half in a different encoding, and
     * `POST /api/keys` takes standard base64 only (`[A-Za-z0-9+/=]{40,200}`) - so publishing such a
     * value is a 400 nobody sees, and the other phone then has no key at all. This reads whatever
     * the blob holds and writes the 65-byte point in standard base64, which is what this build
     * publishes and what every build reads.
     */
    public static String canonical(String wire) throws Exception {
        return Base64.getEncoder().encodeToString(raw(parse(wire)));
    }

    /** The uncompressed point, 0x04 | X | Y, from any key this class can read. */
    public static byte[] raw(PublicKey key) {
        ECPoint w = ((java.security.interfaces.ECPublicKey) key).getW();
        byte[] out = new byte[65];
        out[0] = 0x04;
        System.arraycopy(fixed(w.getAffineX()), 0, out, 1, 32);
        System.arraycopy(fixed(w.getAffineY()), 0, out, 33, 32);
        return out;
    }

    private static byte[] fixed(BigInteger v) {
        byte[] raw = v.toByteArray();
        byte[] out = new byte[32];
        int from = Math.max(0, raw.length - 32);
        int len = Math.min(32, raw.length);
        System.arraycopy(raw, from, out, 32 - len, len);
        return out;
    }

    /**
     * A short, non-secret description of what arrived, for the diagnostics row: the string's length,
     * the byte count it decodes to, and which shape it is. Never the key itself, and never throws.
     */
    public static String describe(String wire) {
        try {
            String s = clean(wire);
            if (s.length() == 0) return "pub:empty";
            if (s.charAt(0) == '{') return "pub:json";
            byte[] raw;
            try {
                raw = bytes(s);
            } catch (Throwable t) {
                /* the ends of the value, not the value: enough to tell a 64-byte X|Y from a point
                   with its padding from something else entirely, and it is public data either way */
                return "pub:" + s.length() + "c/not-base64/" + ends(s);
            }
            return "pub:" + s.length() + "c/" + raw.length + "B/" + shape(raw);
        } catch (Throwable t) {
            return "pub:unknown";
        }
    }

    /**
     * OURS: the point in a value that does not decode, found by asking the private half which point
     * is right.
     *
     * The phone held 89 characters of base64 - one more than any base64 length allows - with both
     * ends looking like the real thing, so nothing in the text says which character is the extra
     * one. The private key does: d*G has one X coordinate, and only one of the 89 possible deletions
     * gives a point with that X. So the candidates are tried against it and the one that matches is
     * the value. Nothing is guessed: a candidate that is not on the curve, or whose X is not this
     * phone's, is thrown away, and no match means the caller keeps the old behaviour.
     *
     * @param x32 the X coordinate of this phone's own public point (32 bytes, big-endian).
     * @return the canonical 65-byte point in standard base64, or "" when no deletion matches.
     */
    public static String repairByX(String wire, byte[] x32) {
        String s = clean(wire);
        if (s.length() < 8 || x32 == null || x32.length != 32) return "";
        for (int i = 0; i < s.length(); i++) {
            String candidate = s.substring(0, i) + s.substring(i + 1);
            try {
                byte[] raw = raw(parse(candidate));
                boolean same = true;
                for (int j = 0; j < 32; j++) {
                    if (raw[1 + j] != x32[j]) { same = false; break; }
                }
                if (same) return Base64.getEncoder().encodeToString(raw);
            } catch (Throwable ignored) {
                /* one character fewer, and not this phone's point */
            }
        }
        return "";
    }

    /** The first and last few characters of a value that did not read, for the diagnostics row. */
    private static String ends(String s) {
        if (s.length() <= 16) return "all=" + s;
        return "head=" + s.substring(0, 8) + "/tail=" + s.substring(s.length() - 8);
    }

    /* ---------- the pieces ---------- */

    private static String shape(byte[] raw) {
        if (raw.length == 65 && raw[0] == 0x04) return "uncompressed";
        if (raw.length == 64) return "xy";
        if (raw.length == 33 && (raw[0] == 0x02 || raw[0] == 0x03)) return "compressed";
        if (raw.length > 0 && raw[0] == 0x30) return "der";
        return "unknown:" + raw.length + "B:" + (raw.length > 0 ? "0x" + hex(raw[0]) : "-");
    }

    /** Y from X alone: y² = x³ - 3x + b, and P ≡ 3 (mod 4) makes the square root one exponentiation. */
    private static PublicKey compressed(byte[] raw) throws Exception {
        BigInteger x = coordinate(raw, 1);
        BigInteger rhs = x.multiply(x).multiply(x).add(A.multiply(x)).add(B).mod(P);
        BigInteger y = rhs.modPow(P.add(BigInteger.ONE).shiftRight(2), P);
        if (!y.multiply(y).mod(P).equals(rhs)) {
            throw new IllegalArgumentException("a compressed point that is not on the curve");
        }
        if (y.testBit(0) != (raw[0] == 0x03)) y = P.subtract(y);
        return point(x, y);
    }

    private static PublicKey point(BigInteger x, BigInteger y) throws Exception {
        /* OURS: the point has to be ON the curve, checked here and not left to the provider.

           This is what makes dropping characters off the end safe: a 65-byte point with its last
           character missing decodes as a 64-byte X|Y of a DIFFERENT point, and without this check a
           phone would happily publish a key it does not hold - the one failure in this area that
           cannot be undone by trying again. y^2 = x^3 - 3x + b (mod p). */
        if (x.signum() < 0 || y.signum() < 0 || x.compareTo(P) >= 0 || y.compareTo(P) >= 0) {
            throw new IllegalArgumentException("a coordinate outside the field");
        }
        BigInteger left = y.multiply(y).mod(P);
        BigInteger right = x.multiply(x).multiply(x).add(A.multiply(x)).add(B).mod(P);
        if (!left.equals(right)) {
            throw new IllegalArgumentException("not a point on P-256");
        }
        return KeyFactory.getInstance("EC")
                .generatePublic(new ECPublicKeySpec(new ECPoint(x, y), Recovery.p256()));
    }

    private static BigInteger coordinate(byte[] raw, int from) {
        byte[] part = new byte[32];
        System.arraycopy(raw, from, part, 0, 32);
        return new BigInteger(1, part);
    }

    /** Whitespace out, quotes off: a value that has been through a store comes back as text. */
    private static String clean(String wire) {
        if (wire == null) return "";
        StringBuilder b = new StringBuilder(wire.length());
        for (int i = 0; i < wire.length(); i++) {
            char c = wire.charAt(i);
            if (c == ' ' || c == '\n' || c == '\r' || c == '\t') continue;
            b.append(c);
        }
        String s = b.toString();
        if (s.length() >= 2 && s.charAt(0) == '"' && s.charAt(s.length() - 1) == '"') {
            s = s.substring(1, s.length() - 1);
        }
        return s;
    }

    /** Standard base64, then URL-safe: the two alphabets differ only in two characters. */
    private static byte[] bytes(String s) {
        String t = clean(s);
        try {
            return Base64.getDecoder().decode(padded(t));
        } catch (IllegalArgumentException ignored) {
            /* the URL-safe alphabet, or a length the standard decoder will not take */
        }
        try {
            return Base64.getUrlDecoder().decode(padded(t));
        } catch (IllegalArgumentException e) {
            /* Strict on purpose: a mime decoder would skip a character that is not in the alphabet
               ANYWHERE in the string, so a blob corrupted in the middle would decode to a different
               valid 65-byte point and this phone would publish a key it does not hold. Junk on the
               END is the case the report showed, and `longestPrefix` handles that one by requiring
               the prefix to be a point. */
            throw new IllegalArgumentException("not base64: " + t.length() + " characters");
        }
    }

    private static String padded(String s) {
        int rem = s.length() % 4;
        if (rem == 0) return s;
        StringBuilder b = new StringBuilder(s);
        while (b.length() % 4 != 0) b.append('=');
        return b.toString();
    }

    private static String hex(byte b) {
        return String.format("%02x", b & 0xff);
    }
}
