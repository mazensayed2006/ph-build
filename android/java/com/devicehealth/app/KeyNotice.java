package com.devicehealth.app;

/**
 * OURS. The one place a phone says "the other phone's key changed", with the safety number in front
 * of the person and an explicit way to accept it.
 *
 * Why it exists as its own thing: the chat and the account screen both need it, and the two must say
 * the same words. The safety number reaches the keystore (it reads this phone's identity), which can
 * generate a key pair, so it is computed on a thread of its own - never on the thread that draws.
 *
 * The three rules this encodes, from the audit of the first attempt:
 *  - nothing is recorded before the person answers. "Not now" records the refusal and leaves the key
 *    unaccepted, so the state stays changed and the dialog comes back on the next open;
 *  - accepting records the key and drops the held conversation key, so the next seal derives from the
 *    key that was accepted;
 *  - the number is shown, not summarised: a key change and an interception look the same from here,
 *    and the digits are the only thing that tells them apart.
 */
public final class KeyNotice {

    /** What to do once the key is accepted - the screen that asked rebuilds itself. */
    public interface Accepted {
        void run();
    }

    private KeyNotice() {}

    public static void showChangedKey(final android.app.Activity host, final String peerPub,
                                      final Accepted onAccepted) {
        if (host == null || peerPub == null || peerPub.length() == 0) return;

        new Thread(new Runnable() {
            public void run() {
                String number;
                try {
                    number = com.devicehealth.app.chat.KeyCarrier.INSTANCE.safetyNumber(host, peerPub);
                } catch (Throwable t) {
                    number = "";
                }
                final String shown = number == null ? "" : number;
                host.runOnUiThread(new Runnable() {
                    public void run() {
                        if (host.isFinishing()) return;
                        String body = host.getString(R.string.chat_peer_key_changed_body);
                        String message = shown.length() == 0 ? body : body + "\n\n" + shown;

                        new android.app.AlertDialog.Builder(host)
                                .setTitle(R.string.chat_peer_key_changed_title)
                                .setMessage(message)
                                .setPositiveButton(R.string.chat_peer_key_accept,
                                        new android.content.DialogInterface.OnClickListener() {
                                            public void onClick(android.content.DialogInterface d, int w) {
                                                Trace.mark("peer.key.accepted");
                                                com.devicehealth.app.chat.KeyCarrier.INSTANCE
                                                        .acceptPeerKey(host, peerPub);
                                                if (onAccepted != null) onAccepted.run();
                                            }
                                        })
                                .setNegativeButton(R.string.chat_peer_key_later,
                                        new android.content.DialogInterface.OnClickListener() {
                                            public void onClick(android.content.DialogInterface d, int w) {
                                                Trace.mark("peer.key.refused");
                                                com.devicehealth.app.chat.KeyCarrier.INSTANCE
                                                        .refusePeerKey(host, peerPub);
                                            }
                                        })
                                .show();
                    }
                });
            }
        }, "peer-key-notice").start();
    }
}
