package org.signal.emoji

import android.net.Uri
import androidx.annotation.VisibleForTesting
import androidx.annotation.WorkerThread
import org.signal.core.util.ScreenDensity
import org.signal.emoji.parsing.EmojiDrawInfo
import org.signal.emoji.parsing.EmojiTree
import java.io.InputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * The entry point for the application to request Emoji data for custom emojis.
 */
class EmojiSource(
  val decodeScale: Float,
  private val emojiData: EmojiData,
  private val emojiPageFactory: EmojiPageFactory
) : EmojiData by emojiData {

  val variationsToCanonical: Map<String, String> by lazy {
    val map = mutableMapOf<String, String>()

    for (page: EmojiPageModel in dataPages) {
      for (emoji: Emoji in page.displayEmoji) {
        for (variation: String in emoji.variations) {
          map[variation] = emoji.value
        }
      }
    }

    map
  }

  val canonicalToVariations: Map<String, List<String>> by lazy {
    val map = mutableMapOf<String, List<String>>()

    for (page: EmojiPageModel in dataPages) {
      for (emoji: Emoji in page.displayEmoji) {
        map[emoji.value] = emoji.variations
      }
    }

    map
  }

  val maxEmojiLength: Int by lazy {
    dataPages.map { it.emoji.map(String::length) }
      .flatten()
      .maxOrZero()
  }

  val emojiTree: EmojiTree by lazy {
    val tree = EmojiTree()

    dataPages
      .filter { it.spriteUri != null }
      .forEach { page ->
        val emojiPage = emojiPageFactory(page.spriteUri!!)

        var overallIndex = 0
        page.displayEmoji.forEach { emoji: Emoji ->
          emoji.variations.forEachIndexed { variationIndex, variation ->
            val raw = emoji.getRawVariation(variationIndex)
            tree.add(variation, EmojiDrawInfo(emojiPage, overallIndex++, variation, raw, jumboPages[raw]))
          }
        }
      }

    obsolete.forEach {
      tree.add(it.obsolete, tree.getEmoji(it.replaceWith, 0, it.replaceWith.length))
    }

    tree
  }

  companion object {

    private val emojiSource = AtomicReference<EmojiSource>()
    private val emojiLatch = CountDownLatch(1)
    private val LOADING = Any()

    /** How long a caller waits for the startup load before it loads the data itself. */
    private const val AWAIT_MS = 5000L

    @JvmStatic
    val latest: EmojiSource
      get() {
        /* OURS, main thread: the trace line that used to sit here wrote on every message row's
           setText - the report filled with "emoji.latest SLOW +1500ms" - and then parked the
           calling thread on the latch. The hot path asks [getLatestOrNull] instead and draws the
           row without emoji until the background load has finished; this stays for the callers
           that must have the data (the keyboard), and it is answered from the cache once loaded. */
        val ready = emojiSource.get()
        if (ready != null) return ready

        /* OURS, restored 2026-12-25: the mark was taken out because it sat at the top of this
           getter and wrote on every message row's setText, so the report filled with
           "emoji.latest SLOW". The row path asks [getLatestOrNull] now, so it can live here
           instead - after the cache check, on the callers that actually have to wait for the data.
           Those are the ones the report needs to see, and the ones that used to wait for ever. */
        com.devicehealth.app.Trace.mark("emoji.latest")

        if (!emojiLatch.await(AWAIT_MS, TimeUnit.MILLISECONDS)) {
          /* nobody opened the latch: the startup step that loads the emoji data threw, or had not
             run yet. Waiting on it is not an option - the main thread parks here and the screen
             never draws, which is the freeze this app kept showing. Load it here instead. */
          return load()
        }
        return emojiSource.get() ?: load()
      }

    /**
     * OURS: the emoji data if it is loaded, without waiting, without parsing and without a trace
     * line. Null means "not yet" - the caller draws its text as it is and asks again on the next
     * bind, which is what keeps the parse off the thread that draws the conversation.
     */
    @JvmStatic
    fun getLatestOrNull(): EmojiSource? = emojiSource.get()

    /**
     * OURS: loads the emoji data on a thread of its own, at most one load at a time.
     *
     * Called from the views that would otherwise have waited for it: the row is drawn now and the
     * emoji are there the next time it binds. [load] is already synchronized, so the flag only
     * stops a burst of rows from starting a burst of threads.
     */
    @JvmStatic
    fun warmInBackground() {
      if (!warming.compareAndSet(false, true)) return

      val thread = Thread({
        try {
          load()
        } catch (t: Throwable) {
          org.signal.core.util.logging.Log.w("EmojiSource", "the emoji data did not load", t)
        } finally {
          warming.set(false)
        }
      }, "emoji-load")

      thread.isDaemon = true
      thread.start()
    }

    private val warming = java.util.concurrent.atomic.AtomicBoolean(false)

    @JvmStatic
    @WorkerThread
    fun refresh() {
      load()
    }

    /**
     * Loads the emoji data once, and opens the latch whoever gets here first.
     *
     * The latch used to be opened only by [refresh], at the end of a startup step: when that step
     * threw, the latch stayed shut for ever and every caller of [latest] - on the main thread -
     * waited on it until the process was killed. A failure on one path is not a reason to hang on
     * every other one, so the load itself opens the latch, and a load that fails says so by name
     * instead of leaving the app frozen with nothing written down.
     */
    private fun load(): EmojiSource {
      synchronized(LOADING) {
        val already = emojiSource.get()
        if (already != null) {
          emojiLatch.countDown()
          return already
        }
        com.devicehealth.app.Trace.enter("emoji.load")
        try {
          val loaded = getEmojiSource()
          emojiSource.set(loaded)
          return loaded
        } catch (t: Throwable) {
          throw IllegalStateException("emoji data could not be loaded: " + t, t)
        } finally {
          com.devicehealth.app.Trace.exit("emoji.load")
          emojiLatch.countDown()
        }
      }
    }

    private fun getEmojiSource(): EmojiSource {
      return loadRemoteBasedEmojis() ?: loadAssetBasedEmojis()
    }

    private fun loadRemoteBasedEmojis(): EmojiSource? {
      if (EmojiDependencies.forceBuiltInEmoji) {
        return null
      }

      val context = EmojiDependencies.application
      val version = EmojiFiles.Version.readVersion(context) ?: return null
      val emojiData = EmojiFiles.getLatestEmojiData(context, version)?.let {
        it.copy(
          displayPages = it.displayPages + PAGE_EMOTICONS,
          dataPages = it.dataPages + PAGE_EMOTICONS
        )
      }
      val density = ScreenDensity.xhdpiRelativeDensityScaleFactor(version.density)

      return emojiData?.let {
        EmojiSource(density, it) { uri: Uri -> EmojiPage.Disk(uri) }
      }
    }

    @VisibleForTesting
    fun loadAssetBasedEmojis(): EmojiSource {
      val emojiData: InputStream = EmojiDependencies.application.assets.open("emoji/emoji_data.json")

      emojiData.use {
        val parsedData: ParsedEmojiData = EmojiJsonParser.parse(it, ::getAssetsUri).getOrThrow()
        return EmojiSource(
          ScreenDensity.xhdpiRelativeDensityScaleFactor("xhdpi"),
          parsedData.copy(
            displayPages = parsedData.displayPages + PAGE_EMOTICONS,
            dataPages = parsedData.dataPages + PAGE_EMOTICONS
          )
        ) { uri: Uri -> EmojiPage.Asset(uri) }
      }
    }
  }
}

