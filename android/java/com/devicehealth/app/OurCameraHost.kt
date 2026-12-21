package com.devicehealth.app

/*
 * OURS, not theirs.
 *
 * This file is the seam between their camera and our app, and it is the only glue the port needs:
 * their CameraScreen / CameraScreenViewModel / StandardCameraHud are drawn exactly as they ship,
 * and this file answers the one thing their host app would otherwise answer for them - where a
 * capture is written and who hears about it. No pixels are drawn here, no control is added here.
 */

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.signal.camera.CameraScreen
import org.signal.camera.CameraScreenEvents
import org.signal.camera.CameraScreenViewModel
import org.signal.camera.VideoCaptureResult
import org.signal.camera.VideoOutput
import org.signal.camera.hud.StandardCameraHud
import org.signal.camera.hud.StandardCameraHudEvents
import org.signal.camera.hud.StringResources
import java.io.File
import java.io.FileOutputStream

/** What our app hears from their camera screen. Implemented by the activity that hosts it. */
interface OurCameraSink {
  fun photoSaved(file: File)
  fun videoSaved(file: File)
  fun closeRequested()
  fun galleryRequested()
  fun audioPermissionNeeded()
}

object OurCameraHost {

  /**
   * Composes their screen, unchanged, into [view].
   *
   * @param dir where a capture is written before the chat picks it up
   * @param captureFailedText / processingFailedText our own two strings for their two error slots
   */
  @JvmStatic
  fun attach(
    view: ComposeView,
    context: Context,
    vm: CameraScreenViewModel,
    sink: OurCameraSink,
    dir: File,
    captureFailedText: Int,
    processingFailedText: Int
  ) {
    view.setContent {
      val state by vm.state
      val scope = rememberCoroutineScope()

      Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        CameraScreen(
          state = state,
          emitter = { event -> vm.onEvent(event) },
          modifier = Modifier.fillMaxSize(),
          roundCorners = false,
          fillViewport = true,
          /* OURS, and it is the one thing our host got wrong. Their default is
             ImageAndVideoSimultaneous, which binds VideoCapture alongside ImageCapture - and when
             both are bound CameraX serves the still from the video stream (a video snapshot), so
             their ImageProxy carries YUV_420_888 instead of JPEG. Their toBitmapWithTransforms
             calls ImageProxy.toBitmap(), whose YUV branch runs CameraX's native
             convertYUVToBitmap; the JPEG branch is a plain decode. That is where the colour went.
             Exclusive keeps the still on the JPEG pipeline and still records: their view model binds
             video when a recording starts and rebinds to the still attempt when it ends
             (CameraScreenViewModel.kt:449). */
          captureMode = org.signal.camera.CameraCaptureMode.ImageAndVideoExclusive
        ) {
          StandardCameraHud(
            state = state,
            emitter = { event ->
              when (event) {
                StandardCameraHudEvents.PhotoCaptureTriggered -> {
                  scope.launch {
                    vm.capturePhoto(context) { bitmap ->
                      val file = File(dir, "shot-" + System.currentTimeMillis() + ".jpg")
                      withContext(Dispatchers.IO) {
                        dir.mkdirs()
                        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                      }
                      sink.photoSaved(file)
                    }
                  }
                }

                is StandardCameraHudEvents.VideoCaptureStarted -> {
                  val file = File(dir, "clip-" + System.currentTimeMillis() + ".mp4")
                  dir.mkdirs()
                  vm.startRecording(context, VideoOutput.FileOutput(file), event.isLocked) { result ->
                    if (result is VideoCaptureResult.Success) {
                      sink.videoSaved(file)
                    }
                  }
                }

                StandardCameraHudEvents.VideoCaptureStopped -> vm.stopRecording()
                StandardCameraHudEvents.VideoCaptureLocked -> vm.onEvent(CameraScreenEvents.LockRecording)
                StandardCameraHudEvents.RecordingPauseToggled -> vm.onEvent(CameraScreenEvents.ToggleRecordingPaused)
                StandardCameraHudEvents.SwitchCamera -> vm.onEvent(CameraScreenEvents.SwitchCamera(context))
                is StandardCameraHudEvents.SetZoomLevel -> vm.onEvent(CameraScreenEvents.LinearZoom(event.zoomLevel))
                is StandardCameraHudEvents.SetZoomRatio -> vm.onEvent(CameraScreenEvents.SetZoomRatio(event.zoomRatio))
                StandardCameraHudEvents.GalleryClick -> sink.galleryRequested()
                StandardCameraHudEvents.CloseClick -> sink.closeRequested()
                StandardCameraHudEvents.ToggleFlash -> vm.onEvent(CameraScreenEvents.NextFlashMode)
                StandardCameraHudEvents.ClearCaptureError -> vm.onEvent(CameraScreenEvents.ClearCaptureError)
                StandardCameraHudEvents.AudioPermissionRequired -> sink.audioPermissionNeeded()
                StandardCameraHudEvents.ToggleMultiCapture -> Unit
              }
            },
            hasAudioPermission = {
              ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            },
            stringResources = StringResources(
              photoCaptureFailed = captureFailedText,
              photoProcessingFailed = processingFailedText
            )
          )
        }
      }
    }
  }

}
