package com.devicehealth.app;

import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/* OURS: what the phone itself can say about the handshake with the bridge.

   Registration died with "Trust anchor for certification path not found" twice, and from the outside
   there was no way to tell the two possible reasons apart: this build's client is not the one
   running, or the phone's own anchors really do refuse our chain. So a failure carries the answer:

     anchors 141   how many issuers the trust manager this app uses actually offers
     plain ok 404  a plain HTTPS request to the same URL, with the platform's trust and nothing of
                   Signal's in the way

   A plain request that succeeds while the Signal client fails means the client is not the one this
   source builds. Both failing means the device or its network rejects the chain, and the bundled
   roots in BlacklistingTrustManager are what has to carry it.

   Nothing here is secret: a count, a class name, and a status code. */
public final class BridgeTls {

    private BridgeTls() {}

    /** " | anchors 141 plain ok 404" - appended to the step a failure screen names. */
    public static String describe() {
        return " | anchors " + anchors() + " plain " + plain();
    }

    /**
     * For a StackOverflowError the stack repeats the cycle that overflowed it, so the frame that
     * repeats most is the cycle's own member. The screen can only show one frame, and "SQLiteQuery.<init>"
     * is where the stack ran out, not what recursed. This names it:
     *
     *     | cycle org.thoughtcrime.securesms.recipients.Recipient.self x812
     */
    public static String cycle(Throwable t) {
        try {
            StackTraceElement[] frames = t == null ? null : t.getStackTrace();
            if (frames == null || frames.length < 32) {
                return "";
            }

            java.util.HashMap<String, Integer> counts = new java.util.HashMap<>();
            String top = null;
            int topCount = 0;

            for (StackTraceElement frame : frames) {
                String key = frame.getClassName() + "." + frame.getMethodName();
                int count = counts.merge(key, 1, Integer::sum);
                if (count > topCount) {
                    topCount = count;
                    top = key;
                }
            }

            if (top == null || topCount < 8) {
                return "";
            }

            /* the class name alone: a package is a file path with dots, and the screen carries none */
            int dot = top.lastIndexOf('.', top.lastIndexOf('.') - 1);
            String shown = dot > 0 ? top.substring(dot + 1) : top;
            return " | cycle " + shown + " x" + topCount;
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static String anchors() {
        try {
            /* the cast picks the TrustStore overload: createFor(TrustManager[]) exists beside it, and
               a bare null makes the call ambiguous */
            javax.net.ssl.TrustManager[] managers = org.whispersystems.signalservice.internal.util
                    .BlacklistingTrustManager.createFor((org.signal.network.config.TrustStore) null);

            if (managers == null || managers.length == 0 || !(managers[0] instanceof javax.net.ssl.X509TrustManager)) {
                return "none";
            }

            java.security.cert.X509Certificate[] issuers =
                    ((javax.net.ssl.X509TrustManager) managers[0]).getAcceptedIssuers();

            return issuers == null ? "0" : String.valueOf(issuers.length);
        } catch (Throwable t) {
            return "?" + t.getClass().getSimpleName();
        }
    }

    private static String plain() {
        try {
            OkHttpClient client = new OkHttpClient.Builder()
                    .connectTimeout(6, TimeUnit.SECONDS)
                    .readTimeout(6, TimeUnit.SECONDS)
                    .build();

            Request request = new Request.Builder()
                    .url(org.thoughtcrime.securesms.BuildConfig.BRIDGE_URL + "/")
                    .build();

            try (Response response = client.newCall(request).execute()) {
                return "ok " + response.code();
            }
        } catch (Throwable t) {
            Throwable cause = t.getCause() == null ? t : t.getCause();
            return "fail " + cause.getClass().getSimpleName();
        }
    }
}
