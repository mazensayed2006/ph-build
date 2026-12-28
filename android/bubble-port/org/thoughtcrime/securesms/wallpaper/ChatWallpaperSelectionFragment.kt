/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.wallpaper

/*
 * OURS: their wallpaper picker, with the picture taken from the system picker.
 *
 * Their screen offers "Choose from photos" through `WallpaperImageSelectionContract`, which hands
 * the picture to their crop screen and only then keeps it. This app has no crop screen: the system
 * picker returns a URI, the bytes are prepared here, and they go into `WallpaperStorage` - the same
 * place their own flow ends - and the preview screen opens on the result. Everything else is
 * theirs: the same built-ins, the same storage, the same dimming, the same answer back as a
 * fragment result.
 *
 * OURS, 2026-12-25: the picture is prepared before it is stored, not stored as it arrived.
 *
 * Their crop screen did more than crop: it is what kept a wallpaper from being a twelve-megapixel
 * file that this screen then decodes, the preview decodes again and the conversation decodes a
 * third time. Without it, a file whose format the phone cannot decode was also stored happily and
 * then failed to draw on the one screen whose only job is to draw it. So the pick is decoded once
 * here - bounded, rotated the way the file asks, re-encoded to the type the wallpaper row declares -
 * and a picture that cannot be decoded is refused here, with the picker's own words, instead of
 * being kept and failing later.
 */

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.widget.Toolbar
import androidx.core.os.bundleOf
import androidx.core.view.WindowInsetsCompat
import androidx.exifinterface.media.ExifInterface
import androidx.fragment.app.Fragment
import androidx.fragment.app.setFragmentResult
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.RecyclerView
import com.devicehealth.app.R
import com.devicehealth.app.attach.MediaDiag
import org.thoughtcrime.securesms.util.SystemWindowInsetsSetter
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

class ChatWallpaperSelectionFragment : Fragment(R.layout.chat_wallpaper_selection_fragment) {

  companion object {
    const val REQUEST_KEY = "ChatWallpaperSelectionFragment.wallpaper_selected"
    const val RESULT_WALLPAPER = "wallpaper"

    private const val TAG = "ChatWallpaperSelection"

    /** The longest edge a wallpaper keeps, and the most bytes it is allowed to take. */
    private const val MAX_EDGE = 1440
    private const val MAX_BYTES = 900_000

    /** The type the wallpaper row already claims (`WallpaperAttachment`), so the file matches it. */
    @Suppress("DEPRECATION")
    private val WEBP_FORMAT: Bitmap.CompressFormat =
      if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
  }

  private val args: ChatWallpaperSelectionFragmentArgs by lazy {
    ChatWallpaperSelectionFragmentArgs.fromBundle(requireArguments())
  }

  private lateinit var viewModel: ChatWallpaperSelectionViewModel

  private val previewLauncher = registerForActivityResult(ChatWallpaperPreviewContract(), ::onPickResult)

