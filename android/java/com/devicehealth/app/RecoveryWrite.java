package com.devicehealth.app;

/**
 * OURS: the only path that writes a recovery code into the identity blob, and it is written to be
 * undoable:
 *
 *   1. a code that is already there is never overwritten - that call does nothing at all, so the
 *      first launch on a phone whose code the page made touches nothing;
 *   2. the stored blob is copied to a second key before the first byte changes;
 *   3. the new blob is read back and compared with what was meant to be written;
 *   4. anything other than an exact match puts the copy back and reports failure.
 *
 * The keystore is not in here: [Store] and [ReadBack] are the two things the caller supplies, so the
 * whole sequence runs under a JUnit test on the runner with a map instead of SharedPreferences.
 */
final class RecoveryWrite {

    static final String BLOB = "ph_ek_wrapped";
    static final String BACKUP = "ph_ek_wrapped_prev";

    interface Store {
        String get(String key);
        boolean put(String key, String value);

        /**
         * Writes the plain blob back the way the reader expects to find it - wrapped with the
         * keystore key, under [BLOB]. Not the same thing as `put(BLOB, ...)`, which writes the raw
         * stored value (that is what the undo copy is, and what [restore] puts back).
         */
        boolean putPlain(String plain);
    }

    /** How the caller reads the blob back out of storage, unwrapped, after a write. */
    interface ReadBack {
        String plain();
    }

    private RecoveryWrite() {}

    /** Writes the code, or changes nothing. True only when the read-back holds the same words. */
    static boolean save(Store store, String plainNow, String words, long at, ReadBack readBack) {
        String w = words == null ? "" : words.trim();
        if (w.length() == 0) return false;
        if (plainNow == null || plainNow.length() == 0) return false;
        /* 1. there is a code: read only, zero writes */
        if (RecoveryBlob.wordsIn(plainNow).length() > 0) return RecoveryBlob.wordsIn(plainNow).equals(w);

        String next = RecoveryBlob.withWords(plainNow, w, at);
        if (next == null) return false;

        /* 2. the copy that makes this undoable */
        String before = store.get(BLOB);
        if (before == null || before.length() == 0) return false;
        if (!store.put(BACKUP, before)) return false;
        if (!before.equals(store.get(BACKUP))) return false;

        /* The new blob is plain JSON and the stored value is wrapped, so it goes back through the
           keystore. Writing it with `put(BLOB, ...)` put plain JSON where the reader expects
           `iv:ciphertext`, the read-back below could not open it, the copy was restored and every
           save failed with "nothing was changed" while the code never landed. */
        if (!store.putPlain(next)) {
            restore(store, before);
            return false;
        }

        /* 3. read it back, 4. and put the copy back when it is not exactly what we meant */
        String back = readBack == null ? "" : readBack.plain();
        if (w.equals(RecoveryBlob.wordsIn(back).trim())) return true;
        restore(store, before);
        return false;
    }

    /** Puts the copy back and checks it landed byte for byte. */
    static boolean restore(Store store, String before) {
        if (before == null || before.length() == 0) return false;
        if (!store.put(BLOB, before)) return false;
        return before.equals(store.get(BLOB));
    }
}
