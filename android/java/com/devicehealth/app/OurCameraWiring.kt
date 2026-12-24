package com.devicehealth.app

/*
 * OURS, not theirs.
 *
 * Their camera and their glide module each ask the host app two questions through an object of
 * theirs (CameraDependencies, SignalGlideDependencies). In their app the answers live in the app
 * module, which is not part of the checkout we port from, so the answers are ours and they are
 * here - in one place, so nothing else in the app has to know about them.
 *
 * Without this their camera throws on open: CameraDisplay reads
 * CameraDependencies.isStoriesFeatureEnabled() for the HUD margins, and their gallery thumbnail
 * asks SignalGlideDependencies for an input stream. Both objects are lateinit and crash until
 * they are given these.
 */

import android.app.Application
import android.content.ContentResolver
import android.net.Uri
import org.signal.camera.CameraDependencies
import org.signal.core.util.CoreUtilDependencies
import org.signal.core.ui.CoreUiDependencies
import org.signal.glide.SignalGlideDependencies
import org.signal.glide.common.io.InputStreamFactory
import java.io.IOException
import java.io.InputStream

object OurCameraWiring {

  @JvmStatic
  fun install(app: Application) {
    /* their own default for a host with no stories feature: the HUD then uses the plain
       (non-stories) margins. The bitrate keeps their interface default of 4_000_000 bps. */
    CameraDependencies.init(app, object : CameraDependencies.Provider {
      override fun isStoriesFeatureEnabled(): Boolean = false
    })

    /* the same shape again: their core:ui asks the host for a package id, an incognito-keyboard
       flag and a screen-security flag. Their storage helpers and window helpers read these, so they
       are answered here before any ported screen can reach them. */
    CoreUiDependencies.init(app, object : CoreUiDependencies.Provider {
      override fun providePackageId(): String = app.packageName
      override fun provideIsIncognitoKeyboardEnabled(): Boolean = false
      override fun provideIsScreenSecurityEnabled(): Boolean = false
    })

    /* the same shape once more, from their core:util: their Util (which their bitmap helpers use)
       asks for a build description and a client-deprecation check. We are not deprecated and never
       manage our own updates, so those two answers are constants of ours. */
    CoreUtilDependencies.init(
      app,
      object : CoreUtilDependencies.Provider {
        override fun provideIsClientDeprecated(): Boolean = false
        override fun provideTimeUntilRemoteDeprecation(currentTime: Long): Long = Long.MAX_VALUE
      },
      CoreUtilDependencies.BuildInfo(
        canonicalVersionCode = try {
          app.packageManager.getPackageInfo(app.packageName, 0).versionCode
        } catch (e: Exception) {
          0
        },
        buildTimestamp = 0L,
        managesAppUpdates = false
      )
    )

    SignalGlideDependencies.init(app, object : SignalGlideDependencies.Provider {
      override fun getUriInputStreamFactory(uri: Uri, thumbnailTimeUs: Long, contentType: String?): InputStreamFactory {
        return object : InputStreamFactory {
          override fun create(): InputStream {
            return app.contentResolver.openInputStream(uri) ?: throw IOException("no stream for $uri")
          }
        }
      }

      /* every uri this app hands glide is a file or a content uri on the device: the chat's media
         never comes off a network url */
      override fun isLocalUri(uri: Uri): Boolean {
        val scheme = uri.scheme
        return scheme == ContentResolver.SCHEME_FILE || scheme == ContentResolver.SCHEME_CONTENT
      }
    })
  }
}
