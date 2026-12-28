package com.devicehealth.app;

import android.app.Activity;
import android.content.ContentUris;
import android.content.Intent;
import android.content.res.Configuration;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.text.InputType;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.HorizontalScrollView;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import com.devicehealth.app.attach.MediaDiag;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/* the app's own media picker: the phone's photos and videos in one grid, picked several at a time
   and sent from here. No other app opens, nothing is copied into the page. */
public class MediaPickerActivity extends Activity {

    /* OURS, 2026-12-25: a picked picture is prepared before it is stored.
       The picker used to write the picked bytes straight to the cache and pass them on: a twelve
       megapixel file went up as it came, sideways if its EXIF said so, in whatever format the
       gallery handed over. The port has no crop screen and their crop screen was what bounded and
       normalised the file, so the work is done here - decoded once, bounded, rotated the way the
       file asks, re-encoded as a JPEG - and the answer says what the file now is instead of what it
       was picked as. Videos, PNGs and GIFs still go as they came: a video is not re-encoded on the
       way out (the trim screen owns that), and re-encoding a PNG or a GIF would trade its alpha or
       its animation for bytes saved. */
    private static final int MAX_EDGE = 2048;
    private static final int MAX_BYTES = 1_500_000;

    /** What a picked file became on disk: where it is, the type it was written as, and its size. */
    /** The exception's own words. `getSimpleName()` alone threw away the one thing that says why. */
    private static String msg(Throwable t) {
        if (t == null) return "null";
        StringBuilder b = new StringBuilder(t.getClass().getSimpleName());
        if (t.getMessage() != null) b.append(": ").append(t.getMessage());
        if (t.getCause() != null && t.getCause() != t) {
            b.append(" <- ").append(t.getCause().getClass().getSimpleName());
            if (t.getCause().getMessage() != null) b.append(": ").append(t.getCause().getMessage());
        }
        return b.toString();
    }

    static class Prepared {
        String path;
        String mime;
        long size;
    }

    static class Item {
        long id;
        String name;
        String mime;
        long size;
        long date;
        long dur;
        String album;
        boolean video;
        Uri uri;
        /* the volume the row was listed on. The uri used to be built against EXTERNAL_CONTENT_URI for
           every row, and a uri built against the wrong volume is a stream that will not open. */
        String volume;
    }

    private final List<Item> all = new ArrayList<Item>();
    private final List<Item> shown = new ArrayList<Item>();
    private final LinkedHashMap<Long, Integer> picked = new LinkedHashMap<Long, Integer>();
    private final LruCache<String, Bitmap> cache = new LruCache<String, Bitmap>(24 * 1024 * 1024) {
        protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };
    private final ExecutorService pool = Executors.newFixedThreadPool(4);

    /** true while the picked files are being copied, so a second tap cannot start it twice */
    private boolean sending = false;

    private boolean dark;
    private int cBg, cText, cSub, cField, cAccent, cOnAccent, cDivider, cPlace;

