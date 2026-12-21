package com.devicehealth.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * The clip's screen, built on their player and their trim bar.
 *
 * <p>Their edit page puts a VideoPlayer in the main area, pauses it on open, plays it from the play
 * control, pauses it on a tap, and keeps a trim bar under it bound to the item's trim
 * (feature/media-send/.../screens/edit/video/VideoEditorFragment.kt:75-92, :121-128, :201-206).
 * The player here is their own class, ported as it is from lib/video/src/main/java/org/signal/video/
 * VideoPlayer.java. The trim bar is drawn with their measurements from
 * .../screens/edit/video/trim/VideoTrimBarGeometry.kt and hit with their rules from VideoTrimBar.kt
 * (:147-190): two handles and a playhead, a 24dp touch radius, and a 500ms floor on the range.
 *
 * <p>It hands back the same shape the camera does: the path, the range and the mute, so the page
 * keeps its one send path.
 */
public class VideoEditActivity extends Activity {

  /* their trim bar, in dp, exactly as VideoTrimBarGeometry.kt states them */
  private static final float BAR_HEIGHT = 56;
  private static final float PILL_TOP = 4, PILL_HEIGHT = 48, PILL_RADIUS = 16;
  private static final float STRIP_INSET = 20, STRIP_TOP = 8, STRIP_HEIGHT = 40, STRIP_RADIUS = 8;
  private static final float HANDLE_W = 4, HANDLE_H = 28, HANDLE_TOP = 14, HANDLE_RADIUS = 2;
  private static final float HANDLE_OFFSET = 10;
  private static final float PLAYHEAD_W = 6, PLAYHEAD_RADIUS = 3;
  private static final float TOUCH_RADIUS = 24;
  private static final long MIN_RANGE_MS = 500;
  private static final float DIM = 0.72f;

  private VideoPlayer player;
  private TrimBar bar;
  private ImageView playBadge;
  private TextView muteBtn;
  private TextView timeLabel;
  private String path = "";
  private long durationMs = 0;
  private long startMs = 0, endMs = 0;
  private boolean muted = false;
  private final Handler h = new Handler(Looper.getMainLooper());

  private int dp(float v) { return (int) (v * getResources().getDisplayMetrics().density); }

  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    path = getIntent() != null ? getIntent().getStringExtra("path") : null;
    if (path == null) { finish(); return; }

    FrameLayout root = new FrameLayout(this);
    root.setBackgroundColor(0xFF000000);

    /* their player, their class, filling the screen */
    player = new VideoPlayer(this);
    root.addView(player, new FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    try { player.hideControls(); } catch (Throwable t) {}
    try { player.setOnClickListener(new View.OnClickListener() {
      public void onClick(View v) { pauseAndShowBadge(); }
    }); } catch (Throwable t) {}

    playBadge = new ImageView(this);
    playBadge.setImageResource(R.drawable.cam_play);
    playBadge.setBackground(circle(0x66000000));
    FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(dp(72), dp(72));
    bp.gravity = Gravity.CENTER;
    root.addView(playBadge, bp);
    playBadge.setOnClickListener(new View.OnClickListener() {
      public void onClick(View v) { playFromBadge(); }
    });

    /* the trim bar sits under the player, the way theirs does (VideoEditorFragment.kt:201-206) */
    bar = new TrimBar();
    FrameLayout.LayoutParams trp = new FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, dp(BAR_HEIGHT));
    trp.gravity = Gravity.BOTTOM;
    trp.bottomMargin = dp(96);
    root.addView(bar, trp);

    timeLabel = new TextView(this);
    timeLabel.setTextColor(0xFFFFFFFF);
    timeLabel.setTextSize(13);
    timeLabel.setGravity(Gravity.CENTER);
    timeLabel.setBackground(circle(0x99000000));
    timeLabel.setVisibility(View.GONE);
    FrameLayout.LayoutParams tp = new FrameLayout.LayoutParams(dp(64), dp(28));
    tp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
    tp.bottomMargin = dp(96 + BAR_HEIGHT + 8);
    root.addView(timeLabel, tp);

