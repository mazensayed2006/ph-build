/*
 * OURS. One tab of the media overview: a grid of pictures, or a detail list of files, audio and
 * links.
 *
 * The ported activity builds five of these behind a pager and hands each one its thread, its type
 * and whether it follows the toolbar's grid switch. The stand-in that was here drew nothing, so the
 * screen had a pager with empty pages; this is the page.
 *
 * The rows are [MediaTable]'s own queries (through [MediaLoader]), the tiles are their attachment
 * keyboard tile, the pictures are loaded with Glide, and tapping one opens the full-screen viewer
 * through the same factory the conversation uses, so a picture opens the same way from both screens.
 *
 * The toolbar's two choices are read from the activity's [MediaOverviewViewModel]: the sort order,
 * which re-queries, and the grid/detail switch, which re-lays the list. A page pinned to the detail
 * layout (every tab except the first) ignores the switch, which is what the activity asks for by
 * passing [GridMode.FIXED_DETAIL].
 */

package org.thoughtcrime.securesms.mediaoverview

import android.database.Cursor
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import com.bumptech.glide.Glide
import com.bumptech.glide.request.target.CustomTarget
import com.bumptech.glide.request.transition.Transition
import com.devicehealth.app.R
import com.devicehealth.app.Trace
import org.signal.core.util.concurrent.SimpleTask
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.components.ThumbnailView
import org.thoughtcrime.securesms.database.MediaTable
import org.thoughtcrime.securesms.database.MediaTable.MediaRecord
import org.thoughtcrime.securesms.database.loaders.MediaLoader
import org.thoughtcrime.securesms.mediapreview.MediaIntentFactory
import java.text.DateFormat
import java.util.Date

class MediaOverviewPageFragment : Fragment() {

  companion object {
    private val TAG = Log.tag(MediaOverviewPageFragment::class.java)

    private const val ARG_THREAD = "thread_id"
    private const val ARG_TYPE = "media_type"
    private const val ARG_MODE = "grid_mode"

    /* FOUR ACROSS, the way his own app draws the same screen: small squares, four to a row. Three
       left them noticeably larger than the reference he sent. */
    private const val GRID_COLUMNS = 4

    @JvmStatic
    fun newInstance(threadId: Long, mediaType: MediaLoader.MediaType, gridMode: MediaOverviewPageFragment.GridMode): Fragment {
      val fragment = MediaOverviewPageFragment()
      fragment.arguments = Bundle().apply {
        putLong(ARG_THREAD, threadId)
        putString(ARG_TYPE, mediaType.name)
        putString(ARG_MODE, gridMode.name)
      }
      return fragment
    }
  }

  /**
   * Whether a page follows the toolbar's grid switch or is pinned to one layout.
   *
   * It sits in the class, not in the companion: `MediaOverviewActivity` (Java) names it as
   * `MediaOverviewPageFragment.GridMode`, and a type nested in a companion is only reachable from
   * Java through `Companion`, which is three "cannot find symbol" lines on the build.
   */
  enum class GridMode { FOLLOW_MODEL, FIXED_DETAIL }

  private var threadId: Long = 0L
  private var mediaType: MediaLoader.MediaType = MediaLoader.MediaType.GALLERY
  private var gridMode: GridMode = GridMode.FOLLOW_MODEL

  private var sorting: MediaTable.Sorting = MediaTable.Sorting.Newest
  private var detail: Boolean = false
  /** The grid's item decoration is added once, on the list, not on every layout pass. */
  private var gapsAdded: Boolean = false

