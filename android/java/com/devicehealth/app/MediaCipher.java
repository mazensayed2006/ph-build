package com.devicehealth.app;

import com.devicehealth.app.attach.AttachmentCipher;
import com.devicehealth.app.attach.AttachmentSeal;

import org.json.JSONObject;

import java.security.PrivateKey;
import java.security.PublicKey;

import com.devicehealth.app.attach.MediaDiag;
import java.security.SecureRandom;
import java.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * OURS. The media cipher the page has always used, written here so the native send path seals the
 * same bytes the page seals.
 *
 * Read from the page's own code (`src/app.js` on commit 1ac97121, `convKey` and `encBytes`), not
 * guessed:
 *
 * - key: ECDH P-256 between this phone's identity private key (`id.priv`, the JWK the page keeps in
 *   the sealed blob) and the other phone's public key (`GET /api/keys` -> `r.pub`, raw base64,
 *   0x04 || X || Y); then HKDF-SHA-256 with an empty salt and info `ph-conv-media-v1`, 32 bytes.
 *   Both phones derive the same key, which is why nothing per-file travels with it.
 * - file: 0x45 ('E'), then 0x32 for the conversation key (0x31 is the passphrase key, which this
 *   app does not hold), then a random 12-byte IV, then AES-GCM ciphertext with its 16-byte tag
 *   inside it. There is no plainSize in the header: the plain length is the ciphertext's length
 *   minus the tag.
 *
 * The primitives are the ones the recovery code already proved against WebCrypto (same P-256
 * point format, same HKDF, same GCM), so this class adds no second implementation of them: it only
 * adds the one info string and the media envelope.
 *
 * A file with no envelope header is passed through untouched, which is the page's own rule for
 * bytes that were stored before the envelope existed.
 */
public final class MediaCipher implements AttachmentCipher {

    /** `convKey` in the page: HKDF-SHA-256, empty salt, this info. */
    static final String INFO = "ph-conv-media-v1";

    private static final int TAG_BYTES = 16;

    private final byte[] key;
    private final SecureRandom random;
    /* THE KEYS THIS INSTALL DERIVED BEFORE. A re-pair mints a new identity, ECDH derives a different
       conversation key, and every file sealed before the re-pair stops opening - the blob downloads,
       the AEAD refuses it, and the bubble stays empty for good. The old keys are kept in this app's
       own store (never on the wire) and tried in turn when a file does not open with the current
       one, so a re-pair cannot orphan the thread. */
    private final java.util.List<byte[]> previous = new java.util.ArrayList<byte[]>();
    private final java.util.List<Long> previousAt = new java.util.ArrayList<Long>();

    /* OURS: WHICH PEER KEY EACH OF THOSE WAS DERIVED FROM.

       A bound envelope carries the fingerprint of the two identity keys it was sealed under (see
       `seal(plain, kind, selfFp, clientId)`). The fingerprint of the PEER's key is therefore part of
       what has to be rebuilt at open, and it is not recoverable from the conversation key: after a
       re-pair the current key was derived from the new peer key while a ring key was derived from the
       old one, and a bound envelope from before the re-pair only opens under the old pair. So the
       peer fingerprint is kept beside the key, in the ring file and on the instance. */
    private String peerFp;
    /* this phone's own identity fingerprint, captured when the cipher was derived: every binding
       carries both halves, and a caller sealing a body has no Context to read it from */
    private String selfFp;
    private final java.util.List<String> previousFp = new java.util.ArrayList<String>();

    public MediaCipher(byte[] key) {
        this(key, new SecureRandom());
    }

    /** OURS: the same cipher with a random source the caller owns, so a test can pin the bytes. */
    public MediaCipher(byte[] key, SecureRandom random) {
        this.key = key;
        this.random = random;
    }

    /**
     * The cipher for the one conversation this install has, or null when this phone has no identity
     * blob yet (nothing is linked) or the worker did not hand back the other phone's key. Null is
     * the pipeline's "no key": a send fails instead of uploading a file in the clear.
     *
     * @param peerPublicRawB64 `GET /api/keys` -> `r.pub`: raw base64 of the other phone's P-256 point.
     */
    public static MediaCipher forPeer(android.content.Context c, String peerPublicRawB64) {
        return forPeer(c, peerPublicRawB64, false);
    }

    /**
     * The conversation key DERIVED NOW, ignoring the one kept on disk.
     *
     * The kept key is derived once and never revisited, which is right for a conversation that keeps
     * its two identities - but either phone re-minting its identity moves the true key and leaves
     * this one stale, and then every file downloads and opens nothing: the gate's B phone wrote
     * `media.download.done`, `media.key.ready`, four `media.open.failed` and `media.row.failed` in
     * one second, and no row appeared in the thread. This is the second chance: derive from the
     * identities as they are now, and if that opens the file, keep it (the old one stays in the ring
     * so the files already here still open).
     */
    public static MediaCipher forPeerFresh(android.content.Context c, String peerPublicRawB64) {
        return forPeer(c, peerPublicRawB64, true);
    }

