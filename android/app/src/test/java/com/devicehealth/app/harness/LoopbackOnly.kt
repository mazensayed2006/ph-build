package com.devicehealth.app.harness

import android.content.Context
import com.devicehealth.app.net.HttpWorkerApi
import com.devicehealth.app.net.PrefsTokenStore

/**
 * OURS. A TEST THAT WOULD POST TO THE PRODUCTION WORKER DIES HERE, NOT THERE.
 *
 * What this exists for, in one paragraph, because it happened: on 29/12 between 18:59 and 19:07 the
 * deployer's monitor saw 47 error-feed rows written by the live worker from a device called
 * `robolectric`, user_id 0. The cause was a harness test calling the real seal path, which calls
 * `BodySeal.warm`, which calls `cipher(app, allowFetch = true)`, which asks
 * `HttpWorkerApi.forApp(app)` for the peer key. That resolves its address as
 * `PrefsTokenStore(context).baseUrl() ?: FALLBACK_BASE_URL` (`HttpWorkerApi.kt:820` and `:825`), and
 * in a fresh Robolectric app nothing has written a base URL - so it fell through to
 * `FALLBACK_BASE_URL` (`:763`), which is the production origin. Nothing in the test said "production";
 * the default did.
 *
 * So this is not a skip and not a warning: [install] writes a loopback address into the store and
 * then asks the app what it resolves to, and if the answer is not loopback the test fails at setup
 * with the address in the message. A dead loopback port (9, discard) is deliberate: a path that does
 * fetch gets a refusal in microseconds and never leaves the machine.
 */
object LoopbackOnly {

    /** The discard port: closed on every runner, and it refuses rather than hangs. */
    const val DEAD_PORT = 9

    /**
     * Point the app at loopback and prove it took. Returns the address it resolved to.
     *
     * Call this from `@Before` in any harness test whose code path can reach the transport - a test
     * that can reach it without this is a test that can write to his database.
     */
    fun install(app: Context): String {
        val base = "http://127.0.0.1:$DEAD_PORT"
        PrefsTokenStore(app).save("harness-loopback-only", base)

        /* THE SECOND TRANSPORT. The API client resolves through PrefsTokenStore, but the diag uploader,
           feature flags, link reset and uploads each build their own HttpURLConnection on
           `Endpoints.base()` - which is why the guard below passed while 49 diag rows went to the live
           feed on 29/12. Both addresses are now checked, and both must be loopback. */
        com.devicehealth.app.Endpoints.testBase = base

        val resolved = HttpWorkerApi.appBaseUrl(app)
        if (!isLoopback(resolved)) {
            throw AssertionError(
                "REFUSING TO RUN: the app resolves its worker to $resolved, which is not loopback. " +
                    "A test that reaches that host writes into the production database, and one did " +
                    "on 29/12 (47 error-feed rows from device 'robolectric', user_id 0, 18:59-19:07). " +
                    "Fix the address this test sets; do not remove this check."
            )
        }
        val own = com.devicehealth.app.Endpoints.base()
        if (!isLoopback(own)) {
            throw AssertionError(
                "REFUSING TO RUN: the app's own traffic resolves to $own, which is not loopback. " +
                    "That path is the diag uploader and the flags/upload calls, which do not go " +
                    "through HttpWorkerApi - on 29/12 they wrote 49 rows into the live error feed."
            )
        }
        return resolved
    }

    /** True for an address that cannot leave the machine. */
    fun isLoopback(url: String): Boolean {
        val host = url.substringAfter("://", url)
            .substringBefore('/')
            .substringBefore(':')
            .lowercase()
        return host == "127.0.0.1" || host == "localhost" || host == "::1" || host == "[::1]"
    }
}
