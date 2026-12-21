package com.devicehealth.app

/*
 * OURS, not theirs.
 *
 * The host for their Edit screen (org.signal.mediasend.screens.edit.MediaEditScreen). Every pixel on
 * it is theirs: the pager, the image editor toolbar with its five buttons, the crop/rotate and draw
 * surfaces, the summary pill, the selected-media rail. This file answers only what their own
 * MediaSendFlowViewModel and MediaSendActivity answer for them in their app - the state the screen
 * renders, and what happens when it asks to move on.
 *
 * Their send flow is NOT ported: our chat owns sending. So Next returns the rendered picture to
 * whoever opened this screen, exactly as our old editor host does.
 */

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.SolidColor
import org.signal.core.models.media.Media
import org.signal.core.ui.compose.theme.SignalTheme
import org.signal.imageeditor.core.RendererContext
import org.signal.imageeditor.core.model.EditorModel
import org.signal.mediasend.EditorState
import org.signal.mediasend.screens.edit.ImageController
import org.signal.mediasend.screens.edit.MediaEditScreen
import org.signal.mediasend.screens.edit.MediaEditScreenEvents
import org.signal.mediasend.screens.edit.MediaEditState
import org.signal.mediasend.screens.edit.LocalAddAMessageRowTextField
import java.io.File
import java.io.FileOutputStream

class MediaEditActivity : ComponentActivity() {

  companion object {
    const val EXTRA_PATH = "path"

    /* The same bound our editor host uses (OurEditorModelBuilder.MAX_EDIT_DIMENSION), which is their
       own high-quality level for a photo. */
    private const val MAX_EDIT_DIMENSION = 4096
  }

  private lateinit var model: EditorModel
  private lateinit var media: Media
  private lateinit var controllers: ImageController.Container

  /* The screen's state lives on the activity, not inside the composition, because Add media comes back
     from the gallery through an activity result - a callback that has no composition to update. */
  private var state by mutableStateOf<MediaEditState?>(null)
  private var models = HashMap<Uri, EditorModel>()

  private val pickMedia = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { uri ->
    if (uri != null) addMedia(uri)
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    /* Their dependency objects, answered by us in one place (OurCameraWiring), exactly as the camera
       and the old editor already do - plus the media-send defaults their screen reads. This activity
       can be opened straight from the gallery, with neither of those having run yet. */
    OurCameraWiring.install(application)
    org.signal.mediasend.MediaSendDependencies.install(application)

    val path = intent.getStringExtra(EXTRA_PATH)
    if (path == null || !File(path).exists()) {
      setResult(RESULT_CANCELED)
      finish()
      return
    }

    val sourceUri = Uri.fromFile(File(path))
    val built = OurEditorModelBuilder.forImage(sourceUri, Color.BLACK)
    model = built.model
    media = readMedia(sourceUri)
    controllers = ImageController.Container()
    models[sourceUri] = model

    state = MediaEditState(
      selectedMedia = listOf(media),
      focusedMedia = media,
      editorStateMap = mapOf(sourceUri to EditorState.Image(model)),
      sentMediaQuality = org.signal.core.models.media.SentMediaQuality.STANDARD,
      videoTranscodingTiers = emptyList()
    )

    setContent {
      val current = state ?: return@setContent

      /* Their app wraps every screen in their theme; so does the host, so their colours resolve. */
      SignalTheme {
      /* OURS: their message pill asks the host for the text field inside it (their
         LocalAddAMessageRowTextField exists for exactly this). Their own app injects its composer's
         field; we inject one bound to this screen's state, so what he types is the caption that goes
         out with the picture. Everything around the field - the pill, its emoji button, the shape and
         the colours - stays theirs. */
      CompositionLocalProvider(
        LocalAddAMessageRowTextField provides { placeholder, modifier ->
          val typed = state?.message?.toString().orEmpty()
          BasicTextField(
            value = typed,
            onValueChange = { typedNow -> state = (state ?: current).copy(message = typedNow) },
            modifier = modifier,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            decorationBox = { inner ->
              if (typed.isEmpty()) {
                Text(
                  text = placeholder?.toString().orEmpty(),
                  style = MaterialTheme.typography.bodyLarge,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1
                )
              }
              inner()
            }
          )
        }
      ) {
      Box(modifier = Modifier.fillMaxSize().background(ComposeColor.Black)) {
        MediaEditScreen(
          state = current,
          onEvent = { event ->
            when (event) {
              MediaEditScreenEvents.NavigateBack -> {
                setResult(RESULT_CANCELED)
                finish()
              }

              MediaEditScreenEvents.NextClick -> renderAndReturn(saveToGallery = false)

              MediaEditScreenEvents.SaveMedia -> renderAndReturn(saveToGallery = true)

              is MediaEditScreenEvents.SetMediaQuality -> {
                state = current.copy(sentMediaQuality = event.quality)
              }

              is MediaEditScreenEvents.FocusedMediaChanged -> {
                state = current.copy(focusedMedia = event.media)
              }

              is MediaEditScreenEvents.NavigateToGallery -> pickMedia.launch("image/*")

              is MediaEditScreenEvents.RemoveMedia -> {
                val left = current.selectedMedia.filter { it != event.media }
                models.remove(event.media.uri)
                if (left.isEmpty()) {
                  setResult(RESULT_CANCELED)
                  finish()
                } else {
                  state = current.copy(
                    selectedMedia = left,
                    focusedMedia = if (current.focusedMedia == event.media) left.first() else current.focusedMedia,
                    editorStateMap = current.editorStateMap - event.media.uri
                  )
                }
              }

              /* Their screen keeps the rest of the send flow's concerns - a message row, stickers,
                 scheduling, view-once, the gallery rail. Our chat owns all of those, so the screen is
                 given no way to raise them: the corresponding buttons are not shown for a single
                 picture with no send flow behind it. */
              else -> Unit
            }
          },
          imageControllers = controllers
        )
      }
      }
      }
    }
  }

