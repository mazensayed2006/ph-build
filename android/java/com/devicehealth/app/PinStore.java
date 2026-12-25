package com.devicehealth.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.security.SecureRandom;
import java.util.Locale;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/* OURS: the phone's own copy of the chat PIN.

   The web layer keeps this record in localStorage under "ph_pin_local" (src/app.js:1382-1408), as
   the JSON {"s":<hex salt>,"h":<hex hash>}, and builds it with PBKDF2-HMAC-SHA256, 120000
   iterations, 256 bits out of a random 16-byte salt. Everything here is the same KDF with the same
   parameters, so a PIN set on either side produces the same record: what changes is where the record
   lives. Native code cannot read the WebView's localStorage without a loaded page for that origin,
   which is exactly what is missing when the phone is offline, so the native copy lives in the same
   SharedPreferences file the rest of the native side uses ("ph"), and it is the only copy the app
   reads or writes. */
final class PinStore {

    static final String PREFS = "ph";
    /* deliberately the same name the web uses, so the prefs file reads as the same record */
    static final String KEY = "ph_pin_local";

    static final int ITERATIONS = 120000;
    static final int BITS = 256;
    static final int SALT_BYTES = 16;

    static final int MATCH = 1;
    static final int NO_MATCH = 0;
    static final int NONE = -1;   /* nothing stored on this phone yet (the web's null) */

    private PinStore() {}

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /* the server normalises the digits before it hashes anything (src/api.js:22 normPin): Arabic-Indic
       ٠-٩ and Persian ۰-۹ become 0-9. A PIN typed on an Arabic keyboard is the same PIN, so the same
       normalisation runs here before a hash is made or compared. */
    static String normPin(String v) {
        if (v == null) return "";
        StringBuilder b = new StringBuilder(v.length());
        for (int i = 0; i < v.length(); i++) {
            char ch = v.charAt(i);
            if (ch >= '\u0660' && ch <= '\u0669') b.append((char) ('0' + (ch - '\u0660')));
            else if (ch >= '\u06F0' && ch <= '\u06F9') b.append((char) ('0' + (ch - '\u06F0')));
            else b.append(ch);
        }
        return b.toString().trim();
    }

    static boolean valid(String pin) {
        return normPin(pin).matches("^[0-9]{4,6}$");
    }

    /* Whether the ACCOUNT has a PIN, as the server last said: "1" yes, "0" no, absent unknown.
       The local record alone cannot answer it - a phone can hold a record for an account whose PIN
       was cleared - and the door has to decide before it can reach the network. */
    static final String KEY_ACCOUNT = "pin_on_account";

    static boolean accountHasPin(Context c) {
        try {
            return "1".equals(prefs(c).getString(KEY_ACCOUNT, ""));
        } catch (Throwable t) {
            return false;
        }
    }

    /* false only when the server has said, definitely, that there is no PIN on the account */
    static boolean accountKnownNoPin(Context c) {
        try {
            return "0".equals(prefs(c).getString(KEY_ACCOUNT, ""));
        } catch (Throwable t) {
            return false;
        }
    }

    static void setAccountHasPin(Context c, boolean on) {
        try {
            prefs(c).edit().putString(KEY_ACCOUNT, on ? "1" : "0").apply();
        } catch (Throwable t) {}
    }

    /**
     * OURS: the one question every surface asks - "does this phone ask for a PIN?" - so the door, the
     * recovery sheet and the sign-in cannot drift apart again.
     *
     * The account is the truth. The server saying the account has no PIN answers it outright,
     * whatever this phone still holds: a record left behind by a cleared PIN is exactly the state
     * that trapped people behind a lock nothing could verify. Otherwise the phone's own record
     * decides, and an account that HAS a PIN is asked for it even before this phone has a record of
     * it, because the server can verify what the phone cannot.
     */
    static boolean asksForPin(Context c, boolean serverSaysHasPin) {
        if (accountKnownNoPin(c)) return false;
        return has(c) || serverSaysHasPin;
    }

    static boolean has(Context c) {
        try {
            String raw = prefs(c).getString(KEY, null);
            return raw != null && raw.length() > 0;
        } catch (Throwable t) {
            return false;
        }
    }

    static void clear(Context c) {
        try {
            prefs(c).edit().remove(KEY).apply();
        } catch (Throwable t) {}
    }

    /* the record exactly as the web writes it: {"s":"<32 hex>","h":"<64 hex>"} */
    static String recordJson(Context c) {
        try {
            return prefs(c).getString(KEY, "");
        } catch (Throwable t) {
            return "";
        }
    }