    private static MediaCipher forPeer(android.content.Context c, String peerPublicRawB64, boolean fresh) {
        /* THE KEY THAT IS ALREADY HERE IS THE FLOOR. If the peer's key cannot be read right now -
           no network, a session mid-roll, a worker that refuses - a fresh derivation cannot happen,
           and returning "no cipher" would refuse a picture the phone was able to send a minute ago.
           That is the regression this guards: dropping the stored key before a replacement exists
           turns "a stale key" into "no key at all". The stored key is only abandoned when a
           derivation actually succeeds. */
        byte[] kept = fresh ? null : storedKeyIn(c.getFilesDir(), null, true);
        String selfFpNow = null;
        try {
            selfFpNow = fingerprint(identityPublicB64(c));
        } catch (Throwable t) {
            selfFpNow = null;
        }
        try {
            String priv = RecoveryStore.identityPrivateJwk(c);
            if (priv == null || priv.length() == 0) {
                Trace.mark("media.key.none");
                MediaDiag.step("key", "failed", "no-identity");
                com.devicehealth.app.chat.KeyDiag.missing(c, com.devicehealth.app.RecoveryStore.hasIdentity(c) ? "identity-unavailable" : "no-identity");
                return null;
            }
            if (peerPublicRawB64 == null || peerPublicRawB64.length() == 0) {
                Trace.mark("media.key.no-peer");
                MediaDiag.step("key", "failed", "no-peer");
                com.devicehealth.app.chat.KeyDiag.missing(c, "no-peer-key");
                return null;
            }
            /* THE CONVERSATION KEY IS DERIVED ONCE AND THEN KEPT.
               Deriving it on every call means it changes whenever either identity is re-minted - and
               the trace shows that happening far more often than a re-pair, so a file is only openable
               in the minutes between arrival and the next rotation. A conversation has one key; this
               derives it the first time and uses the stored one from then on. */
            byte[] k = fresh ? null : storedKey(c, peerPublicRawB64);
            String how;
            if (k != null) {
                how = "stored";
            } else {
                byte[] shared = shared(priv, peerPublicRawB64);
                try {
                    k = Recovery.hkdfSha256(shared, new byte[32], INFO.getBytes("UTF-8"), 32);
                } catch (Throwable t) {
                    throw new Derive("hkdf", t);
                }
                /* THE KEY BEING REPLACED GOES INTO THE RING FIRST.
                   `remember` below keeps the NEW key; nothing kept the old one on this path, so a
                   rotation could leave the ring holding only what came after it - and every file
                   sealed before the rotation then opens with no key at all, however intact the file
                   is. His window: 1021 opened at 09:15 and failed at 10:11 with the same bytes, and
                   the row said "tried 1 keys: the current one and 0 kept from before". The old
                   record is read here, before it is overwritten, and remembered. */
                if (kept != null) {
                    remember(c, kept);
                    MediaDiag.step("key", "info", "ring: kept the key being replaced, " + keyFingerprint(kept)
                        + " (" + ring(c).size() + " key(s) in the ring)");
                }
                storeKey(c, k, peerPublicRawB64);
                how = "derived-once";
                /* THE KEY MOVED, SO THE BACKLOG IS WORTH A PASS NOW.
                   A row that will not open waits longer after every attempt, so by the time the
                   conversation key changes its next try can be hours away - his phone sat at
                   "sealed.retry.pass 0 tried, 32 waiting, 0 opened" while the key that could heal
                   them had just arrived. A forced pass resets the attempt count and tries them with
                   the new key and everything in the ring. */
                try {
                    com.devicehealth.app.chat.SealedBodyRetry.INSTANCE.request(c, true);
                } catch (Throwable t) {
                    Trace.mark("media.key.retry-request-failed");
                }
            }
            Trace.mark("media.key.ready");
            /* THE FINGERPRINT IS THE ONE THING THAT SETTLES "wrong key" FROM THE OUTSIDE: two phones
               that disagree print two different values, and the row also says whether the key came
               from the file or was derived now, which is what names the stale side. A fingerprint of
               a public key is public data; the key itself is never printed. */
            /* BOTH HALVES, IN ONE ROW. `peer=` alone cannot tell a phone that holds the wrong public
               from a phone whose own private half is not the one it published: the worker probe showed
               each account is handed exactly the peer's published key, and the two phones still derived
               different conversation keys. `self=` is this phone's own identity public, the half the
               other side should have been handed - so A's self must equal what B was handed for A, and
               B's self must equal what A was handed for B. When they do not, the publish is the fault
               and the row says so. */
            String selfFp;
            try {
                selfFp = fingerprint(identityPublicB64(c));
            } catch (Throwable t) {
                selfFp = "unreadable";
            }
            /* AND THE KEY ITSELF, AS A FINGERPRINT. peer= and self= prove which publics each phone
               holds; they do NOT prove the two phones derived the same key - a private half that is
               not the counterpart of its published public produces complementary fingerprints and
               two different keys. This is the only value that can be compared across the two phones
               to say whether the seal and the open used one key or two. A fingerprint of a derived
               key, never the key. */
            String keyFp = keyFingerprint(k);
            MediaDiag.step("key", "ok", "conversation (" + how + ") peer=" + fingerprint(peerPublicRawB64)
                + " self=" + selfFp + " key=" + keyFp
                + " peer24=" + (peerPublicRawB64.length() > 24 ? peerPublicRawB64.substring(0, 24) : peerPublicRawB64));
            Trace.mark("media.key.fp " + fingerprint(peerPublicRawB64) + " " + how + " self=" + selfFp + " key=" + keyFp);
            remember(c, k);
            MediaCipher cipher = new MediaCipher(k);
            cipher.peerFp = fingerprint(peerPublicRawB64);
            cipher.selfFp = selfFpNow;
            /* every key this install has ever derived, newest first, current one excluded: a file
               sealed before a re-pair still opens, and two re-pairs no longer lose the first key */
            for (RingKey r : ring(c)) {
                if (java.util.Arrays.equals(r.key, k)) continue;
                cipher.previous.add(r.key);
                cipher.previousAt.add(r.at);
                cipher.previousFp.add(r.peerFp);
            }
            MediaDiag.step("key", "info", "ring: " + (cipher.previous.size() + 1) + " key(s) can open this thread's files");
            return cipher;
        } catch (Throwable t) {
            /* OURS: the reason is in the report, the key is not.

               `key failed IllegalArgumentException` was all this said, and it named nothing: a phone
               that could not seal a single file reported the same row for a peer key in the wrong
               alphabet as for its own blob losing its `d`. So the row now carries which step threw
               (`priv`, `peer`, `agree`, `hkdf`), the exception, and the SHAPE of what the worker
               answered - length, decoded size, uncompressed/der/compressed - which is public data,
               not key material. */
            if (kept != null) {
                Trace.mark("media.key.stale-kept");
                MediaDiag.step("key", "ok", "conversation (kept: the peer key could not be read - "
                        + reasonOf(t, peerPublicRawB64) + ")");
                MediaCipher cipher = new MediaCipher(kept);
                cipher.peerFp = fingerprint(peerPublicRawB64);
                cipher.selfFp = selfFpNow;
                for (RingKey r : ring(c)) {
                    if (java.util.Arrays.equals(r.key, kept)) continue;
                    cipher.previous.add(r.key);
                    cipher.previousAt.add(r.at);
                    cipher.previousFp.add(r.peerFp);
                }
                return cipher;
            }
            Trace.mark("media.key.failed");
            MediaDiag.step("key", "failed", reasonOf(t, peerPublicRawB64));
            return null;
        }
    }

    /**
     * THE KEY RING: every conversation key this install has ever derived, newest first, kept in a
     * file of its own.
     *
     * The conversation key is ECDH(this phone's identity key, the other phone's), so it changes
     * whenever either side re-pairs. A blob can only be opened by the key it was sealed with, and a
     * ring that holds one "previous" slot loses the older ones the moment two re-pairs happen - which
     * is exactly what happened on his phone: msg:923 opened at 10:44 and could not be opened later
     * because the key that opened it had fallen out.
     *
     * So: keep them all, bounded by AGE (90 days) and not by count, and try them newest first. A file
     * rather than preferences, because the receive path runs on a worker thread and a second process
     * can read this; a line per key, `<epoch millis> <base64>`, appended under a lock.
     */
    private static final String RING_FILE = "ph_conv_keys.txt";
    private static final long RING_MAX_AGE_MS = 90L * 24L * 3600L * 1000L;
    private static final Object RING_LOCK = new Object();

