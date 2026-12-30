package com.devicehealth.app.harness

import com.devicehealth.app.attach.UploadState
import com.devicehealth.app.chat.MediaOutbox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.thoughtcrime.securesms.database.AttachmentTable

/**
 * THE CONTROLS OVER A PICTURE FOLLOW THE UPLOAD, NOT THE FAILURE.
 *
 * Signal's transfer bar (the spinner, the percentage, the retry) is drawn only for a slide whose
 * attachment row is not DONE: `ThumbnailView.setImageResource` asks
 * `transferState != TRANSFER_PROGRESS_DONE && != PERMANENT_FAILURE`, and `TransferControls`
 * answers "gone" for a slide that is DONE. Our media row is written DONE at insert - correct, the
 * file is on the phone - and nothing moved it while the bytes went up, so the controls never
 * appeared during a send and only showed up once the row had failed. He said it plainly: the first
 * time he saw them was the error.
 *
 * This pins the mapping that fixes it: every state of a send in flight reads as STARTED, a finished
 * one as DONE, a failed one as FAILED. It is a pure mapping, so it can be checked without a phone,
 * a worker or an upload.
 */
@RunWith(RobolectricTestRunner::class)
class MediaTransferStateTest {

  /** closes the store and sweeps the data dir: see HarnessTearDown for why */
  @get:Rule
  val tearDown = HarnessTearDown()

    @Test
    fun aSendInFlightReadsAsStarted() {
        for (state in listOf(
            UploadState.State.WAITING,
            UploadState.State.SENDING,
            UploadState.State.UPLOADING
        )) {
            assertEquals("$state must draw the controls",
                AttachmentTable.TRANSFER_PROGRESS_STARTED, MediaOutbox.transferStateFor(state))
        }
    }

    @Test
    fun aFinishedSendReadsAsDone() {
        assertEquals(AttachmentTable.TRANSFER_PROGRESS_DONE,
            MediaOutbox.transferStateFor(UploadState.State.DONE))
        /* the file is up and only the answer is missing: the picture is not "in flight" any more */
        assertEquals(AttachmentTable.TRANSFER_PROGRESS_DONE,
            MediaOutbox.transferStateFor(UploadState.State.UNCONFIRMED))
    }

    @Test
    fun aFailedSendReadsAsFailed() {
        assertEquals(AttachmentTable.TRANSFER_PROGRESS_FAILED,
            MediaOutbox.transferStateFor(UploadState.State.FAILED))
        assertEquals(AttachmentTable.TRANSFER_PROGRESS_FAILED,
            MediaOutbox.transferStateFor(UploadState.State.CANCELLED))
    }

    /**
     * The one comparison the view actually makes. If these two were equal, the bar would be hidden
     * for the whole upload again and this whole file would be decoration.
     */
    @Test
    fun inFlightIsNotTheSameStateAsDone() {
        assertNotEquals(
            MediaOutbox.transferStateFor(UploadState.State.DONE),
            MediaOutbox.transferStateFor(UploadState.State.UPLOADING)
        )
        assertNotEquals(
            AttachmentTable.TRANSFER_PROGRESS_DONE,
            MediaOutbox.transferStateFor(UploadState.State.UPLOADING)
        )
    }
}
