package com.devicehealth.app;

import java.security.MessageDigest;

/**
 * OURS. The safety number: sixty digits that both phones compute the same way, from both identity
 * keys.
 *
 * What it was before this: `NativePeerProfileActivity.deriveSafetyNumber` hashed the other account's
 * id and username - not a key - so it proved nothing at all, and because each phone hashed the
 * *other* account's id, the two phones did not even show the same number. The worker also keeps a
 * `safety_id` per account, generated at random (`src/api.js`, `/api/safety`); that is not a key
 * either, and nothing here reads it any more.
 *
 * What it is now: SHA-256 over the two identity public keys, in a fixed order so both phones hash the
 * same bytes, then 5200 rounds so a key cannot be searched for cheaply that hashes to the same digits
 * (Signal's reason for the same round count). The first 60 digits, in twelve groups of five.
 *
 * A key that changes changes the number: that is the whole point, and it is what makes this worth
 * showing. It also means the number is empty - not wrong - until the other phone has published a key.
 */
public final class SafetyNumber {

    private SafetyNumber() {}

    /** The number both phones show, or "" when either side has no identity key yet. */
    public static String of(String mineB64, String peerB64) {
        try {
            if (mineB64 == null || mineB64.length() == 0) return "";
            if (peerB64 == null || peerB64.length() == 0) return "";

            /* every shape the worker can hand back, in the one shape both phones agree on */
            byte[] mine = PeerPublic.raw(PeerPublic.parse(mineB64));
            byte[] peer = PeerPublic.raw(PeerPublic.parse(peerB64));

            byte[] first = compare(mine, peer) <= 0 ? mine : peer;
            byte[] second = first == mine ? peer : mine;

            byte[] material = new byte[first.length + second.length];
            System.arraycopy(first, 0, material, 0, first.length);
            System.arraycopy(second, 0, material, first.length, second.length);

            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] out = md.digest(joined("ph-safety|", material));
            for (int i = 0; i < 5200; i++) out = md.digest(out);

            StringBuilder digits = new StringBuilder(60);
            for (int block = 0; digits.length() < 60; block++) {
                byte[] b = block == 0 ? out : md.digest(joined(block + "|", out));
                for (int i = 0; i < b.length && digits.length() < 60; i++) {
                    int v = b[i] & 0xFF;
                    digits.append((char) ('0' + (v % 10)));
                    if (digits.length() < 60) digits.append((char) ('0' + ((v / 10) % 10)));
                }
            }

            StringBuilder pretty = new StringBuilder(71);
            for (int i = 0; i < 60; i += 5) {
                if (i > 0) pretty.append(' ');
                pretty.append(digits, i, i + 5);
            }
            return pretty.toString();
        } catch (Throwable t) {
            /* no key, or a value that is not a key: the screen says it has nothing to show */
            return "";
        }
    }

    private static int compare(byte[] a, byte[] b) {
        int n = Math.min(a.length, b.length);
        for (int i = 0; i < n; i++) {
            int x = a[i] & 0xFF;
            int y = b[i] & 0xFF;
            if (x != y) return x < y ? -1 : 1;
        }
        return Integer.compare(a.length, b.length);
    }

    private static byte[] joined(String prefix, byte[] body) {
        byte[] p = prefix.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        byte[] out = new byte[p.length + body.length];
        System.arraycopy(p, 0, out, 0, p.length);
        System.arraycopy(body, 0, out, p.length, body.length);
        return out;
    }
}
