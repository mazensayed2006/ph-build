/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.wallpaper

/*
 * OURS: their combined screen - the preview, the chat colour, the wallpaper, and the two resets.
 *
 * Their layout draws the preview out of their own pieces (a portrait, two bubbles and their
 * colorizer) and their file keeps a `RecipientId` to decide whose portrait it is. The ported preview
 * view this app already ships does the same job from one object - the wallpaper behind, the bubbles
 * in the chat colour - so the preview here is that view, and the rows below it are theirs in their
 * order: Chat color, Reset chat color, Set wallpaper, Dark mode dims wallpaper, Reset wallpaper.
 *
 * The two screens it leads to are their screens: the colour grid (already in this tree) and the
 * wallpaper picker (ChatWallpaperSelectionFragment), which hands its answer back as a fragment
 * result the way theirs does.
 */

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.widget.SwitchCompat
import androidx.appcompat.widget.Toolbar
import androidx.core.os.BundleCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.Navigation
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.devicehealth.app.R
import org.thoughtcrime.securesms.conversation.colors.ui.ChatColorPreviewView
import org.thoughtcrime.securesms.util.SystemWindowInsetsSetter
import org.thoughtcrime.securesms.util.navigation.safeNavigate

class ChatWallpaperFragment : Fragment(R.layout.chat_wallpaper_fragment) {

  private lateinit var viewModel: ChatWallpaperViewModel
  private var dimInNightMode: SwitchCompat? = null
  private var settingDimFromViewModel = false

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    viewModel = ViewModelProvider(this, ViewModelProvider.NewInstanceFactory())
      .get(ChatWallpaperViewModel::class.java)

    parentFragmentManager.setFragmentResultListener(
      ChatWallpaperSelectionFragment.REQUEST_KEY,
      this
    ) { _, result ->
      viewModel.setWallpaper(BundleCompat.getParcelable(result, ChatWallpaperSelectionFragment.RESULT_WALLPAPER, ChatWallpaper::class.java))
      viewModel.saveWallpaperSelection()
    }
  }

  override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
    val toolbar: Toolbar = view.findViewById(R.id.toolbar)
    val preview: ChatColorPreviewView = view.findViewById(R.id.preview)
    /* the row, not the text in it: this id is on the container that holds the label and the colour
       dot, and the only thing done with it is a click - so it is a View. Casting it to TextView threw
       ClassCastException on the first open (LinearLayout cannot be cast to TextView). */
    val setChatColor: View = view.findViewById(R.id.chat_wallpaper_set_chat_color)
    val resetChatColors: TextView = view.findViewById(R.id.chat_wallpaper_reset_chat_colors)
    val setWallpaper: View = view.findViewById(R.id.chat_wallpaper_set_wallpaper)
    val resetAllWallpaper: TextView = view.findViewById(R.id.chat_wallpaper_reset_all_wallpapers)
    val colorDot: View = view.findViewById(R.id.chat_wallpaper_color_dot)

    dimInNightMode = view.findViewById(R.id.chat_wallpaper_dark_theme_dims_wallpaper)

    toolbar.layoutParams.height = ViewGroup.LayoutParams.WRAP_CONTENT
    SystemWindowInsetsSetter.attach(toolbar, viewLifecycleOwner, WindowInsetsCompat.Type.statusBars())

    toolbar.setTitle(R.string.preferences__chat_color_and_wallpaper)
    toolbar.setNavigationOnClickListener {
      if (!Navigation.findNavController(it).popBackStack()) {
        requireActivity().finish()
      }
    }

    viewModel.currentWallpaper.observe(viewLifecycleOwner) { wallpaper ->
      preview.setWallpaper(wallpaper)
    }

    viewModel.dimsInDarkTheme.observe(viewLifecycleOwner) { shouldDim ->
      val dimSwitch = dimInNightMode ?: return@observe
      if (shouldDim != dimSwitch.isChecked) {
        settingDimFromViewModel = true
        dimSwitch.isChecked = shouldDim
        settingDimFromViewModel = false
      }
    }

    viewModel.wallpaperControls.observe(viewLifecycleOwner) { enabled ->
      dimInNightMode?.let { dimSwitch ->
        dimSwitch.isEnabled = enabled
        dimSwitch.alpha = if (enabled) 1f else 0.5f
      }
    }

    viewModel.currentChatColors.observe(viewLifecycleOwner) { chatColors ->
      preview.setChatColors(chatColors)

      val circle = chatColors.asCircle()
      circle.setBounds(0, 0, colorDot.width.coerceAtLeast(1), colorDot.height.coerceAtLeast(1))
      colorDot.background = circle
    }

    preview.setOnClickListener { setWallpaper.performClick() }

    setChatColor.setOnClickListener {
      val directions = ChatWallpaperFragmentDirections
        .actionChatWallpaperFragmentToChatColorSelectionFragment(null)
      Navigation.findNavController(it).safeNavigate(directions)
    }

    setWallpaper.setOnClickListener {
      val directions = ChatWallpaperFragmentDirections
        .actionChatWallpaperFragmentToChatWallpaperSelectionFragment(null, viewModel.isDimInDarkTheme())
      Navigation.findNavController(it).safeNavigate(directions)
    }

    resetChatColors.setOnClickListener {
      MaterialAlertDialogBuilder(requireContext())
        .setMessage(R.string.ChatWallpaperFragment__reset_chat_color_question)
        .setPositiveButton(R.string.ChatWallpaperFragment__reset) { dialog, _ ->
          viewModel.clearChatColor()
          dialog.dismiss()
        }
        .setNegativeButton(android.R.string.cancel) { dialog, _ -> dialog.dismiss() }
        .show()
    }

    resetAllWallpaper.setOnClickListener {
      MaterialAlertDialogBuilder(requireContext())
        .setMessage(R.string.ChatWallpaperFragment__reset_wallpaper_question)
        .setPositiveButton(R.string.ChatWallpaperFragment__reset) { dialog, _ ->
          viewModel.setWallpaper(null)
          viewModel.setDimInDarkTheme(true)
          viewModel.saveWallpaperSelection()
          dialog.dismiss()
        }
        .setNegativeButton(android.R.string.cancel) { dialog, _ -> dialog.dismiss() }
        .show()
    }
  }

  override fun onViewStateRestored(savedInstanceState: Bundle?) {
    super.onViewStateRestored(savedInstanceState)

    dimInNightMode?.setOnCheckedChangeListener { _, isChecked ->
      if (!settingDimFromViewModel) {
        viewModel.setDimInDarkTheme(isChecked)
      }
    }
  }

  override fun onResume() {
    super.onResume()
    viewModel.refreshChatColors()
  }
}
