package com.devicehealth.app.pair

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.devicehealth.app.R
import com.devicehealth.app.Trace
import com.devicehealth.app.net.HttpWorkerApi
import com.devicehealth.app.net.PairTake
import com.devicehealth.app.net.WorkerException
import kotlinx.coroutines.runBlocking
import java.util.concurrent.Executors

/**
 * THE TWO SCREENS THAT MOVE THE ACCOUNT, AND NOTHING ELSE.
 *
 * His decision (27 Dec): the 24 words stop being the normal way onto a new device. The new phone
 * shows six digits; the old phone takes them once; the account moves by itself and the words stay
 * for the case with no second phone at all.
 *
 * BOTH SCREENS SHOW TWELVE CHARACTERS, AND THE OLD PHONE WILL NOT SEAL UNTIL THEY MATCH. What
 * travels is the whole material now, not just the identity pair (see `PairHandover`), so a box that
 * somebody else put there would hand over the password, the history key and the database secret
 * instead of one key. The new phone shows the fingerprint of its own ephemeral public, the old phone
 * shows the fingerprint of the public it took out of the box, and the person compares them before
 * the second tap. The seal itself refuses a fingerprint it was not given, so this is a property of
 * the code and not only of this screen.
 *
 * THE CLOCK IS THE WORKER'S, NOT THIS SCREEN'S. The ten minutes belong to the first put and a re-put
 * does not extend them, so the deadline comes from the put answer (`PairBox.ttlSeconds`) and never
 * from a timer started here. A box that is spent answers `gone`, and that is a different sentence
 * from "nothing there yet": the person is told to get a fresh code instead of waiting for a window
 * that has already closed.
 *
 * Both screens say the same sentence before anything happens - the two phones end up as one account
 * with one key, not a copy - because that is the part a person has to know before they tap.
 *
 * The rules the screens enforce, not the server: three wrong codes and the new phone throws its
 * ephemeral pair away, and the new phone will not adopt unless the ring holds the key it uses now
 * (PairHandover.adopt refuses otherwise and says so).
 */
class PairActivity : Activity() {

  private val worker = Executors.newSingleThreadExecutor()

  private lateinit var column: LinearLayout
  private var targetEphemeral: java.security.KeyPair? = null
  private var code: String = ""
  private var attempts = 0

  /** When the box dies, from the worker's own answer to the first put. 0 until that answer. */
  private var deadline = 0L
  private var polling = false

