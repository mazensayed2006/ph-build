package com.devicehealth.app.harness

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * THE EMOJI BAR IS NOT IN THE MENU'S WINDOW, AND THAT IS WHY PRESSING IT THREW HIM OUT.
 *
 * His report (30/12): "when he presses on the reaction bar, the menu treats it as a tap in the chat,
 * so it throws him out." The cause is structural, not a stray listener:
 *
 *   - `ConversationContextMenu` is a `PopupWindow` with `isOutsideTouchable = true` and no touch
 *     interceptor (the interceptor had been removed on purpose, because it used to swallow the one
 *     event that dismisses a non-focusable popup);
 *   - the emoji strip is drawn by the OVERLAY (`ChatReactionOverlayController`), not by that popup;
 *   - so a press on an emoji is an ACTION_OUTSIDE for the popup, the popup dismisses, and its dismiss
 *     listener takes the strip with it before `commit(index)` ever runs.
 *
 * The fix claims exactly one event: an ACTION_OUTSIDE whose point is inside the strip's rectangle, in
 * the popup's coordinates. Everything else must still dismiss, or the earlier fix is undone - which is
 * the failure mode these assertions exist to catch, because it would look like a fix and behave like
 * the old bug.
 *
 * What happens after a reaction, decided rather than inherited from the dismiss path: the reaction is
 * applied, the menu and the strip close together, and the message keeps its chip. `onReactionSelected`
 * in `ConversationFragment` already hides the overlay, and the menu goes with it.
 */
class ReactionBarTouchTest {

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

    private fun menu(): String =
        sourceFile("conversation-port/org/thoughtcrime/securesms/conversation/ConversationContextMenu.kt").readText()

    private fun controller(): String =
        sourceFile("conversation-port/org/thoughtcrime/securesms/conversation/v2/ChatReactionOverlayController.kt").readText()

    @Test
    fun the_popup_claims_only_an_outside_touch_that_the_strip_handler_took() {
        val text = menu()
        assertTrue(
            "the menu popup must install the narrow interceptor again",
            text.contains("setTouchInterceptor")
        )
        assertTrue(
            "and it must claim ONLY an ACTION_OUTSIDE the strip handler answered true for - a blanket " +
                "true is the bug that was fixed before this one",
            text.contains("event.action == MotionEvent.ACTION_OUTSIDE && onOutsideTouchOnStrip(event)")
        )
        assertTrue(
            "the reason the old interceptor was removed has to stay in the file, or the next reader " +
                "deletes this one for the same good reason",
            text.contains("NO TOUCH INTERCEPTOR, AND THAT IS THE FIX") &&
                text.contains("AND THE INTERCEPTOR IS BACK, NARROWLY")
        )
    }

    @Test
    fun the_overlay_answers_for_the_strip_and_nothing_else() {
        val text = controller()
        assertTrue(
            "the controller must hand the menu its strip handler",
            text.contains("ConversationContextMenu(menuAnchor(), builtMenu.items, ::onOutsideTouchOnStrip)")
        )
        val handler = text.substringAfter("private fun onOutsideTouchOnStrip(").substringBefore("private fun commit(")
        assertTrue(
            "a touch outside the strip's rectangle must answer false so the menu still dismisses; it reads:\n$handler",
            handler.contains("return false") && handler.contains("g.stripTop") && handler.contains("g.stripEnd")
        )
        assertTrue(
            "and a touch inside it must commit a slot through the same path as an accessibility click",
            handler.contains("onEmojiClicked(index)")
        )
        assertTrue(
            "the slot must come from the scrubber's own mapping, not a second copy of the arithmetic: the " +
                "strip's ends are in layout order, so under RTL a local calculation takes every tap for no " +
                "slot at all. It reads:\n$handler",
            handler.contains("scrubber.slotAt(x, y)") &&
                !handler.contains("REACTION_EMOJI_COUNT") &&
                !handler.contains("stripStart")
        )
    }

    @Test
    fun the_strip_rectangle_and_the_popup_origin_are_compared_in_one_coordinate_space() {
        val text = controller()
        assertTrue(
            "an ACTION_OUTSIDE arrives in the popup's coordinates and the strip is measured in the " +
                "overlay's, so the handler must add the popup's origin before comparing",
            text.contains("private var menuOriginX") && text.contains("event.x + menuOriginX")
        )
        assertTrue(
            "and that origin has to be the one the menu was actually shown at",
            text.contains("menuOriginX = originInWindow.x + placement.menuOffsetX")
        )
    }
}
