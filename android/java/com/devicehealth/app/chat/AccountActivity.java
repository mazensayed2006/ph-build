package com.devicehealth.app.chat;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.devicehealth.app.NativeDash;
import com.devicehealth.app.NativeProfile;
import com.devicehealth.app.Trace;

import org.json.JSONObject;

/* OURS: the account screen, reached from the conversation's menu.

   Two names, and both are the ones the chat header reads: mine (this account's display name, which
   the other phone shows) and the other phone's. Mine is edited through POST /api/me - the session is
   the authority - and the other phone's through POST /api/manage/peer, which is the owner's door and
   says so when it is not the owner. No contacts are read anywhere: the names come from our own
   account on the bridge. */
public class AccountActivity extends Activity {

    private static final String MY_NAME = "My name";
    private static final String PEER_NAME = "The other phone";

    private TextView myName;
    private TextView peerName;
    private TextView status;
    private String token = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Trace.mark("account.screen");

        token = NativeProfile.token(this);

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20);
        page.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText("Account");
        title.setTextSize(22);
        page.addView(title);

        myName = row(page, MY_NAME);
        peerName = row(page, PEER_NAME);

        status = new TextView(this);
        status.setTextSize(13);
        status.setPadding(0, dp(12), 0, 0);
        page.addView(status);

        setContentView(page);
        load();
    }

    private int dp(int value) {
        return (int) (getResources().getDisplayMetrics().density * value);
    }

    /** A label, the name, and the button that changes it. */
    private TextView row(LinearLayout page, String label) {
        TextView head = new TextView(this);
        head.setText(label);
        head.setTextSize(13);
        head.setPadding(0, dp(18), 0, 0);
        page.addView(head);

        LinearLayout line = new LinearLayout(this);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);

        final TextView value = new TextView(this);
        value.setText("\u2014");
        value.setTextSize(18);
        value.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        line.addView(value);

        Button edit = new Button(this);
        edit.setText("Change");
        edit.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { ask(label, value.getText().toString()); }
        });
        line.addView(edit);

        page.addView(line);
        return value;
    }

    private void load() {
        if (token.length() == 0) {
            status.setText("This phone is not linked to an account yet.");
            return;
        }
        new Thread(new Runnable() {
            public void run() {
                final NativeProfile.Result r = NativeDash.me(token);
                runOnUiThread(new Runnable() {
                    public void run() { show(r); }
                });
            }
        }).start();
    }

    private void show(NativeProfile.Result r) {
        if (r == null || r.kind != NativeProfile.OK || r.json == null) {
            status.setText("The account could not be read just now.");
            Trace.fail("account.load", new IllegalStateException("account read failed"));
            return;
        }
        JSONObject user = r.json.optJSONObject("user");
        JSONObject peer = r.json.optJSONObject("peer");
        String mine = user == null ? "" : user.optString("displayName", "");
        String myUser = user == null ? "" : user.optString("username", "");
        myName.setText(mine.length() > 0 ? mine : (myUser.length() > 0 ? myUser : "\u2014"));
        if (peer == null) {
            peerName.setText("Not paired yet");
        } else {
            String pn = peer.optString("displayName", "");
            String pu = peer.optString("username", "");
            peerName.setText(pn.length() > 0 ? pn : (pu.length() > 0 ? pu : "\u2014"));
            PeerName.remember(this, pu);
        }
        status.setText("");
    }

    private void ask(final String label, String current) {
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setText(current);

        new AlertDialog.Builder(this)
                .setTitle(label)
                .setView(input)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { save(label, input.getText().toString()); }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void save(final String label, final String name) {
        final boolean mine = MY_NAME.equals(label);
        status.setText("Saving\u2026");
        new Thread(new Runnable() {
            public void run() {
                final NativeProfile.Result r = mine
                        ? NativeDash.setDisplayName(token, name)
                        : NativeDash.peerUsername(token, name);
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (r == null || r.kind != NativeProfile.OK) {
                            status.setText(mine
                                    ? "The name was not saved."
                                    : "Only the owner can change the other phone's name.");
                            Trace.fail("account.save", new IllegalStateException("save refused: " + label));
                            return;
                        }
                        Trace.mark("account.saved");
                        load();
                    }
                });
            }
        }).start();
    }
}
