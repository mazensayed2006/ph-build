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
  private ImageView muteBtn, qualityBtn;
  private android.widget.EditText caption;
  private boolean qualityHigh = false;
  private View qualitySheet;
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

    /* their play overlay: a 72dp circle of black 60% with a 34dp play icon inside it, faded rather
       than shown and hidden (video_editor_hud.xml:19-38, VideoEditorPlayButtonLayout.kt:27-52) */
    playBadge = new ImageView(this);
    playBadge.setImageResource(R.drawable.cam_play);
    playBadge.setColorFilter(0xFFFFFFFF);
    playBadge.setBackground(circle(0x99000000));
    playBadge.setPadding(dp(19), dp(19), dp(19), dp(19));
    FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(dp(72), dp(72));
    bp.gravity = Gravity.CENTER;
    root.addView(playBadge, bp);
    playBadge.setOnClickListener(new View.OnClickListener() {
      public void onClick(View v) { playFromBadge(); }
    });

    ImageView close = new ImageView(this);
    close.setImageResource(R.drawable.cam_icon_x);
    close.setColorFilter(0xFFFFFFFF);
    close.setScaleType(ImageView.ScaleType.CENTER);
    close.setBackground(circle(0xCC333333));
    FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(dp(48), dp(48));
    clp.gravity = Gravity.TOP | Gravity.START;
    clp.topMargin = dp(16);
    clp.leftMargin = dp(16);
    root.addView(close, clp);
    close.setOnClickListener(new View.OnClickListener() {
      public void onClick(View v) { setResult(RESULT_CANCELED); finish(); }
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

    /* the row is theirs: a quality button and a mute button from their toolbar
       (MediaEditorToolbar.kt:113-145, SignalIcons.QualityHigh/Slash and Speaker/Slash), and their
       send control from the message row - a 40dp circle carrying SignalIcons.SendFill, 12dp in from
       the one before it (AddAMessageRow.kt:45,152-176) */
    LinearLayout tools = new LinearLayout(this);
    tools.setOrientation(LinearLayout.HORIZONTAL);
    tools.setGravity(Gravity.CENTER);
    FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.WRAP_CONTENT, dp(48));
    tlp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
    tlp.bottomMargin = dp(32);
    root.addView(tools, tlp);

    qualityBtn = new ImageView(this);
    qualityBtn.setImageResource(R.drawable.cam_icon_quality_slash);
    qualityBtn.setColorFilter(0xFFFFFFFF);
    qualityBtn.setScaleType(ImageView.ScaleType.CENTER);
    qualityBtn.setBackground(circle(0xCC333333));
    tools.addView(qualityBtn, new LinearLayout.LayoutParams(dp(40), dp(40)));
    qualityBtn.setOnClickListener(new View.OnClickListener() {
      public void onClick(View v) { openQualitySheet(); }
    });

    muteBtn = new ImageView(this);
    muteBtn.setImageResource(R.drawable.cam_icon_speaker);
    muteBtn.setColorFilter(0xFFFFFFFF);
    muteBtn.setScaleType(ImageView.ScaleType.CENTER);
    muteBtn.setBackground(circle(0xCC333333));
    LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(dp(40), dp(40));
    mlp.leftMargin = dp(12);
    tools.addView(muteBtn, mlp);
    muteBtn.setOnClickListener(new View.OnClickListener() {
      public void onClick(View v) { toggleMute(); }
    });


    /* their message row under the page: a rounded field and the send circle at its end, 12dp
       apart (AddAMessageRow.kt:127-176) */
    LinearLayout messageRow = new LinearLayout(this);
    messageRow.setOrientation(LinearLayout.HORIZONTAL);
    messageRow.setGravity(Gravity.CENTER_VERTICAL);
    FrameLayout.LayoutParams mrp = new FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, dp(56));
    mrp.gravity = Gravity.BOTTOM;
    mrp.bottomMargin = dp(12);
    mrp.leftMargin = dp(12);
    mrp.rightMargin = dp(12);
    root.addView(messageRow, mrp);

    caption = new android.widget.EditText(this);
    caption.setHint(L("أضف رسالة", "Add a message"));
    caption.setTextSize(15);
    caption.setTextColor(0xFFFFFFFF);
    caption.setHintTextColor(0xB3FFFFFF);
    caption.setSingleLine(true);
    android.graphics.drawable.GradientDrawable fbg = new android.graphics.drawable.GradientDrawable();
    fbg.setColor(0xFF262626);
    fbg.setCornerRadius(dp(22));
    caption.setBackground(fbg);
    caption.setPadding(dp(16), dp(10), dp(16), dp(10));
    messageRow.addView(caption, new LinearLayout.LayoutParams(0, dp(44), 1f));

    ImageView send = new ImageView(this);
    send.setImageResource(R.drawable.cam_icon_send);
    send.setColorFilter(0xFFFFFFFF);
    send.setScaleType(ImageView.ScaleType.CENTER);
    send.setBackground(circle(0xFF2C6BED));
    LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(dp(40), dp(40));
    slp.leftMargin = dp(12);
    messageRow.addView(send, slp);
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


  /* their sheet: Media quality, and two buttons side by side - Standard "Faster, less data" and
     High "Slower, more data", the chosen one filled (QualitySelectorSheetContent.kt:41-115) */
  private void openQualitySheet() {
    if (qualitySheet != null && qualitySheet.getParent() != null) return;
    FrameLayout root = (FrameLayout) findViewById(android.R.id.content);
    LinearLayout sheet = new LinearLayout(this);
    sheet.setOrientation(LinearLayout.VERTICAL);
    android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
    bg.setColor(0xFF1F1F1F);
    bg.setCornerRadii(new float[]{dp(20),dp(20),dp(20),dp(20),0,0,0,0});
    sheet.setBackground(bg);
    sheet.setPadding(dp(16), dp(16), dp(16), dp(20));

    TextView title = new TextView(this);
    title.setText(L("جودة الوسائط", "Media quality"));
    title.setTextColor(0xFFFFFFFF);
    title.setTextSize(16);
    sheet.addView(title);

    LinearLayout row = new LinearLayout(this);
    row.setOrientation(LinearLayout.HORIZONTAL);
    LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    rlp.topMargin = dp(14);
    sheet.addView(row, rlp);

    row.addView(qualityChoice(L("عادي", "Standard"), L("أسرع، بيانات أقل", "Faster, less data"), false),
        new LinearLayout.LayoutParams(0, dp(60), 1f));
    LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(0, dp(60), 1f);
    hlp.leftMargin = dp(12);
    row.addView(qualityChoice(L("عالي", "High"), L("أبطأ، بيانات أكثر", "Slower, more data"), true), hlp);

    qualitySheet = sheet;
    FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    sp.gravity = Gravity.BOTTOM;
    root.addView(sheet, sp);
  }

  private View qualityChoice(String title, String desc, final boolean high) {
    LinearLayout b = new LinearLayout(this);
    b.setOrientation(LinearLayout.VERTICAL);
    b.setGravity(Gravity.CENTER);
    android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
    g.setColor((high == qualityHigh) ? 0xFF3A3A3A : 0x00000000);
    g.setCornerRadius(dp(30));
    b.setBackground(g);
    TextView t = new TextView(this);
    t.setText(title);
    t.setTextColor(0xFFFFFFFF);
    t.setTextSize(15);
    t.setGravity(Gravity.CENTER);
    TextView d = new TextView(this);
    d.setText(desc);
    d.setTextColor(0xB3FFFFFF);
    d.setTextSize(12);
    d.setGravity(Gravity.CENTER);
    b.addView(t); b.addView(d);
    b.setOnClickListener(new View.OnClickListener() {
      public void onClick(View v) {
        qualityHigh = high;
        qualityBtn.setImageResource(high ? R.drawable.cam_icon_quality_high : R.drawable.cam_icon_quality_slash);
        dismissQualitySheet();
      }
    });
    return b;
  }

  private void dismissQualitySheet() {
    if (qualitySheet == null) return;
    try {
      FrameLayout root = (FrameLayout) findViewById(android.R.id.content);
      root.removeView(qualitySheet);
    } catch (Throwable t) {}
    qualitySheet = null;
  }

  private void toggleMute() {
    muted = !muted;
    try { if (muted) player.mute(); else player.unmute(); } catch (Throwable t) {}
    muteBtn.setImageResource(muted ? R.drawable.cam_icon_speaker_slash : R.drawable.cam_icon_speaker);
  }

  private void sendBack() {
    try { player.pause(); } catch (Throwable t) {}
    Intent out = new Intent();
    out.putExtra("path", path);
    out.putExtra("trimStart", startMs);
    out.putExtra("trimEnd", endMs);
    out.putExtra("muted", muted);
    out.putExtra("quality", qualityHigh ? "high" : "standard");
    try { out.putExtra("caption", caption != null ? caption.getText().toString() : ""); } catch (Throwable t) {}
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
