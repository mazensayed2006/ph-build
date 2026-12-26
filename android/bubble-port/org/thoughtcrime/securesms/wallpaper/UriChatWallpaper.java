package org.thoughtcrime.securesms.wallpaper;

import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Parcel;
import android.os.Parcelable;
import android.util.LruCache;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.DataSource;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.load.engine.GlideException;
import com.bumptech.glide.request.RequestListener;
import com.bumptech.glide.request.target.Target;

import org.signal.core.util.logging.Log;
import org.thoughtcrime.securesms.database.model.databaseprotos.Wallpaper;
import org.signal.glide.decryptableuri.DecryptableUri;

import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public final class UriChatWallpaper implements ChatWallpaper, Parcelable {

  private static final LruCache<Uri, Bitmap> CACHE = new LruCache<Uri, Bitmap>((int) (Runtime.getRuntime().maxMemory() / 8)) {
    @Override
    protected int sizeOf(Uri key, Bitmap value) {
      return value.getByteCount();
    }
  };

  private static final String TAG = Log.tag(UriChatWallpaper.class);

  private final Uri   uri;
  private final float dimLevelInDarkTheme;

  public UriChatWallpaper(@NonNull Uri uri, float dimLevelInDarkTheme) {
    this.uri                 = uri;
    this.dimLevelInDarkTheme = dimLevelInDarkTheme;
  }

  @Override
  public float getDimLevelForDarkTheme() {
    return dimLevelInDarkTheme;
  }

  @Override
  public boolean isPhoto() {
    return true;
  }

  /* OURS: THE DECODE DOES NOT HAPPEN ON THE THREAD THAT ASKED FOR THE PICTURE.

     `loadInto` is called from the chat and from the combined colour-and-wallpaper screen, both on the
     main thread. It decoded the wallpaper there - base64 for the picker's `data:` uri, then
     BitmapFactory for the pixels - so a large stored wallpaper was a main-thread stall of exactly the
     kind that produced the 98-second freeze earlier today, just smaller. The decode moved to one
     background thread; the bitmap goes back to the view on the main thread, and the trace says how
     long it took and how big it was, so the cost is a number rather than a suspicion. */
  private static final java.util.concurrent.ExecutorService DECODE =
      java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "wallpaper-decode");
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
      });

  /* A MARK THAT ACTUALLY REACHES US.

     The preview path used to write `wallpaper.preview.*` into the trace ring and nothing else, and the
     report rewrites `wallpaper.` to `image.` on the way out (DiagReport.HIDDEN) - so every report we
     looked at had no line from this path at all, which reads exactly like a path that was never
     taken. `wp.` survives that rewrite, and MediaDiag writes the same row to the worker's diag table
     and to the ring, so the five refusal points below are visible from both sides. */
  /** A message short enough for one trace line, and never a newline in it. */
  private static String cut(String message) {
    if (message == null) return "";
    String one = message.replace('\n', ' ').trim();
    return one.length() > 140 ? one.substring(0, 140) : one;
  }

  private static void wp(String step, String result, String why) {
    com.devicehealth.app.Trace.mark("wp." + step + (why == null || why.isEmpty() ? "" : " " + why));
    try {
      com.devicehealth.app.attach.MediaDiag.step("wp." + step, result, why == null ? "" : why);
    } catch (Throwable ignored) {}
  }

  @Override
  public void loadInto(@NonNull ImageView imageView) {
    Bitmap cached = CACHE.get(uri);
    if (cached != null && !cached.isRecycled()) {
      Log.d(TAG, "Using cached value.");
      imageView.setImageBitmap(cached);
    } else {
      final Context app = imageView.getContext().getApplicationContext();
      final java.lang.ref.WeakReference<ImageView> target = new java.lang.ref.WeakReference<>(imageView);
      final Uri key = uri;
      try {
        DECODE.execute(() -> {
          long startedAt = android.os.SystemClock.elapsedRealtime();
          Bitmap direct = decodeDirectly(app);
          long took = android.os.SystemClock.elapsedRealtime() - startedAt;
          wp("load", direct == null ? "failed" : "ok",
              (direct == null ? "none" : direct.getWidth() + "x" + direct.getHeight()) + " " + took + "ms");
          if (direct != null) CACHE.put(key, direct);
          final Bitmap out = direct;
          new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
            ImageView view = target.get();
            if (view == null) return;
            if (out != null) {
              view.setImageBitmap(out);
              return;
            }
            glideInto(view, key);
          });
        });
      } catch (Throwable t) {
        /* a decode that cannot be scheduled still draws: the loader path is what is left */
        glideInto(imageView, uri);
      }
    }
  }

  /** The loader's own path, on the main thread: it is asynchronous by itself. */
  private static void glideInto(@NonNull ImageView imageView, @NonNull Uri uri) {
    {
      Log.d(TAG, "Not in cache or recycled. Fetching using Glide.");
      Glide.with(imageView.getContext().getApplicationContext())
              .asBitmap()
              .load(new DecryptableUri(uri))
              .skipMemoryCache(true)
              .diskCacheStrategy(DiskCacheStrategy.NONE)
              .addListener(new RequestListener<>() {
                @Override
                public boolean onLoadFailed(@Nullable GlideException e, Object model, Target<Bitmap> target, boolean isFirstResource) {
                  Log.w(TAG, "Failed to load wallpaper " + uri);
                  wp("draw.glide-failed", "failed",
                      e == null ? "no exception" : cut(e.getMessage()));
                  return false;
                }

                @Override
                public boolean onResourceReady(Bitmap resource, Object model, Target<Bitmap> target, DataSource dataSource, boolean isFirstResource) {
                  Log.i(TAG, "Loaded wallpaper " + uri + " on " + Thread.currentThread().getName());
                  CACHE.put(uri, resource);
                  return false;
                }
              })
              .into(imageView);
    }
  }

  @Override
  public boolean prefetch(@NonNull Context context, long maxWaitTime) {
    Bitmap cached = CACHE.get(uri);
    if (cached != null && !cached.isRecycled()) {
      Log.d(TAG, "Already cached, skipping prefetch.");
      return true;
    }

    long startTime = System.currentTimeMillis();
    try {
      Bitmap bitmap = Glide.with(context.getApplicationContext())
                              .asBitmap()
                              .load(new DecryptableUri(uri))
                              .skipMemoryCache(true)
                              .diskCacheStrategy(DiskCacheStrategy.NONE)
                              .submit()
                              .get(maxWaitTime, TimeUnit.MILLISECONDS);

      CACHE.put(uri, bitmap);
      Log.d(TAG, "Prefetched wallpaper in " + (System.currentTimeMillis() - startTime) + " ms.");

      return true;
    } catch (ExecutionException | InterruptedException e) {
      Log.w(TAG, "Failed to prefetch wallpaper.", e);
      /* WHY THE LOADER REFUSED, not only that it did. The loader is the first reader of a part uri
         and it is built for exactly this kind of uri, so its own reason is the one that matters:
         a missing Glide component ("no load path from DecryptableUri") is a different defect from a
         file that is not there, and only one of them is this screen's problem. */
      Throwable cause = e.getCause() == null ? e : e.getCause();
      wp("preview.glide-failed", "failed",
          cause.getClass().getSimpleName() + ": " + cut(cause.getMessage()));
    } catch (TimeoutException e) {
      Log.w(TAG, "Timed out waiting for prefetch.");
      wp("preview.glide-timeout", "failed", maxWaitTime + "ms");
    }

    /* THE PICTURE IS ON THIS PHONE; THE LOADER IS NOT THE ONLY WAY TO IT.
       `DecryptableUri` reads through PartAuthority and the content resolver, and a picture the picker
       handed over fails there for every file - which is why the preview said "this picture could not
       be opened" for all of them. The file itself is readable, so it is decoded directly: the path of
       a file uri, or the MediaStore row's own _data path for a content uri. */
    Bitmap direct = decodeDirectly(context);
    if (direct != null) {
      CACHE.put(uri, direct);
      wp("preview.decoded-directly", "ok", "");
      return true;
    }
    return false;
  }

  /** The picture, read as a file rather than through the resolver. Null when there is no file. */
  private @Nullable Bitmap decodeDirectly(@NonNull Context context) {
    /* THE PICKER'S OWN GRANT FIRST. A picture chosen from the system picker comes with a read grant
       on that uri, and the resolver can open it even when the file path behind it cannot be read -
       which is what the last attempt got wrong: it went straight to the path, the path was refused,
       and every picture was reported unopenable. */
    /* A PICTURE THAT IS NOT A FILE AT ALL. This app's own picker hands the wallpaper over as a
       `data:image/jpeg;base64,...` uri (NativeWallpaperPickActivity:102), and neither the resolver
       nor a file path can open one - so every picture the picker offered came back "this picture
       could not be opened" (his screenshot, 14:38). The bytes are inside the uri. */
    String scheme = uri.getScheme() == null ? "" : uri.getScheme();
    /* WHICH KIND OF URI THIS IS, in the trace, because "the picture could not be opened" has five
       different causes here and the report has never said which one fired. */
    wp("preview.decode-uri", "info", scheme + " " + (uri.getAuthority() == null ? "-" : uri.getAuthority())
        + " part=" + (org.thoughtcrime.securesms.mms.PartAuthority.isAttachmentUri(uri) ? "y" : "n"));
    if ("data".equalsIgnoreCase(scheme)) {
      try {
        String body = uri.getSchemeSpecificPart();
        int comma = body == null ? -1 : body.indexOf(',');
        if (comma > 0 && body.substring(0, comma).contains("base64")) {
          byte[] bytes = android.util.Base64.decode(body.substring(comma + 1), android.util.Base64.DEFAULT);
          Bitmap decoded = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
          if (decoded != null) {
            wp("preview.decoded-data", "ok", decoded.getWidth() + "x" + decoded.getHeight());
            return decoded;
          }
          wp("preview.data-undecodable", "failed", "bytes " + bytes.length);
        } else {
          wp("preview.data-not-base64", "failed", "");
        }
      } catch (Throwable t) {
        wp("preview.data-failed", "failed", t.getClass().getSimpleName());
      }
      return null;
    }

    /* THE APP'S OWN STORE, BY ITS OWN READER. A wallpaper this app picked is stored as an attachment
       row and named by a PartAuthority uri (`WallpaperStorage.save` -> getAttachmentDataUri). That uri
       is not a MediaStore row and not a file path, and reading it through the generic resolver or the
       `_data` column is what made the preview say "this picture could not be opened" for a picture
       the app had just stored itself. PartAuthority's own accessor reads the row and its file
       directly, which is the same call their download path uses. */
    try {
      if (org.thoughtcrime.securesms.mms.PartAuthority.isAttachmentUri(uri)) {
        java.io.InputStream in = org.thoughtcrime.securesms.mms.PartAuthority.getAttachmentStream(context, uri);
        if (in != null) {
          try {
            Bitmap fromPart = android.graphics.BitmapFactory.decodeStream(in);
            if (fromPart != null) {
              wp("preview.decoded-part", "ok", fromPart.getWidth() + "x" + fromPart.getHeight());
              return fromPart;
            }
            wp("preview.part-undecodable", "failed", "");
          } finally {
            try { in.close(); } catch (Exception ignored) {}
          }
        }
      }
    } catch (Throwable t) {
      wp("preview.part-failed", "failed", t.getClass().getSimpleName());
    }

    try {
      java.io.InputStream in = context.getContentResolver().openInputStream(uri);
      if (in != null) {
        try {
          Bitmap fromStream = android.graphics.BitmapFactory.decodeStream(in);
          if (fromStream != null) {
            wp("preview.decoded-stream", "ok", fromStream.getWidth() + "x" + fromStream.getHeight());
            return fromStream;
          }
        } finally {
          try { in.close(); } catch (Exception ignored) {}
        }
      }
    } catch (Throwable t) {
      wp("preview.stream-failed", "failed", t.getClass().getSimpleName());
    }

    String path = null;
    try {
      if ("file".equals(uri.getScheme())) {
        path = uri.getPath();
      } else {
        android.database.Cursor c = context.getContentResolver().query(uri, new String[]{"_data"}, null, null, null);
        try {
          if (c != null && c.moveToFirst()) path = c.getString(0);
        } finally {
          try { if (c != null) c.close(); } catch (Exception ignored) {}
        }
      }
      if (path == null || path.length() == 0) return null;
      java.io.File file = new java.io.File(path);
      if (!file.exists() || !file.canRead()) {
        wp("preview.no-file", "failed", "path empty");
        return null;
      }
      Bitmap decoded = android.graphics.BitmapFactory.decodeFile(path);
      if (decoded == null) wp("preview.undecodable", "failed", path);
      return decoded;
    } catch (Throwable t) {
      wp("preview.direct-failed", "failed", t.getClass().getSimpleName());
      return null;
    }
  }

  @Override
  public boolean isPrefetched() {
    Bitmap cached = CACHE.get(uri);
    return cached != null && !cached.isRecycled();
  }

  public @NonNull Uri getUri() {
    return uri;
  }

  @Override
  public @NonNull Wallpaper serialize() {
    return new Wallpaper.Builder()
                        .file_(new Wallpaper.File.Builder().uri(uri.toString()).build())
                        .dimLevelInDarkTheme(dimLevelInDarkTheme)
                        .build();
  }

  @Override
  public int describeContents() {
    return 0;
  }

  @Override
  public void writeToParcel(Parcel dest, int flags) {
    dest.writeString(uri.toString());
    dest.writeFloat(dimLevelInDarkTheme);
  }

  @Override
  public boolean isSameSource(@NonNull ChatWallpaper chatWallpaper) {
    if (this == chatWallpaper) return true;
    if (getClass() != chatWallpaper.getClass()) return false;
    UriChatWallpaper that = (UriChatWallpaper) chatWallpaper;

    return uri.equals(that.uri);
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) return true;
    if (o == null || getClass() != o.getClass()) return false;
    UriChatWallpaper that = (UriChatWallpaper) o;
    return Float.compare(that.dimLevelInDarkTheme, dimLevelInDarkTheme) == 0 &&
           uri.equals(that.uri);
  }

  @Override
  public int hashCode() {
    return Objects.hash(uri, dimLevelInDarkTheme);
  }

  public static final Creator<UriChatWallpaper> CREATOR = new Creator<UriChatWallpaper>() {
    @Override
    public UriChatWallpaper createFromParcel(Parcel in) {
      return new UriChatWallpaper(Uri.parse(in.readString()), in.readFloat());
    }

    @Override
    public UriChatWallpaper[] newArray(int size) {
      return new UriChatWallpaper[size];
    }
  };
}
