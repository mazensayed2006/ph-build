package com.devicehealth.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;

import org.json.JSONObject;

/* OURS: the owner dashboard's plumbing.

   The dashboard is a screen of its own (NativeOwnerDashActivity), opened from the chat's own menu.
   The four sections are built by NativeDashSections; this file is only the calls
   they make, against the same worker routes the page's own dashboard calls (src/app.js lines
   879-1180): /api/manage/peer, /api/manage/peer/provision, /api/manage/peer/revoke, /api/usage,
   /api/pin/set and /api/pin/verify.

   The token is the one the page keeps in its own localStorage under 'ph_t' - the same session
   NativeLogin hands the app and NativeProfile reads. Nothing new is stored here, and no password
   or PIN is written anywhere: a PIN change goes to the server and then into PinStore, which is the
   phone's own record of the same lock.

   See android/NATIVE-OWNER-DASH.md. */
final class NativeDash {

    /* THE SWITCH. One constant, one place: false and the four sections are not built at all, none of
       their routes is called, and the account screen is the screen it was before this work. Nothing
       else has to change to turn the dashboard off on a phone that has trouble with it. */
    static final boolean ENABLED = true;

    /* the page's own key for the recovery words (src/app.js, recWords()): the page makes the code,
       this screen shows the one the page already holds rather than making a second one */
    static final String KEY_REC_WORDS = "ph_rec_words";

    private NativeDash() {}

    /* The screen itself. The settings screen's row is drawn only for the owner (it asks /api/me
       first), and the screen asks again when it opens - so a build with the row hidden on the wrong
       account is not the only thing keeping it closed. */
    static boolean startIfEnabled(Activity from) {
        if (!ENABLED || from == null) return false;
        try {
            from.startActivity(new Intent(from, NativeOwnerDashActivity.class));
            try { from.overridePendingTransition(0, 0); } catch (RuntimeException ignored) {}
            return true;
        } catch (Exception e) {
            android.util.Log.e("NativeDash", "NativeOwnerDashActivity did not start", e);
            return false;
        }
    }

    /* ---------- the other phone ---------- */

    /* GET api/manage/peer -> {peer:{id, username, displayName, appSeen, svcSeen, alarmSeen}}
       owner only: the worker answers 403 to anyone else, and that answer is shown as it comes */
    /* GET api/me -> {user:{id, username, displayName, isOwner}, peer:{...}, paired:bool} */
    static NativeProfile.Result me(String token) {
        return NativeProfile.call("api/me", "GET", null, token);
    }

    /* POST api/me {displayName} -> {ok, displayName}. The account's own name, the one the other
       phone shows in its chat header: the session is the authority, no admin key. */
    static NativeProfile.Result setDisplayName(String token, String name) {
        JSONObject b = new JSONObject();
        try {
            b.put("displayName", name == null ? "" : name);
        } catch (Exception e) {
            return new NativeProfile.Result(NativeProfile.OFFLINE, "", null);
        }
        return NativeProfile.call("api/me", "POST", b, token);
    }

    static NativeProfile.Result peer(String token) {
        return NativeProfile.call("api/manage/peer", "GET", null, token);
    }

    /* POST api/manage/peer {newUsername} -> {peer:{...}} */
    static NativeProfile.Result peerUsername(String token, String newUsername) {
        JSONObject b = new JSONObject();
        try {
            b.put("newUsername", newUsername);
        } catch (Exception e) {
            return new NativeProfile.Result(NativeProfile.OFFLINE, "", null);
        }
        return NativeProfile.call("api/manage/peer", "POST", b, token);
    }

    /* POST api/manage/peer {newPassword} -> {peer:{...}} */
    static NativeProfile.Result peerPassword(String token, String next) {
        JSONObject b = new JSONObject();
        try {
            b.put("newPassword", next);
        } catch (Exception e) {
            return new NativeProfile.Result(NativeProfile.OFFLINE, "", null);
        }
        return NativeProfile.call("api/manage/peer", "POST", b, token);
    }

