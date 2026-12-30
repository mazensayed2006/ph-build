package com.devicehealth.app.attach

import android.content.Context
import android.graphics.Color
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView

/*
 * OURS. The transfer state on one outgoing bubble: a bar while the bytes move, a reason and a retry
 * when they stop, and a cancel while there is still something to stop.
 *
 * It draws nothing of its own: the bar is the platform's, the glyphs are the ported symbol_* set.
 */
class AttachmentProgressView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {

    private val bar = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal)
    private val label = TextView(context)
    private val retry = ImageButton(context)
    private val cancel = ImageButton(context)

    var onRetry: ((String) -> Unit)? = null
    var onCancel: ((String) -> Unit)? = null

    private var clientId: String = ""

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPaddingRelative(dp(8), dp(4), dp(8), dp(4))
        bar.max = 100
        bar.visibility = View.GONE
        label.textSize = 12f
        label.setTextColor(Color.WHITE)
        label.setPaddingRelative(dp(6), 0, dp(6), 0)
        addView(bar, LayoutParams(0, dp(6), 1f))
        addView(label)
        for (b in arrayOf(retry, cancel)) {
            b.setBackgroundColor(Color.TRANSPARENT)
            b.setColorFilter(Color.WHITE)
            b.visibility = View.GONE
            addView(b, LayoutParams(dp(32), dp(32)))
        }
        retry.setImageResource(com.devicehealth.app.R.drawable.symbol_refresh_24)
        cancel.setImageResource(com.devicehealth.app.R.drawable.symbol_x_24)
        retry.setOnClickListener { if (clientId.isNotEmpty()) onRetry?.invoke(clientId) }
        cancel.setOnClickListener { if (clientId.isNotEmpty()) onCancel?.invoke(clientId) }
        visibility = View.GONE
    }

    fun bind(state: UploadState) {
        clientId = state.clientId
        when (state.state) {
            UploadState.State.WAITING, UploadState.State.SENDING -> {
                visibility = View.VISIBLE
                bar.visibility = View.VISIBLE
                bar.isIndeterminate = true
                label.text = ""
                retry.visibility = View.GONE
                cancel.visibility = View.VISIBLE
            }
            UploadState.State.UPLOADING -> {
                visibility = View.VISIBLE
                bar.visibility = View.VISIBLE
                bar.isIndeterminate = state.total <= 0
                bar.progress = state.percent
                label.text = if (state.total > 0) state.percent.toString() + "%" else ""
                retry.visibility = View.GONE
                cancel.visibility = View.VISIBLE
            }
            UploadState.State.FAILED -> {
                visibility = View.VISIBLE
                bar.visibility = View.GONE
                label.text = text(state.reason)
                retry.visibility = View.VISIBLE
                cancel.visibility = View.GONE
            }
            /* NOT CONFIRMED DRAWS NOTHING HERE. This view is not used by any screen (the bubble's
               footer carries the state), and a bar over a delivered picture would read as "still
               moving". The footer's single tick is the marker; see MediaOutbox.markUnconfirmed. */
            UploadState.State.UNCONFIRMED -> {
                visibility = View.GONE
            }
            UploadState.State.DONE, UploadState.State.CANCELLED -> {
                visibility = View.GONE
            }
        }
    }

    private fun text(reason: AttachmentException.Reason?): String {
        val id = when (reason) {
            AttachmentException.Reason.TOO_BIG -> com.devicehealth.app.R.string.attach_too_big
            AttachmentException.Reason.NO_KEY -> com.devicehealth.app.R.string.attach_no_key
            AttachmentException.Reason.OFFLINE -> com.devicehealth.app.R.string.attach_offline
            AttachmentException.Reason.UNAUTHORIZED -> com.devicehealth.app.R.string.attach_unauthorized
            AttachmentException.Reason.STORE -> com.devicehealth.app.R.string.attach_store
            AttachmentException.Reason.EMPTY -> com.devicehealth.app.R.string.attach_empty
            else -> com.devicehealth.app.R.string.attach_failed
        }
        return context.getString(id)
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}