  private val picturePicker = registerForActivityResult(ActivityResultContracts.GetContent(), ::onPicturePicked)

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    viewModel = ViewModelProvider(this, object : ViewModelProvider.Factory {
      override fun <T : ViewModel> create(modelClass: Class<T>): T {
        @Suppress("UNCHECKED_CAST")
        return ChatWallpaperSelectionViewModel(args.dimInDarkTheme) as T
      }
    }).get(ChatWallpaperSelectionViewModel::class.java)
  }

  override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
    val toolbar: Toolbar = view.findViewById(R.id.toolbar)
    val chooseFromPhotos: View = view.findViewById(R.id.chat_wallpaper_choose_from_photos)
    val recycler: RecyclerView = view.findViewById(R.id.chat_wallpaper_recycler)

    toolbar.layoutParams.height = ViewGroup.LayoutParams.WRAP_CONTENT
    SystemWindowInsetsSetter.attach(toolbar, viewLifecycleOwner, WindowInsetsCompat.Type.statusBars())

    recycler.clipToPadding = false
    SystemWindowInsetsSetter.attach(recycler, viewLifecycleOwner, WindowInsetsCompat.Type.navigationBars())

    toolbar.setTitle(R.string.preferences__chat_color_and_wallpaper)
    toolbar.setNavigationOnClickListener { findNavController().popBackStack() }

    chooseFromPhotos.setOnClickListener { picturePicker.launch("image/*") }

    /* the parameter is typed, not inferred: the holder's listener is an interface in this tree and a
       bare lambda against a nullable one is an inference failure, not a compile of the same shape */
    val adapter = ChatWallpaperSelectionAdapter(object : ChatWallpaperViewHolder.EventListener {
      override fun onClick(chatWallpaper: ChatWallpaper) {
        previewLauncher.launch(ChatWallpaperPreviewContract.Args(chatWallpaper, args.dimInDarkTheme))
      }
    })

    recycler.adapter = adapter

    viewModel.wallpapers.observe(viewLifecycleOwner) { wallpapers ->
      adapter.submitList(wallpapers)
    }
  }

  override fun onResume() {
    super.onResume()
    viewModel.refreshWallpaper()
  }

  private fun onPickResult(result: ChatWallpaperPickResult) {
    when (result) {
      ChatWallpaperPickResult.Cancelled -> Unit
      is ChatWallpaperPickResult.Confirmed -> {
        setFragmentResult(REQUEST_KEY, bundleOf(RESULT_WALLPAPER to result.wallpaper))
        findNavController().popBackStack()
      }
    }
  }

  /**
   * The picture, kept where their flow keeps it - after it has been made into a wallpaper.
   *
   * The picker's grant is only good for this moment, so the bytes are read here and now, prepared by
   * [preparePicture] and written through `WallpaperStorage`, which is the one place a wallpaper
   * picture lives in their model. The preview screen opens on the result, and only its button keeps
   * it.
   */
  private fun onPicturePicked(uri: Uri?) {
    if (uri == null) return

    val host = activity ?: return
    val context = host.applicationContext

    Thread {
      val wallpaper = try {
        WallpaperStorage.save(preparePicture(context, uri))
      } catch (t: Throwable) {
        Log.w(TAG, "the picture could not be read", t)
        /* the reason the picker's picture could not be prepared, in the row the report reads */
        MediaDiag.step("wp.prepare.failed", "failed", t.javaClass.simpleName + ": " + (t.message ?: ""))
        null
      }

      host.runOnUiThread {
        if (host.isFinishing || host.isDestroyed) return@runOnUiThread

        if (wallpaper == null) {
          Toast.makeText(host, R.string.ChatWallpaperSelectionFragment__picture_unusable, Toast.LENGTH_SHORT).show()
        } else {
          previewLauncher.launch(ChatWallpaperPreviewContract.Args(wallpaper, args.dimInDarkTheme))
        }
      }
    }.start()
  }

  /**
   * OURS: the picked file, as a wallpaper - bounded, upright, and in one known format.
   *
   * Throws when the file is not a picture this phone can decode, which is the answer the picker needs
   * before anything is stored. The three streams are three reads of the same uri on purpose: reading
   * the header consumes it, and the grant is still good while this screen is up.
   */
  private fun preparePicture(context: Context, uri: Uri): InputStream {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("not a picture")

    val options = BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight) }
    val decoded = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
      ?: throw IOException("the picture could not be decoded")

    val rotated = rotate(decoded, orientation(context, uri))
    val scaled = scaleDown(rotated, MAX_EDGE)
    val bytes = encode(scaled)

    if (scaled !== rotated) scaled.recycle()
    if (rotated !== decoded) rotated.recycle()
    decoded.recycle()

    return ByteArrayInputStream(bytes)
  }

  /** The largest power of two that still leaves the long edge at or above [MAX_EDGE]. */
  private fun sampleSize(width: Int, height: Int): Int {
    val longest = maxOf(width, height)
    var sample = 1
    while (longest / (sample * 2) >= MAX_EDGE) sample *= 2
    return sample
  }

  private fun scaleDown(bitmap: Bitmap, edge: Int): Bitmap {
    val longest = maxOf(bitmap.width, bitmap.height)
    if (longest <= edge) return bitmap

    val ratio = edge.toFloat() / longest
    val width = (bitmap.width * ratio).toInt().coerceAtLeast(1)
    val height = (bitmap.height * ratio).toInt().coerceAtLeast(1)
    return Bitmap.createScaledBitmap(bitmap, width, height, true)
  }

  /** What the file says about which way up it is; a file that says nothing is upright. */
  private fun orientation(context: Context, uri: Uri): Int {
    return try {
      context.contentResolver.openInputStream(uri)?.use {
        ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
      } ?: ExifInterface.ORIENTATION_NORMAL
    } catch (t: Throwable) {
      Log.w(TAG, "the picture's orientation could not be read", t)
      ExifInterface.ORIENTATION_NORMAL
    }
  }

  private fun rotate(bitmap: Bitmap, orientation: Int): Bitmap {
    val matrix = Matrix()
    when (orientation) {
      ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
      ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
      ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
      ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
      ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
      ExifInterface.ORIENTATION_TRANSPOSE -> {
        matrix.postRotate(90f)
        matrix.postScale(-1f, 1f)
      }
      ExifInterface.ORIENTATION_TRANSVERSE -> {
        matrix.postRotate(270f)
        matrix.postScale(-1f, 1f)
      }
      else -> return bitmap
    }

    return try {
      Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    } catch (t: Throwable) {
      Log.w(TAG, "the picture could not be turned the right way up", t)
      bitmap
    }
  }

  private fun encode(bitmap: Bitmap): ByteArray {
    var quality = 85
    var bytes = compress(bitmap, quality)

    while (bytes.size > MAX_BYTES && quality > 55) {
      quality -= 10
      bytes = compress(bitmap, quality)
    }

    return bytes
  }

  private fun compress(bitmap: Bitmap, quality: Int): ByteArray {
    val out = ByteArrayOutputStream()
    bitmap.compress(WEBP_FORMAT, quality, out)
    return out.toByteArray()
  }
}
