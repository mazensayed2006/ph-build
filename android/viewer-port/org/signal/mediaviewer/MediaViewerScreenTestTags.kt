/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.signal.mediaviewer

/*
 * Theirs, verbatim: this object is declared inside their MediaViewerScreen.kt, which we do not carry
 * whole - only the video page is ported. The tags are copied exactly as they stand there so the page
 * keeps the same identifiers it uses in their app.
 */
object MediaViewerScreenTestTags {
  const val ROOT = "media-viewer-root"
  const val PAGER = "media-viewer-pager"
  const val PAGE_IMAGE = "media-viewer-page-image"
  const val PAGE_VIDEO = "media-viewer-page-video"
  const val PAGE_PLACEHOLDER = "media-viewer-page-placeholder"
  const val TOP_BAR = "media-viewer-top-bar"
  const val BACK_BUTTON = "media-viewer-back-button"
  const val TOOLBAR_TITLE = "media-viewer-toolbar-title"
  const val OVERFLOW_BUTTON = "media-viewer-overflow-button"
  const val MENU_EDIT = "media-viewer-menu-edit"
  const val MENU_SAVE = "media-viewer-menu-save"
  const val MENU_DELETE = "media-viewer-menu-delete"
  const val SHARE_BUTTON = "media-viewer-share-button"
  const val FORWARD_BUTTON = "media-viewer-forward-button"
  const val PLAY_PAUSE_BUTTON = "media-viewer-play-pause-button"
  const val REWIND_BUTTON = "media-viewer-rewind-button"
  const val FAST_FORWARD_BUTTON = "media-viewer-fast-forward-button"
  const val SEEK_BAR = "media-viewer-seek-bar"
  const val POSITION_LABEL = "media-viewer-position-label"
  const val DURATION_LABEL = "media-viewer-duration-label"
  const val CAPTION = "media-viewer-caption"
  const val ALBUM_RAIL = "media-viewer-album-rail"
  const val DELETE_DIALOG = "media-viewer-delete-dialog"
  const val DELETE_BUTTON = "media-viewer-delete-button"
  const val DELETE_FOR_EVERYONE_BUTTON = "media-viewer-delete-for-everyone-button"
  const val OFFLOADED_MEDIA_DIALOG = "media-viewer-offloaded-media-dialog"

  fun railItemTag(item: MediaViewerItem?): String {
    return "media-viewer-rail-item-${item?.attachmentId?.id ?: "placeholder"}"
  }
}
