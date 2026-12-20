package com.devicehealth.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.MediaController;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;

/* the video he just recorded, played by the phone itself: no page, no WebView, no network.
   the clip is the file on this phone; the caption and the send button sit under it. */
public class VideoPreviewActivity extends Activity {

    private VideoView vv;
    private EditText cap;

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        String path = getIntent().getStringExtra("path");

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF000000);
        root.setFitsSystemWindows(true);

        FrameLayout stage = new FrameLayout(this);
        root.addView(stage, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        vv = new VideoView(this);
        stage.addView(vv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        /* close button, top left, over the video */
        ImageButton close = new ImageButton(this);
        close.setImageResource(android.R.drawable.ic_menu_close_clear_cancel);
        close.setBackgroundColor(0x66000000);
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(dp(44), dp(44));
        clp.gravity = Gravity.TOP | Gravity.LEFT;
        clp.topMargin = dp(10);
        clp.leftMargin = dp(10);
        close.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { setResult(RESULT_CANCELED); finish(); }
        });
        stage.addView(close, clp);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(0xFF0B141A);
        bar.setPadding(dp(10), dp(8), dp(10), dp(10));

        cap = new EditText(this);
        cap.setHint("إضافة شرح توضيحي…");
        cap.setTextColor(0xFFE9EDEF);
        cap.setHintTextColor(0xFF8696A0);
        cap.setTextSize(15);
        cap.setSingleLine(true);
        cap.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        cap.setBackgroundColor(0xFF1F2C34);
        cap.setPadding(dp(14), dp(8), dp(14), dp(8));
        LinearLayout.LayoutParams clp2 = new LinearLayout.LayoutParams(0, dp(46), 1f);
        clp2.rightMargin = dp(8);
        bar.addView(cap, clp2);

        TextView send = new TextView(this);
        send.setText("➤");
        send.setTextSize(20);
        send.setTextColor(Color.WHITE);
        send.setGravity(Gravity.CENTER);
        send.setBackgroundColor(0xFF00A884);
        send.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Intent out = new Intent();
                String t = cap.getText() == null ? "" : cap.getText().toString().trim();
                out.putExtra("caption", t);
                setResult(RESULT_OK, out);
                finish();
            }
        });
        bar.addView(send, new LinearLayout.LayoutParams(dp(52), dp(46)));
        root.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        setContentView(root);

        try {
            vv.setVideoPath(path);
            MediaController mc = new MediaController(this);
            mc.setAnchorView(vv);
            vv.setMediaController(mc);
            vv.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                public void onPrepared(MediaPlayer mp) {
                    mp.setLooping(false);
                    try { vv.start(); } catch (Throwable t) {}
                }
            });
            vv.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                public boolean onError(MediaPlayer mp, int what, int extra) {
                    Toast.makeText(VideoPreviewActivity.this, "تعذّر تشغيل الفيديو", Toast.LENGTH_SHORT).show();
                    return true;
                }
            });
            vv.start();
        } catch (Throwable t) {
            Toast.makeText(this, "تعذّر تشغيل الفيديو", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        try { if (vv != null && vv.isPlaying()) vv.pause(); } catch (Throwable t) {}
    }
}