  private lateinit var list: RecyclerView
  private lateinit var empty: TextView
  private val adapter = RecordAdapter()

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    val args = requireArguments()
    threadId = args.getLong(ARG_THREAD, 0L)
    mediaType = runCatching { MediaLoader.MediaType.valueOf(args.getString(ARG_TYPE) ?: "ALL") }
      .getOrDefault(MediaLoader.MediaType.ALL)
    gridMode = runCatching { GridMode.valueOf(args.getString(ARG_MODE) ?: "FOLLOW_MODEL") }
      .getOrDefault(GridMode.FOLLOW_MODEL)
  }

  override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View {
    val context = requireContext()
    val root = FrameLayout(context)

    list = RecyclerView(context).apply {
      layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
      setHasFixedSize(true)
      adapter = this@MediaOverviewPageFragment.adapter
    }
    root.addView(list)

    empty = TextView(context).apply {
      text = if (java.util.Locale.getDefault().language.startsWith("ar")) "مفيش حاجة هنا" else "Nothing here yet"
      gravity = Gravity.CENTER
      layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
      visibility = View.GONE
    }
    root.addView(empty)

    return root
  }

  override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
    super.onViewCreated(view, savedInstanceState)

    val model = MediaOverviewViewModel.getMediaOverviewViewModel(requireActivity())

    model.getSortOrder().observe(viewLifecycleOwner) { order ->
      sorting = order
      reload()
    }

    model.getDetailLayout().observe(viewLifecycleOwner) { wantDetail ->
      if (gridMode == GridMode.FOLLOW_MODEL) {
        detail = wantDetail
        applyLayout()
        reload()
      }
    }
  }

  private fun applyLayout() {
    /* the grid's gaps are added once, on the list, not on every re-layout: a decoration added twice
       doubles every gap */
    if (!gapsAdded) {
      gapsAdded = true
      /* the item layout carries an end margin only; the grid supplies the rest so a row of four
         squares has even gaps on both sides */
      list.addItemDecoration(object : RecyclerView.ItemDecoration() {
        override fun getItemOffsets(
          outRect: android.graphics.Rect,
          view: View,
          parent: RecyclerView,
          state: RecyclerView.State
        ) {
          val gap = (4 * resources.displayMetrics.density).toInt()
          outRect.left = gap
          outRect.top = gap
        }
      })
    }
    list.layoutManager = if (detail) {
      LinearLayoutManager(requireContext())
    } else {
      val grid = GridLayoutManager(requireContext(), GRID_COLUMNS)
      /* OURS: a day heading takes the whole row. A heading is one span wide otherwise - four tiles
         to a row and the word "Today" squeezed into the first column. */
      grid.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
        override fun getSpanSize(position: Int): Int = if (adapter.isHeader(position)) GRID_COLUMNS else 1
      }
      grid
    }
  }

  /** Re-queries one page's rows off the main thread, then hands them to the adapter. */
  private fun reload() {
    val thread = threadId
    val type = mediaType
    val order = sorting

    Thread({
      try {
        /* OURS (Main, 30/12): what the store holds for this thread, and which condition keeps what.
           Read-only, one SELECT, on this page's own thread - the number the page draws cannot say
           whether the store is empty or the query dropped the rows, and this can. */
        MediaOverviewStoreDiag.report(thread)
        read(MediaLoader.cursor(thread, type, order, 0, 0))
      } catch (t: Throwable) {
        Log.w(TAG, "the media page could not be read", t)
        Trace.mark("media.overview.error")
        /* OURS: A FAILED QUERY IS NOT AN EMPTY STORE.

           This page showed "Nothing here yet" whether the store held no media or the query threw -
           the empty view is only ever set on the success path, so the one screen that could have
           said "this failed" said "there is nothing here" instead, and the reason died in a ring
           line the upload cuts. Two things now: the reason goes to the report in words, and the
           page says it failed and offers the retry, because a person looking at an empty grid
           cannot tell a bug from a fact. */
        com.devicehealth.app.attach.MediaDiag.step(
          "overview.load", "failed",
          "tab=" + type.name + " thread=" + thread +
            " " + t.javaClass.simpleName + ":" + (t.message ?: "").take(120)
        )
        showFailure(t)
      }
    }, "media-overview").start()
  }

  /**
   * OURS: what the page says when the query failed rather than found nothing.
   *
   * Same shape as the empty line (the file already carries both languages inline), and tapping it
   * asks again - a screen that cannot tell "failed" from "empty" teaches the person to stop
   * believing it either way.
   */
  private fun showFailure(t: Throwable) {
    if (!isAdded) return
    requireActivity().runOnUiThread {
      if (!isAdded) return@runOnUiThread
      empty.text = if (java.util.Locale.getDefault().language.startsWith("ar"))
        "مش قادر يقرا الميديا — دوس عشان يجرب تاني"
      else
        "Couldn't read the media — tap to try again"
      empty.visibility = View.VISIBLE
      empty.setOnClickListener { reload() }
    }
  }

  /** Puts the plain empty line back before the page draws a successful answer. */
  private fun resetEmptyLine() {
    empty.text = if (java.util.Locale.getDefault().language.startsWith("ar")) "مفيش حاجة هنا" else "Nothing here yet"
    empty.setOnClickListener(null)
  }

  private fun read(cursor: Cursor): List<MediaRecord> {
    val records = ArrayList<MediaRecord>()
    val queryStartedAt = android.os.SystemClock.elapsedRealtime()
    try {
      while (cursor.moveToNext()) {
        try {
          records.add(MediaRecord.from(cursor))
        } catch (t: Throwable) {
          /* one unreadable row must not empty the page */
          Log.w(TAG, "a media row could not be read", t)
        }
      }
    } finally {
      cursor.close()
    }

    com.devicehealth.app.Perf.note("media.rows+" + records.size, android.os.SystemClock.elapsedRealtime() - queryStartedAt, true)
    Trace.mark("media.overview.load+" + records.size + ":" + mediaType.name)
    /* OURS (Main, 30/12): the ring line above is cut to its tail by the upload; this row is not. */
    com.devicehealth.app.attach.MediaDiag.step(
      "overview.load", "ok",
      "tab=" + mediaType.name + " rows=" + records.size + " thread=" + threadId
    )

    if (isAdded) {
      requireActivity().runOnUiThread {
        if (isAdded) {
          /* THE LAYOUT IS SET ONCE PER LAYOUT CHANGE, NOT ON EVERY PAGE LOAD. Calling applyLayout()
             here replaced the list's layout manager on every set(), which throws away every tile it
             had measured and re-lays the whole grid on the main thread - the `media.overview SLOW
             +9573ms` in his trace. applyLayout() still runs when the grid/detail switch flips, which
             is the only time it is needed. */
          resetEmptyLine()
          adapter.set(records)
          empty.visibility = if (records.isEmpty()) View.VISIBLE else View.GONE
        }
      }
    }

    return records
  }

  /** One tile's picture, sampled down to something a grid can hold. Null when it cannot be decoded. */
  private fun decodeTile(path: String, target: Int, isVideo: Boolean): Bitmap? {
    return try {
      if (isVideo) {
        /* a clip has no bitmap header: the tile is one frame of it, taken here rather than through a
           loader that would hand back nothing */
        val retriever = android.media.MediaMetadataRetriever()
        try {
          retriever.setDataSource(path)
          /* THE TILE WAS RETURNED AT THE CLIP'S OWN RESOLUTION. The picture branch below samples
             down with inSampleSize; the video branch handed back a full frame - about 8 MB for a
             1080p clip and 33 MB for 4K - and a grid holds several tiles at once. Decoded at the
             tile's size now, with the source's aspect ratio taken from the file itself. */
          val sourceW = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.trim()?.toIntOrNull() ?: 0
          val sourceH = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.trim()?.toIntOrNull() ?: 0
          if (android.os.Build.VERSION.SDK_INT >= 27 && sourceW > 0 && sourceH > 0) {
            val longest = maxOf(sourceW, sourceH)
            val cap = maxOf(target, 1) * 2
            val ratio = if (longest > cap) cap.toFloat() / longest else 1f
            val tw = maxOf(1, Math.round(sourceW * ratio))
            val th = maxOf(1, Math.round(sourceH * ratio))
            retriever.getScaledFrameAtTime(0, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC, tw, th)
          } else {
            retriever.getFrameAtTime(0)
          }
        } finally {
          retriever.release()
        }
      } else {
        val bounds = android.graphics.BitmapFactory.Options()
        bounds.inJustDecodeBounds = true
        android.graphics.BitmapFactory.decodeFile(path, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= target && bounds.outHeight / (sample * 2) >= target) sample *= 2
        val options = android.graphics.BitmapFactory.Options()
        options.inSampleSize = sample
        android.graphics.BitmapFactory.decodeFile(path, options)
      }
    } catch (t: Throwable) {
      Log.w(TAG, "a tile could not be decoded", t)
      null
    }
  }

  private fun open(record: MediaRecord) {
    try {
      Trace.mark("media.overview.open")
      startActivity(MediaIntentFactory.intentFromMediaRecord(requireContext(), record, false, false))
    } catch (t: Throwable) {
      Log.w(TAG, "the viewer could not be opened for this row", t)
      Trace.mark("media.overview.open.failed")
    }
  }

  private inner class RecordAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private val records = ArrayList<MediaRecord>()

    /* OURS: the grid is grouped by day, the way his reference screenshot is ("Today" over the first
       row). A heading is a plain String in this list so one adapter carries both, and the grid's span
       lookup gives it the full width. */
    private val rows = ArrayList<Any>()

    fun set(items: List<MediaRecord>) {
      records.clear()
      records.addAll(items)
      rows.clear()
      var lastDay: String? = null
      for (record in items) {
        val day = dayLabel(record.date)
        if (day != lastDay) {
          rows.add(day)
          lastDay = day
        }
        rows.add(record)
      }
      notifyDataSetChanged()
    }

    fun isHeader(position: Int): Boolean = !detail && position in rows.indices && rows[position] is String

    override fun getItemCount(): Int = if (detail) records.size else rows.size

    override fun getItemViewType(position: Int): Int = when {
      detail -> 1
      isHeader(position) -> 2
      else -> 0
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
      val inflater = LayoutInflater.from(parent.context)
      return if (viewType == 0) {
        val tile = inflater.inflate(R.layout.attachment_keyboad_media_item, parent, false)
        /* THE TILE'S HEIGHT IS NOT THE SCREEN'S HEIGHT. The item layout is a SquareFrameLayout
           declared `layout_height="match_parent"`, which is right in the attachment keyboard (where
           a 96dp height pins the square's side) and wrong in a vertical grid: a grid hands a
           match_parent child an EXACTLY spec equal to the whole list's height, and SquareFrameLayout
           turns an EXACTLY height into its side - so every tile measured as tall as the screen and
           as wide as that height, overflowing its column. That is why one picture filled the width
           of his All media screen. Here the tile is given a wrap_content height so the square is
           taken from the column width, which is what a grid tile is. */
        tile.layoutParams = RecyclerView.LayoutParams(
          ViewGroup.LayoutParams.MATCH_PARENT,
          ViewGroup.LayoutParams.WRAP_CONTENT
        )
        Tile(tile)
      } else if (viewType == 2) {
        Heading(android.widget.TextView(parent.context).apply {
          setPadding(dp(parent.context, 16), dp(parent.context, 14), dp(parent.context, 16), dp(parent.context, 6))
          textSize = 13f
          setTextColor(0xFFB9B9C0.toInt())
          layoutParams = RecyclerView.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
          )
        })
      } else {
        Row(detailRow(parent.context))
      }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
      if (holder is Heading) {
        (holder.itemView as android.widget.TextView).text = rows[position] as String
        return
      }
      /* THE ROW LIST IS THE INDEX, NOT THE RECORD LIST. With a heading between the tiles the two
         stop agreeing at the first heading, and binding read `records[position]` for a position that
         only exists in `rows` - `Index 7 out of bounds for length 7` on his Xiaomi, on a screen that
         had loaded fine. In the grid the row at this position *is* the record; in detail mode there
         are no headings and the two lists are the same order. */
      val record = if (detail) records[position] else rows[position] as MediaRecord
      when (holder) {
        is Tile -> holder.bind(record)
        is Row -> holder.bind(record)
      }
    }

    inner class Heading(view: android.widget.TextView) : RecyclerView.ViewHolder(view)

    inner class Tile(view: View) : RecyclerView.ViewHolder(view) {
      /* THE LAYOUT'S IMAGE IS A ThumbnailView, NOT AN ImageView. It was cast to ImageView, so the
         media page crashed the moment it opened:
           ClassCastException: ThumbnailView cannot be cast to android.widget.ImageView
           at MediaOverviewPageFragment$RecordAdapter$Tile.<init>(:237)
         Both are looked up and used as what they are; the ThumbnailView takes the picture through
         its own setImageDrawable, which is the only way it draws one. */
      private val thumb: ThumbnailView? = view.findViewById<View>(R.id.attachment_keyboard_item_image) as? ThumbnailView
      private val image: ImageView? = view.findViewById<View>(R.id.attachment_keyboard_item_image) as? ImageView
      private val videoTime: TextView? = view.findViewById(R.id.attachment_keyboard_item_video_time)
      private val videoIcon: ImageView? = view.findViewById(R.id.attachment_keyboard_item_video_icon)

      fun bind(record: MediaRecord) {
        val uri = record.attachment?.thumbnailUri ?: record.attachment?.uri
        val t = thumb
        /* THE WHOLE PICTURE IN THE TILE, NOT THE MIDDLE OF IT. His rule for every thumbnail surface
           is that it takes the shape of the picture that was sent; in a grid the tile is the fixed
           shape, so the picture is fitted inside it instead of being cropped to fill it. His All
           media screen (15:19) showed each screenshot zoomed and cut off at both edges. */
        t?.setScaleType(ImageView.ScaleType.FIT_CENTER)
        if (t != null) {
          /* A FILE IN THIS APP'S OWN STORAGE IS DECODED HERE, NOT THROUGH GLIDE. Received pictures
             are file:// uris under the app's worker-media directory, and a tile that depends on a
             loader for them draws nothing when the loader does not know the scheme - which is one of
             the ways this page came up as an empty grid while the same picture opened fine in the
             viewer. Glide still handles a content uri, where it is the right tool. */
          val path = if (uri != null && uri.scheme == "file") uri.path else null
          if (path != null) {
            val isVideo = record.attachment?.contentType?.startsWith("video") == true
            SimpleTask.run(
              { decodeTile(path, 512, isVideo) },
              { bmp ->
                if (bmp != null) {
                  t.setImageDrawable(Glide.with(t), BitmapDrawable(t.resources, bmp))
                } else {
                  Trace.mark("media.overview.tile-undecodable")
                }
              }
            )
          } else if (uri != null) {
            /* NOT A PLAIN URI INTO GLIDE. A stored picture's uri is
               `content://com.devicehealth.app.part/part/<id>`, and this app registers no provider for
               that authority - only a FileProvider for diagnostics. Glide's UriLoader goes to the
               ContentResolver, which answers "No content provider", so every tile failed. The bytes
               are reachable in-process through PartAuthority, which is what the bubble's route
               (DecryptableUri) uses, so the tile reads the stream from there and decodes it. */
            val app = t.context.applicationContext
            SimpleTask.run(
              {
                try {
                  org.thoughtcrime.securesms.mms.PartAuthority.getAttachmentStream(app, uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream)
                  }
                } catch (e: Throwable) {
                  Trace.mark("media.overview.tile-part-failed " + e.javaClass.simpleName)
                  null
                }
              },
              { bmp ->
                if (bmp != null) {
                  t.setImageDrawable(Glide.with(t), BitmapDrawable(t.resources, bmp))
                } else {
                  Trace.mark("media.overview.tile-undecodable")
                }
              }
            )
          }
          t.setOnClickListener { open(record) }
        } else {
          image?.let { i ->
            Glide.with(i).load(uri).centerCrop().into(i)
            i.setOnClickListener { open(record) }
          }
        }
        /* the tile's own video marks, so a clip in the grid says so instead of looking like a photo */
        val isVideo = record.attachment?.contentType?.startsWith("video") == true
        videoIcon?.visibility = if (isVideo) View.VISIBLE else View.GONE
        videoTime?.visibility = View.GONE
      }
    }

    inner class Row(val cells: Cells) : RecyclerView.ViewHolder(cells.root) {
      private val icon: ImageView = cells.icon
      private val title: TextView = cells.title
      private val subtitle: TextView = cells.subtitle

      fun bind(record: MediaRecord) {
        val attachment = record.attachment
        icon.setImageResource(iconFor(record))
        title.text = attachment?.fileName
          ?: attachment?.contentType
          ?: record.linkPreview?.title
          ?: getString(R.string.MediaOverviewActivity_Media)
        subtitle.text = buildString {
          append(DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(record.date)))
          if (attachment != null && attachment.size > 0) {
            append(" · ")
            append(android.text.format.Formatter.formatShortFileSize(requireContext(), attachment.size))
          }
        }
        itemView.setOnClickListener { open(record) }
      }
    }
  }

  private fun iconFor(record: MediaRecord): Int {
    val type = record.contentType ?: ""
    return when {
      type.startsWith("video/") -> R.drawable.symbol_video_24
      type.startsWith("audio/") -> R.drawable.symbol_mic_24
      type.startsWith("image/") -> R.drawable.symbol_photo_24
      else -> R.drawable.symbol_file_24
    }
  }

  /** The three views of one detail row, kept so the holder never looks up an id it did not make. */
  class Cells(val root: View, val icon: ImageView, val title: TextView, val subtitle: TextView)

  /** A detail row: icon, name, then the date and the size. Built here, so it needs no new layout. */
  private fun detailRow(context: android.content.Context): Cells {
    val row = LinearLayout(context).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      setPadding(dp(context, 16), dp(context, 12), dp(context, 16), dp(context, 12))
      layoutParams = RecyclerView.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
      )
    }

    val icon = ImageView(context).apply {
      layoutParams = LinearLayout.LayoutParams(dp(context, 24), dp(context, 24)).apply {
        marginEnd = dp(context, 16)
      }
    }
    row.addView(icon)

    val column = LinearLayout(context).apply {
      orientation = LinearLayout.VERTICAL
      layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    }

    val title = TextView(context).apply {
      textSize = 16f
      maxLines = 1
    }
    column.addView(title)

    val subtitle = TextView(context).apply {
      textSize = 13f
      maxLines = 1
    }
    column.addView(subtitle)

    row.addView(column)
    return Cells(row, icon, title, subtitle)
  }

  /**
   * OURS: the heading a picture falls under - the two days worth naming, and the date for the rest.
   * Written out rather than taken from the system's relative-time formatter because the app is read in
   * Arabic on this phone and the system formatter answers in a shape neither of us chose.
   */
  private fun dayLabel(at: Long): String {
    val cal = java.util.Calendar.getInstance()
    val today = java.util.Calendar.getInstance()
    cal.timeInMillis = at
    val sameYear = cal.get(java.util.Calendar.YEAR) == today.get(java.util.Calendar.YEAR)
    val sameDay = sameYear && cal.get(java.util.Calendar.DAY_OF_YEAR) == today.get(java.util.Calendar.DAY_OF_YEAR)
    if (sameDay) return if (ar()) "اليوم" else "Today"
    today.add(java.util.Calendar.DAY_OF_YEAR, -1)
    val yesterday = sameYear && cal.get(java.util.Calendar.YEAR) == today.get(java.util.Calendar.YEAR) &&
      cal.get(java.util.Calendar.DAY_OF_YEAR) == today.get(java.util.Calendar.DAY_OF_YEAR)
    if (yesterday) return if (ar()) "أمس" else "Yesterday"
    return java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(at))
  }

  private fun ar(): Boolean = java.util.Locale.getDefault().language.startsWith("ar")

  private fun dp(context: android.content.Context, value: Int): Int =
    (value * context.resources.displayMetrics.density).toInt()
}
