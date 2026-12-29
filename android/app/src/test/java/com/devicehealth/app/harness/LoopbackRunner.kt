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
                LoopbackOnly.install(RuntimeEnvironment.getApplication())
                inner.evaluate()
            }
        }
    }
}
