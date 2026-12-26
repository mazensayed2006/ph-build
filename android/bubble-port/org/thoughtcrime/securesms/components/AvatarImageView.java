package org.thoughtcrime.securesms.components;

import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;

import androidx.annotation.DrawableRes;
import androidx.annotation.IntRange;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.Px;
import androidx.appcompat.widget.AppCompatImageView;
import androidx.fragment.app.FragmentActivity;

import com.bumptech.glide.Glide;
import com.bumptech.glide.RequestBuilder;
import com.bumptech.glide.RequestManager;
import com.bumptech.glide.load.DataSource;
import com.bumptech.glide.load.MultiTransformation;
import com.bumptech.glide.load.Transformation;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.load.engine.GlideException;
import com.bumptech.glide.load.resource.bitmap.CircleCrop;
import com.bumptech.glide.load.resource.bitmap.DownsampleStrategy;
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions;
import com.bumptech.glide.request.RequestListener;
import com.bumptech.glide.request.target.SimpleTarget;
import com.bumptech.glide.request.target.Target;
import com.bumptech.glide.request.transition.Transition;

import org.signal.core.models.recipients.RecipientId;
import org.signal.core.util.ContextUtil;
import org.signal.core.util.logging.Log;
import org.thoughtcrime.securesms.R;
import org.thoughtcrime.securesms.avatar.fallback.FallbackAvatar;
import org.thoughtcrime.securesms.avatar.fallback.FallbackAvatarDrawable;
import org.thoughtcrime.securesms.components.settings.conversation.ConversationSettingsNavigator;
import org.thoughtcrime.securesms.contacts.avatars.ContactPhoto;
import org.thoughtcrime.securesms.contacts.avatars.ProfileContactPhoto;
import org.thoughtcrime.securesms.contacts.avatars.SystemContactPhoto;
import org.thoughtcrime.securesms.conversation.colors.AvatarColor;
import org.thoughtcrime.securesms.conversation.colors.AvatarGradientColors;
import org.thoughtcrime.securesms.conversation.colors.ChatColors;
import org.thoughtcrime.securesms.conversation.v2.data.AvatarDownloadStateCache;
import org.thoughtcrime.securesms.jobs.RetrieveProfileAvatarJob;
import org.thoughtcrime.securesms.profiles.AvatarHelper;
import org.thoughtcrime.securesms.recipients.Recipient;
import org.thoughtcrime.securesms.recipients.ui.bottomsheet.RecipientBottomSheetDialogFragment;
import org.thoughtcrime.securesms.util.NameUtil;

import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * {@code AvatarImage} in {@code org.thoughtcrime.securesms.avatar} is the Compose counterpart of this view. Changes to
 * how an avatar is chosen or drawn must be made to both. Deliberate differences are listed in its documentation.
 */
public final class AvatarImageView extends AppCompatImageView {
  private static final int SIZE_LARGE = 1;

  @SuppressWarnings("unused")
  private static final String TAG = Log.tag(AvatarImageView.class);

  private final RequestListener<Drawable> redownloadRequestListener = new RedownloadRequestListener();

  private int             size;
  private boolean         inverted;
  private OnClickListener listener;
  private boolean         blurred;
  private ChatColors      chatColors;
  private String          initials;
  private FixedSizeTarget fixedSizeTarget;

  private @Nullable RecipientContactPhoto  recipientContactPhoto;
  private @NonNull  Drawable               unknownRecipientDrawable;
  private @NonNull  FallbackAvatarProvider fallbackAvatarProvider = new DefaultFallbackAvatarProvider();


  public AvatarImageView(Context context) {
    this(context, null);
  }

  public AvatarImageView(Context context, AttributeSet attrs) {
    this(context, attrs, 0);
  }

  public AvatarImageView(Context context, @Nullable AttributeSet attrs, int defStyle) {
    super(context, attrs, defStyle);
    initialize(context, attrs);
  }

