/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.mediaviewer

import android.animation.ValueAnimator
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.transition.Fade
import android.view.View
import android.view.ViewGroup.LayoutParams
import android.view.WindowManager
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.viewModels
import androidx.annotation.RequiresApi
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.ComposeView
import androidx.core.app.ShareCompat
import androidx.core.transition.addListener
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.animation.PathInterpolatorCompat
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.google.android.material.shape.ShapeAppearanceModel
import com.google.android.material.transition.platform.MaterialContainerTransform
import com.google.android.material.transition.platform.MaterialContainerTransformSharedElementCallback
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.signal.core.ui.compose.CollectActions
import org.signal.core.ui.compose.DragToDismissState
import org.signal.core.ui.compose.theme.SignalTheme
import org.signal.core.util.logging.Log
import org.signal.mediaviewer.MediaViewerAction
import org.signal.mediaviewer.MediaViewerEvent
import org.signal.mediaviewer.MediaViewerScreen
import org.signal.mediaviewer.MediaViewerState
import com.devicehealth.app.R
import org.thoughtcrime.securesms.attachments.AttachmentSaver
import org.thoughtcrime.securesms.components.settings.app.AppSettingsActivity
import org.thoughtcrime.securesms.components.voice.VoiceNoteMediaController
import org.thoughtcrime.securesms.components.voice.VoiceNoteMediaControllerOwner
import org.thoughtcrime.securesms.mediapreview.MediaIntentFactory
import org.thoughtcrime.securesms.mediapreview.MediaPreviewCache
import org.thoughtcrime.securesms.mediapreview.RecycledBitmapGuardDrawable
import org.thoughtcrime.securesms.mediasend.MediaSendLauncher
import org.thoughtcrime.securesms.mms.PartAuthority
import org.thoughtcrime.securesms.sharing.v2.ShareActivity
import org.thoughtcrime.securesms.util.SaveAttachmentUtil
import org.thoughtcrime.securesms.util.WindowUtil
import kotlin.math.roundToInt

/**
 * Hosts [MediaViewerScreen] and owns everything window-level: the shared element transition, the HDR
 * window color mode, and system bar visibility.
 */
class MediaViewerActivity : androidx.appcompat.app.AppCompatActivity(), VoiceNoteMediaControllerOwner {

  override lateinit var voiceNoteMediaController: VoiceNoteMediaController

  /**
   * The one extra this screen reads: [MediaIntentFactory]'s `args` (`MediaPreviewArgs`), written by
   * `MediaIntentFactory.create`. Null when it is absent or unreadable, and then the screen closes
   * instead of throwing: an activity that dies at create takes the whole app with it, and a viewer
   * with nothing to show is not a crash worth having.
   */
  private val argsOrNull: MediaIntentFactory.MediaPreviewArgs? by lazy {
    try {
      intent.extras?.let { MediaIntentFactory.requireArguments(it) }
    } catch (t: Throwable) {
      Log.w(TAG, "no MediaIntentFactory \"args\" extra; the viewer has nothing to open", t)
      null
    }
  }

  private val args: MediaIntentFactory.MediaPreviewArgs
    get() = requireNotNull(argsOrNull) { "the viewer was opened without its args" }
  private val viewModel: MediaViewerViewModel by viewModels { MediaViewerViewModel.Factory(args, hasSharedElementTransition) }
  private val dismissState = DragToDismissState()

  private lateinit var transitionImageView: ImageView
  private lateinit var backgroundScrim: View

  private var hasSharedElementTransition = false

  private var hdrHeadroomAnimator: ValueAnimator? = null
  private var currentHdrHeadroom: Float = SDR_HDR_HEADROOM

