package com.devicehealth.app

/*
 * OURS. The one thing this app has to do before any ported screen can run: start their dependency
 * graph.
 *
 * `SignalStore`, `SignalDatabase` and every view model behind the conversation read
 * `AppDependencies.requireApplication()` / `requireProvider()`, and both throw until
 * `AppDependencies.init(...)` has run. In their app that happens in `ApplicationContext.onCreate`
 * (`bubble-port/org/thoughtcrime/securesms/ApplicationContext.java:443`); this app had no
 * `Application` at all, so a native screen would have thrown on its first store access.
 *
 * It is wrapped: if their graph refuses to start on this build, the health page still opens. The
 * disguise is the one thing that must never fail because of the port.
 */

import android.app.Application
import android.util.Log
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.dependencies.ApplicationDependencyProvider

class PhoneHealthApp : Application() {

  companion object {
    private const val TAG = "PhoneHealthApp"
  }

  override fun onCreate() {
    super.onCreate()

    try {
      if (!AppDependencies.isInitialized) {
        AppDependencies.init(this, ApplicationDependencyProvider(this))
      }
    } catch (t: Throwable) {
      /* the ported layers are not what the app is for; the health page has to open regardless */
      Log.w(TAG, "their dependency graph did not start", t)
    }
  }
}