  public void initialize(@NonNull Context context, @Nullable AttributeSet attrs) {
    setScaleType(ScaleType.CENTER_CROP);

    if (attrs != null) {
      TypedArray typedArray = context.getTheme().obtainStyledAttributes(attrs, R.styleable.AvatarImageView, 0, 0);
      inverted = typedArray.getBoolean(R.styleable.AvatarImageView_inverted, false);
      size     = typedArray.getInt(R.styleable.AvatarImageView_fallbackImageSize, SIZE_LARGE);
      typedArray.recycle();
    }

    unknownRecipientDrawable = new FallbackAvatarDrawable(context, new FallbackAvatar.Resource.Person(AvatarColor.UNKNOWN)).circleCrop();
    blurred                  = false;
    chatColors               = null;
    initials                 = null;
  }

  @Override
  public void setOnClickListener(OnClickListener listener) {
    this.listener = listener;
    super.setOnClickListener(listener);
  }

  public void setFallbackAvatarProvider(@Nullable FallbackAvatarProvider fallbackAvatarProvider) {
    this.fallbackAvatarProvider = fallbackAvatarProvider != null ? fallbackAvatarProvider : new DefaultFallbackAvatarProvider();
  }

  /**
   * Shows self as the actual profile picture.
   */
  public void setRecipient(@NonNull Recipient recipient) {
    setRecipient(recipient, false);
  }

  /**
   * Shows self as the actual profile picture.
   */
  public void setRecipient(@NonNull Recipient recipient, boolean quickContactEnabled) {
    setAvatar(Glide.with(this), recipient, quickContactEnabled, recipient.isSelf());
  }

  public AvatarOptions.Builder buildOptions() {
    return new AvatarOptions.Builder(this);
  }

  /**
   * Shows self as the note to self icon.
   */
  public void setAvatar(@Nullable Recipient recipient) {
    setAvatar(Glide.with(this), recipient, false);
  }

  /**
   * Shows self as the profile avatar.
   */
  public void setAvatarUsingProfile(@Nullable Recipient recipient) {
    setAvatar(Glide.with(this), recipient, false, true);
  }

  public void setAvatar(@NonNull RequestManager requestManager, @Nullable Recipient recipient, boolean quickContactEnabled) {
    setAvatar(requestManager, recipient, quickContactEnabled, false);
  }

  public void setAvatar(@NonNull RequestManager requestManager, @Nullable Recipient recipient, boolean quickContactEnabled, boolean useSelfProfileAvatar) {
    setAvatar(requestManager, recipient, quickContactEnabled, useSelfProfileAvatar, false);
  }

  public void setAvatar(@NonNull RequestManager requestManager, @Nullable Recipient recipient, boolean quickContactEnabled, boolean useSelfProfileAvatar, boolean useBlurGradient) {
    setAvatar(requestManager, recipient, new AvatarOptions.Builder(this)
        .withUseSelfProfileAvatar(useSelfProfileAvatar)
        .withQuickContactEnabled(quickContactEnabled)
        .withUseBlurGradient(useBlurGradient)
        .build());
  }

  private void setAvatar(@Nullable Recipient recipient, @NonNull AvatarOptions avatarOptions) {
    setAvatar(Glide.with(this), recipient, avatarOptions);
  }

