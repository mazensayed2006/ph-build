package com.devicehealth.app.harness

import org.junit.runners.model.FrameworkMethod
import org.junit.runners.model.Statement
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * OURS. THE LOOPBACK GUARD, FOR EVERY TEST IN THE SUITE, NOT THE ONE THAT GOT CAUGHT.
 *
 * `robolectric.properties` names this runner, so every Robolectric test in the harness gets it
 * without asking: the guard cannot be forgotten by whoever writes the next test, because forgetting
 * it is not one of the options. It runs inside the test's own befores - before the class's `@Before`
 * methods - so it dies at setup, not halfway through a case.
 *
 * What it prevents is not hypothetical. On 29/12 between 18:59 and 19:07 the live worker wrote 47
 * error-feed rows from a device called `robolectric`, user_id 0, because a harness test called the
 * real seal path and the app fell through to its production address: a fresh Robolectric app has no
 * base URL written, and `HttpWorkerApi.kt:825` is `store.baseUrl() ?: FALLBACK_BASE_URL`.
 */
class LoopbackRunner(testClass: Class<*>) : RobolectricTestRunner(testClass) {

    override fun withBefores(
        method: FrameworkMethod,
        target: Any,
        statement: Statement
    ): Statement {
        val inner = super.withBefores(method, target, statement)
        return object : Statement() {
            override fun evaluate() {
                /* OURS, 30/12: BEFORE THE APP EXISTS, NOT AFTER IT.
                 *
                 * `RuntimeEnvironment.getApplication()` CONSTRUCTS the Application, and this app's
                 * onCreate does a launch flush of the error upload - which reads `Endpoints.base()`
                 * while it is still the production address, because the base used to be written by
                 * the install below, i.e. after the app had already been made. The measured
                 * consequence: 497 of the last 500 rows in the live error feed were test rows from a
                 * device called robolectric, and the feed keeps 5,000, so the suite was deleting real
                 * history a few hundred rows at a time.
                 *
                 * So the address is written first. The install below stays exactly as it was: it
                 * still puts the socket guard in place and still asserts, and now it confirms a
                 * decision that has already been made rather than making it. */
                com.devicehealth.app.Endpoints.testBase = "http://127.0.0.1:9"
                LoopbackOnly.install(RuntimeEnvironment.getApplication())
                inner.evaluate()
            }
        }
    }
}