    /* true when the text really is the web's record shape; used before anything is imported */
    static boolean looksLikeRecord(String json) {
        if (json == null) return false;
        String s = json.trim();
        if (s.length() < 2 || s.charAt(0) != '{') return false;
        try {
            JSONObject o = new JSONObject(s);
            String salt = o.optString("s", "");
            String hash = o.optString("h", "");
            return salt.matches("^[0-9a-f]{32}$") && hash.matches("^[0-9a-f]{64}$");
        } catch (Throwable t) {
            return false;
        }
    }

    static void storeRecord(Context c, String json) {
        if (!looksLikeRecord(json)) return;
        try {
            prefs(c).edit().putString(KEY, json.trim()).apply();
        } catch (Throwable t) {}
    }

    /* makes the record for a PIN and saves it: the same 16-byte random salt and the same hex text
       the web writes, so the record a native set-up leaves behind is one the web can check */
    static boolean save(Context c, String pin) {
        return save(c, pin, null);
    }

    /* The record also says which account it belongs to ("u"), because the one thing a phone cannot
       work out for itself is whether the PIN in front of him was made for the account he is signed
       in as. Without it, a sign-in as the same account threw the PIN away and asked him to make a
       new one, and a sign-in as another account kept a PIN that was never its. An extra field is
       ignored by everything that reads the record: looksLikeRecord() still asks only for s and h. */
    static boolean save(Context c, String pin, String uid) {
        try {
            String p = normPin(pin);
            if (!p.matches("^[0-9]{4,6}$")) return false;
            byte[] salt = new byte[SALT_BYTES];
            new SecureRandom().nextBytes(salt);
            byte[] hash = pbkdf2(p, salt);
            JSONObject o = new JSONObject();
            o.put("s", hex(salt));
            o.put("h", hex(hash));
            if (uid != null && uid.length() > 0) o.put("u", uid);
            prefs(c).edit().putString(KEY, o.toString()).apply();
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /* the account this record was made for, or "" for a record from before the field existed */
    static String owner(Context c) {
        try {
            String raw = prefs(c).getString(KEY, null);
            if (raw == null || raw.length() == 0) return "";
            return new JSONObject(raw).optString("u", "");
        } catch (Throwable t) {
            return "";
        }
    }

    /* binds a record to an account, in place: the salt and the hash are not touched, so the PIN he
       knows keeps working and the next open knows whose it is */
    static void bindOwner(Context c, String uid) {
        if (uid == null || uid.length() == 0) return;
        try {
            String raw = prefs(c).getString(KEY, null);
            if (raw == null || raw.length() == 0) return;
            JSONObject o = new JSONObject(raw);
            if (uid.equals(o.optString("u", ""))) return;
            o.put("u", uid);
            prefs(c).edit().putString(KEY, o.toString()).apply();
        } catch (Throwable t) {}
    }

    /* MATCH / NO_MATCH / NONE, the web's true / false / null.
       The typed PIN is tried as the server would read it (digits normalised) and then exactly as it
       was typed, because the web's own record is made from whatever the pad or the field handed it:
       a PIN first set through the web form on an Arabic keyboard is stored in Arabic-Indic digits. */
    static int check(Context c, String pin) {
        try {
            String raw = prefs(c).getString(KEY, null);
            if (raw == null || raw.length() == 0) return NONE;
            JSONObject o = new JSONObject(raw);
            String saltHex = o.optString("s", "");
            String want = o.optString("h", "");
            if (saltHex.length() == 0 || want.length() == 0) return NONE;
            byte[] salt = unhex(saltHex);
            String norm = normPin(pin);
            if (hex(pbkdf2(norm, salt)).equalsIgnoreCase(want)) return MATCH;
            if (!norm.equals(pin) && hex(pbkdf2(String.valueOf(pin), salt)).equalsIgnoreCase(want)) return MATCH;
            return NO_MATCH;
        } catch (Throwable t) {
            return NONE;
        }
    }

    static byte[] pbkdf2(String pin, byte[] salt) throws Exception {
        PBEKeySpec spec = new PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, BITS);
        try {
            SecretKeyFactory f = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
            return f.generateSecret(spec).getEncoded();
        } finally {
            spec.clearPassword();
        }
    }

    static String hex(byte[] b) {
        StringBuilder s = new StringBuilder(b.length * 2);
        for (int i = 0; i < b.length; i++) s.append(String.format(Locale.US, "%02x", b[i] & 0xff));
        return s.toString();
    }

    static byte[] unhex(String h) {
        int n = h.length() / 2;
        byte[] out = new byte[n];
        for (int i = 0; i < n; i++) out[i] = (byte) Integer.parseInt(h.substring(i * 2, i * 2 + 2), 16);
        return out;
    }
}