  private void setAvatar(@NonNull RequestManager requestManager, @Nullable Recipient recipient, @NonNull AvatarOptions avatarOptions) {
    if (isInEditMode()) {
      return;
    }

    if (recipient != null) {
      RecipientContactPhoto photo = (recipient.isSelf() && avatarOptions.useSelfProfileAvatar) ? new RecipientContactPhoto(recipient,
                                                                                                                           new ProfileContactPhoto(Recipient.self()))
                                                                                               : new RecipientContactPhoto(recipient);

      boolean    shouldBlur = recipient.getShouldBlurAvatar();
      ChatColors chatColors = recipient.getChatColors();
      String     initials   = NameUtil.getAbbreviation(recipient.getDisplayName(getContext()));

      if (!photo.equals(recipientContactPhoto) || shouldBlur != blurred || !Objects.equals(chatColors, this.chatColors) || !Objects.equals(initials, this.initials)) {
        requestManager.clear(this);
        this.chatColors       = chatColors;
        this.initials         = initials;
        recipientContactPhoto = photo;

        FallbackAvatarProvider activeFallbackPhotoProvider = this.fallbackAvatarProvider;
        if (recipient.isSelf() && avatarOptions.useSelfProfileAvatar) {
          activeFallbackPhotoProvider = new FallbackAvatarProvider() {
            @Override
            public @NonNull FallbackAvatar getFallbackAvatar(@NonNull Recipient recipient) {
              if (recipient.isSelf()) {
                return FallbackAvatar.forTextOrDefault(recipient.getDisplayName(getContext()), recipient.getAvatarColor());
              }

              return FallbackAvatarProvider.super.getFallbackAvatar(recipient);
            }
          };
        }

        boolean  wasUnblurred           = shouldBlur != blurred;
        boolean  inProgressDownload     = AvatarDownloadStateCache.getDownloadState(recipient) == AvatarDownloadStateCache.DownloadState.IN_PROGRESS;
        boolean  shouldShowBlurGradient = avatarOptions.useBlurGradient && (!recipient.getShouldShowAvatarByDefault() || inProgressDownload);
        boolean  shouldHaveAvatar       = recipient.getHasAvatar();
        boolean  hasAvatar              = AvatarHelper.hasAvatar(getContext(), recipient.getId()) || (photo.contactPhoto instanceof SystemContactPhoto);
        Drawable fallback               = new FallbackAvatarDrawable(getContext(), activeFallbackPhotoProvider.getFallbackAvatar(recipient)).circleCrop();

        if (fixedSizeTarget != null) {
          requestManager.clear(fixedSizeTarget);
        }

        /* A PICTURE ON THIS PHONE THAT THE LOADER CANNOT OPEN IS STILL A PICTURE.
           Every avatar here is drawn by Glide from a content:// avatar uri, and that route returns
           nothing for the pictures this build writes - the same failure as the chat bubble, the media
           grid and the wallpaper preview, all of which now read the file directly. The avatar file is
           on disk (AvatarHelper), so it is decoded here first and drawn with the same circle crop;
           Glide stays the path for everything else, and the trace says which of the two drew. */
        Bitmap directAvatar = null;
        boolean directPending = false;
        /* NOT ONLY WHEN A contactPhoto RESOLVED. The profile sheet draws this view with the photo
           still unresolved, and the letter is what it fell back to; if the bytes are in
           AvatarHelper, that is a picture this phone has and can draw, whatever the contact photo
           says.

           AND NOT ON THE UI THREAD. This used to read the avatar file and decode it here, on every
           bind, inside a list that rebinds as it scrolls: a full-size decode per row on the main
           thread. The read, the decode and the square crop now run on one background thread and the
           result is cached per recipient, validated against the file's own length. */
        final RecipientId wanted = recipient.getId();
        if (hasAvatar && !shouldBlur) {
          directAvatar = DirectPictures.cached(getContext(), wanted);
          if (directAvatar == null) {
            directPending = DirectPictures.request(getContext(), wanted, new DirectPictures.Done() {
              public void done(final Bitmap bitmap) {
                if (bitmap == null) {
                  com.devicehealth.app.Trace.mark("avatar.draw failed-decode " + wanted);
                  return;
                }
                post(new Runnable() {
                  public void run() {
                    /* the row may have been rebound while the decode ran; the id decides */
                    if (wanted.equals(recipient.getId())) {
                      drawDirect(bitmap, shouldBlur);
                    }
                  }
                });
              }
            });
          }
        }

        if (directAvatar != null) {
          /* THE SAME SHAPE AS THE LETTER. The fallback avatar is a disc; a decoded picture drawn as a
             plain drawable is a square, and a square photo in a round slot reads as unfinished. The
             crop is on the drawable itself, so both paths end at the same circle. */
          drawDirect(directAvatar, shouldBlur);
        } else if (directPending) {
          /* the picture is on its way: the letter until it lands, and the trace says which */
          com.devicehealth.app.Trace.mark("avatar.draw pending " + wanted);
          setImageDrawable(fallback);
          blurred = shouldBlur;
        } else if (photo.contactPhoto != null && hasAvatar && !shouldBlur) {
          com.devicehealth.app.Trace.mark("avatar.draw from-loader");
          List<Transformation<Bitmap>> transforms = Collections.singletonList(new CircleCrop());

          RequestBuilder<Drawable> request = requestManager.load(photo.contactPhoto)
                                                           .fallback(fallback)
                                                           .error(fallback)
                                                           .diskCacheStrategy(DiskCacheStrategy.ALL)
                                                           .downsample(DownsampleStrategy.CENTER_INSIDE)
                                                           .transform(new MultiTransformation<>(transforms))
                                                           .addListener(redownloadRequestListener);

          if (wasUnblurred) {
            blurred = shouldBlur;
            request = request.transition(DrawableTransitionOptions.withCrossFade(200));
          } else {
            request = request.dontAnimate();
          }

          if (avatarOptions.fixedSize > 0) {
            fixedSizeTarget = new FixedSizeTarget(avatarOptions.fixedSize);
            request.into(fixedSizeTarget);
          } else {
            request.into(this);
          }

        } else if ((shouldBlur || shouldShowBlurGradient) && shouldHaveAvatar) {
          setImageDrawable(AvatarGradientColors.getGradientDrawable(recipient));
          blurred = true;
        } else {
          if (!shouldBlur && shouldHaveAvatar && !hasAvatar && recipient.isIndividual()) {
            RetrieveProfileAvatarJob.enqueueForceUpdate(recipient);
          }
          com.devicehealth.app.Trace.mark("avatar.draw empty (no picture on this phone for " + recipient.getId() + ")");
          setImageDrawable(fallback);
        }
      }

      setAvatarClickHandler(recipient, avatarOptions.quickContactEnabled);
    } else {
      recipientContactPhoto = null;
      requestManager.clear(this);
      setImageDrawable(unknownRecipientDrawable);

      disableQuickContact();
    }
  }