    private GridView grid;
    private GridAdapter adapter;
    private TextView sendBtn;
    /* their selection rail: 44dp squares (MediaSendMetrics.SelectedMediaPreviewSize), 8dp corners,
       12dp between them, dragged to change the order the files go in, and scrolled to the newest
       pick (MediaSelectScreen.kt:548-620). */
    private HorizontalScrollView railScroll;
    private LinearLayout rail;
    private int dragIndex = -1;
    private TextView albumBtn;
    private EditText cap;
    private String albumFilter = null;   /* null = newest of everything */
    private int cell = 120;

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }
    private int hair() { return Math.max(1, (int) (0.5f * getResources().getDisplayMetrics().density)); }

    private boolean rtl() {
        return getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
    }

    private String L(String ar, String en) {
        String l = Locale.getDefault().getLanguage();
        return "ar".equals(l) ? ar : en;
    }

    private GradientDrawable round(int fill, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(radius);
        return g;
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        /* a switched-off area closes before it builds anything (android/FEATURE-FLAGS.md) */
        if (FeatureFlags.guard(this, FeatureFlags.MEDIA_PICKER)) {
          return;
        }
        Recents.on(this);
        dark = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        /* Signal's own palette: light #FBFCFF / #1B1B1D, dark #1B1C1F / #E2E1E5, accent #2C6BED */
        cBg      = dark ? 0xFF1B1C1F : 0xFFFBFCFF;
        cText    = dark ? 0xFFE2E1E5 : 0xFF1B1B1D;
        cSub     = dark ? 0xFFBEBFC5 : 0xFF545863;
        cField   = dark ? 0xFF272A31 : 0xFFF1F3F8;
        cAccent  = 0xFF2C6BED;
        cOnAccent= 0xFFFFFFFF;
        cDivider = dark ? 0xFF303133 : 0xFFE3E6EC;
        cPlace   = dark ? 0xFF303133 : 0xFFE7EBF3;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(cBg);
        root.setFitsSystemWindows(true);
        root.setLayoutDirection(rtl() ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);

        /* ---- top bar ---- */
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPaddingRelative(dp(6), dp(4), dp(12), dp(4));
        bar.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));

        TextView back = new TextView(this);
        back.setText("\u2039");
        back.setTextSize(30);
        back.setTextColor(cText);
        back.setGravity(Gravity.CENTER);
        back.setLayoutParams(new LinearLayout.LayoutParams(dp(44), dp(44)));
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { setResult(RESULT_CANCELED); finish(); }
        });
        bar.addView(back);

        TextView title = new TextView(this);
        title.setText(L("الوسائط", "Media"));
        title.setTextSize(19);
        title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
        title.setTextColor(cText);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.setMargins(dp(6), 0, dp(6), 0);
        title.setLayoutParams(tlp);
        bar.addView(title);

        albumBtn = new TextView(this);
        albumBtn.setText(L("الأحدث", "Recent") + "  \u25BE");
        albumBtn.setTextSize(13.5f);
        albumBtn.setTextColor(cText);
        albumBtn.setPaddingRelative(dp(14), dp(8), dp(14), dp(8));
        albumBtn.setBackground(round(cField, dp(16)));
        albumBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showAlbums(v); }
        });
        bar.addView(albumBtn);
        root.addView(bar);

        View line = new View(this);
        line.setBackgroundColor(cDivider);
        line.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, hair()));
        root.addView(line);

        /* ---- grid ---- */
        int screenW = getResources().getDisplayMetrics().widthPixels;
        cell = (screenW - dp(4)) / 3;

        grid = new GridView(this);
        grid.setNumColumns(3);
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setHorizontalSpacing(dp(2));
        grid.setVerticalSpacing(dp(2));
        grid.setPaddingRelative(0, dp(1), 0, 0);
        grid.setVerticalScrollBarEnabled(false);
        grid.setBackgroundColor(cBg);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        grid.setLayoutParams(glp);
        adapter = new GridAdapter();
        grid.setAdapter(adapter);
        grid.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
                if (pos < 0 || pos >= shown.size()) return;
                Item it = shown.get(pos);
                if (picked.containsKey(it.id)) {
                    picked.remove(it.id);
                    renumber();
                } else {
                    /* no cap: Signal's media select screen keeps every selected item in one list
                       and never refuses a pick, so neither do we */
                    picked.put(it.id, picked.size() + 1);
                }
                adapter.notifyDataSetChanged();
                updateSend();
                rebuildRail(true);
            }
        });
        root.addView(grid);

        /* ---- their selection rail, above the bar ---- */
        railScroll = new HorizontalScrollView(this);
        railScroll.setHorizontalScrollBarEnabled(false);
        railScroll.setVisibility(View.GONE);
        rail = new LinearLayout(this);
        rail.setOrientation(LinearLayout.HORIZONTAL);
        rail.setPaddingRelative(dp(12), dp(8), dp(12), dp(8));
        railScroll.addView(rail, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(railScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        /* ---- bottom bar ---- */
        View line2 = new View(this);
        line2.setBackgroundColor(cDivider);
        line2.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, hair()));
        root.addView(line2);

        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.HORIZONTAL);
        bottom.setGravity(Gravity.CENTER_VERTICAL);
        bottom.setPaddingRelative(dp(12), dp(10), dp(12), dp(10));
        bottom.setBackgroundColor(cBg);

        cap = new EditText(this);
        cap.setHint(L("أضف تعليقًا…", "Add a message"));
        cap.setTextSize(15);
        cap.setTextColor(cText);
        cap.setHintTextColor(cSub);
        cap.setSingleLine(true);
        cap.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        cap.setBackground(round(cField, dp(22)));
        cap.setPaddingRelative(dp(16), dp(10), dp(16), dp(10));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, dp(44), 1f);
        clp.setMargins(0, 0, dp(10), 0);
        cap.setLayoutParams(clp);
        bottom.addView(cap);

        sendBtn = new TextView(this);
        sendBtn.setTextSize(17);
        sendBtn.setGravity(Gravity.CENTER);
        sendBtn.setTextColor(cOnAccent);
        sendBtn.setTypeface(sendBtn.getTypeface(), android.graphics.Typeface.BOLD);
        sendBtn.setBackground(round(cAccent, dp(25)));
        sendBtn.setLayoutParams(new LinearLayout.LayoutParams(dp(50), dp(50)));
        sendBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { send(); }
        });
        bottom.addView(sendBtn);
        root.addView(bottom);

        setContentView(root);
        updateSend();
        /* android 13 hands photos and videos out as two separate grants. this screen used to ask for
           the video half only, so a phone that allowed photos and not videos showed a library of
           pictures and no videos - and one that allowed videos and not photos showed the reverse -
           with nothing on screen to say a permission was missing. both are asked for now, whichever
           of them is still missing, which is what the page's own library entry does
           (MainActivity.askMedia asks for the pair). the grid loads again once they land. */
        String[] missing = missingMedia();
        if (missing.length > 0) {
            try {
                requestPermissions(missing, REQ_VIDEO);
            } catch (Exception e) {
                load();
            }
        } else {
            load();
        }
    }

    private static final int REQ_VIDEO = 0x9E21;

    /** What the two grants still owe this screen, and the answer kept out of the ask itself so it
        can be read by a test rather than only by a phone. */
    private String[] missingMedia() {
        return OurMediaGrants.missing(
                android.os.Build.VERSION.SDK_INT,
                granted(OurMediaGrants.IMAGES),
                granted(OurMediaGrants.VIDEO),
                granted(OurMediaGrants.PARTIAL),
                granted(OurMediaGrants.STORAGE));
    }

    /* A PERMISSION ANSWER IS NOT WORTH A BINDER ROUND TRIP ON THE MAIN THREAD. His phone stalled for
       3095 ms inside PermissionManager.checkPermissionUncached -> BinderProxy.transactNative, on this
       screen. Each checkSelfPermission is a call into the system; asked three times in the pick path
       it is a freeze that reads as a broken app. The answer is kept and refreshed off the main
       thread when the screen resumes, so the hot path reads a field. */
    private final java.util.HashMap<String, Boolean> permCache = new java.util.HashMap<String, Boolean>();

    private boolean granted(String permission) {
        Boolean known;
        synchronized (permCache) { known = permCache.get(permission); }
        if (known != null) return known;
        return refreshPermission(permission);
    }

    /** Asks the system once, keeps the answer, and returns it. */
    private boolean refreshPermission(String permission) {
        boolean ok = true;
        try {
            ok = checkSelfPermission(permission) == android.content.pm.PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            ok = true;
        }
        synchronized (permCache) { permCache.put(permission, ok); }
        return ok;
    }

    /** The four the picker cares about, asked on a worker thread. */
    private void refreshPermissions() {
        refreshPermission(OurMediaGrants.IMAGES);
        refreshPermission(OurMediaGrants.VIDEO);
        refreshPermission(OurMediaGrants.PARTIAL);
        refreshPermission(OurMediaGrants.STORAGE);
        refreshPermission("android.permission.READ_MEDIA_IMAGES");
        refreshPermission("android.permission.READ_MEDIA_VISUAL_USER_SELECTED");
        refreshPermission("android.permission.READ_EXTERNAL_STORAGE");
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] results) {
        super.onRequestPermissionsResult(req, perms, results);
        if (req == REQ_VIDEO) load();
    }

    /* ---------- the phone's own library ---------- */
    private void load() {
        all.clear();
        try {
            String[] ipVol = {MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME,
                    MediaStore.MediaColumns.MIME_TYPE, MediaStore.MediaColumns.SIZE,
                    MediaStore.MediaColumns.DATE_ADDED, MediaStore.Images.ImageColumns.BUCKET_DISPLAY_NAME,
                    "volume_name"};
            String[] ipBare = {MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME,
                    MediaStore.MediaColumns.MIME_TYPE, MediaStore.MediaColumns.SIZE,
                    MediaStore.MediaColumns.DATE_ADDED, MediaStore.Images.ImageColumns.BUCKET_DISPLAY_NAME};
            String[][] imagePlans = {ipVol, ipBare};
            for (int plan = 0; plan < imagePlans.length; plan++) {
                String[] ip = imagePlans[plan];
                java.util.List<Item> imgs = new ArrayList<Item>();
                Cursor c = null;
                boolean ok = false;
                try {
                    c = getContentResolver().query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, ip, null, null,
                            MediaStore.MediaColumns.DATE_ADDED + " DESC");
                    while (c != null && c.moveToNext() && imgs.size() < 2500) {
                        Item it = new Item();
                        it.id = c.getLong(0);
                        it.name = c.getString(1) == null ? "" : c.getString(1);
                        it.mime = c.getString(2) == null ? "image/jpeg" : c.getString(2);
                        it.size = c.getLong(3);
                        it.date = c.getLong(4);
                        it.album = c.getString(5) == null ? "" : c.getString(5);
                        it.video = false;
                        it.volume = ip.length > 6 ? c.getString(6) : null;
                        it.uri = it.volume == null || it.volume.length() == 0
                                ? ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, it.id)
                                : ContentUris.withAppendedId(MediaStore.Images.Media.getContentUri(it.volume), it.id);
                        imgs.add(it);
                    }
                    ok = true;
                } catch (Throwable t) {
                    MediaDiag.step("pick.list", "failed", "images: " + msg(t));
                    ok = false;
                } finally {
                    try { if (c != null) c.close(); } catch (Exception e) {}
                }
                if (ok) { all.addAll(imgs); break; }
            }
        } catch (Throwable t) {
            MediaDiag.step("pick.list", "failed", "images: " + msg(t));
        }

        /* the video half of the library. it asks for DURATION first, and if the store refuses that
           column it asks again without it: the query used to be one try whose failure was swallowed,
           so on a store that threw there were no videos in the grid at all and nothing said why.
           rows go into their own list so a cursor that dies halfway leaves no half-page behind. */
        String[] vpFull = {MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.MIME_TYPE, MediaStore.MediaColumns.SIZE,
                MediaStore.MediaColumns.DATE_ADDED, MediaStore.Video.VideoColumns.BUCKET_DISPLAY_NAME,
                MediaStore.Video.VideoColumns.DURATION};
        String[] vpBare = {MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.MIME_TYPE, MediaStore.MediaColumns.SIZE,
                MediaStore.MediaColumns.DATE_ADDED, MediaStore.Video.VideoColumns.BUCKET_DISPLAY_NAME};
        String[][] videoPlans = {vpFull, vpBare};
        for (int plan = 0; plan < videoPlans.length; plan++) {
            String[] vp = videoPlans[plan];
            java.util.List<Item> vids = new ArrayList<Item>();
            Cursor vc = null;
            boolean ok = false;
            try {
                vc = getContentResolver().query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, vp, null, null,
                        MediaStore.MediaColumns.DATE_ADDED + " DESC");
                while (vc != null && vc.moveToNext() && vids.size() < 2500) {
                    Item it = new Item();
                    it.id = vc.getLong(0);
                    it.name = vc.getString(1) == null ? "" : vc.getString(1);
                    it.mime = vc.getString(2) == null ? "video/mp4" : vc.getString(2);
                    it.size = vc.getLong(3);
                    it.date = vc.getLong(4);
                    it.album = vc.getString(5) == null ? "" : vc.getString(5);
                    it.dur = vp.length > 6 ? vc.getLong(6) : 0;
                    it.video = true;
                    it.uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, it.id);
                    vids.add(it);
                }
                ok = true;
            } catch (Throwable t) {
                ok = false;
            } finally {
                try { if (vc != null) vc.close(); } catch (Exception e) {}
            }
            if (ok) { all.addAll(vids); break; }
        }

        java.util.Collections.sort(all, new java.util.Comparator<Item>() {
            public int compare(Item a, Item b) { return a.date < b.date ? 1 : (a.date > b.date ? -1 : 0); }
        });
        applyFilter();
    }

    private void applyFilter() {
        shown.clear();
        for (Item it : all) {
            if (albumFilter == null || albumFilter.equals(it.album)) shown.add(it);
        }
        adapter.notifyDataSetChanged();
        if (shown.isEmpty()) {
            Toast.makeText(this, L("لا توجد صور أو فيديوهات", "No photos or videos"), Toast.LENGTH_SHORT).show();
        }
    }

    private void showAlbums(View anchor) {
        final List<String> names = new ArrayList<String>();
        final List<String> values = new ArrayList<String>();
        names.add(L("الأحدث", "Recent"));
        values.add(null);
        LinkedHashMap<String, Integer> seen = new LinkedHashMap<String, Integer>();
        for (Item it : all) {
            if (it.album == null || it.album.length() == 0) continue;
            Integer n = seen.get(it.album);
            seen.put(it.album, n == null ? 1 : n + 1);
        }
        for (java.util.Map.Entry<String, Integer> e : seen.entrySet()) {
            names.add(e.getKey() + " (" + e.getValue() + ")");
            values.add(e.getKey());
        }
        PopupMenu m = new PopupMenu(this, anchor);
        for (int i = 0; i < names.size(); i++) m.getMenu().add(0, i, i, names.get(i));
        m.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
            public boolean onMenuItemClick(android.view.MenuItem item) {
                albumFilter = values.get(item.getItemId());
                albumBtn.setText((albumFilter == null ? L("الأحدث", "Recent") : albumFilter) + "  \u25BE");
                applyFilter();
                return true;
            }
        });
        m.show();
    }

    /* ---------- the grid ---------- */
    private class GridAdapter extends BaseAdapter {
        public int getCount() { return shown.size(); }
        public Object getItem(int i) { return shown.get(i); }
        public long getItemId(int i) { return shown.get(i).id; }

        public View getView(int pos, View reuse, ViewGroup parent) {
            final Item it = shown.get(pos);
            FrameLayout box;
            ImageView img;
            TextView badge, dur;
            if (reuse instanceof FrameLayout) {
                box = (FrameLayout) reuse;
                img = (ImageView) box.getChildAt(0);
                dur = (TextView) box.getChildAt(1);
                badge = (TextView) box.getChildAt(2);
                View shade = box.getChildAt(3);
                shade.setVisibility(picked.containsKey(it.id) ? View.VISIBLE : View.GONE);
            } else {
                box = new FrameLayout(MediaPickerActivity.this);
                box.setLayoutParams(new AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, cell));

                img = new ImageView(MediaPickerActivity.this);
                img.setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                img.setScaleType(ImageView.ScaleType.CENTER_CROP);
                img.setBackgroundColor(cPlace);
                box.addView(img);

                dur = new TextView(MediaPickerActivity.this);
                FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                dlp.gravity = Gravity.BOTTOM | Gravity.START;
                dlp.setMargins(dp(6), 0, 0, dp(6));
                dur.setLayoutParams(dlp);
                dur.setTextSize(11);
                dur.setTextColor(0xFFFFFFFF);
                dur.setPaddingRelative(dp(6), dp(1), dp(6), dp(1));
                dur.setBackground(round(0x73000000, dp(9)));
                dur.setVisibility(View.GONE);
                box.addView(dur);

                badge = new TextView(MediaPickerActivity.this);
                FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(dp(24), dp(24));
                blp.gravity = Gravity.TOP | Gravity.END;
                blp.setMargins(0, dp(6), dp(6), 0);
                badge.setLayoutParams(blp);
                badge.setGravity(Gravity.CENTER);
                badge.setTextSize(12);
                badge.setTextColor(0xFFFFFFFF);
                badge.setTypeface(badge.getTypeface(), android.graphics.Typeface.BOLD);
                box.addView(badge);

                View shade = new View(MediaPickerActivity.this);
                shade.setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                GradientDrawable sg = new GradientDrawable();
                sg.setColor(0x472C6BED);
                sg.setStroke(dp(3), cAccent);
                shade.setBackground(sg);
                box.addView(shade);
            }

            Integer n = picked.get(it.id);
            badge.setVisibility(n == null ? View.GONE : View.VISIBLE);
            if (n != null) {
                badge.setText(String.valueOf(n));
                badge.setBackground(round(cAccent, dp(12)));
            }
            if (it.video && it.dur > 0) {
                dur.setVisibility(View.VISIBLE);
                dur.setText(fmt(it.dur));
            } else {
                dur.setVisibility(View.GONE);
            }
            View shade = box.getChildAt(3);
            shade.setVisibility(n == null ? View.GONE : View.VISIBLE);

            String key = "t" + it.id + (it.video ? "v" : "i");
            Bitmap bm = cache.get(key);
            if (bm != null) {
                img.setImageBitmap(bm);
                img.setTag(key);
            } else {
                img.setImageDrawable(null);
                img.setBackgroundColor(cPlace);
                img.setTag(key);
                pool.execute(thumbTask(it, key, img));
            }
            return box;
        }
    }

    private Runnable thumbTask(final Item it, final String key, final ImageView img) {
        return new Runnable() {
            public void run() {
                Bitmap bm = null;
                try {
                    if (Build.VERSION.SDK_INT >= 29) {
                        bm = getContentResolver().loadThumbnail(it.uri, new android.util.Size(360, 360), null);
                    } else if (it.video) {
                        bm = MediaStore.Video.Thumbnails.getThumbnail(getContentResolver(), it.id,
                                MediaStore.Video.Thumbnails.MINI_KIND, null);
                    } else {
                        bm = MediaStore.Images.Thumbnails.getThumbnail(getContentResolver(), it.id,
                                MediaStore.Images.Thumbnails.MINI_KIND, null);
                    }
                } catch (Throwable t) { bm = null; }
                if (bm == null) {
                    try {
                        BitmapFactory.Options o = new BitmapFactory.Options();
                        o.inSampleSize = 6;
                        java.io.InputStream in = getContentResolver().openInputStream(it.uri);
                        bm = BitmapFactory.decodeStream(in, null, o);
                        try { if (in != null) in.close(); } catch (Exception e) {}
                    } catch (Throwable t) { bm = null; }
                }
                final Bitmap out = bm;
                if (out != null) cache.put(key, out);
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (out == null) return;
                        if (key.equals(String.valueOf(img.getTag()))) {
                            img.setBackgroundColor(0x00000000);
                            img.setImageBitmap(out);
                        }
                    }
                });
            }
        };
    }

    private String fmt(long ms) {
        long s = Math.max(0, ms / 1000);
        long m = s / 60;
        long r = s % 60;
        return m + ":" + (r < 10 ? "0" + r : String.valueOf(r));
    }

    /* ---------- their rail ---------- */
    private void rebuildRail(boolean scrollToNewest) {
        if (rail == null) return;
        rail.removeAllViews();
        final List<Item> ordered = new ArrayList<Item>();
        for (java.util.Map.Entry<Long, Integer> e : picked.entrySet()) {
            for (Item x : all) { if (x.id == e.getKey()) { ordered.add(x); break; } }
        }
        if (ordered.isEmpty()) {
            railScroll.setVisibility(View.GONE);
            return;
        }
        railScroll.setVisibility(View.VISIBLE);
        for (int i = 0; i < ordered.size(); i++) {
            final Item it = ordered.get(i);
            final int index = i;
            FrameLayout cell = new FrameLayout(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(44), dp(44));
            if (i > 0) lp.setMarginStart(dp(12));
            cell.setLayoutParams(lp);
            ImageView thumb = new ImageView(this);
            thumb.setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(cPlace);
            bg.setCornerRadius(dp(8));
            thumb.setBackground(bg);
            thumb.setClipToOutline(true);
            thumb.setOutlineProvider(new android.view.ViewOutlineProvider() {
                public void getOutline(View v, android.graphics.Outline o) {
                    o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dp(8));
                }
            });
            cell.addView(thumb);
            String key = "t" + it.id + (it.video ? "v" : "i");
            Bitmap bm = cache.get(key);
            if (bm != null) { thumb.setImageBitmap(bm); thumb.setTag(key); }
            else { thumb.setTag(key); pool.execute(thumbTask(it, key, thumb)); }
            /* their rail tile opens that item in the editor (SetFocusedMedia, NavigateToEdit). our
               editor is still the web one, so a tap here would be a control that does nothing -
               it arrives with the native editor instead of pretending now. the rail's own job, the
               order the files go in, works today. */
            /* a long press takes the tile, and the drag changes the order the files are sent in */
            cell.setOnLongClickListener(new View.OnLongClickListener() {
                public boolean onLongClick(View v) {
                    dragIndex = index;
                    v.animate().scaleX(1.1f).scaleY(1.1f).setDuration(120).start();
                    if (android.os.Build.VERSION.SDK_INT >= 26) v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                    return true;
                }
            });
            cell.setOnTouchListener(new View.OnTouchListener() {
                public boolean onTouch(View v, android.view.MotionEvent ev) {
                    if (dragIndex < 0) return false;
                    if (ev.getActionMasked() == android.view.MotionEvent.ACTION_MOVE) {
                        int target = railIndexAt(ev.getRawX());
                        if (target >= 0 && target != dragIndex) { movePicked(dragIndex, target); dragIndex = target; }
                        return true;
                    }
                    if (ev.getActionMasked() == android.view.MotionEvent.ACTION_UP
                            || ev.getActionMasked() == android.view.MotionEvent.ACTION_CANCEL) {
                        dragIndex = -1;
                        v.animate().scaleX(1f).scaleY(1f).setDuration(120).start();
                        rebuildRail(false);
                        adapter.notifyDataSetChanged();
                        return true;
                    }
                    return true;
                }
            });
            rail.addView(cell);
        }
        if (scrollToNewest) {
            railScroll.post(new Runnable() {
                public void run() { railScroll.fullScroll(rtl() ? View.FOCUS_LEFT : View.FOCUS_RIGHT); }
            });
        }
    }

    private int railIndexAt(float rawX) {
        if (rail == null) return -1;
        int[] loc = new int[2];
        for (int i = 0; i < rail.getChildCount(); i++) {
            View c = rail.getChildAt(i);
            c.getLocationOnScreen(loc);
            float mid = loc[0] + c.getWidth() / 2f;
            if (rawX < mid) return i;
        }
        return rail.getChildCount() - 1;
    }

    private void movePicked(int from, int to) {
        List<Long> ids = new ArrayList<Long>(picked.keySet());
        if (from < 0 || from >= ids.size() || to < 0 || to >= ids.size()) return;
        Long moved = ids.remove(from);
        ids.add(to, moved);
        picked.clear();
        for (int i = 0; i < ids.size(); i++) picked.put(ids.get(i), i + 1);
        rebuildRail(false);
        adapter.notifyDataSetChanged();
        updateSend();
    }

    private void renumber() {
        int i = 1;
        LinkedHashMap<Long, Integer> again = new LinkedHashMap<Long, Integer>();
        for (java.util.Map.Entry<Long, Integer> e : picked.entrySet()) {
            again.put(e.getKey(), i++);
        }
        picked.clear();
        picked.putAll(again);
    }

    private void updateSend() {
        int n = picked.size();
        sendBtn.setText(n > 0 ? String.valueOf(n) : "\u27A4");
    }

    /* ---------- send: the files go to the app's own uploader ---------- */
    private void send() {
        if (picked.isEmpty()) {
            Toast.makeText(this, L("اختر صورة أو فيديو", "Pick a photo or a video"), Toast.LENGTH_SHORT).show();
            return;
        }

        /* the copy is the slow part - a clip is tens of megabytes - and it used to run on the main
           thread, which is an ANR the moment somebody picks a video. The grid keeps drawing, the
           button says it is working, and the answer goes back when the bytes are on disk. */
        if (sending) return;
        sending = true;
        sendBtn.setEnabled(false);
        sendBtn.setText("\u2026");

        final String caption = cap.getText() == null ? "" : cap.getText().toString().trim();
        final java.util.List<Item> chosen = new java.util.ArrayList<Item>();
        for (java.util.Map.Entry<Long, Integer> e : picked.entrySet()) {
            Item found = null;
            for (Item x : all) if (x.id == e.getKey() && !x.video) { found = x; break; }
            if (found == null) for (Item x : all) if (x.id == e.getKey()) { found = x; break; }
            if (found != null) chosen.add(found);
        }

        MediaDiag.step("pick", "ok", "n=" + chosen.size());
        pool.execute(new Runnable() {
            @Override
            public void run() {
                /* WHAT THE PICK ACTUALLY HAS: the volume each row lives on, its size and mime, and
                   which photo permission the app holds. A uri built against the wrong volume, or
                   partial access on Android 14, is the whole bug and it is invisible without these
                   four facts. Gathered HERE, on the worker thread: the permission checks are binder
                   calls, and three of them on the main thread is a three-second freeze. */
                StringBuilder facts = new StringBuilder("sdk=" + android.os.Build.VERSION.SDK_INT);
                facts.append(" images=").append(granted("android.permission.READ_MEDIA_IMAGES"));
                facts.append(" selected=").append(granted("android.permission.READ_MEDIA_VISUAL_USER_SELECTED"));
                facts.append(" storage=").append(granted("android.permission.READ_EXTERNAL_STORAGE"));
                for (Item it : chosen) {
                    facts.append(" [id=").append(it.id).append(" vol=").append(it.volume)
                         .append(" size=").append(it.size).append(" mime=").append(it.mime).append("]");
                }
                MediaDiag.step("pick", "info", facts.toString());
                JSONArray out = new JSONArray();
                try {
                    for (Item it : chosen) {
                        Prepared prepared = copy(it);
                        if (prepared == null) continue;
                        JSONObject o = new JSONObject();
                        o.put("path", prepared.path);
                        o.put("mime", prepared.mime);
                        o.put("name", it.name);
                        o.put("size", prepared.size);
                        o.put("kind", it.video ? "video" : "image");
                        o.put("dur", it.dur);
                        out.put(o);
                    }
                    if (out.length() == 0 && !chosen.isEmpty()) {
                        final String words = L("الصورة دي مش قابلة للاستخدام", "That picture could not be used");
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                if (isFinishing()) return;
                                Toast.makeText(MediaPickerActivity.this, words, Toast.LENGTH_LONG).show();
                            }
                        });
                    }
                } catch (Throwable t) {
                    MediaDiag.step("pick", "failed", msg(t));
                }
                MediaDiag.step("pick", "ok", "copied=" + out.length());

                /* HOW MANY HE ACTUALLY PICKED, AND HOW MANY LEFT THE SCREEN. "multi-select does not
                   work" is two different faults - a picker that returns one, or a send that drops the
                   rest - and this line is what tells them apart from his own trace. */
                com.devicehealth.app.Trace.mark("pick.result n=" + out.length() + " chosen=" + chosen.size());

                final Intent r = new Intent();
                r.putExtra("picked", out.toString());
                r.putExtra("caption", caption);
                /* NOTHING COPIED IS NOT A SEND. This used to come back RESULT_OK with an empty list,
                   so the caller sent the caption alone and the picture vanished without a word. The
                   pick now ends as cancelled, and the reason is in the pick.* rows above. */
                final boolean nothingCopied = out.length() == 0 && !chosen.isEmpty();

                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing()) return;
                        sending = false;
                        if (nothingCopied) {
                            MediaDiag.step("pick", "cancelled", "nothing was copied, so no message is sent - the reason is in the pick.open/pick.copy rows");
                            setResult(RESULT_CANCELED, r);
                            finish();
                            return;
                        }
                        setResult(RESULT_OK, r);
                        finish();
                    }
                });
            }
        });
    }

    private Prepared copy(Item it) {
        if (!it.video && !isKeptAsItIs(it)) {
            try {
                Prepared prepared = preparePicture(it);
                if (prepared != null) {
                    MediaDiag.step("pick.prepare", "ok", "", prepared.size, prepared.mime);
                    return prepared;
                }
                MediaDiag.step("pick.prepare", "failed", "undecodable", it.size, it.mime == null ? "" : it.mime);
                return null;
            } catch (Throwable t) {
                MediaDiag.step("pick.prepare", "failed", t.getClass().getSimpleName(), it.size, it.mime == null ? "" : it.mime);
                return null;
            }
        }
        try {
            java.io.InputStream in = openStream(it);
            if (in == null) {
                /* the last route: the provider's own decoder, at a size big enough to be the picture */
                Prepared fromThumb = copyFromThumbnail(it);
                if (fromThumb != null) return fromThumb;
                MediaDiag.step("pick.copy", "failed", "no-stream: every route failed - the pick.open rows above say which and why", it.size, it.mime == null ? "" : it.mime);
                return null;
            }
            String ext = ".bin";
            if (it.mime != null && it.mime.contains("video")) ext = ".mp4";
            else if (it.mime != null && it.mime.contains("png")) ext = ".png";
            else if (it.mime != null && it.mime.contains("webp")) ext = ".webp";
            else ext = ".jpg";
            java.io.File f = new java.io.File(getCacheDir(), "pick_" + System.currentTimeMillis() + "_" + it.id + ext);
            java.io.FileOutputStream fo = new java.io.FileOutputStream(f);
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) fo.write(buf, 0, n);
            try { in.close(); } catch (Exception e) {}
            try { fo.close(); } catch (Exception e) {}
            MediaDiag.step("pick.copy", "ok", "", f.length(), it.mime == null ? "" : it.mime);
            Prepared prepared = new Prepared();
            prepared.path = f.getAbsolutePath();
            prepared.mime = it.mime == null || it.mime.length() == 0 ? (it.video ? "video/mp4" : "image/jpeg") : it.mime;
            prepared.size = f.length();
            return prepared;
        } catch (Throwable t) {
            MediaDiag.step("pick.copy", "failed", msg(t), it.size, it.mime == null ? "" : it.mime);
            return null;
        }
    }

    /**
     * OURS: the bytes of a picked item, by every route this phone has.
     *
     * `getContentResolver().openInputStream(uri)` throwing is what made every gallery picture go out
     * with no media: the copy returned null, the message was sent text-only, and nothing said why.
     * Each route now reports its own exception text, and a route that works is used.
     */
    private java.io.InputStream openStream(Item it) {
        try {
            java.io.InputStream in = getContentResolver().openInputStream(it.uri);
            if (in != null) { MediaDiag.step("pick.open", "ok", "openInputStream " + it.uri); return in; }
        } catch (Throwable t) {
            MediaDiag.step("pick.open", "failed", "openInputStream " + it.uri + " -> " + msg(t));
        }
        try {
            android.os.ParcelFileDescriptor pfd = getContentResolver().openFileDescriptor(it.uri, "r");
            if (pfd != null) {
                MediaDiag.step("pick.open", "ok", "openFileDescriptor " + it.uri);
                return new java.io.FileInputStream(pfd.getFileDescriptor());
            }
        } catch (Throwable t) {
            MediaDiag.step("pick.open", "failed", "openFileDescriptor " + it.uri + " -> " + msg(t));
        }
        if (it.volume != null && it.volume.length() > 0) {
            try {
                Uri alt = ContentUris.withAppendedId(
                        it.video ? MediaStore.Video.Media.getContentUri(it.volume) : MediaStore.Images.Media.getContentUri(it.volume),
                        it.id);
                java.io.InputStream in = getContentResolver().openInputStream(alt);
                if (in != null) { MediaDiag.step("pick.open", "ok", "rebuilt on volume " + it.volume + ": " + alt); return in; }
            } catch (Throwable t) {
                MediaDiag.step("pick.open", "failed", "rebuilt on volume " + it.volume + " -> " + msg(t));
            }
        }
        try {
            Cursor c = getContentResolver().query(it.uri, new String[]{MediaStore.MediaColumns.DATA}, null, null, null);
            String path = null;
            try { if (c != null && c.moveToFirst()) path = c.getString(0); } finally { try { if (c != null) c.close(); } catch (Exception e) {} }
            if (path != null) {
                java.io.File f = new java.io.File(path);
                MediaDiag.step("pick.open", "info", "DATA " + path + " exists=" + f.exists() + " readable=" + f.canRead());
                if (f.exists()) { MediaDiag.step("pick.open", "ok", "FileInputStream " + path); return new java.io.FileInputStream(f); }
            }
        } catch (Throwable t) {
            MediaDiag.step("pick.open", "failed", "DATA -> " + msg(t));
        }
        return null;
    }

    /** The provider's own thumbnail decoder, asked for a picture big enough to be the one he picked. */
    private Prepared copyFromThumbnail(Item it) {
        if (it.video) return null;
        if (android.os.Build.VERSION.SDK_INT < 29) return null;
        try {
            Bitmap b = getContentResolver().loadThumbnail(it.uri, new android.util.Size(2048, 2048), null);
            if (b == null) { MediaDiag.step("pick.thumb", "failed", "loadThumbnail returned null for " + it.uri); return null; }
            java.io.File f = new java.io.File(getCacheDir(), "thumb_" + System.currentTimeMillis() + "_" + it.id + ".jpg");
            java.io.FileOutputStream fo = new java.io.FileOutputStream(f);
            b.compress(Bitmap.CompressFormat.JPEG, 92, fo);
            try { fo.close(); } catch (Exception e) {}
            Prepared p = new Prepared();
            p.path = f.getAbsolutePath();
            p.mime = "image/jpeg";
            p.size = f.length();
            MediaDiag.step("pick.thumb", "ok", "loadThumbnail " + b.getWidth() + "x" + b.getHeight() + " -> " + p.size + " bytes");
            return p;
        } catch (Throwable t) {
            MediaDiag.step("pick.thumb", "failed", msg(t));
            return null;
        }
    }


    /** PNG keeps its transparency and GIF its animation; only a still photo is re-encoded. */
    private boolean isKeptAsItIs(Item it) {
        String mime = it.mime == null ? "" : it.mime.toLowerCase(Locale.US);
        return mime.contains("png") || mime.contains("gif");
    }

    /**
     * OURS: the picked picture, bounded and upright, as the JPEG that goes up.
     *
     * Returns null when the file is not a picture this phone can decode - the caller refuses the pick
     * with the picker's own words instead of uploading a file nothing can draw. The uri is read
     * three times on purpose: the header read consumes the stream, and the grant is good while this
     * screen is up.
     */
    private Prepared preparePicture(Item it) throws Exception {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        java.io.InputStream header = getContentResolver().openInputStream(it.uri);
        if (header == null) return null;
        try { BitmapFactory.decodeStream(header, null, bounds); } finally { try { header.close(); } catch (Exception e) {} }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;

        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight);
        java.io.InputStream body = getContentResolver().openInputStream(it.uri);
        if (body == null) return null;
        Bitmap decoded;
        try { decoded = BitmapFactory.decodeStream(body, null, options); } finally { try { body.close(); } catch (Exception e) {} }
        if (decoded == null) return null;

        Bitmap upright = rotate(decoded, orientation(it.uri));
        Bitmap bounded = scaleDown(upright, MAX_EDGE);
        byte[] bytes = encode(bounded);
        if (bounded != upright) bounded.recycle();
        if (upright != decoded) upright.recycle();
        decoded.recycle();
        if (bytes == null) return null;

        java.io.File f = new java.io.File(getCacheDir(), "pick_" + System.currentTimeMillis() + "_" + it.id + ".jpg");
        java.io.FileOutputStream fo = new java.io.FileOutputStream(f);
        try { fo.write(bytes); } finally { try { fo.close(); } catch (Exception e) {} }

        Prepared prepared = new Prepared();
        prepared.path = f.getAbsolutePath();
        prepared.mime = "image/jpeg";
        prepared.size = f.length();
        return prepared;
    }

    /** The largest power of two that still leaves the long edge at or above [MAX_EDGE]. */
    private int sampleSize(int width, int height) {
        int longest = Math.max(width, height);
        int sample = 1;
        while (longest / (sample * 2) >= MAX_EDGE) sample *= 2;
        return sample;
    }

    private Bitmap scaleDown(Bitmap bitmap, int edge) {
        int longest = Math.max(bitmap.getWidth(), bitmap.getHeight());
        if (longest <= edge) return bitmap;
        float ratio = (float) edge / longest;
        int width = Math.max(1, (int) (bitmap.getWidth() * ratio));
        int height = Math.max(1, (int) (bitmap.getHeight() * ratio));
        return Bitmap.createScaledBitmap(bitmap, width, height, true);
    }

    /** What the file says about which way up it is; a file that says nothing is upright. */
    private int orientation(Uri uri) {
        java.io.InputStream in = null;
        try {
            in = getContentResolver().openInputStream(uri);
            if (in == null) return ExifInterface.ORIENTATION_NORMAL;
            return new ExifInterface(in).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
        } catch (Throwable t) {
            MediaDiag.step("pick.prepare", "orientation", t.getClass().getSimpleName());
            return ExifInterface.ORIENTATION_NORMAL;
        } finally {
            try { if (in != null) in.close(); } catch (Exception e) {}
        }
    }

    private Bitmap rotate(Bitmap bitmap, int orientation) {
        Matrix matrix = new Matrix();
        switch (orientation) {
            case ExifInterface.ORIENTATION_ROTATE_90: matrix.postRotate(90f); break;
            case ExifInterface.ORIENTATION_ROTATE_180: matrix.postRotate(180f); break;
            case ExifInterface.ORIENTATION_ROTATE_270: matrix.postRotate(270f); break;
            case ExifInterface.ORIENTATION_FLIP_HORIZONTAL: matrix.postScale(-1f, 1f); break;
            case ExifInterface.ORIENTATION_FLIP_VERTICAL: matrix.postScale(1f, -1f); break;
            case ExifInterface.ORIENTATION_TRANSPOSE: matrix.postRotate(90f); matrix.postScale(-1f, 1f); break;
            case ExifInterface.ORIENTATION_TRANSVERSE: matrix.postRotate(270f); matrix.postScale(-1f, 1f); break;
            default: return bitmap;
        }
        try {
            Bitmap rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), matrix, true);
            return rotated == null ? bitmap : rotated;
        } catch (Throwable t) {
            MediaDiag.step("pick.prepare", "rotate", t.getClass().getSimpleName());
            return bitmap;
        }
    }

    /** JPEG at 85, falling to 70 and then 60, until it fits under [MAX_BYTES]. */
    private byte[] encode(Bitmap bitmap) {
        int[] qualities = {85, 70, 60};
        byte[] bytes = null;
        for (int quality : qualities) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out);
            bytes = out.toByteArray();
            if (bytes.length <= MAX_BYTES) break;
        }
        return bytes;
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        try { pool.shutdownNow(); } catch (Throwable t) {}
    }

    @Override
    protected void onPause() {
        super.onPause();
        Recents.hide(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        Recents.show(this);
        /* the answers change on resume and nowhere else that matters: refresh them here, off the
           main thread, so nothing in the pick path has to ask the system */
        try {
            pool.execute(new Runnable() {
                @Override public void run() { refreshPermissions(); }
            });
        } catch (Throwable ignored) {}
    }
}