  /* OURS: their base class is PassphraseRequiredActivity, and its onCreate routes the screen by
     application state before it draws anything: the first branch is
     "if (!MasterSecretUtil.isPassphraseInitialized(this)) return STATE_CREATE_PASSPHRASE", so this
     screen - the one that opens when he taps a photo - would have opened a passphrase-creation
     screen instead. This app has a PIN, not a passphrase, and its chat screen does not sit on that
     base class either. So the viewer is a plain activity: same screen, same arguments, no gate. */
  override fun onCreate(savedInstanceState: Bundle?) {
    com.devicehealth.app.Perf.screen(this, "nav.viewer")
    com.devicehealth.app.Trace.mark("media.viewer")

    /* no arguments, no screen: finish before the view model or the window touches `args` */
    if (argsOrNull == null) {
      com.devicehealth.app.Trace.mark("media.viewer.no-args")
      finish()
      return
    }

    hasSharedElementTransition = MediaPreviewCache.drawable != null && !args.skipSharedElementTransition
    if (hasSharedElementTransition) {
      val originalCorners = ShapeAppearanceModel.Builder()
        .setTopLeftCornerSize(args.sharedElementArgs.topLeft)
        .setTopRightCornerSize(args.sharedElementArgs.topRight)
        .setBottomRightCornerSize(args.sharedElementArgs.bottomRight)
        .setBottomLeftCornerSize(args.sharedElementArgs.bottomLeft)
        .build()

      val fullBleedCorners = ShapeAppearanceModel.builder().setAllCornerSizes(0f).build()

      setEnterSharedElementCallback(MaterialContainerTransformSharedElementCallback())
      window.sharedElementsUseOverlay = false
      window.sharedElementEnterTransition = buildContainerTransform(startShape = originalCorners, endShape = fullBleedCorners, isEnter = true)
      // Unlike the enter transform, the return transform must not hide the pager, which keeps the media on screen during the fade.
      window.sharedElementReturnTransition = buildContainerTransform(startShape = fullBleedCorners, endShape = originalCorners, isEnter = false)

      window.enterTransition = Fade().apply {
        duration = TRANSITION_DURATION_MS
        interpolator = TRANSITION_INTERPOLATOR
      }
    }

    super.onCreate(savedInstanceState)
    setContentView(R.layout.media_viewer_activity)

    WindowCompat.setDecorFitsSystemWindows(window, false)
    if (Build.VERSION.SDK_INT >= 28) {
      window.attributes.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
    }

    transitionImageView = findViewById(R.id.transition_image_view)
    backgroundScrim = findViewById(R.id.background_scrim)
    initializeTransitionImage()

    if (Build.VERSION.SDK_INT >= 35) {
      initializeWindowColorMode()
      collectHdrChanges()
    }

    voiceNoteMediaController = VoiceNoteMediaController(this, false)

    WindowUtil.setLightStatusBarFromTheme(this)
    WindowUtil.setLightNavigationBarFromTheme(this)

    findViewById<ComposeView>(R.id.compose_view).setContent {
      /* their viewer is a black screen; the theme is pinned dark for the same reason the editor's is
         - the phone's night mode must not decide the colour of text on black */
      SignalTheme(isDarkMode = true) {
        val state by viewModel.state.collectAsStateWithLifecycle()

        CollectActions(viewModel.actions) { handleAction(it) }

        LaunchedEffect(state.chromeVisible) {
          val controller = WindowInsetsControllerCompat(window, window.decorView)
          controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
          if (state.chromeVisible) {
            controller.show(WindowInsetsCompat.Type.systemBars())
          } else {
            controller.hide(WindowInsetsCompat.Type.systemBars())
          }
        }

        LaunchedEffect(Unit) {
          snapshotFlow { dismissState.progress }.collect { backgroundScrim.alpha = 1f - it }
        }

        MediaViewerScreen(
          state = state,
          onEvent = viewModel::onEvent,
          dismissState = dismissState
        )
      }
    }
  }

  private fun buildContainerTransform(startShape: ShapeAppearanceModel, endShape: ShapeAppearanceModel, isEnter: Boolean): MaterialContainerTransform {
    return MaterialContainerTransform().apply {
      addTarget(SHARED_ELEMENT_TRANSITION_NAME)
      drawingViewId = R.id.transition_container
      startShapeAppearanceModel = startShape
      endShapeAppearanceModel = endShape
      duration = TRANSITION_DURATION_MS
      interpolator = TRANSITION_INTERPOLATOR
      scrimColor = Color.TRANSPARENT
      addListener(
        onStart = {
          transitionImageView.alpha = 1f
          if (isEnter) {
            viewModel.onEvent(MediaViewerEvent.SharedAnimationChanged(true))
          }
        },
        onEnd = {
          if (isEnter) {
            viewModel.onEvent(MediaViewerEvent.SharedAnimationChanged(false))
          }
        }
      )
    }
  }

