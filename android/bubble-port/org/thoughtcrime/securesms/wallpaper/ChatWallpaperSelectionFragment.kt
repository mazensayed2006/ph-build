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
 * picker returns a URI, the bytes go straight into `WallpaperStorage` - the same place their own
 * flow ends - and the preview screen opens on the result. Everything else is theirs: the same
 * built-ins, the same storage, the same dimming, the same answer back as a fragment result.
 */

import android.net.Uri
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
import androidx.fragment.app.Fragment
import androidx.fragment.app.setFragmentResult
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.RecyclerView
import com.devicehealth.app.R
import org.thoughtcrime.securesms.util.SystemWindowInsetsSetter

class ChatWallpaperSelectionFragment : Fragment(R.layout.chat_wallpaper_selection_fragment) {

  companion object {
    const val REQUEST_KEY = "ChatWallpaperSelectionFragment.wallpaper_selected"
    const val RESULT_WALLPAPER = "wallpaper"

    private const val TAG = "ChatWallpaperSelection"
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
   * The picture, kept where their flow keeps it.
   *
   * The picker's grant is only good for this moment, so the bytes are read here and now and written
   * through `WallpaperStorage`, which is the one place a wallpaper picture lives in their model. The
   * preview screen opens on the result, and only its button keeps it.
   */
  private fun onPicturePicked(uri: Uri?) {
    if (uri == null) return

    val host = activity ?: return
    val context = host.applicationContext

    Thread {
      val wallpaper = try {
        context.contentResolver.openInputStream(uri)?.use { WallpaperStorage.save(it) }
      } catch (t: Throwable) {
        Log.w(TAG, "the picture could not be read", t)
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
}