    /* THE ONE KEY THIS CONVERSATION USES. Derived once, from the two identities as they were when the
       conversation started, and then kept - so a reconnect, a re-mint or a re-pair does not move it. */
    private static final String KEY_FILE = "ph_conv_key.txt";

    static byte[] storedKey(android.content.Context c, String peerPublicRawB64) {
        return storedKeyIn(c.getFilesDir(), peerPublicRawB64);
    }

    /** The stored key, whatever peer key it was derived from: tests and the ring only. */
    public static byte[] storedKeyIn(java.io.File dir) {
        return storedKeyIn(dir, null, true);
    }

    /** The stored key if it was derived from [peerPublicRawB64] as it is now, otherwise null. */
    public static byte[] storedKeyIn(java.io.File dir, String peerPublicRawB64) {
        return storedKeyIn(dir, peerPublicRawB64, false);
    }

    private static byte[] storedKeyIn(java.io.File dir, String peerPublicRawB64, boolean anyPeer) {
        try {
            java.io.File f = new java.io.File(dir, KEY_FILE);
            if (!f.exists()) return null;
            java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader(f));
            String line = r.readLine();
            r.close();
            if (line == null) return null;
            String[] parts = line.trim().split(" ");
            if (parts.length < 2) return null;
            if (!anyPeer) {
                /* no fingerprint (the old format) or a different peer key: this key is not the one
                   this conversation uses now */
                if (parts.length < 3 || !parts[2].equals(fingerprint(peerPublicRawB64))) {
                    Trace.mark("media.key.stale");
                    MediaDiag.step("key", "info", "the stored key was derived from another peer key; deriving again");
                    return null;
                }
            }
            return android.util.Base64.decode(parts[1], android.util.Base64.NO_WRAP);
        } catch (Throwable t) {
            MediaDiag.step("key", "failed", "stored: " + t.getClass().getSimpleName()
                    + (t.getMessage() == null ? "" : ": " + t.getMessage()));
            return null;
        }
    }

    static void storeKey(android.content.Context c, byte[] k, String peerPublicRawB64) {
        storeKeyIn(c.getFilesDir(), k, peerPublicRawB64);
    }

    public static void storeKeyIn(java.io.File dir, byte[] k) {
        storeKeyIn(dir, k, null);
    }

    /* THE KEY IS KEPT ONLY FOR THE PAIR IT WAS DERIVED FROM.

       `ph_conv_key.txt` used to hold the key and nothing else, and the stored key always won over a
       fresh derivation. So when either phone re-minted its identity or re-paired, the phone kept
       sealing with a key derived from the OTHER phone's old public key while that phone derived from
       the new one: both sides held a "stored" key, the two differed, every envelope failed the GCM
       check, and nothing ever healed it because the stored key was never re-examined. That is the
       gate's B phone: 33 rows, all of them "wrong key", pass after pass, and `forPeerFresh` could not
       recover them because the SENDER was still sealing with its own stale key.

       The fingerprint of the peer key the key was derived from is written beside it. A record whose
       peer key is not the one this phone sees now is stale: it is dropped from the "current" slot (the
       ring keeps it, so files already here still open) and the key is derived again from the two
       identities as they are. A record from the old format has no fingerprint at all and is treated
       the same way, which is what heals a phone that updates into this build. */
    public static void storeKeyIn(java.io.File dir, byte[] k, String peerPublicRawB64) {
        synchronized (RING_LOCK) {
            try {
                java.io.File f = new java.io.File(dir, KEY_FILE);
                java.io.PrintWriter w = new java.io.PrintWriter(new java.io.BufferedWriter(new java.io.FileWriter(f, false)));
                w.println(System.currentTimeMillis() + " " + android.util.Base64.encodeToString(k, android.util.Base64.NO_WRAP)
                        + " " + fingerprint(peerPublicRawB64));
                w.flush();
                w.close();
                MediaDiag.step("key", "info", "the conversation key is now stored for this thread");
            } catch (Throwable t) {
                MediaDiag.step("key", "failed", "store: " + t.getClass().getSimpleName()
                        + (t.getMessage() == null ? "" : ": " + t.getMessage()));
            }
        }
    }

    /** One key, when this install derived it, and which peer key it was derived from (null: unknown). */
    public static final class RingKey {
        public final byte[] key;
        public final long at;
        public final String peerFp;

        RingKey(byte[] key, long at) {
            this(key, at, null);
        }

        RingKey(byte[] key, long at, String peerFp) {
            this.key = key;
            this.at = at;
            this.peerFp = peerFp;
        }
    }

    /** Every key still in the ring, newest first. */
    static java.util.List<RingKey> ring(android.content.Context c) {
        return ringIn(c.getFilesDir());
    }

    /** The ring, from a directory: the Android context is only a way to find it. */
    public static java.util.List<RingKey> ringIn(java.io.File dir) {
        java.util.List<RingKey> out = new java.util.ArrayList<RingKey>();
        ringInto(dir, out);
        return out;
    }

    /**
     * Reads the ring into [out] and says whether the read itself worked.
     *
     * The answer matters: [rememberIn] rewrites the file pruned, and a rewrite that starts from a
     * failed read writes the new key over every old one. A ring of two keys became a ring of one
     * that way, and a file sealed before the lost key could never open again.
     */
    private static boolean ringInto(java.io.File dir, java.util.List<RingKey> out) {
        synchronized (RING_LOCK) {
            try {
                java.io.File f = new java.io.File(dir, RING_FILE);
                if (!f.exists()) return true;
                java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader(f));
                String line;
                long now = System.currentTimeMillis();
                while ((line = r.readLine()) != null) {
                    String[] parts = line.trim().split(" ");
                    /* two fields is the older record (no peer fingerprint), three is the one that
                       carries it: a bound envelope needs it, an unbound one does not */
                    if (parts.length < 2 || parts.length > 3) continue;
                    long at;
                    try { at = Long.parseLong(parts[0]); } catch (Throwable ignored) { continue; }
                    if (now - at > RING_MAX_AGE_MS) continue;
                    String fp = (parts.length == 3 && !"-".equals(parts[2])) ? parts[2] : null;
                    try { out.add(new RingKey(android.util.Base64.decode(parts[1], android.util.Base64.NO_WRAP), at, fp)); }
                    catch (Throwable ignored) {}
                }
                r.close();
                return true;
            } catch (Throwable t) {
                MediaDiag.step("key", "failed", "ring: " + t.getClass().getSimpleName()
                        + (t.getMessage() == null ? "" : ": " + t.getMessage()));
                return false;
            }
        }
    }

    /** Adds the key this install just derived, unless it is already there. */
    /**
     * KEEP THE CONVERSATION KEY THIS PHONE USES NOW, AND PROVE IT IS KEPT.
     *
     * The one thing a hand-over must do before it replaces an identity: every message and file on
     * this phone is sealed under the key the CURRENT pair derives, and the moment the identity
     * changes the pair changes with it, so that key can never be derived again. The ring is where it
     * has to be first - and "written" is not the same as "there", so this reads the ring back and
     * answers with the fingerprint it found, or with null when it did not find it. The hand-over
     * treats null as "do not switch" and says so on the screen: a switch that loses the history is
     * the fault of 02:23 with a different cause.
     *
     * Returns the key's fingerprint (the same twelve characters every row prints), never the key.
     */
    public static String keepForHandover(android.content.Context c, String peerPublicRawB64) {
        if (c == null || peerPublicRawB64 == null || peerPublicRawB64.length() == 0) {
            Trace.mark("handover.ring.no-peer");
            return null;
        }
        try {
            MediaCipher now = forPeer(c, peerPublicRawB64);
            if (now == null) {
                Trace.mark("handover.ring.no-cipher");
                return null;
            }
            String fp = now.keyId();
            remember(c, now.key);
            /* READ IT BACK. A write that threw, a directory that is full, a file this process may
               not write - all of them answer "kept" to a caller that does not look. */
            java.util.List<RingKey> have = ringIn(c.getFilesDir());
            for (RingKey k : have) {
                if (fp.equals(keyFingerprint(k.key))) {
                    Trace.mark("handover.ring.written " + fp);
                    MediaDiag.step("handover.ring", "ok", "key=" + fp);
                    return fp;
                }
            }
            Trace.mark("handover.ring.failed " + fp);
            MediaDiag.step("handover.ring", "failed", "key=" + fp);
            return null;
        } catch (Throwable t) {
            Trace.mark("handover.ring.error " + t.getClass().getSimpleName());
            MediaDiag.step("handover.ring", "failed", t.getClass().getSimpleName());
            return null;
        }
    }

    static void remember(android.content.Context c, byte[] k) {
        rememberIn(c.getFilesDir(), k);
    }

    /**
     * OURS. The ring, written into a directory.
     *
     * The device is only a way to find the directory, and the harness has none: `ConversationKeyTest`
     * derives real keys and checks that a file sealed before a rotation still opens, which is a
     * property worth testing without an emulator in the loop. `remember` is this method with
     * `getFilesDir()`, so what the test exercises is the code the phone runs, not a copy of it.
     */
    public static void rememberIn(java.io.File dir, byte[] k) {
        synchronized (RING_LOCK) {
            try {
                java.util.List<RingKey> have = new java.util.ArrayList<RingKey>();
                boolean readOk = ringInto(dir, have);
                if (readOk) {
                    for (RingKey r : have) if (java.util.Arrays.equals(r.key, k)) return;
                }
                java.io.File f = new java.io.File(dir, RING_FILE);
                /* rewrite pruned rather than grow for ever: only the keys still inside the age window.
                   A read that FAILED is not a ring that is empty: then the line is appended and
                   nothing is overwritten. */
                java.io.PrintWriter w = new java.io.PrintWriter(
                    new java.io.BufferedWriter(new java.io.FileWriter(f, !readOk)));
                w.println(System.currentTimeMillis() + " " + android.util.Base64.encodeToString(k, android.util.Base64.NO_WRAP) + " -");
                if (readOk) {
                    for (RingKey r : have) {
                        w.println(r.at + " " + android.util.Base64.encodeToString(r.key, android.util.Base64.NO_WRAP)
                            + " " + (r.peerFp == null ? "-" : r.peerFp));
                    }
                }
                w.flush();
                w.close();
                MediaDiag.step("key", "info", "ring holds " + (have.size() + 1) + " key(s)");
            } catch (Throwable t) {
                MediaDiag.step("key", "failed", "remember: " + t.getClass().getSimpleName()
                        + (t.getMessage() == null ? "" : ": " + t.getMessage()));
            }
        }
    }

    /**
     * A short, one-way fingerprint of a public key: enough to tell one peer key from another in a
     * report, and useless as a key. `none` for an absent value.
     */
    static String fingerprint(String raw) {
        if (raw == null || raw.isEmpty()) return "none";
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest(raw.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 6; i++) sb.append(String.format("%02x", d[i]));
            return sb.toString();
        } catch (Throwable t) {
            return "unknown";
        }
    }

    /** `step:exception:shape` for the diagnostics row, and never a byte of either key. */
    private static String reasonOf(Throwable t, String peerPublicRawB64) {
        try {
            String where = t instanceof Derive ? ((Derive) t).step : "unknown";
            String what = t instanceof Derive && t.getCause() != null
                    ? t.getCause().getClass().getSimpleName() : t.getClass().getSimpleName();
            return where + ":" + what + ":" + PeerPublic.describe(peerPublicRawB64);
        } catch (Throwable ignored) {
            return "unknown";
        }
    }

    /** Which step of the derivation failed, so the row says it instead of "IllegalArgumentException". */
    static final class Derive extends Exception {
        final String step;

        Derive(String step, Throwable cause) {
            super(step + ":" + (cause == null ? "unknown" : cause.getClass().getSimpleName()), cause);
            this.step = step;
        }
    }

    /** ECDH between this phone's identity key and the other phone's, as the page derives it. */
    static byte[] shared(String privateJwk, String peerPublicRawB64) throws Exception {
        PrivateKey mine;
        try {
            mine = Recovery.privateFromJwk(privateJwk);
        } catch (Throwable t) {
            throw new Derive("priv", t);
        }
        /* OURS: every shape the route can answer with, not just the 65-byte one this build writes -
           see PeerPublic. The old parse here threw on a base64url value, on a 64-byte point, on a
           DER key and on a value with a newline in it, and all four looked the same in the row. */
        PublicKey theirs;
        try {
            theirs = PeerPublic.parse(peerPublicRawB64);
        } catch (Throwable t) {
            throw new Derive("peer", t);
        }
        try {
            return agree(mine, theirs);
        } catch (Throwable t) {
            throw new Derive("agree", t);
        }
    }

    /**
     * The one primitive that is not reachable from here: `Recovery.agree` is private, and it is three
     * lines of `KeyAgreement` that the recovery code already proves against WebCrypto. Kept here
     * rather than widening another file's surface.
     */
    private static byte[] agree(PrivateKey mine, PublicKey theirs) throws Exception {
        javax.crypto.KeyAgreement ka = javax.crypto.KeyAgreement.getInstance("ECDH");
        ka.init(mine);
        ka.doPhase(theirs, true);
        return ka.generateSecret();
    }

    /**
     * The first six characters of this phone's own identity public fingerprint - a stable name for
     * this install that carries no key material. Diag rows put it on every line so two phones
     * reporting from opposite ends cannot be read as one phone contradicting itself.
     */
    /** This cipher's key, as the fingerprint every row prints. Never the key itself. */
    public String keyId() {
        return keyFingerprint(key);
    }

    /** The fingerprint of a raw peer public, for a caller that holds the public and not a cipher. */
    public static String peerFingerprint(String rawPublicB64) {
        return fingerprint(rawPublicB64);
    }

    /** The first twelve hex characters of a derived key's SHA-256. Never the key itself. */
    public static String keyFingerprint(byte[] k) {
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest(k);
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 6; i++) sb.append(String.format("%02x", d[i]));
            return sb.toString();
        } catch (Throwable t) {
            return "unreadable";
        }
    }

    public static String selfDevId(android.content.Context c) {
        try {
            String fp = fingerprint(identityPublicB64(c));
            return fp.length() >= 6 ? fp.substring(0, 6) : fp;
        } catch (Throwable t) {
            return "unknown";
        }
    }

    /**
     * This phone's identity public key, base64 raw - the half the other phone seals to. It is the
     * same value the recovery code and the safety number are built from, and the one `/api/keys`
     * publishes (`KeyPublish`).
     */
    public static String identityPublicB64(android.content.Context c) {
        /* Made here when this phone has none. The blob's `id` object was written by the page, and the
           page is gone: a phone that has only run the native app had no identity at all, so nothing
           was published to /api/keys and the other side sealed to nothing. */
        return IdentityKey.publicB64(c);
    }

    /** The 32-byte conversation key, for a caller that wants to keep it rather than hold a cipher. */
    public static byte[] conversationKey(String privateJwk, String peerPublicRawB64) throws Exception {
        return Recovery.hkdfSha256(shared(privateJwk, peerPublicRawB64), new byte[32], INFO.getBytes("UTF-8"), 32);
    }

    /** A file: the kind the envelope binds, so a body cannot be presented as one. */
    @Override
    public AttachmentSeal seal(byte[] plain) {
        return seal(plain, AttachmentSeal.KIND_FILE, null, null);
    }

    /**
     * OURS: one data key per element.
     *
     * The conversation key used to seal every body and every file itself, so one leak opened the whole
     * history. Now a random 32-byte data key seals this element, and the conversation key seals only
     * that data key - once, for this element, bound to its kind and to the payload's nonce.
     *
     * The bytes, all big-endian:
     *
     *   0x45 0x33 | kind u8 | payloadNonce 12 | wrapNonce 12 | wrappedKey 48 | ciphertext||tag
     *
     * The wrapped key is AES-256-GCM over the 32-byte data key, its AAD being
     * `0x45 0x33 | kind | payloadNonce`. The payload's AAD is
     * `0x45 0x33 | kind | wrapNonce | wrappedKey`. So the wrap cannot be moved to another element, and
     * neither half can be re-labelled: change the kind and both AADs stop matching.
     *
     * The tag byte and an optional binding string follow the same layout (see the bound overload).
     */
    public AttachmentSeal seal(byte[] plain, int kind) {
        return seal(plain, kind, null, null);
    }

    /**
     * OURS. THE SAME ENVELOPE, BOUND TO THE ELEMENT IT BELONGS TO.
     *
     * The AADs covered the kind and the nonces and nothing else, so the worker - which stores every
     * envelope - could serve message A's body under message B's row, replay an old body as a new one,
     * or hand the same sealed file to two media keys, and every one of those opened cleanly and was
     * drawn as genuine. Nothing in the bytes said which element they were for.
     *
     * Two bindings, and the tag byte says which one an envelope carries (the tag is itself inside
     * both AADs, so an envelope cannot be re-labelled from one to the other):
     *
     *   0x34  `ph-aad1|<fpA>|<fpB>`                - which two identity keys, and which kind
     *   0x35  `ph-aad2|<fpA>|<fpB>|<clientId>`     - and which message row
     *
     * [fpA]/[fpB] are the twelve-character fingerprints of the two identity public keys, sorted so
     * both phones compute the same string whichever direction they seal in. They are public data (the
     * same twelve characters every diag row already prints), and they are what makes an envelope
     * useless in another conversation or after either phone re-mints its identity.
     *
     * [clientId] is the row's own id, the one the worker dedupes on. It is the only value that says
     * WHICH message this is, and the worker cannot change it without the AADs failing - that is the
     * substitution and the replay, both closed. It is not unique across accounts (the worker keys it
     * on `(from_user, client_id)`), which is why the two fingerprints ride in the same string: the
     * sender is part of the binding, never the id alone.
     *
     * A caller with no row id - a media row the worker creates at attach time carries none - gets
     * 0x34: still bound to the pair and the kind, and it opens on a row whose id is null. A caller
     * with neither fingerprint gets today's 0x33 envelope, which is what every stored element is.
     */
    public AttachmentSeal seal(byte[] plain, int kind, String selfFp, String clientId) {
        int tag = AttachmentSeal.TAG_CONVERSATION_WRAPPED;
        byte[] bind = bindRow(selfFp, peerFp, clientId);
        if (bind != null) {
            tag = AttachmentSeal.TAG_CONVERSATION_ROW;
        } else {
            bind = bindFp(selfFp, peerFp);
            if (bind != null) tag = AttachmentSeal.TAG_CONVERSATION_FP;
        }
        return sealBound(plain, kind, tag, bind);
    }

    /** OURS: the seal a caller with a row id uses. See `seal(plain, kind, selfFp, clientId)`. */
    @Override
    public AttachmentSeal seal(byte[] plain, int kind, String clientId) {
        return seal(plain, kind, selfFp, clientId);
    }

    /** OURS: the open a caller with a row id uses. See `open(seal, selfFp, clientId)`. */
    @Override
    public byte[] open(AttachmentSeal seal, String clientId) {
        return open(seal, selfFp, clientId);
    }

    /** The envelope for a kind under the binding the caller chose: [bind] null is the old 0x33 one. */
    AttachmentSeal sealBound(byte[] plain, int kind, int tag, byte[] bind) {
        if (plain == null || plain.length == 0) return null;
        /* WHICH CIPHER SEALED THIS FILE, AT THE MOMENT IT WAS SEALED. The key row says which key the
           phone holds; it does not say which key was in the hand that sealed the bytes. Those are the
           same value unless a seal runs before the pipeline has installed the derived cipher, and a
           file sealed with the earlier one is exactly a file the other phone cannot open with a key
           both phones agree on. The kind rides along because the kind is in both AADs, so a seal and
           an open that disagree about it fail as "tampered" with the key perfectly correct. */
        try {
            Trace.mark("media.seal.key " + keyFingerprint(key) + " kind=" + kind + " tag=" + tag
                + (bind == null ? "" : " bind=" + bind.length));
            MediaDiag.step("seal", "ok", "key=" + keyFingerprint(key) + " kind=" + kind);
        } catch (Throwable t) {
            /* the ring is a convenience, not the record */
        }
        try {
            byte[] dek = new byte[32];
            random.nextBytes(dek);

            byte[] payloadNonce = new byte[AttachmentSeal.IV];
            random.nextBytes(payloadNonce);
            byte[] wrapNonce = new byte[AttachmentSeal.IV];
            random.nextBytes(wrapNonce);

            byte[] wrapAad = wrapAad(tag, kind, bind, payloadNonce);
            Cipher wrap = Cipher.getInstance("AES/GCM/NoPadding");
            wrap.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, wrapNonce));
            wrap.updateAAD(wrapAad);
            byte[] wrapped = wrap.doFinal(dek);
            if (wrapped.length != 48) throw new IllegalStateException("unexpected wrapped key length " + wrapped.length);

            byte[] payloadAad = payloadAad(tag, kind, bind, wrapNonce, wrapped);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(dek, "AES"), new GCMParameterSpec(128, payloadNonce));
            c.updateAAD(payloadAad);
            byte[] ct = c.doFinal(plain);

            byte[] out = new byte[AttachmentSeal.WRAPPED_HEADER + ct.length];
            out[0] = (byte) AttachmentSeal.HEADER;
            out[1] = (byte) tag;
            out[2] = (byte) kind;
            System.arraycopy(payloadNonce, 0, out, 3, AttachmentSeal.IV);
            System.arraycopy(wrapNonce, 0, out, 3 + AttachmentSeal.IV, AttachmentSeal.IV);
            System.arraycopy(wrapped, 0, out, 3 + 2 * AttachmentSeal.IV, wrapped.length);
            System.arraycopy(ct, 0, out, AttachmentSeal.WRAPPED_HEADER, ct.length);

            Trace.mark("media.seal");
            MediaDiag.step("seal", "ok", AttachmentSeal.ALG_CONVERSATION_WRAPPED, out.length);
            return new AttachmentSeal(out, AttachmentSeal.ALG_CONVERSATION_WRAPPED, payloadNonce, plain.length);
        } catch (Throwable t) {
            Trace.mark("media.seal.failed");
            MediaDiag.step("seal", "failed", t.getClass().getSimpleName());
            return null;
        }
    }

    /** `0x45 0x33 | kind | payloadNonce` - what the wrapped data key is bound to. */
    static byte[] wrapAad(int kind, byte[] payloadNonce) {
        return wrapAad(AttachmentSeal.TAG_CONVERSATION_WRAPPED, kind, null, payloadNonce);
    }

    /**
     * OURS: `0x45 | tag | kind | [bindLen | bind] | payloadNonce`.
     *
     * The tag is in the AAD, so the envelope cannot be re-labelled from an unbound one to a bound one
     * (or the other way round) - the two have different AADs and the GCM check fails. The binding
     * string, when there is one, is length-prefixed so a shorter id cannot be padded into a longer
     * one: `row:1` and `row:12` produce different bytes.
     */
    static byte[] wrapAad(int tag, int kind, byte[] bind, byte[] payloadNonce) {
        return aad(tag, kind, bind, payloadNonce);
    }

    /** `0x45 | tag | kind | [bindLen | bind] | wrapNonce | wrappedKey` - what the payload is bound to. */
    static byte[] payloadAad(int tag, int kind, byte[] bind, byte[] wrapNonce, byte[] wrapped) {
        return aad(tag, kind, bind, wrapNonce, wrapped);
    }

    /** The AAD every half of the envelope shares: header, tag, kind, the binding, then the nonces. */
    private static byte[] aad(int tag, int kind, byte[] bind, byte[]... rest) {
        int len = 3 + (bind == null ? 0 : 1 + bind.length);
        for (byte[] r : rest) len += r.length;
        byte[] aad = new byte[len];
        aad[0] = (byte) AttachmentSeal.HEADER;
        aad[1] = (byte) tag;
        aad[2] = (byte) kind;
        int at = 3;
        if (bind != null) {
            aad[at++] = (byte) bind.length;
            System.arraycopy(bind, 0, aad, at, bind.length);
            at += bind.length;
        }
        for (byte[] r : rest) {
            System.arraycopy(r, 0, aad, at, r.length);
            at += r.length;
        }
        return aad;
    }

    /* ---------- the binding string ----------

       Built from public data only: two key fingerprints and the row's client id. Both phones can
       build the same bytes, which is the whole point - the sender seals with them and the receiver
       rebuilds them from what it holds, and an element whose row or pair does not match them does
       not open at all. */

    /** The longest client id the binding accepts: the worker slices the field to 80 characters. */
    static final int MAX_CLIENT_ID = 80;

    /** True when a client id can ride in the AAD: present, printable, not longer than the field. */
    public static boolean usableClientId(String clientId) {
        if (clientId == null) return false;
        String id = clientId.trim();
        if (id.isEmpty() || id.length() > MAX_CLIENT_ID) return false;
        for (int i = 0; i < id.length(); i++) {
            char ch = id.charAt(i);
            if (ch < 0x20 || ch == '|' || ch > 0x7e) return false;
        }
        return true;
    }

    /** `ph-aad1|<fpA>|<fpB>`, the two fingerprints sorted so both phones build the same string. */
    static byte[] bindFp(String selfFp, String peerFp) {
        String a = usableFp(selfFp);
        String b = usableFp(peerFp);
        if (a == null || b == null) return null;
        String lo = a.compareTo(b) <= 0 ? a : b;
        String hi = a.compareTo(b) <= 0 ? b : a;
        return utf8("ph-aad1|" + lo + "|" + hi);
    }

    /** `ph-aad2|<fpA>|<fpB>|<clientId>`: the pair AND the row. Null when any part is unusable. */
    static byte[] bindRow(String selfFp, String peerFp, String clientId) {
        byte[] pair = bindFp(selfFp, peerFp);
        if (pair == null || !usableClientId(clientId)) return null;
        return utf8(new String(pair, java.nio.charset.StandardCharsets.UTF_8) + "|" + clientId.trim());
    }

    /** A fingerprint that can be bound: the twelve hex characters, never `none`/`unreadable`. */
    private static String usableFp(String fp) {
        if (fp == null || fp.length() != 12) return null;
        for (int i = 0; i < fp.length(); i++) {
            char ch = fp.charAt(i);
            boolean hex = (ch >= '0' && ch <= '9') || (ch >= 'a' && ch <= 'f');
            if (!hex) return null;
        }
        return fp;
    }

    private static byte[] utf8(String s) {
        return s.getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }

    /** This phone's own fingerprint, the half every binding carries. Null when it cannot be read. */
    public static String selfFingerprint(android.content.Context c) {
        try {
            return fingerprint(identityPublicB64(c));
        } catch (Throwable t) {
            return null;
        }
    }

    /** The peer fingerprint this cipher's key was derived from, for a caller that must log it. */
    public String peerFingerprintHeld() {
        return peerFp;
    }

    /** Test seam: pin this phone's fingerprint, which a directly constructed cipher has none of. */
    public MediaCipher withSelfFingerprint(String fp) {
        this.selfFp = fp;
        return this;
    }

    /** Test seam: pin the peer fingerprint an instance was "derived from". Returns this cipher. */
    public MediaCipher withPeerFingerprint(String fp) {
        this.peerFp = fp;
        return this;
    }

    /** Test seam: the peer fingerprint kept beside a ring key, by position. */
    public String ringPeerFingerprint(int i) {
        return i < previousFp.size() ? previousFp.get(i) : null;
    }

    /** `0x45 0x33 | kind | payloadNonce` - what the wrapped data key is bound to. */
    static byte[] legacyWrapAad(int kind, byte[] payloadNonce) {
        return aad(AttachmentSeal.TAG_CONVERSATION_WRAPPED, kind, null, payloadNonce);
    }

    /** `0x45 0x33 | kind | wrapNonce | wrappedKey` - what the payload is bound to. */
    static byte[] legacyPayloadAad(int kind, byte[] wrapNonce, byte[] wrapped) {
        return aad(AttachmentSeal.TAG_CONVERSATION_WRAPPED, kind, null, wrapNonce, wrapped);
    }

    /**
     * OURS: the wrapped envelope: the conversation key unwraps this element's data key, the data key
     * opens the payload.
     *
     * Every failure - a wrap that will not open, a payload that will not open, a kind that does not
     * match what the AADs were built with - comes back as null, which is the pipeline's "cannot read
     * this file" and the body path's "locked".
     */
    private byte[] openWrapped(byte[] tryKey, byte[] bytes) {
        return openWrapped(tryKey, bytes, AttachmentSeal.TAG_CONVERSATION_WRAPPED, null);
    }

    /** The wrapped envelope under one binding: [bind] null is the unbound 0x33 layout. */
    private byte[] openWrapped(byte[] tryKey, byte[] bytes, int tag, byte[] bind) {
        /* OURS: the second half of "a picture took ages" - the bytes are here, and this is what it
           costs to open them. Its own number, because a slow open is ours and a slow download is the
           link, and the two were being reported as one. */
        long openStartedAt = android.os.SystemClock.elapsedRealtime();
        try {
            if (bytes.length <= AttachmentSeal.WRAPPED_HEADER + TAG_BYTES) {
                Trace.mark("media.open.short");
                return null;
            }
            int kind = bytes[2] & 0xff;

            byte[] payloadNonce = new byte[AttachmentSeal.IV];
            System.arraycopy(bytes, 3, payloadNonce, 0, AttachmentSeal.IV);
            byte[] wrapNonce = new byte[AttachmentSeal.IV];
            System.arraycopy(bytes, 3 + AttachmentSeal.IV, wrapNonce, 0, AttachmentSeal.IV);

            int wrappedFrom = 3 + 2 * AttachmentSeal.IV;
            byte[] wrapped = new byte[48];
            System.arraycopy(bytes, wrappedFrom, wrapped, 0, wrapped.length);

            Cipher wrap = Cipher.getInstance("AES/GCM/NoPadding");
            wrap.init(Cipher.DECRYPT_MODE, new SecretKeySpec(tryKey, "AES"), new GCMParameterSpec(128, wrapNonce));
            wrap.updateAAD(wrapAad(tag, kind, bind, payloadNonce));
            byte[] dek = wrap.doFinal(wrapped);

            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(dek, "AES"), new GCMParameterSpec(128, payloadNonce));
            c.updateAAD(payloadAad(tag, kind, bind, wrapNonce, wrapped));
            byte[] plain = c.doFinal(java.util.Arrays.copyOfRange(bytes, AttachmentSeal.WRAPPED_HEADER, bytes.length));

            Trace.mark("media.open");
            Perf.note("recv.open", android.os.SystemClock.elapsedRealtime() - openStartedAt, true);
            MediaDiag.step("open", "ok", AttachmentSeal.ALG_CONVERSATION_WRAPPED, plain.length);
            return plain;
        } catch (Throwable t) {
            /* a wrong key and a tampered file look the same here; neither is shown as a picture.
               The caller decides whether this was the last key to try, so no row is written here. */
            return null;
        }
    }

    /** Adds a key to the "try these too" list. Used when a caller knows an older key of this thread. */
    public void addOlderKey(byte[] k) {
        if (k == null) return;
        for (byte[] b : previous) if (java.util.Arrays.equals(b, k)) return;
        previous.add(k);
        previousAt.add(0L);
        previousFp.add(null);
    }

    /** The simple envelope, with one key. Null on any failure; the caller writes the row. */
    private byte[] openSimple(byte[] tryKey, byte[] bytes) {
        try {
            byte[] iv = new byte[AttachmentSeal.IV];
            System.arraycopy(bytes, 2, iv, 0, AttachmentSeal.IV);
            int ctFrom = 2 + AttachmentSeal.IV;
            int ctLength = bytes.length - ctFrom;
            if (ctLength <= TAG_BYTES) return null;
            byte[] ct = new byte[ctLength];
            System.arraycopy(bytes, ctFrom, ct, 0, ctLength);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(tryKey, "AES"), new GCMParameterSpec(128, iv));
            return c.doFinal(ct);
        } catch (Throwable t) {
            return null;
        }
    }

    @Override
    public byte[] open(AttachmentSeal seal) {
        return open(seal, null, null);
    }

    /**
     * OURS: the open that knows which element this is supposed to be.
     *
     * [selfFp] is this phone's identity fingerprint and [clientId] the row's own id; together with the
     * peer fingerprint kept beside each key they rebuild the binding the sender sealed under. The tag
     * in the envelope decides what is required of them:
     *
     *  - 0x35: both fingerprints AND a usable client id. No id means this row cannot be the row the
     *    element was sealed for, and it is refused rather than opened unbound - opening it would hand
     *    back exactly the substitution the binding exists to stop.
     *  - 0x34: both fingerprints; the client id is not part of it (a media row the worker creates at
     *    attach time has none).
     *  - 0x33/0x32: neither, as before.
     */
    public byte[] open(AttachmentSeal seal, String selfFp, String clientId) {
        if (seal == null || seal.getBytes() == null || seal.getBytes().length == 0) return null;
        byte[] bytes = seal.getBytes();

        int tag = bytes.length > 2 ? (bytes[1] & 0xff) : 0;
        boolean header = bytes.length > 2 + AttachmentSeal.IV
                && (bytes[0] & 0xff) == AttachmentSeal.HEADER
                && (tag == AttachmentSeal.TAG_PASSPHRASE
                    || tag == AttachmentSeal.TAG_CONVERSATION
                    || tag == AttachmentSeal.TAG_CONVERSATION_WRAPPED
                    || tag == AttachmentSeal.TAG_CONVERSATION_FP
                    || tag == AttachmentSeal.TAG_CONVERSATION_ROW);

        if (header) {
            /* THE ENVELOPE AS IT ARRIVED. Two phones with the same key can still fail if the bytes
               they are looking at are not the shape they think: the kind is inside both AADs, so a
               seal that wrote one kind and an open that reads another is "tampered" with the key
               correct. Printed once per open, three header bytes and the length only. */
            try {
                Trace.mark("media.open.envelope " + (bytes[0] & 0xff) + " " + tag
                        + " kind=" + (bytes[2] & 0xff) + " len=" + bytes.length);
            } catch (Throwable t) {
                /* the ring is a convenience */
            }
        }
        if (!header) {
            /* not ours: the page passes it through untouched, and so does this */
            Trace.mark("media.open.plain");
            MediaDiag.step("open", "ok", "plain", bytes.length);
            return bytes;
        }

        if (tag == AttachmentSeal.TAG_PASSPHRASE) {
            /* sealed with the passphrase key, which lives in the page, not here */
            Trace.mark("media.open.ek");
            MediaDiag.step("open", "failed", "passphrase-key");
            return null;
        }

        if (tag == AttachmentSeal.TAG_CONVERSATION) {
            return openSimpleFamily(bytes);
        }

        boolean bound = tag == AttachmentSeal.TAG_CONVERSATION_FP || tag == AttachmentSeal.TAG_CONVERSATION_ROW;
        if (tag == AttachmentSeal.TAG_CONVERSATION_ROW && !usableClientId(clientId)) {
            /* A BOUND ENVELOPE ON A ROW WITH NO ID IS NOT A ROW IT WAS SEALED FOR. This is the
               difference between "the worker lost the id" and "the worker moved this element to
               another row", and from here the two look the same - so it stays shut and says so. */
            Trace.mark("media.open.no-client-id");
            MediaDiag.step("open", "failed", "bound-to-a-row-this-row-cannot-name");
            return null;
        }

        byte[] bind = bindFor(tag, selfFp, peerFp, clientId);
        byte[] plain = openWrapped(key, bytes, tag, bind);
        if (plain != null) {
            Trace.mark("media.open");
            MediaDiag.step("open", "ok", AttachmentSeal.ALG_CONVERSATION_WRAPPED, plain.length);
            return plain;
        }
        /* THE FILE MAY HAVE BEEN SEALED BEFORE A RE-PAIR. Try every key this install derived before
           the current one: a re-pair mints a new identity, so the derived key changes, and without
           this the thread's older pictures can never open again. A bound envelope also needs the peer
           fingerprint that key was derived from, which is kept beside it. */
        for (int i = 0; i < previous.size(); i++) {
            String ringFp = i < previousFp.size() ? previousFp.get(i) : null;
            byte[] ringBind = bound ? bindFor(tag, selfFp, ringFp, clientId) : null;
            if (bound && ringBind == null) continue;
            byte[] p = openWrapped(previous.get(i), bytes, tag, ringBind);
            if (p != null) {
                Trace.mark("media.open");
                long at = i < previousAt.size() ? previousAt.get(i) : 0L;
                MediaDiag.step("open", "ok", "conversation-ring-" + (i + 1) + " (key derived "
                        + (at == 0 ? "at an unknown time" : "on " + new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US).format(new java.util.Date(at))), p.length);
                return p;
            }
        }
        Trace.mark("media.open.failed");
        MediaDiag.step("open", "failed", (bound ? "wrong-key-or-tampered-or-another-row" : "wrong-key-or-tampered")
                + " (tried " + (previous.size() + 1) + " keys: the current one and " + previous.size() + " kept from before)");
        return null;
    }

    /** The binding for one key: the row's when the tag carries it, the pair's otherwise. */
    private static byte[] bindFor(int tag, String selfFp, String peerFp, String clientId) {
        if (tag == AttachmentSeal.TAG_CONVERSATION_ROW) return bindRow(selfFp, peerFp, clientId);
        if (tag == AttachmentSeal.TAG_CONVERSATION_FP) return bindFp(selfFp, peerFp);
        return null;
    }

    /** The 0x32 family: the conversation key on the bytes themselves, with no binding to rebuild. */
    private byte[] openSimpleFamily(byte[] bytes) {
        byte[] plain = openSimple(key, bytes);
        if (plain != null) {
            Trace.mark("media.open");
            MediaDiag.step("open", "ok", "conversation", plain.length);
            return plain;
        }
        for (int i = 0; i < previous.size(); i++) {
            byte[] p = openSimple(previous.get(i), bytes);
            if (p != null) {
                Trace.mark("media.open");
                MediaDiag.step("open", "ok", "conversation-ring-" + (i + 1), p.length);
                return p;
            }
        }
        Trace.mark("media.open.failed");
        MediaDiag.step("open", "failed", "wrong-key-or-tampered");
        return null;
    }
}