  private fun initializeTransitionImage() {
    val cacheDrawable = MediaPreviewCache.drawable?.let { RecycledBitmapGuardDrawable(it) }
    if (cacheDrawable != null && !args.skipSharedElementTransition) {
      val bounds = cacheDrawable.bounds
      val aspectRatio = bounds.width().toFloat() / bounds.height()
      val screenRatio = resources.displayMetrics.widthPixels.toFloat() / resources.displayMetrics.heightPixels
      if (aspectRatio > screenRatio) {
        transitionImageView.updateLayoutParams<LayoutParams> {
          width = LayoutParams.MATCH_PARENT
        }
      } else {
        transitionImageView.updateLayoutParams<LayoutParams> {
          height = LayoutParams.MATCH_PARENT
        }
      }

      val originalCallback = cacheDrawable.callback
      transitionImageView.setImageDrawable(cacheDrawable)
      cacheDrawable.callback = originalCallback

      lifecycleScope.launch {
        var hasMediaBeenReady = false
        viewModel.state
          .map { it.isInSharedAnimation to it.loadState }
          .distinctUntilChanged()
          .collect { (isInSharedAnimation, loadState) ->
            if (loadState == MediaViewerState.LoadState.MEDIA_READY) {
              hasMediaBeenReady = true
            }
            if (!isInSharedAnimation && hasMediaBeenReady) {
              transitionImageView.clearAnimation()
              transitionImageView.animate()
                .setInterpolator(TRANSITION_INTERPOLATOR)
                .setDuration(TRANSITION_IMAGE_FADE_DURATION_MS)
                .alpha(0f)
            }
          }
      }
    } else {
      transitionImageView.visibility = View.INVISIBLE
      viewModel.onEvent(MediaViewerEvent.SharedAnimationChanged(false))
    }
  }

  /**
   * The window commits to an HDR color mode up front, while it has yet to draw a frame: changing
   * the color mode on a visible window rebuilds its surface, which flashes. HDR is then
   * enabled and disabled per page purely via the desired headroom.
   */
  @RequiresApi(35)
  private fun initializeWindowColorMode() {
    if (!isDisplayHdrCapable()) {
      return
    }
    window.colorMode = ActivityInfo.COLOR_MODE_HDR
    window.desiredHdrHeadroom = SDR_HDR_HEADROOM
  }

  @RequiresApi(35)
  private fun collectHdrChanges() {
    if (window.colorMode != ActivityInfo.COLOR_MODE_HDR) {
      return
    }
    lifecycleScope.launch {
      viewModel.state
        .map { it.shouldRenderHdr }
        .distinctUntilChanged()
        .collect { wantHdr ->
          Log.i(TAG, "Changing desired HDR headroom. hdr=$wantHdr")
          animateHdrHeadroom(if (wantHdr) MIXED_CONTENT_HDR_HEADROOM else SDR_HDR_HEADROOM)
        }
    }
  }

  /**
   * Eases headroom changes in after the crossfade settles. A step change makes the compositor remap the
   * whole window at once, which reads as a brightness flash.
   */
  @RequiresApi(35)
  private fun animateHdrHeadroom(target: Float) {
    hdrHeadroomAnimator?.cancel()
    hdrHeadroomAnimator = ValueAnimator.ofFloat(currentHdrHeadroom, target).apply {
      val rampingUp = target > currentHdrHeadroom
      startDelay = if (rampingUp) HDR_RAMP_DELAY_MS else 0L
      duration = if (rampingUp) HDR_RAMP_UP_DURATION_MS else HDR_RAMP_DOWN_DURATION_MS
      addUpdateListener {
        currentHdrHeadroom = it.animatedValue as Float
        window.desiredHdrHeadroom = currentHdrHeadroom
      }
      start()
    }
  }

