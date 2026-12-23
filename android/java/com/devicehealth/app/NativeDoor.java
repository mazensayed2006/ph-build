/*
 * OURS. The hidden door, natively.
 *
 * Five taps on the health screen are the only way in. The page's door walked the whole way itself -
 * five taps, the lock, then the page's own chat - and the native door keeps the same three steps with
 * the same pieces, only the last one is the native conversation:
 *
 *   five taps (NativeHealthActivity) -> RESULT_HIDDEN (MainActivity) -> PinActivity -> ChatEntry
 *
 * `PinActivity` is the same lock screen the page asks for, unchanged in what it proves; what changes
 * here is where it goes when the PIN is accepted. The page's own door (`askPinNow`, the web lock) is
 * not touched: it still ends in the page's chat, and the normal sign-in path does not see any of this.
 *
 * One switch, and it is the only thing to change to put the page's door back:
 *
 *   NativeDoor.ENABLED = false
 *
 * With it off, RESULT_HIDDEN asks the page for its own door exactly as it did before this file
 * existed, and PinActivity never opens a chat by itself.
 */
package com.devicehealth.app;

final class NativeDoor {

    /* true: the hidden entry ends in the native conversation. false: it ends in the page's chat,
       which is what the app did before the native door existed. */
    static final boolean ENABLED = false;

    private NativeDoor() {}

    /* The three things the page used to do for the host, as calls a native screen can make. They
       are additive: the page keeps its own versions, and with ENABLED off nothing here is reached. */

    /** Back to the root, the health page - the page's `__phHome`. The chat's back does the same. */
    static void goHome(android.app.Activity a) {
        if (a == null) return;
        try { a.finishAffinity(); } catch (Throwable t) {}
    }

    /** The native conversation, whichever screen asks - the page's `__phOpenWebChat`, natively. */
    static boolean openConversation(android.app.Activity a) {
        if (!ENABLED || a == null) return false;
        try {
            org.thoughtcrime.securesms.bridge.ChatEntry.open(a);
            return true;
        } catch (Throwable t) {
            android.util.Log.w("NativeDoor", "the native conversation did not open", t);
            return false;
        }
    }
}