  /* The picture, drawn as the same disc the letter is. The crop is on the drawable itself, not on
     the view: the toolbar avatar carries a foreground ring, and a view-level clip would cut it. */
  private void drawDirect(@NonNull Bitmap square, boolean blurNow) {
    androidx.core.graphics.drawable.RoundedBitmapDrawable round =
        androidx.core.graphics.drawable.RoundedBitmapDrawableFactory.create(getResources(), square);
    round.setCircular(true);
    setImageDrawable(round);
    com.devicehealth.app.Trace.mark("avatar.draw ok " + square.getWidth() + "x" + square.getHeight() + " round");
    blurred = blurNow;
  }

  /* Forget the decoded copy held for this recipient. Called whenever a picture is written, so the
     next bind reads the new one instead of drawing the old one from memory. */
  public static void forget(@Nullable RecipientId id) {
    DirectPictures.forget(id);
  }

  /* THE PICTURE THIS PHONE ALREADY HAS, READ AND DECODED OFF THE UI THREAD.

     One background thread does the file read, the decode and the square crop; the result is cached
     per recipient and checked against the avatar file's own length, so a picture that changed is
     never drawn from a stale copy. A cache entry is one bitmap, so twelve recipients is twelve
     decoded avatars at most - the size the avatar is drawn at, not the size the file is. */
  private static final class DirectPictures {

    private static final int TARGET_PX = 256;

    private static final android.util.LruCache<RecipientId, Entry> CACHE =
        new android.util.LruCache<RecipientId, Entry>(12) {
          @Override protected int sizeOf(RecipientId key, Entry value) {
            return 1;
          }
        };

    private static final java.util.concurrent.ExecutorService IO =
        java.util.concurrent.Executors.newSingleThreadExecutor(new java.util.concurrent.ThreadFactory() {
          @Override public Thread newThread(@NonNull Runnable r) {
            Thread t = new Thread(r, "avatar-decode");
            t.setDaemon(true);
            return t;
          }
        });

    private static final android.os.Handler MAIN = new android.os.Handler(android.os.Looper.getMainLooper());

