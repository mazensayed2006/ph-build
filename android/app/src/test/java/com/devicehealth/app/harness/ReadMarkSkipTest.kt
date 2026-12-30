package com.devicehealth.app.harness

import com.devicehealth.app.chat.ReadMarks
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * THE READ-MARK SKIP RULE, PINNED BY NAME, BECAUSE A COUNTER WAS READ AS A DEFECT.
 *
 * On the morning of 30/12 the feed carried `read.tally seen=119 computed=119 posted=83 skipped=35`
 * and 35 was read as 35 receipts that had been dropped. It is not that: the worker's read mark is
 * cumulative - "every message of theirs up to the id sent, that has no read_at yet" - so a mark that
 * is already at or beyond the newest incoming id has nothing new to say, and re-posting it would buy
 * nothing but rows. The phone was opening the chat with nothing newer from her, about three times an
 * hour, all night.
 *
 * The three cases are asserted here by name so the next reader of that counter has the rule in front
 * of them:
 *
 *   1. mark >= newest, not forced  -> SKIP   (nothing new to say; the tick was applied when the
 *                                             earlier mark was posted, so the receiver loses nothing)
 *   2. mark <  newest, not forced  -> SEND   (there is something new)
 *   3. forced                      -> SEND   (the freeze flush: the high-water mark has already
 *                                             moved and the receipts were swallowed, which is the
 *                                             whole reason flushAll ignores it)
 *
 * And the one case where a skip COULD have hidden a loss is asserted against the source: a frozen
 * worker answers `200 {ok:true, frozen:true}` and writes nothing, so `HttpWorkerApi.markRead` must
 * return `ok && !frozen` - otherwise the phone would call that a post, move its own mark, and never
 * send that id again. That is read out of the file rather than described, so a later edit that
 * drops `&& !frozen` fails here instead of losing a receipt on his phone.
 */
class ReadMarkSkipTest {

    @Test
    fun a_mark_already_at_the_newest_is_skipped() {
        assertTrue(
            "mark == newest has nothing new to say and must be skipped",
            ReadMarks.shouldSkip(force = false, mark = 100L, newest = 100L)
        )
        assertTrue(
            "a mark ahead of the newest (the row was deleted or the sync went back) is still skipped",
            ReadMarks.shouldSkip(force = false, mark = 140L, newest = 100L)
        )
    }

    @Test
    fun a_mark_below_the_newest_is_sent() {
        assertFalse(
            "there is something newer from her, so the mark must go",
            ReadMarks.shouldSkip(force = false, mark = 99L, newest = 100L)
        )
        assertFalse(
            "a phone that has never posted a mark (0) must send the first one",
            ReadMarks.shouldSkip(force = false, mark = 0L, newest = 1L)
        )
    }

    @Test
    fun the_freeze_flush_sends_even_when_the_mark_is_current() {
        assertFalse(
            "flushAll sends on purpose: the freeze moved the high-water mark and swallowed the receipts",
            ReadMarks.shouldSkip(force = true, mark = 100L, newest = 100L)
        )
    }

    /**
     * Gradle runs the unit tests with its working directory at `android/app`, and the sources are one
     * level up at `android/java`, so a fixed guess is the wrong shape - walk up and take the first
     * place the file actually is (the same shape SendPathInvariantTest uses, for the same reason).
     */
    private fun sourceFile(relative: String): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        var hops = 0
        while (dir != null && hops < 8) {
            for (candidate in listOf(File(dir, relative), File(dir, "android/$relative"))) {
                if (candidate.isFile) return candidate
            }
            dir = dir.parentFile
            hops++
        }
        throw AssertionError("could not find $relative walking up from ${System.getProperty("user.dir")}")
    }

    @Test
    fun a_frozen_answer_is_not_a_post() {
        val text = sourceFile("java/com/devicehealth/app/net/HttpWorkerApi.kt").readText()
        assertTrue(
            "a frozen answer writes nothing, so markRead must return `ok && !frozen`; without the " +
                "`!frozen` the phone moves its own mark on a receipt the worker threw away",
            text.contains("o.optBoolean(\"ok\", false) && !frozen")
        )
        assertTrue(
            "and the frozen flag has to be read from the answer at all",
            text.contains("val frozen = o.optBoolean(\"frozen\", false)")
        )
    }
}