    LinearLayout tools = new LinearLayout(this);
    tools.setOrientation(LinearLayout.HORIZONTAL);
    tools.setGravity(Gravity.CENTER);
    FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.WRAP_CONTENT, dp(48));
    tlp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
    tlp.bottomMargin = dp(32);
    root.addView(tools, tlp);

    muteBtn = new TextView(this);
    muteBtn.setText("\uD83D\uDD07");
    muteBtn.setTextSize(20);
    muteBtn.setGravity(Gravity.CENTER);
    muteBtn.setBackground(circle(0xCC333333));
    tools.addView(muteBtn, new LinearLayout.LayoutParams(dp(48), dp(48)));
    muteBtn.setOnClickListener(new View.OnClickListener() {
      public void onClick(View v) { toggleMute(); }
    });

    TextView send = new TextView(this);
    send.setText(L("إرسال", "Send"));
    send.setTextSize(15);
    send.setGravity(Gravity.CENTER);
    send.setTextColor(0xFFFFFFFF);
    send.setBackground(circle(0xFF2C6BED));
    LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(dp(88), dp(48));
    slp.leftMargin = dp(12);
    tools.addView(send, slp);
    send.setOnClickListener(new View.OnClickListener() {
      public void onClick(View v) { sendBack(); }
    });

    setContentView(root);

    try { player.setVideoSource(Uri.parse(path.startsWith("file:") ? path : "file://" + path), false, "edit"); }
    catch (Throwable t) {}
    readDuration();
    /* their clip page opens paused on its first frame with the play control showing
       (VideoEditorFragment.kt:121-128) */
    showBadge(true);
  }

  private void readDuration() {
    new Thread(new Runnable() { public void run() {
      long d = 0;
      MediaMetadataRetriever r = new MediaMetadataRetriever();
      try {
        r.setDataSource(path);
        String ms = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
        if (ms != null) d = Long.parseLong(ms);
      } catch (Throwable t) { d = 0; }
      finally { try { r.release(); } catch (Throwable t) {} }
      final long dur = d;
      runOnUiThread(new Runnable() { public void run() {
        durationMs = dur;
        endMs = dur;
        bar.setRange(0, dur);
        bar.loadFrames(path, dur);
      }});
    }}).start();
  }

  private void playFromBadge() {
    try { player.play(); } catch (Throwable t) {}
    showBadge(false);
  }

  private void pauseAndShowBadge() {
    try { player.pause(); } catch (Throwable t) {}
    showBadge(true);
  }

  private void showBadge(boolean show) {
    if (playBadge != null) playBadge.setVisibility(show ? View.VISIBLE : View.GONE);
  }

  private void toggleMute() {
    muted = !muted;
    try { if (muted) player.mute(); else player.unmute(); } catch (Throwable t) {}
    muteBtn.setText(muted ? "\uD83D\uDD07" : "\uD83D\uDD0A");
  }

  private void sendBack() {
    try { player.pause(); } catch (Throwable t) {}
    Intent out = new Intent();
    out.putExtra("path", path);
    out.putExtra("trimStart", startMs);
    out.putExtra("trimEnd", endMs);
    out.putExtra("muted", muted);
    setResult(RESULT_OK, out);
    finish();
  }

  @Override protected void onPause() {
    super.onPause();
    try { player.pause(); } catch (Throwable t) {}
    showBadge(true);
  }

  @Override protected void onDestroy() {
    try { player.cleanup(); } catch (Throwable t) {}
    super.onDestroy();
  }

  private android.graphics.drawable.GradientDrawable circle(int color) {
    android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
    g.setShape(android.graphics.drawable.GradientDrawable.OVAL);
    g.setColor(color);
    return g;
  }

  private String L(String ar, String en) {
    String l = java.util.Locale.getDefault().getLanguage();
    return "ar".equals(l) ? ar : en;
  }

  private String mmss(long ms) {
    long s = Math.max(0, ms / 1000);
    return (s / 60) + ":" + (s % 60 < 10 ? "0" : "") + (s % 60);
  }

  /**
   * Their bar, drawn here: a pill with the film strip inside it, the trimmed part lit and the rest
   * dimmed, two handles and a playhead. Hit testing and dragging follow VideoTrimBar.kt:147-190:
   * a 24dp radius picks the handle under the finger, the handles clamp to a 500ms minimum range,
   * and the playhead only seeks.
   */
  private class TrimBar extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF pill = new RectF(), strip = new RectF();
    private final List<Bitmap> frames = new ArrayList<Bitmap>();
    private String dragging = null;

    TrimBar() { super(VideoEditActivity.this); }

    void setRange(long s, long e) { startMs = s; endMs = e; invalidate(); }

    void loadFrames(final String p2, final long dur) {
      new Thread(new Runnable() { public void run() {
        final List<Bitmap> out = new ArrayList<Bitmap>();
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
          r.setDataSource(p2);
          int n = 10;
          for (int i = 0; i < n; i++) {
            long at = dur > 0 ? (dur * 1000L * i) / n : 0;
            Bitmap bm = r.getFrameAtTime(at, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            if (bm != null) out.add(bm);
          }
        } catch (Throwable t) {}
        finally { try { r.release(); } catch (Throwable t) {} }
        runOnUiThread(new Runnable() { public void run() {
          frames.clear();
          frames.addAll(out);
          invalidate();
        }});
      }}).start();
    }

    @Override protected void onDraw(Canvas c) {
      float w = getWidth(), h = getHeight();
      pill.set(0, dp(PILL_TOP), w, dp(PILL_TOP + PILL_HEIGHT));
      p.setColor(0xCC333333);
      c.drawRoundRect(pill, dp(PILL_RADIUS), dp(PILL_RADIUS), p);

      strip.set(dp(STRIP_INSET), dp(STRIP_TOP), w - dp(STRIP_INSET), dp(STRIP_TOP + STRIP_HEIGHT));
      p.setColor(0xFF1B1B1B);
      c.drawRoundRect(strip, dp(STRIP_RADIUS), dp(STRIP_RADIUS), p);

      if (!frames.isEmpty() && strip.width() > 0) {
        float cell = strip.width() / frames.size();
        for (int i = 0; i < frames.size(); i++) {
          RectF dst = new RectF(strip.left + i * cell, strip.top,
              strip.left + (i + 1) * cell, strip.bottom);
          c.drawBitmap(frames.get(i), null, dst, null);
        }
      }

      /* the parts outside the range are dimmed, the way their bar dims them */
      if (durationMs > 0) {
        float x0 = xFor(startMs), x1 = xFor(endMs);
        p.setColor(0xB3000000);
        c.drawRect(strip.left, strip.top, x0, strip.bottom, p);
        c.drawRect(x1, strip.top, strip.right, strip.bottom, p);
        /* the trimmed part is lit */
        p.setColor(0x33000000);
        c.drawRect(x0, strip.top, x1, strip.bottom, p);

        /* handles */
        p.setColor(0xFFFFFFFF);
        c.drawRoundRect(new RectF(x0 - dp(HANDLE_W) / 2f, dp(HANDLE_TOP),
            x0 + dp(HANDLE_W) / 2f, dp(HANDLE_TOP + HANDLE_H)), dp(HANDLE_RADIUS), dp(HANDLE_RADIUS), p);
        c.drawRoundRect(new RectF(x1 - dp(HANDLE_W) / 2f, dp(HANDLE_TOP),
            x1 + dp(HANDLE_W) / 2f, dp(HANDLE_TOP + HANDLE_H)), dp(HANDLE_RADIUS), dp(HANDLE_RADIUS), p);

        /* playhead */
        float px = xFor(currentMs());
        p.setColor(0xFFFFFFFF);
        c.drawRoundRect(new RectF(px - dp(PLAYHEAD_W) / 2f, dp(STRIP_TOP - 2),
            px + dp(PLAYHEAD_W) / 2f, dp(STRIP_TOP + STRIP_HEIGHT + 2)), dp(PLAYHEAD_RADIUS), dp(PLAYHEAD_RADIUS), p);
      }
    }

    private long currentMs() {
      try { return Math.max(0, Math.min(durationMs, player.getTruePlaybackPosition())); }
      catch (Throwable t) { return 0; }
    }

    private float xFor(long ms) {
      if (durationMs <= 0) return strip.left;
      float f = Math.max(0f, Math.min(1f, (float) ms / (float) durationMs));
      return strip.left + f * strip.width();
    }

    private long msFor(float x) {
      if (strip.width() <= 0 || durationMs <= 0) return 0;
      float f = Math.max(0f, Math.min(1f, (x - strip.left) / strip.width()));
      return (long) (f * durationMs);
    }

    private String hit(float x) {
      float hs = xFor(startMs), he = xFor(endMs), hp = xFor(currentMs());
      float r = dp(TOUCH_RADIUS);
      if (Math.abs(x - hs) <= r) return "start";
      if (Math.abs(x - he) <= r) return "end";
      if (Math.abs(x - hp) <= r) return "playhead";
      return null;
    }

    @Override public boolean onTouchEvent(MotionEvent ev) {
      float x = ev.getX();
      switch (ev.getActionMasked()) {
        case MotionEvent.ACTION_DOWN: {
          dragging = hit(x);
          if (dragging == null) return false;
          getParent().requestDisallowInterceptTouchEvent(true);
          move(x);
          return true;
        }
        case MotionEvent.ACTION_MOVE:
          if (dragging == null) return false;
          move(x);
          return true;
        case MotionEvent.ACTION_UP:
        case MotionEvent.ACTION_CANCEL:
          dragging = null;
          timeLabel.setVisibility(View.GONE);
          invalidate();
          return true;
      }
      return super.onTouchEvent(ev);
    }

    private void move(float x) {
      long ms = msFor(x);
      if ("start".equals(dragging)) {
        startMs = Math.max(0, Math.min(ms, endMs - MIN_RANGE_MS));
      } else if ("end".equals(dragging)) {
        endMs = Math.min(durationMs, Math.max(ms, startMs + MIN_RANGE_MS));
      } else if ("playhead".equals(dragging)) {
        try { player.setTruePlaybackPosition(Math.max(startMs, Math.min(endMs, ms))); } catch (Throwable t) {}
      }
      if (!"playhead".equals(dragging)) {
        timeLabel.setText(mmss("start".equals(dragging) ? startMs : endMs));
        timeLabel.setVisibility(View.VISIBLE);
      }
      /* while a range is set the player plays that range, the way theirs clips the player */
      try { player.clip(startMs * 1000, endMs * 1000, false); } catch (Throwable t) {}
      invalidate();
    }
  }
}