    interface Done {
      void done(@Nullable Bitmap bitmap);
    }

    private static final class Entry {
      final Bitmap bitmap;
      final long   length;

      Entry(Bitmap bitmap, long length) {
        this.bitmap = bitmap;
        this.length = length;
      }
    }

    private DirectPictures() {}

    static void forget(@Nullable RecipientId id) {
      if (id == null) return;
      CACHE.remove(id);
    }

    /** The decoded picture, when the copy in memory still matches the file on disk. */
    static Bitmap cached(Context context, @Nullable RecipientId id) {
      if (context == null || id == null) return null;
      Entry entry = CACHE.get(id);
      if (entry == null) return null;
      return entry.length == length(context, id) ? entry.bitmap : null;
    }

    /** Reads and decodes on the decode thread; [done] runs on the main thread. False when there is
        no file to read, so the caller can fall through to the loader instead of waiting. */
    static boolean request(final Context context, @Nullable final RecipientId id, @NonNull final Done done) {
      if (context == null || id == null) return false;
      final Context app = context.getApplicationContext();
      final long length = length(context, id);
      if (length <= 0) return false;
      try {
        IO.execute(new Runnable() {
          public void run() {
            Bitmap decoded = null;
            try {
              byte[] bytes = AvatarHelper.getAvatarBytes(app, id);
              if (bytes != null && bytes.length > 0) decoded = square(bytes);
            } catch (Throwable t) {
              decoded = null;
            }
            final Bitmap result = decoded;
            if (result != null) CACHE.put(id, new Entry(result, length));
            MAIN.post(new Runnable() {
              public void run() {
                done.done(result);
              }
            });
          }
        });
      } catch (Throwable t) {
        return false;
      }
      return true;
    }

    private static long length(Context context, RecipientId id) {
      try {
        return AvatarHelper.getAvatarFile(context.getApplicationContext(), id).length();
      } catch (Throwable t) {
        return -1;
      }
    }

    /* decoded at the size an avatar is drawn, and cropped square here - both off the main thread */
    private static Bitmap square(@NonNull byte[] bytes) {
      BitmapFactory.Options probe = new BitmapFactory.Options();
      probe.inJustDecodeBounds = true;
      BitmapFactory.decodeByteArray(bytes, 0, bytes.length, probe);
      int sample = 1;
      int longest = Math.max(probe.outWidth, probe.outHeight);
      while (longest / sample > TARGET_PX * 2) {
        sample *= 2;
      }
      BitmapFactory.Options options = new BitmapFactory.Options();
      options.inSampleSize = sample;
      Bitmap decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
      if (decoded == null) return null;
      if (decoded.getWidth() == decoded.getHeight()) return decoded;
      int side = Math.min(decoded.getWidth(), decoded.getHeight());
      return Bitmap.createBitmap(decoded, (decoded.getWidth() - side) / 2, (decoded.getHeight() - side) / 2, side, side);
    }
  }

  private void setAvatarClickHandler(@NonNull final Recipient recipient, boolean quickContactEnabled) {
    if (quickContactEnabled) {
      super.setOnClickListener(v -> {
        FragmentActivity activity = ContextUtil.requireFragmentActivity(getContext());

        if (recipient.isPushGroup()) {
          ConversationSettingsNavigator.navigate(activity, recipient);
        } else {
          RecipientBottomSheetDialogFragment.show(activity.getSupportFragmentManager(), recipient.getId(), null);
        }
      });
    } else {
      disableQuickContact();
    }
  }

  public void setImageBytesForGroup(@Nullable byte[] avatarBytes, @NonNull AvatarColor color)
  {
    Drawable fallback = new FallbackAvatarDrawable(getContext(), new FallbackAvatar.Resource.Group(color)).circleCrop();

    Glide.with(this)
         .load(avatarBytes)
         .dontAnimate()
         .fallback(fallback)
         .error(fallback)
         .diskCacheStrategy(DiskCacheStrategy.ALL)
         .circleCrop()
         .into(this);
  }

  public void setNonAvatarImageResource(@DrawableRes int imageResource) {
    recipientContactPhoto = null;
    setImageResource(imageResource);
  }

