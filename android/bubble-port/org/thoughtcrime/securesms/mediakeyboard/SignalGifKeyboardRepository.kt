/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.mediakeyboard

import org.signal.core.util.Result
import org.signal.mediakeyboard.data.GifFetchError
import org.signal.mediakeyboard.data.GifKeyboardRepository
import org.signal.mediakeyboard.data.GifPage
import org.thoughtcrime.securesms.giph.model.GiphyImage

/**
 * [GifKeyboardRepository] for an app that has no GIF search.
 *
 * This used to fetch trending and search results from `api.giphy.com` and then throw them away,
 * returning an empty page either way. The tab is not offered (`MediaKeyboardViewModel.Initialize`
 * leaves GIF out), and this app is not Giphy's client: asking their API for a page nobody shows is a
 * request the app should not make at all. So the call is gone, and an empty page is the answer
 * without one.
 */
class SignalGifKeyboardRepository : GifKeyboardRepository {

  override suspend fun getGifs(query: String, offset: Int, limit: Int): Result<GifPage, GifFetchError> {
    return Result.success(GifPage(gifs = emptyList(), hasMore = false))
  }

  /** Nothing is ever fetched, so no image is ever known. */
  fun getGiphyImage(id: String): GiphyImage? = null
}
