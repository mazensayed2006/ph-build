package com.devicehealth.app.harness

import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.thoughtcrime.securesms.components.voice.VoiceNotePlaybackService

/**
 * THE FOREGROUND-SERVICE CONTRACT IS MET BEFORE ANYTHING ELSE IN onCreate (Main, 2/1).
 *
 * The crash this exists for, from the phone on 2/1 at 18:55:12 (25062RN2DY):
 *
 *   android.app.RemoteServiceException$ForegroundServiceDidNotStartInTimeException
 *   Context.startForegroundService() did not then call Service.startForeground():
 *   com.devicehealth.app/org.thoughtcrime.securesms.components.voice.VoiceNotePlaybackService
 *
 * Android started that service and counted five seconds. The service is started by Media3 - a media
 * button, a controller connection from the chat - and none of that is a playback, so nothing in it
 * posts a notification on its own. The call that satisfies the contract has to be the first thing
 * onCreate does, before Media3's own onCreate and before the player, the session and the database
 * observer. When it is not, the process is killed with whatever was in flight.
 *
 * The notification is handed straight back, so the service object keeps no record of the call; the
 * service records it in a flag and this reads it. Everything after the contract is allowed to fail on
 * a JVM - that is not what is being asserted - but the contract call must already have happened when
 * it does.
 */
@RunWith(RobolectricTestRunner::class)
class VoiceNoteForegroundContractTest {

  /** closes the store and sweeps the data dir: see HarnessTearDown for why */
  @get:Rule
  val tearDown = HarnessTearDown()

  @Test
  fun onCreateCallsStartForegroundBeforeAnythingElse() {
    VoiceNotePlaybackService.resetContractForTest()

    val controller = Robolectric.buildService(VoiceNotePlaybackService::class.java)
    try {
      controller.create()
    } catch (t: Throwable) {
      /* Media3's onCreate, the player, the media session: on a JVM any of them may refuse. What this
         test is about happened before all of them, and the assertion below still decides it. */
    }

    assertTrue(
      "onCreate never called startForeground. A service Android started with startForegroundService " +
        "is killed five seconds later, and that kill is the RemoteServiceException on the phone.",
      VoiceNotePlaybackService.contractMet()
    )
  }
}