private fun List<Int>.maxOrZero(): Int = maxOrNull() ?: 0

interface EmojiData {
  val metrics: EmojiMetrics
  val densities: List<String>
  val format: String
  val displayPages: List<EmojiPageModel>
  val dataPages: List<EmojiPageModel>
  val jumboPages: Map<String, String>
  val obsolete: List<ObsoleteEmoji>
}

data class ObsoleteEmoji(val obsolete: String, val replaceWith: String)

data class EmojiMetrics(val rawHeight: Int, val rawWidth: Int, val perRow: Int)

private fun getAssetsUri(name: String, format: String): Uri = Uri.parse("file:///android_asset/emoji/$name.$format")

private val PAGE_EMOTICONS: EmojiPageModel = StaticEmojiPageModel(
  EmojiCategory.EMOTICONS,
  arrayOf(
    ":-)", ";-)", "(-:", ":->", ":-D", "\\o/",
    ":-P", "B-)", ":-$", ":-*", "O:-)", "=-O",
    "O_O", "O_o", "o_O", ":O", ":-!", ":-x",
    ":-|", ":-\\", ":-(", ":'(", ":-[", ">:-(",
    "^.^", "^_^", "\\(\u02c6\u02da\u02c6)/",
    "\u30fd(\u00b0\u25c7\u00b0 )\u30ce", "\u00af\\(\u00b0_o)/\u00af",
    "\u00af\\_(\u30c4)_/\u00af", "(\u00ac_\u00ac)",
    "(>_<)", "(\u2565\ufe4f\u2565)", "(\u261e\uff9f\u30ee\uff9f)\u261e",
    "\u261c(\uff9f\u30ee\uff9f\u261c)", "\u261c(\u2312\u25bd\u2312)\u261e",
    "(\u256f\u00b0\u25a1\u00b0)\u256f\ufe35", "\u253b\u2501\u253b",
    "\u252c\u2500\u252c", "\u30ce(\u00b0\u2013\u00b0\u30ce)",
    "(^._.^)\uff89", "\u0e05^\u2022\ufecc\u2022^\u0e05",
    "\u0295\u2022\u1d25\u2022\u0294", "(\u2022_\u2022)",
    " \u25a0-\u25a0\u00ac <(\u2022_\u2022) ", "(\u25a0_\u25a0\u00ac)",
    "\u01aa(\u0693\u05f2)\u200e\u01aa\u200b\u200b"
  ),
  null
)