  /* the old phone's half: the public it took out of the box, and the twelve characters it showed
     the person. The second tap seals with exactly this, and `PairHandover.seal` refuses anything
     that is not the fingerprint of the public it is sealing to. */
  private var targetPub: String = ""
  private var confirmedFingerprint: String = ""

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    column = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      setPadding(48, 96, 48, 48)
      setBackgroundColor(Color.parseColor("#0E1116"))
    }
    setContentView(column)
    when (intent.getStringExtra(EXTRA_MODE)) {
      MODE_NEW -> showAsNewPhone()
      else -> showAsOldPhone()
    }
  }

  override fun onDestroy() {
    polling = false
    targetEphemeral = null
    confirmedFingerprint = ""
    super.onDestroy()
  }

  // ---- the new phone -------------------------------------------------------------------------

  private fun showAsNewPhone() {
    val eph = PairHandover.newEphemeral()
    targetEphemeral = eph
    code = PairHandover.newCode()
    Trace.mark("pair.code.shown")

    heading(getString(R.string.pair_new_title))
    body(getString(R.string.pair_shared_key_sentence))
    body(getString(R.string.pair_new_body))

    val digits = TextView(this).apply {
      text = code
      textSize = 44f
      gravity = Gravity.CENTER
      setTextColor(Color.parseColor("#7FD1AE"))
      setPadding(0, 32, 0, 32)
      letterSpacing = 0.3f
    }
    column.addView(digits)

    /* THE TWELVE CHARACTERS THIS PHONE OWNS. They are a hash of the public half of the ephemeral
       pair above - a public value - so the old phone can compute the same twelve from the box and
       the person can see that the two screens are talking about the same hand-over. */
    body(getString(R.string.pair_fingerprint_label))
    mono(PairHandover.displayFingerprint(PairHandover.fingerprint(PairHandover.rawPublic(eph.public))))

    val status = body("")
    /* THE FIRST PUT IS THE NEW PHONE'S HALF. The old phone has only the six digits, so the public
       its ephemeral key needs has to be in the box before it can seal anything: `T|<public>`. The
       old phone takes that once, and puts `S|<sealed>` back under the same id for this phone to
       take once. Two puts, two takes, each read-once - which is the contract the worker has. */
    worker.execute {
      val box = try {
        // main-thread-ok: this runs on the hand-over's own worker thread, never the UI thread
        runBlocking {
          HttpWorkerApi.forApp(applicationContext).pairPut(
            PairHandover.storageId(code, PairHandover.BOX_NEW_TO_OLD),
            Base64.encodeToString(("T|" + PairHandover.rawPublic(eph.public)).toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
          )
        }
      } catch (t: Throwable) {
        Trace.mark("pair.new.put.failed " + t.javaClass.simpleName)
        ui { status.text = getString(R.string.pair_refused) }
        return@execute
      }
      /* the window starts with this answer and with nothing else: a second put does not extend it,
         and the phone never counts from its own clock */
      deadline = PairHandover.deadlineAfterPut(System.currentTimeMillis(), box.ttlSeconds, deadline)
      Trace.mark("pair.new.put.public ttl=" + box.ttlSeconds)
      pollForBlob(status, eph)
    }
  }

  private fun pollForBlob(status: TextView, eph: java.security.KeyPair) {
    polling = true
    /* ONLY THE BOX THE OLD PHONE WRITES. A take consumes a live blob, so polling the box this phone
       wrote its own public to would take that public back before the old phone could read it. */
    val id = PairHandover.storageId(code, PairHandover.BOX_OLD_TO_NEW)
    worker.execute {
      while (polling) {
        val now = System.currentTimeMillis()
        if (now > deadline) {
          ui { status.text = getString(R.string.pair_expired) }
          Trace.mark("pair.expired")
          return@execute
        }
        /* the person can see the window closing: the worker's deadline, rounded up to whole minutes
           so a number on the screen never says zero while the box still opens */
        val minutes = ((PairHandover.secondsLeft(deadline, now) + 59L) / 60L).toInt()
        ui { status.text = getString(R.string.pair_time_left, minutes) }

        var waitMs = POLL_MS
        val take = try {
          // main-thread-ok: the poll loop runs on the hand-over's worker thread, never the UI thread
          runBlocking { HttpWorkerApi.forApp(applicationContext).pairTake(id) }
        } catch (t: Throwable) {
          /* a dropped poll is not a dead hand-over: the loop asks again inside the window */
          Trace.mark("pair.take.failed " + t.javaClass.simpleName)
          null
        }
        when (take) {
          is PairTake.Throttled -> {
            /* the per-address counter, not this box: asking again immediately spends the rest of the
               window on refusals, so the loop slows down instead */
            waitMs = THROTTLED_MS
            Trace.mark("pair.take.throttled")
          }
          is PairTake.Blob -> {
            val bytes = try { Base64.decode(take.blob, Base64.NO_WRAP) } catch (t: Throwable) { null }
            if (bytes != null) {
              /* THE OLD PHONE'S EPHEMERAL PUBLIC RIDES WITH THE BLOB, so the new phone can derive
                 the same key without another channel: `id|sourcePub|sealed`, all base64. */
              val parts = String(bytes, Charsets.UTF_8).split("|")
              if (parts.size == 3 && parts[0] == "S") {
                val sourcePub = parts[1]
                val sealed = Base64.decode(parts[2], Base64.NO_WRAP)
                val material = PairHandover.openMaterial(code, sourcePub, eph, sealed)
                if (material == null) {
                  attempts++
                  Trace.mark("pair.open.wrong " + attempts)
                  ui {
                    status.text = if (attempts >= PairHandover.MAX_ATTEMPTS) {
                      polling = false
                      targetEphemeral = null
                      Trace.mark("pair.attempts.exhausted")
                      getString(R.string.pair_attempts_exhausted)
                    } else {
                      getString(R.string.pair_wrong_code)
                    }
                  }
                  if (attempts >= PairHandover.MAX_ATTEMPTS) return@execute
                } else {
                  val peer = try {
                    // main-thread-ok: inside the poll's worker thread, before any UI update
                    runBlocking { HttpWorkerApi.forApp(applicationContext).peerPublic() }.orEmpty()
                  } catch (t: Throwable) {
                    ""
                  }
                  val adopted = PairHandover.adopt(applicationContext, material, peer)
                  ui {
                    status.text = if (adopted) getString(R.string.pair_done) else getString(R.string.pair_refused)
                  }
                  Trace.mark(if (adopted) "pair.done" else "pair.refused")
                  polling = false
                  return@execute
                }
              }
            }
          }
          else -> { /* no live blob: not written yet, or already taken - the deadline decides */ }
        }
        try { Thread.sleep(waitMs) } catch (t: InterruptedException) { return@execute }
      }
    }
  }

  // ---- the old phone -------------------------------------------------------------------------

  private fun showAsOldPhone() {
    heading(getString(R.string.pair_old_title))
    body(getString(R.string.pair_shared_key_sentence))
    body(getString(R.string.pair_old_body))

    val field = EditText(this).apply {
      inputType = InputType.TYPE_CLASS_NUMBER
      hint = "000000"
      textSize = 28f
      gravity = Gravity.CENTER
      setTextColor(Color.WHITE)
    }
    column.addView(field)

    /* THE COMPARISON IS TWO TAPS, IN THIS ORDER: take the public out of the box and show what it
       hashes to, then - only after the person has looked at the other screen - seal. The button's
       label is the state, so there is nothing on this screen that seals on a single tap. */
    body(getString(R.string.pair_fingerprint_label))
    val shown = mono("")

    val status = body("")
    /* the listener reads `send`, so the button exists before the listener is attached */
    val send = Button(this)
    val notMatching = Button(this)
    notMatching.apply {
      text = getString(R.string.pair_old_not_matching)
      visibility = View.GONE
      setOnClickListener {
        confirmedFingerprint = ""
        targetPub = ""
        shown.text = ""
        notMatching.visibility = View.GONE
        send.text = getString(R.string.pair_old_look)
        send.isEnabled = true
        status.text = getString(R.string.pair_fingerprint_mismatch)
        Trace.mark("pair.old.fingerprint.refused")
      }
    }

    send.apply {
      text = getString(R.string.pair_old_look)
      setOnClickListener {
        if (confirmedFingerprint.isEmpty()) {
          lookForTarget(field, shown, status, send, notMatching)
        } else {
          moveTheKey(field, status, send, notMatching)
        }
      }
    }
    column.addView(send)
    column.addView(notMatching)
  }

  /** First tap: take the new phone's public out of the box and show what it hashes to. */
  private fun lookForTarget(field: EditText, shown: TextView, status: TextView, send: Button, notMatching: Button) {
    val entered = field.text.toString().trim()
    if (entered.length != 6) {
      status.text = getString(R.string.pair_wrong_code)
      return
    }
    code = entered
    send.isEnabled = false
    Trace.mark("pair.old.look")
    worker.execute {
      val id = PairHandover.storageId(entered, PairHandover.BOX_NEW_TO_OLD)
      /* THE NEW PHONE'S PUBLIC COMES OUT OF THE BOX FIRST. Without it there is nothing to derive
         against, and sealing to nothing is exactly the failure this refuses. */
      val take = try {
        // main-thread-ok: this runs on the hand-over's own worker thread, never the UI thread
        runBlocking { HttpWorkerApi.forApp(applicationContext).pairTake(id) }
      } catch (t: Throwable) {
        Trace.mark("pair.old.take.failed " + t.javaClass.simpleName)
        null
      }
      if (take is PairTake.Throttled) {
        /* the address is over the take budget: the answer is to wait, not to type the digits again */
        Trace.mark("pair.old.throttled")
        ui { status.text = getString(R.string.pair_no_target); send.isEnabled = true }
        return@execute
      }
      val pub = if (take is PairTake.Blob) {
        val parts = String(Base64.decode(take.blob, Base64.NO_WRAP), Charsets.UTF_8).split("|")
        if (parts.size == 2 && parts[0] == "T") parts[1] else ""
      } else {
        ""
      }
      if (pub.isEmpty()) {
        Trace.mark("pair.old.no-target")
        ui { status.text = getString(R.string.pair_no_target); send.isEnabled = true }
        return@execute
      }
      targetPub = pub
      confirmedFingerprint = PairHandover.fingerprint(pub)
      ui {
        shown.text = PairHandover.displayFingerprint(confirmedFingerprint)
        send.text = getString(R.string.pair_old_send)
        send.isEnabled = true
        notMatching.visibility = View.VISIBLE
        status.text = getString(R.string.pair_old_compare)
      }
      Trace.mark("pair.old.fingerprint.shown " + confirmedFingerprint)
    }
  }

  /** Second tap: seal, with exactly the twelve characters this screen showed. */
  private fun moveTheKey(field: EditText, status: TextView, send: Button, notMatching: Button) {
    val entered = code.ifEmpty { field.text.toString().trim() }
    if (!PairHandover.maySeal(confirmedFingerprint, targetPub)) {
      /* the box changed under the screen, or the confirmation was cleared: nothing is sealed */
      Trace.mark("pair.old.fingerprint.stale")
      confirmedFingerprint = ""
      send.text = getString(R.string.pair_old_look)
      send.isEnabled = true
      notMatching.visibility = View.GONE
      status.text = getString(R.string.pair_fingerprint_mismatch)
      return
    }
    send.isEnabled = false
    notMatching.isEnabled = false
    Trace.mark("pair.old.submit")
    worker.execute {
      val eph = PairHandover.newEphemeral()
      val sealed = PairHandover.sealMaterial(applicationContext, entered, targetPub, confirmedFingerprint, eph)
      if (sealed == null) {
        ui {
          status.text = getString(R.string.pair_refused)
          send.isEnabled = true
          notMatching.isEnabled = true
        }
        return@execute
      }
      val wire = "S|" + PairHandover.rawPublic(eph.public) + "|" +
        Base64.encodeToString(sealed, Base64.NO_WRAP)
      var spent = false
      val ok = try {
        // main-thread-ok: inside the hand-over's worker thread, never the UI thread
        runBlocking {
          HttpWorkerApi.forApp(applicationContext).pairPut(
            PairHandover.storageId(entered, PairHandover.BOX_OLD_TO_NEW),
            Base64.encodeToString(wire.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
          )
        }
        true
      } catch (t: WorkerException.Http) {
        /* `gone`: the box died between the take and this put, and the new phone has to make a new
           code - telling the person "it did not work" would send them round the same loop */
        spent = t.code == "gone" || t.status == 410
        Trace.mark(if (spent) "pair.put.gone" else "pair.put.failed " + t.status)
        false
      } catch (t: Throwable) {
        Trace.mark("pair.put.failed " + t.javaClass.simpleName)
        false
      }
      ui {
        status.text = when {
          ok -> getString(R.string.pair_old_sent)
          spent -> getString(R.string.pair_box_spent)
          else -> getString(R.string.pair_refused)
        }
        if (!ok) { send.isEnabled = true; notMatching.isEnabled = true }
      }
    }
  }

  // ---- small screen helpers ------------------------------------------------------------------

  private fun heading(text: String) {
    column.addView(TextView(this).apply {
      this.text = text
      textSize = 24f
      setTextColor(Color.WHITE)
      setPadding(0, 0, 0, 24)
    })
  }

  private fun body(text: String): TextView {
    val v = TextView(this).apply {
      this.text = text
      textSize = 16f
      setTextColor(Color.parseColor("#B9C2CC"))
      setPadding(0, 0, 0, 18)
    }
    column.addView(v, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    return v
  }

  /** The twelve characters: monospace and spaced out, because they are read across two phones. */
  private fun mono(text: String): TextView {
    val v = TextView(this).apply {
      this.text = text
      textSize = 26f
      typeface = Typeface.MONOSPACE
      gravity = Gravity.CENTER
      setTextColor(Color.parseColor("#7FD1AE"))
      setPadding(0, 8, 0, 24)
    }
    column.addView(v)
    return v
  }

  private fun ui(block: () -> Unit) = runOnUiThread { try { block() } catch (t: Throwable) { } }

  companion object {
    private const val EXTRA_MODE = "pair_mode"

    /**
     * Twelve seconds: fifty takes in the ten minutes, so the old phone's own take from the same
     * address cannot push the address over the worker's sixty. A throttle that only just misses is a
     * throttle that hits on a slow day.
     */
    private const val POLL_MS = 12_000L

    /** After a 429 the loop waits this long: hammering a per-address counter only extends it. */
    private const val THROTTLED_MS = 30_000L

    @JvmField val MODE_NEW = "new"
    @JvmField val MODE_OLD = "old"

    @JvmStatic
    fun intent(context: Context, mode: String): Intent =
      Intent(context, PairActivity::class.java).putExtra(EXTRA_MODE, mode)
  }
}
