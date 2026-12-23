package com.devicehealth.app;

/**
 * OURS: the identity blob, edited at exactly one place.
 *
 * The blob holds the keys the conversation runs on, and the recovery code lives in it under
 * `rec.w` - that is where the page has always put it (src/app.js recStore). Writing a code back
 * must not be able to touch anything else, so this class does not parse the blob into an object and
 * print it again (that would re-order keys, drop what it does not know, and change floats). It finds
 * the one `rec` value and replaces only those bytes. Everything else comes out identical, and
 * `id.priv` / `id.pub` cannot be written by any call here.
 *
 * Pure Java on purpose: the write is proved by a JUnit test on the runner, not by reading it.
 */
final class RecoveryBlob {

    private RecoveryBlob() {}

    /** The 24 words already in the blob, or "" when it has none. */
    static String wordsIn(String blob) {
        if (blob == null || blob.length() == 0) return "";
        int[] span = spanOf(blob, "rec");
        if (span == null) return "";
        return Recovery.field(blob.substring(span[0], span[1] + 1), "w").trim();
    }

    /**
     * The same blob with `rec` set to `{w, at}`, or null when this blob is not an object (a write
     * that cannot be reasoned about is refused, never guessed at).
     */
    static String withWords(String blob, String words, long at) {
        if (blob == null) return null;
        String t = blob.trim();
        if (t.length() < 2 || t.charAt(0) != '{' || t.charAt(t.length() - 1) != '}') return null;
        String w = words == null ? "" : words.trim();
        if (w.length() == 0) return null;

        String entry = "{\"w\":\"" + escape(w) + "\",\"at\":" + at + "}";
        int[] span = spanOf(t, "rec");
        if (span != null) return t.substring(0, span[0]) + entry + t.substring(span[1] + 1);

        int close = t.length() - 1;
        boolean empty = t.substring(1, close).trim().length() == 0;
        return t.substring(0, close) + (empty ? "" : ",") + "\"rec\":" + entry + "}";
    }

    /** The raw text of a value: the inside of a string, or a number's digits. "" when absent. */
    static String scalarIn(String json, String key) {
        if (json == null || json.length() == 0) return "";
        String needle = "\"" + key + "\"";
        int from = 0;
        while (true) {
            int at = json.indexOf(needle, from);
            if (at < 0) return "";
            from = at + needle.length();
            if (!isKeyPosition(json, at)) continue;
            int colon = skipSpace(json, from);
            if (colon >= json.length() || json.charAt(colon) != ':') continue;
            int v = skipSpace(json, colon + 1);
            if (v >= json.length()) return "";
            if (json.charAt(v) == '"') {
                int end = json.indexOf('"', v + 1);
                return end < 0 ? "" : json.substring(v + 1, end);
            }
            int e = v;
            while (e < json.length() && "-+.eE0123456789".indexOf(json.charAt(e)) >= 0) e++;
            return json.substring(v, e);
        }
    }

    /** The raw text of a nested object value, or "" - `id.priv` is a JWK object, not a string. */
    static String objectIn(String json, String name) {
        if (json == null || json.length() == 0) return "";
        int[] span = spanOf(json, name);
        return span == null ? "" : json.substring(span[0], span[1] + 1);
    }

    /* ---------- just enough JSON to find one object, without pretending to be a parser ---------- */

    /** The [start,end] of the object value of key `name`, or null. Only a real key counts. */
    private static int[] spanOf(String json, String name) {
        String needle = "\"" + name + "\"";
        int from = 0;
        while (true) {
            int at = json.indexOf(needle, from);
            if (at < 0) return null;
            from = at + needle.length();
            if (!isKeyPosition(json, at)) continue;
            int colon = skipSpace(json, from);
            if (colon >= json.length() || json.charAt(colon) != ':') continue;
            int open = skipSpace(json, colon + 1);
            if (open >= json.length() || json.charAt(open) != '{') continue;
            int close = closeOf(json, open);
            if (close < 0) return null;
            return new int[]{open, close};
        }
    }

    /** A quoted name is a key only when what comes before it is `{` or `,`. */
    private static boolean isKeyPosition(String json, int at) {
        int i = at - 1;
        while (i >= 0 && Character.isWhitespace(json.charAt(i))) i--;
        if (i < 0) return false;
        char c = json.charAt(i);
        return c == '{' || c == ',';
    }

    private static int skipSpace(String json, int i) {
        while (i < json.length() && Character.isWhitespace(json.charAt(i))) i++;
        return i;
    }

    /** The `}` that closes the `{` at [open], ignoring braces inside strings. -1 when unbalanced. */
    private static int closeOf(String json, int open) {
        int depth = 0;
        boolean inString = false, escape = false;
        for (int i = open; i < json.length(); i++) {
            char c = json.charAt(i);
            if (inString) {
                if (escape) escape = false;
                else if (c == '\\') escape = true;
                else if (c == '"') inString = false;
                continue;
            }
            if (c == '"') inString = true;
            else if (c == '{') depth++;
            else if (c == '}') {
                depth--;
                if (depth == 0) return i;
            }
        }
        return -1;
    }

    private static String escape(String s) {
        StringBuilder b = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"' || c == '\\') b.append('\\').append(c);
            else if (c < 0x20) b.append(String.format("\\u%04x", (int) c));
            else b.append(c);
        }
        return b.toString();
    }
}
