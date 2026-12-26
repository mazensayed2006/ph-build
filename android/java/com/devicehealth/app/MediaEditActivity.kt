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
import com.devicehealth.app.attach.MediaDiag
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.SolidColor
import org.signal.core.models.media.Media
import org.signal.core.ui.compose.LocalChatColorProvider
import org.signal.core.ui.compose.LocalDisplayNameProvider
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

  /** the phone's language, so a toast on an English phone is not Arabic */
  private fun ar(arabic: String, english: String): String =
    if (java.util.Locale.getDefault().language.startsWith("ar")) arabic else english

  companion object {
    const val EXTRA_PATH = "path"

    /* OURS: THE WHOLE PICK IN ONE EDITOR, NOT ONE EDITOR PER PICTURE.

       He put it exactly: «هو بيفتحلي كذا تاب محرر» - picking three pictures opened three editor
       screens, one after another, and each had to be confirmed on its own. Their screen already shows
       a batch: the pager pages through the selection and the summary pill counts "2 of 3". The host
       was the thing that opened it once per file.

       So the batch arrives here as a list, and the screen shows all of them with the first one
       focused. Their own "Add media" already appends to the same selection, which is the proof the
       screen carries more than one. */
    const val EXTRA_PATHS = "paths"

    /* The same bound our editor host uses (OurEditorModelBuilder.MAX_EDIT_DIMENSION), which is their
       own high-quality level for a photo. */
    private const val MAX_EDIT_DIMENSION = 4096

    /* Their maxAttachmentCount, which their flow hands the picker as maxSelection. */
    private const val MAX_SELECTION = 10
  }

  /* OURS: which conversation this editor is for.

     Their screen tints the send button with the chat's colour and puts the recipient's name on the
     first line of the pill above the picture - both read from `state.recipientId`. This host built
     the state without one, so the button fell back to their unbound placeholder colour
     (0xFF315FF4, ultramarine) and the pill lost its first line. One cause, two of the four things he
     reported about this screen. */
  private fun recipientNow(): org.thoughtcrime.securesms.recipients.Recipient? =
    try {
      com.devicehealth.app.chat.ChatPeer.recipientId()?.let { org.thoughtcrime.securesms.recipients.Recipient.resolved(it) }
    } catch (t: Throwable) {
      null
    }

  private lateinit var model: EditorModel
  private lateinit var media: Media
  private lateinit var controllers: ImageController.Container

  /* The screen's state lives on the activity, not inside the composition, because Add media comes back
     from the gallery through an activity result - a callback that has no composition to update. */
  private var state by mutableStateOf<MediaEditState?>(null)
  private var models = HashMap<Uri, EditorModel>()

  /* Their AlbumPlus raises NavigateToGallery, and their own flow answers it with the system photo
     picker. This is that answer. PickVisualMedia is the picker's own contract (Photos/Collections),
     and it hands back a grant this activity can read; GetContent stays as the fallback for a phone
     with no photo picker at all. */
  /* Their flow's limit is their own maxAttachmentCount (10), and the picker stays open while he
     selects, counting as he goes - that is the photo picker's own multi-select, so this is its
     multiple contract with their number, not a number of ours. */
  private val pickMedia = registerForActivityResult(
    androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia(MAX_SELECTION)
  ) { uris -> if (uris != null && uris.isNotEmpty()) addMedia(uris) else reportAdd(null, "picker returned nothing") }

  private val pickMediaLegacy = registerForActivityResult(
    androidx.activity.result.contract.ActivityResultContracts.GetContent()
  ) { uri -> if (uri != null) addMedia(listOf(uri)) else reportAdd(null, "legacy picker returned nothing") }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    /* a switched-off area closes before it builds anything (android/FEATURE-FLAGS.md) */
    if (FeatureFlags.guard(this, FeatureFlags.MEDIA_EDITOR)) {
      return
    }
    Recents.on(this)

    /* Their dependency objects, answered by us in one place (OurCameraWiring), exactly as the camera
       and the old editor already do - plus the media-send defaults their screen reads. This activity
       can be opened straight from the gallery, with neither of those having run yet. */
    OurCameraWiring.install(application)
    org.signal.mediasend.MediaSendDependencies.install(application)

    val fromList = intent.getStringArrayListExtra(EXTRA_PATHS).orEmpty()
    val paths = (if (fromList.isNotEmpty()) fromList else listOfNotNull(intent.getStringExtra(EXTRA_PATH)))
      .filter { it.isNotBlank() && File(it).exists() }
    if (paths.isEmpty()) {
      setResult(RESULT_CANCELED)
      finish()
      return
    }

    controllers = ImageController.Container()
    val batchMedia = ArrayList<Media>()
    val batchEditors = HashMap<Uri, EditorState>()
    var firstModel: EditorModel? = null
    var firstUri: Uri? = null
    for (each in paths) {
      try {
        val uri = Uri.fromFile(File(each))
        val built = OurEditorModelBuilder.forImage(uri, Color.BLACK)
        val m = readMedia(uri)
        models[uri] = built.model
        batchEditors[uri] = EditorState.Image(built.model)
        batchMedia.add(m)
        if (firstModel == null) {
          firstModel = built.model
          firstUri = uri
        }
      } catch (t: Throwable) {
        /* one unreadable file must not lose the rest of the batch */
        MediaDiag.step("edit.batch", "failed", "unreadable", -1L, "image/jpeg")
      }
    }
    val first = firstModel
    val firstAt = firstUri
    if (first == null || firstAt == null || batchMedia.isEmpty()) {
      setResult(RESULT_CANCELED)
      finish()
      return
    }
    model = first
    media = batchMedia.first()
    Trace.mark("edit.batch n=" + batchMedia.size)

    val recipient = recipientNow()
    val chatColor = try {
      val argb = recipient?.chatColors?.asSingleColor() ?: 0
      if (argb != 0) ComposeColor(argb) else ComposeColor(getColor(R.color.native_accent))
    } catch (t: Throwable) {
      ComposeColor(getColor(R.color.native_accent))
    }
    val recipientName = try { recipient?.getDisplayName(this).orEmpty() } catch (t: Throwable) { "" }

    state = MediaEditState(
      recipientId = recipient?.let { org.signal.mediasend.MediaRecipientId(it.id.toLong()) },
      selectedMedia = batchMedia,
      focusedMedia = batchMedia.first(),
      editorStateMap = batchEditors,
      sentMediaQuality = org.signal.core.models.media.SentMediaQuality.STANDARD,
      videoTranscodingTiers = emptyList()
    )

    setContent {
      val current = state ?: return@setContent
      val captionFocus = remember { FocusRequester() }

      /* Their app wraps every screen in their theme; so does the host, so their colours resolve. */
      /* OURS: their dark scheme, explicitly. This screen is a dark editor, and their theme's default
         follows the phone's night mode - on a phone in light mode it handed the icons their light
         scheme's onSurface (0xFF1B1B1D, near black) on our black bar. */
      SignalTheme(isDarkMode = true) {
      /* OURS: their message pill asks the host for the text field inside it (their
         LocalAddAMessageRowTextField exists for exactly this). Their own app injects its composer's
         field; we inject one bound to this screen's state, so what he types is the caption that goes
         out with the picture. Everything around the field - the pill, its emoji button, the shape and
         the colours - stays theirs. */
      CompositionLocalProvider(
        /* OURS: their screen asks the app for these two; nothing bound them, so the button took the
           preview colour and the name line had nothing to draw. */
        LocalChatColorProvider provides { _: Long -> remember { mutableStateOf(chatColor) } },
        LocalDisplayNameProvider provides { _: Long -> remember { mutableStateOf(recipientName) } },
        LocalAddAMessageRowTextField provides { placeholder, modifier ->
          val typed = state?.message?.toString().orEmpty()
          BasicTextField(
            value = typed,
            onValueChange = { typedNow -> state = (state ?: current).copy(message = typedNow) },
            /* OURS: the smiley in their row asks the host to open the keyboard on the caption, and
               that is the whole of what their emoji button does in this port - the field's own emoji
               key is the picker. Without a focus requester the request went nowhere. */
            modifier = modifier.focusRequester(captionFocus),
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
      /* OURS: their icons tint themselves with LocalContentColor, which nothing but a Surface
         provides - without one the value is plain black, which is exactly what he saw. Their app has
         a Surface at the root of every screen; this is that, in their dark onSurface (0xFFE2E1E5). */
      Surface(color = ComposeColor.Black, contentColor = MaterialTheme.colorScheme.onSurface) {
      Box(modifier = Modifier.fillMaxSize().background(ComposeColor.Black)) {
        MediaEditScreen(
          state = current,
          onEvent = { event ->
            when (event) {
              MediaEditScreenEvents.NavigateBack -> {
                setResult(RESULT_CANCELED)
                finish()
              }

              is MediaEditScreenEvents.AddMessageClick -> {
                /* their smiley (and the row itself) asks for the caption field: give it the caret */
                try { captionFocus.requestFocus() } catch (t: Throwable) { }
              }

              MediaEditScreenEvents.NextClick -> renderAndReturn(saveToGallery = false)

              MediaEditScreenEvents.SaveMedia -> renderAndReturn(saveToGallery = true)

              is MediaEditScreenEvents.SetMediaQuality -> {
                state = (state ?: current).copy(sentMediaQuality = event.quality)
              }

              is MediaEditScreenEvents.FocusedMediaChanged -> {
                /* the pager raises this when it settles on the added page: reading the live state here is what
                 keeps the added picture in the selection instead of snapping back to the first one */
                state = (state ?: current).copy(focusedMedia = event.media)
              }

              is MediaEditScreenEvents.NavigateToGallery -> {
                try {
                  pickMedia.launch(
                    androidx.activity.result.PickVisualMediaRequest(
                      androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly
                    )
                  )
                } catch (e: Exception) {
                  try { pickMediaLegacy.launch("image/*") } catch (e2: Exception) { reportAdd(null, "no picker") }
                }
              }

              is MediaEditScreenEvents.RemoveMedia -> {
                val live = state ?: current
                val left = live.selectedMedia.filter { it != event.media }
                models.remove(event.media.uri)
                if (left.isEmpty()) {
                  setResult(RESULT_CANCELED)
                  finish()
                } else {
                  state = live.copy(
                    selectedMedia = left,
                    focusedMedia = if (live.focusedMedia == event.media) left.first() else live.focusedMedia,
                    editorStateMap = live.editorStateMap - event.media.uri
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
  }

  /**
   * A picture chosen from the gallery, added to the selection the way their own flow adds one: a Media
   * of its own and an editor model behind it, with the screen moving focus to it.
   */
  /** Their order: the picks land in the selection in the order they were chosen, and the last one
   *  becomes the focused page, which is the page their pager settles on. */
  private fun addMedia(uris: List<Uri>) {
    var added = 0
    for (u in uris) { if (addOne(u)) added++ }
    reportAdd(state?.selectedMedia?.size ?: 0, if (added == 0) "nothing copied" else null)
  }

  private fun addOne(uri: Uri): Boolean {
    val current = state ?: return false
    try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (ignored: Exception) {}
    val local = copyToCache(uri) ?: return false
    val localUri = Uri.fromFile(local)
    return try {
      val built = OurEditorModelBuilder.forImage(localUri, Color.BLACK)
      models[localUri] = built.model
      val added = readMedia(localUri)
      val live = state ?: current

      state = live.copy(
        selectedMedia = live.selectedMedia + added,
        focusedMedia = added,
        editorStateMap = live.editorStateMap + (localUri to EditorState.Image(built.model))
      )
      MediaDiag.step("edit.add", "ok", "", local.length(), "image/jpeg")
      true
    } catch (e: Exception) {
      MediaDiag.step("edit.add", "failed", e.javaClass.simpleName)
      reportAdd(null, e.toString())
      false
    }
  }

  /* OURS, temporary: the add is the one step this host cannot prove from here, so it says out loud
     what happened until it is known to work on his phone. */
  private fun reportAdd(count: Int?, why: String?) {
    val msg = if (count != null) ar("أضيفت — الصور: $count", "Added - $count photo(s)") else ar("تعذّر إضافة الصورة: $why", "Could not add the photo: $why")
    Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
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
    /* EVERY PICTURE OF THE BATCH, RENDERED. The screen holds the whole selection, so Next has to hand
       back the whole selection: returning the focused page alone is what made a three-picture pick
       send one picture. A picture the screen has no model for goes as it was picked rather than
       disappearing. */
    val selection: List<Media> = state?.selectedMedia?.takeIf { it.isNotEmpty() } ?: listOf(media)
    val renderedPaths = ArrayList<String>()

    if (saveToGallery) {
      var saved = 0
      for (each in selection) {
        val m = models[each.uri] ?: model
        val bmp = try { m.render(this, RendererTypeface) } catch (t: Throwable) { null } ?: continue
        if (writeToGallery(bmp) != null) saved++
      }
      Toast.makeText(
        this,
        if (saved > 0) ar("تم الحفظ في المعرض", "Saved to the gallery") else ar("تعذر الحفظ", "Could not save"),
        Toast.LENGTH_SHORT
      ).show()
      return
    }

    for ((index, each) in selection.withIndex()) {
      val m = models[each.uri] ?: model
      val bmp = try { m.render(this, RendererTypeface) } catch (t: Throwable) { null }
      if (bmp == null) {
        /* the file as it was picked: better an unedited picture than a missing one */
        val path = each.uri.path
        if (path != null && File(path).exists()) renderedPaths.add(path)
        MediaDiag.step("edit.render", "failed", "no-model", -1L, "image/jpeg")
        continue
      }
      val out = File(cacheDir, "edited-" + System.currentTimeMillis() + "-" + index + ".jpg")
      try {
        FileOutputStream(out).use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        renderedPaths.add(out.absolutePath)
      } catch (e: Exception) {
        MediaDiag.step("edit.render", "failed", "write:" + e.javaClass.simpleName, -1L, "image/jpeg")
        val path = each.uri.path
        if (path != null && File(path).exists()) renderedPaths.add(path)
      }
    }

    if (renderedPaths.isEmpty()) {
      MediaDiag.step("edit.render", "failed", "nothing-rendered")
      setResult(RESULT_CANCELED)
      finish()
      return
    }
    MediaDiag.step("edit.render", "ok", "", renderedPaths.size.toLong(), "image/jpeg")
    Trace.mark("edit.result n=" + renderedPaths.size)

    setResult(
      RESULT_OK,
      Intent()
        .putStringArrayListExtra(EXTRA_PATHS, renderedPaths)
        /* the single path stays for any caller that still reads one */
        .putExtra("path", renderedPaths.first())
        .putExtra("kind", "photo")
        /* the caption he typed in their pill, which our chat sends with the pictures */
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

  override fun onPause() {
    super.onPause()
    Recents.hide(this)
  }

  override fun onResume() {
    super.onResume()
    Recents.show(this)
  }
}
