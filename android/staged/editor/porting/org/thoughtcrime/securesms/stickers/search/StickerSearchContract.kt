package org.thoughtcrime.securesms.stickers.search

/*
 * OURS, not theirs.
 *
 * Their StickerSearchContract opens their sticker picker. We do not ship a sticker store, and the
 * sticker button in their HUD is hidden (his decision), so this contract never launches. It exists
 * because their fragment registers it at construction (:101) and must compile. It returns no result,
 * which their own code already handles: onStickerSelected(null) puts the HUD back in DRAW.
 */

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.activity.result.contract.ActivityResultContract

class StickerSearchContract : ActivityResultContract<Unit, Any?>() {
  override fun createIntent(context: Context, input: Unit): Intent = Intent()
  override fun parseResult(resultCode: Int, intent: Intent?): Any? = null
  override fun getSynchronousResult(context: Context, input: Unit): SynchronousResult<Any?> =
    SynchronousResult(null)
}