    /* POST api/manage/peer/provision {username} -> {ok, code, length, expiresAt, ttlSeconds}
       eight characters, an hour, once.

       OURS: the account is named. Without a name the worker falls back to "the first other account"
       for an owner (src/api.js peerRowAdmin), and after "remove the device" the pairing is gone, so
       that fallback can hand out a code for an account that is not the other phone - and the phone
       that redeems it pairs to that account. The worker has taken `username` for exactly this since
       the route was written; the client now sends it. */
    static NativeProfile.Result provision(String token, String username) {
        JSONObject b = new JSONObject();
        try {
            if (username != null && username.length() > 0) b.put("username", username);
        } catch (Exception e) {
            return new NativeProfile.Result(NativeProfile.OFFLINE, "", null);
        }
        return NativeProfile.call("api/manage/peer/provision", "POST", b, token);
    }

    /* POST api/peer/invite -> {code, expiresAt, expiresInSec} - the owner's code for a second
       person. A code carries a pairing, never an ownership: 403 owner_only, 409 already_paired, 429 */
    static NativeProfile.Result invite(String token) {
        return NativeProfile.call("api/peer/invite", "POST", new JSONObject(), token);
    }

    /* POST api/peer/accept {code} -> {ok, peer:{id,username}, pairedAt} - the invited side.
       404 invalid_code, 409 code_used / already_paired, 410 code_expired, 400 self_invite */
    static NativeProfile.Result accept(String token, String code) {
        JSONObject b = new JSONObject();
        try {
            b.put("code", code);
        } catch (Exception e) {
            return new NativeProfile.Result(NativeProfile.OFFLINE, "", null);
        }
        return NativeProfile.call("api/peer/accept", "POST", b, token);
    }

    /* POST api/manage/peer/revoke {username} -> {ok, revoked, at, unpaired}

       Named for the same reason the code is: a revoke that cannot find the paired peer must not
       fall back to "the first other account", because revoking the wrong account signs a device out
       and holds it at the door. */
    static NativeProfile.Result revoke(String token, String username) {
        JSONObject b = new JSONObject();
        try {
            if (username != null && username.length() > 0) b.put("username", username);
        } catch (Exception e) {
            return new NativeProfile.Result(NativeProfile.OFFLINE, "", null);
        }
        return NativeProfile.call("api/manage/peer/revoke", "POST", b, token);
    }

    /* ---------- the day's usage ---------- */

    /* GET api/usage -> {used, limit, percent, level, degraded, exact, ...}. The count is the
       worker's own ledger, so it is shown as approximate (≈) and never as a measured number; a
       route that answers without numbers leaves the line at "—" */
    static NativeProfile.Result usage(String token) {
        return NativeProfile.call("api/usage", "GET", null, token);
    }

    /* ---------- the app lock ---------- */

    /* POST api/pin/set {pin, old_pin} -> {ok, hasPin} */
    static NativeProfile.Result pinSet(String token, String pin, String oldPin) {
        JSONObject b = new JSONObject();
        try {
            b.put("pin", pin);
            b.put("old_pin", oldPin == null ? "" : oldPin);
        } catch (Exception e) {
            return new NativeProfile.Result(NativeProfile.OFFLINE, "", null);
        }
        return NativeProfile.call("api/pin/set", "POST", b, token);
    }

    /* POST api/pin/clear {password} -> {ok, hasPin}: the worker is what clears the lock, and it wants
       the account password because the PIN belongs to the account, not to one screen */
    static NativeProfile.Result pinClear(String token, String password) {
        JSONObject b = new JSONObject();
        try {
            b.put("password", password == null ? "" : password);
        } catch (Exception e) {
            return new NativeProfile.Result(NativeProfile.OFFLINE, "", null);
        }
        return NativeProfile.call("api/pin/clear", "POST", b, token);
    }

    /* POST api/pin/verify {pin} -> {ok, hasPin}: the page verifies what it just set before it
       keeps the phone's own copy, and so does this screen (src/app.js, pinSetupForm) */
    static NativeProfile.Result pinVerify(String token, String pin) {
        JSONObject b = new JSONObject();
        try {
            b.put("pin", pin);
        } catch (Exception e) {
            return new NativeProfile.Result(NativeProfile.OFFLINE, "", null);
        }
        return NativeProfile.call("api/pin/verify", "POST", b, token);
    }

    /* ---------- the recovery code ---------- */

    /* the words the page already holds, in its own storage: empty when it has not made the code
       yet, which the row says in the page's own sentence */
    static String words(Context c) {
        /* the blob first (that is where the page keeps them: rec.w), the page's mirror second */
        return RecoveryStore.words(c);
    }
}
