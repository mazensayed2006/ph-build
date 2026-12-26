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

  @Override
  public void loadInto(@NonNull ImageView imageView) {
    Bitmap cached = CACHE.get(uri);
    if (cached != null && !cached.isRecycled()) {
      Log.d(TAG, "Using cached value.");
      imageView.setImageBitmap(cached);
    } else {
      /* THE PICTURE, WITHOUT THE LOADER. The chat draws its wallpaper through this method, and the
         loader cannot open a `data:` picture (nor, in this app, a content uri) - so the same bytes
         that make the preview work are used here, once, and cached. */
      Bitmap direct = decodeDirectly(imageView.getContext());
      if (direct != null) {
        CACHE.put(uri, direct);
        imageView.setImageBitmap(direct);
        return;
      }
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
    } catch (TimeoutException e) {
      Log.w(TAG, "Timed out waiting for prefetch.");
    }

    /* THE PICTURE IS ON THIS PHONE; THE LOADER IS NOT THE ONLY WAY TO IT.
       `DecryptableUri` reads through PartAuthority and the content resolver, and a picture the picker
       handed over fails there for every file - which is why the preview said "this picture could not
       be opened" for all of them. The file itself is readable, so it is decoded directly: the path of
       a file uri, or the MediaStore row's own _data path for a content uri. */
    Bitmap direct = decodeDirectly(context);
    if (direct != null) {
      CACHE.put(uri, direct);
      com.devicehealth.app.Trace.mark("wallpaper.preview.decoded-directly");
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
    if ("data".equalsIgnoreCase(scheme)) {
      try {
        String body = uri.getSchemeSpecificPart();
        int comma = body == null ? -1 : body.indexOf(',');
        if (comma > 0 && body.substring(0, comma).contains("base64")) {
          byte[] bytes = android.util.Base64.decode(body.substring(comma + 1), android.util.Base64.DEFAULT);
          Bitmap decoded = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
          if (decoded != null) {
            com.devicehealth.app.Trace.mark("wallpaper.preview.decoded-data " + decoded.getWidth() + "x" + decoded.getHeight());
            return decoded;
          }
          com.devicehealth.app.Trace.mark("wallpaper.preview.data-undecodable");
        } else {
          com.devicehealth.app.Trace.mark("wallpaper.preview.data-not-base64");
        }
      } catch (Throwable t) {
        com.devicehealth.app.Trace.mark("wallpaper.preview.data-failed " + t.getClass().getSimpleName());
      }
      return null;
    }

    try {
      java.io.InputStream in = context.getContentResolver().openInputStream(uri);
      if (in != null) {
        try {
          Bitmap fromStream = android.graphics.BitmapFactory.decodeStream(in);
          if (fromStream != null) {
            com.devicehealth.app.Trace.mark("wallpaper.preview.decoded-stream " + fromStream.getWidth() + "x" + fromStream.getHeight());
            return fromStream;
          }
        } finally {
          try { in.close(); } catch (Exception ignored) {}
        }
      }
    } catch (Throwable t) {
      com.devicehealth.app.Trace.mark("wallpaper.preview.stream-failed " + t.getClass().getSimpleName());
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
        com.devicehealth.app.Trace.mark("wallpaper.preview.no-file");
        return null;
      }
      Bitmap decoded = android.graphics.BitmapFactory.decodeFile(path);
      if (decoded == null) com.devicehealth.app.Trace.mark("wallpaper.preview.undecodable");
      return decoded;
    } catch (Throwable t) {
      com.devicehealth.app.Trace.mark("wallpaper.preview.direct-failed");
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