  /**
   * A picture chosen from the gallery, added to the selection the way their own flow adds one: a Media
   * of its own and an editor model behind it, with the screen moving focus to it.
   */
  private fun addMedia(uri: Uri) {
    val current = state ?: return
    val local = copyToCache(uri) ?: return
    val localUri = Uri.fromFile(local)
    val built = OurEditorModelBuilder.forImage(localUri, Color.BLACK)
    models[localUri] = built.model
    val added = readMedia(localUri)

    state = current.copy(
      selectedMedia = current.selectedMedia + added,
      focusedMedia = added,
      editorStateMap = current.editorStateMap + (localUri to EditorState.Image(built.model))
    )
  }

  private fun copyToCache(uri: Uri): File? {
    return try {
      val out = File(cacheDir, "picked-" + System.currentTimeMillis() + ".jpg")
      contentResolver.openInputStream(uri)?.use { input -> out.outputStream().use { input.copyTo(it) } }
      if (out.length() > 0) out else null
    } catch (e: Exception) {
      null
    }
  }

  /** Their model renders the picture with every edit in it; ours only chooses where it lands. */
  private fun renderAndReturn(saveToGallery: Boolean) {
    val rendered: Bitmap = model.render(this, RendererTypeface) ?: run {
      setResult(RESULT_CANCELED)
      finish()
      return
    }

    if (saveToGallery) {
      val uri = writeToGallery(rendered)
      Toast.makeText(
        this,
        if (uri != null) "تم الحفظ في المعرض" else "تعذر الحفظ",
        Toast.LENGTH_SHORT
      ).show()
      return
    }

    val out = File(cacheDir, "edited-" + System.currentTimeMillis() + ".jpg")
    try {
      FileOutputStream(out).use { rendered.compress(Bitmap.CompressFormat.JPEG, 95, it) }
    } catch (e: Exception) {
      setResult(RESULT_CANCELED)
      finish()
      return
    }

    setResult(
      RESULT_OK,
      Intent()
        .putExtra("path", out.absolutePath)
        .putExtra("kind", "photo")
        /* the caption he typed in their pill, which our chat sends with the picture */
        .putExtra("caption", state?.message?.toString().orEmpty())
    )
    finish()
  }

  private fun writeToGallery(bitmap: Bitmap): Uri? {
    return try {
      val name = "device-health-" + System.currentTimeMillis() + ".jpg"
      val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, name)
        put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
        if (Build.VERSION.SDK_INT >= 29) {
          put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Device Health")
        }
      }
      val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
      if (uri == null) return null
      contentResolver.openOutputStream(uri)?.use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
      uri
    } catch (e: Exception) {
      null
    }
  }

  /** The Media their screen expects for a single picture on disk. */
  private fun readMedia(uri: Uri): Media {
    val file = File(uri.path!!)
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    try {
      BitmapFactory.decodeFile(file.absolutePath, options)
    } catch (ignored: Throwable) {
    }
    var width = options.outWidth.coerceAtLeast(1)
    var height = options.outHeight.coerceAtLeast(1)
    val longest = maxOf(width, height)
    if (longest > MAX_EDIT_DIMENSION) {
      val scale = MAX_EDIT_DIMENSION / longest.toFloat()
      width = (width * scale).toInt().coerceAtLeast(1)
      height = (height * scale).toInt().coerceAtLeast(1)
    }

    return Media(
      uri = uri,
      contentType = "image/jpeg",
      date = file.lastModified(),
      width = width,
      height = height,
      size = file.length(),
      duration = 0L,
      isBorderless = false,
      isVideoGif = false,
      bucketId = null,
      caption = null,
      transformProperties = null,
      fileName = file.name
    )
  }

  /** Their renderer wants a typeface provider; our app has no custom fonts, so the default. */
  private object RendererTypeface : RendererContext.TypefaceProvider {
    override fun getSelectedTypeface(
      context: Context,
      renderer: org.signal.imageeditor.core.Renderer,
      invalidate: RendererContext.Invalidate
    ): android.graphics.Typeface = android.graphics.Typeface.DEFAULT
  }
}