  private fun handleAction(action: MediaViewerAction) {
    when (action) {
      MediaViewerAction.Finish -> {
        finish()
      }
      MediaViewerAction.FinishAfterTransition -> {
        transitionImageView.updateLayoutParams<LayoutParams> {
          width = (transitionImageView.width * dismissState.scale).roundToInt()
          height = (transitionImageView.height * dismissState.scale).roundToInt()
        }
        transitionImageView.translationX = dismissState.offsetX
        transitionImageView.translationY = dismissState.offsetY
        finishAfterTransition()
      }
      MediaViewerAction.FinishAfterDragDismiss -> {
        finish()
        overridePendingTransition(0, 0)
      }
      is MediaViewerAction.ShowToast -> {
        Toast.makeText(this, action.messageResId, Toast.LENGTH_LONG).show()
      }
      is MediaViewerAction.ShareMedia -> {
        share(action.uri, action.contentType)
      }
      is MediaViewerAction.ShowForwardSheet -> {
        /* The forward sheet is ported but parked: it needs the conversation list adapters first.
           Nothing is shown rather than showing a sheet that cannot pick a chat. */
        Toast.makeText(this, R.string.MediaViewerActivity__forward_not_available, Toast.LENGTH_SHORT).show()
      }
      is MediaViewerAction.SaveMedia -> {
        val saveAttachment = SaveAttachmentUtil.SaveAttachment(
          uri = action.uri,
          contentType = action.contentType,
          date = action.date,
          fileName = null
        )
        lifecycleScope.launch {
          AttachmentSaver(AttachmentSaver.ActivityHost(this@MediaViewerActivity)).saveAttachments(setOf(saveAttachment))
        }
      }
      is MediaViewerAction.OpenEditor -> {
        startActivity(MediaSendLauncher.editor(context = this, media = listOf(action.media)))
      }
      is MediaViewerAction.JumpToMessage -> {
        finish()
        startActivity(action.intent)
      }
      MediaViewerAction.PauseVoiceNotes -> {
        voiceNoteMediaController.pausePlayback()
      }
      MediaViewerAction.OpenStorageSettings -> {
        startActivity(AppSettingsActivity.manageStorage(this))
      }
    }
  }

  private fun share(uri: Uri, contentType: String?) {
    val publicUri = PartAuthority.getAttachmentPublicUri(uri)
    val mimeType = Intent.normalizeMimeType(contentType)
    val shareIntent = ShareCompat.IntentBuilder(this)
      .setStream(publicUri)
      .setType(mimeType)
      .createChooserIntent()
      .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

    if (Build.VERSION.SDK_INT < 34) {
      shareIntent.putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(this, ShareActivity::class.java)))
    }

    try {
      startActivity(shareIntent)
    } catch (e: ActivityNotFoundException) {
      Log.w(TAG, "No activity existed to share the media.", e)
      Toast.makeText(this, R.string.MediaPreviewActivity_cant_find_an_app_able_to_share_this_media, Toast.LENGTH_LONG).show()
    }
  }

  override fun onPause() {
    super.onPause()
    MediaPreviewCache.drawable = null
  }

  override fun onDestroy() {
    hdrHeadroomAnimator?.cancel()
    super.onDestroy()
  }

  override fun finish() {
    super.finish()
    overridePendingTransition(R.anim.stationary, R.anim.slide_fade_to_bottom)
  }

  override fun finishAfterTransition() {
    if (viewModel.shouldFinishAfterTransition()) {
      super.finishAfterTransition()
    } else {
      super.finish()
    }
  }

  @RequiresApi(34)
  private fun isDisplayHdrCapable(): Boolean {
    return try {
      display?.isHdrSdrRatioAvailable == true
    } catch (e: Exception) {
      Log.w(TAG, "Unable to query display HDR capability.", e)
      false
    }
  }

  companion object {
    private val TAG = Log.tag(MediaViewerActivity::class)

    const val SHARED_ELEMENT_TRANSITION_NAME = "thumb"

    private const val TRANSITION_DURATION_MS = 250L
    private const val TRANSITION_IMAGE_FADE_DURATION_MS = 200L
    private val TRANSITION_INTERPOLATOR = PathInterpolatorCompat.create(0.17f, 0.17f, 0f, 1f)

    /** Google's published "mixed content, mostly HDR" headroom. The viewer keeps SDR chrome in the same window. */
    private const val MIXED_CONTENT_HDR_HEADROOM = 3f

    /** A headroom ratio of 1 clamps rendering to SDR white, so SDR pages look identical to a default color mode window. */
    private const val SDR_HDR_HEADROOM = 1f

    /** Holds HDR back until the media crossfade ([TRANSITION_IMAGE_FADE_DURATION_MS]) has finished. */
    private const val HDR_RAMP_DELAY_MS = 300L

    private const val HDR_RAMP_UP_DURATION_MS = 800L

    /** Dropping to SDR happens on page changes, so it needs to keep up with a swipe. */
    private const val HDR_RAMP_DOWN_DURATION_MS = 250L
  }
}