  public void disableQuickContact() {
    if (listener == null && !isClickable() && !hasOnClickListeners()) {
      return;
    }

    super.setOnClickListener(listener);
    setClickable(listener != null);
  }

  public interface FallbackAvatarProvider {
    default @NonNull FallbackAvatar getFallbackAvatar(@NonNull Recipient recipient) {
      return recipient.getFallbackAvatar();
    }
  }

  private static class DefaultFallbackAvatarProvider implements FallbackAvatarProvider {
  }

  private static class RecipientContactPhoto {

    private final @NonNull  Recipient    recipient;
    private final @Nullable ContactPhoto contactPhoto;
    private final           boolean      ready;

    RecipientContactPhoto(@NonNull Recipient recipient) {
      this(recipient, recipient.getContactPhoto());
    }

    RecipientContactPhoto(@NonNull Recipient recipient, @Nullable ContactPhoto contactPhoto) {
      this.recipient    = recipient;
      this.ready        = !recipient.isResolving();
      this.contactPhoto = contactPhoto;
    }

    public boolean equals(@Nullable RecipientContactPhoto other) {
      if (other == null) return false;

      return other.recipient.equals(recipient) &&
             other.recipient.getChatColors().equals(recipient.getChatColors()) &&
             other.ready == ready &&
             Objects.equals(other.contactPhoto, contactPhoto);
    }
  }

  private final class FixedSizeTarget extends SimpleTarget<Drawable> {

    FixedSizeTarget(int size) {
      super(size, size);
    }

    @Override
    public void onResourceReady(@NonNull Drawable resource, @Nullable Transition<? super Drawable> transition) {
      setImageDrawable(resource);
    }
  }

  public static final class AvatarOptions {

    private final boolean quickContactEnabled;
    private final boolean useSelfProfileAvatar;
    private final boolean useBlurGradient;
    private final int     fixedSize;

    private AvatarOptions(@NonNull Builder builder) {
      this.quickContactEnabled  = builder.quickContactEnabled;
      this.useSelfProfileAvatar = builder.useSelfProfileAvatar;
      this.useBlurGradient      = builder.useBlurGradient;
      this.fixedSize            = builder.fixedSize;
    }

    public static final class Builder {

      private final AvatarImageView avatarImageView;

      private boolean quickContactEnabled  = false;
      private boolean useSelfProfileAvatar = false;
      private boolean useBlurGradient      = false;
      private int     fixedSize            = -1;

      private Builder(@NonNull AvatarImageView avatarImageView) {
        this.avatarImageView = avatarImageView;
      }

      public @NonNull Builder withQuickContactEnabled(boolean quickContactEnabled) {
        this.quickContactEnabled = quickContactEnabled;
        return this;
      }

      public @NonNull Builder withUseSelfProfileAvatar(boolean useSelfProfileAvatar) {
        this.useSelfProfileAvatar = useSelfProfileAvatar;
        return this;
      }

      public @NonNull Builder withUseBlurGradient(boolean useBlurGradient) {
        this.useBlurGradient = useBlurGradient;
        return this;
      }

      public @NonNull Builder withFixedSize(@Px @IntRange(from = 1) int fixedSize) {
        this.fixedSize = fixedSize;
        return this;
      }

      public AvatarOptions build() {
        return new AvatarOptions(this);
      }

      public void load(@Nullable Recipient recipient) {
        avatarImageView.setAvatar(recipient, build());
      }
    }
  }

  private static class RedownloadRequestListener implements RequestListener<Drawable> {
    @Override
    public boolean onLoadFailed(@Nullable GlideException e, Object model, Target<Drawable> target, boolean isFirstResource) {
      if (model instanceof ProfileContactPhoto) {
        RetrieveProfileAvatarJob.enqueueForceUpdate(((ProfileContactPhoto) model).getRecipient());
      }
      return false;
    }

    @Override
    public boolean onResourceReady(Drawable resource, Object model, Target<Drawable> target, DataSource dataSource, boolean isFirstResource) {
      return false;
    }
  }
}
