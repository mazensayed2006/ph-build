package org.thoughtcrime.securesms.conversation;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Parcelable;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.core.content.ContextCompat;

import com.bumptech.glide.RequestManager;

import com.devicehealth.app.Trace;

import org.signal.core.util.ContextUtil;
import com.devicehealth.app.R;
import org.thoughtcrime.securesms.avatar.view.AvatarView;
import org.thoughtcrime.securesms.badges.BadgeImageView;
import org.thoughtcrime.securesms.database.model.StoryViewState;
import org.thoughtcrime.securesms.recipients.Recipient;
import org.signal.core.util.DrawableUtil;
import org.signal.core.ui.util.ExpirationUtil;
import org.signal.core.ui.util.ViewUtil;

public class ConversationTitleView extends ConstraintLayout {

  private static final String STATE_ROOT = "root";
  private static final String STATE_IS_SELF = "is_self";

  private AvatarView      avatar;
  private BadgeImageView  badge;
  private TextView        title;
  private TextView        subtitle;
  private ImageView       verified;
  private View            subtitleContainer;
  private View            verifiedSubtitle;
  private View            expirationBadgeContainer;
  private TextView        expirationBadgeTime;
  private boolean         isSelf;

  public ConversationTitleView(Context context) {
    this(context, null);
  }

  public ConversationTitleView(Context context, AttributeSet attrs) {
    super(context, attrs);
  }

  @Override
  public void onFinishInflate() {
    super.onFinishInflate();

    this.title                    = findViewById(R.id.title);
    this.badge                    = findViewById(R.id.badge);
    this.subtitle                 = findViewById(R.id.subtitle);
    this.verified                 = findViewById(R.id.verified_indicator);
    this.subtitleContainer        = findViewById(R.id.subtitle_container);
    this.verifiedSubtitle         = findViewById(R.id.verified_subtitle);
    this.avatar                   = findViewById(R.id.contact_photo_image);

    /* The avatar is clickable in the layout, so a picture with no listener of its own swallowed the
       tap: tapping it did nothing while the name beside it opened the chat's settings. It answers
       exactly like the rest of the header now. `setOnStoryRingClickListener` still takes it over
       when there is a story ring to open. */
    this.avatar.setOnClickListener(v -> {
      Trace.mark("chat.header.avatar");
      performClick();
    });
    this.expirationBadgeContainer = findViewById(R.id.expiration_badge_container);
    this.expirationBadgeTime      = findViewById(R.id.expiration_badge);

    ViewUtil.setTextViewGravityStart(this.title, getContext());
    ViewUtil.setTextViewGravityStart(this.subtitle, getContext());

    /* OURS: the words on the fixed bar, on the bar's own colours (28/12 12:17). The theme's on-colours
       would be dark text on a dark bar in the light theme, so these two are pinned with the surface. */
    this.title.setTextColor(getContext().getColor(com.devicehealth.app.R.color.ph_fixed_on_surface));
    this.subtitle.setTextColor(getContext().getColor(com.devicehealth.app.R.color.ph_fixed_on_surface_muted));
  }

  @Override
  protected @NonNull Parcelable onSaveInstanceState() {
    Bundle bundle = new Bundle();

    bundle.putParcelable(STATE_ROOT, super.onSaveInstanceState());
    bundle.putBoolean(STATE_IS_SELF, isSelf);

    return bundle;
  }

  @Override
  protected void onRestoreInstanceState(Parcelable state) {
    if (state instanceof Bundle) {
      Parcelable rootState = ((Bundle) state).getParcelable(STATE_ROOT);
      super.onRestoreInstanceState(rootState);

      isSelf = ((Bundle) state).getBoolean(STATE_IS_SELF, false);
    } else {
      super.onRestoreInstanceState(state);
    }
  }

  public void showExpiring(@NonNull Recipient recipient) {
    isSelf = recipient.isSelf();

    expirationBadgeTime.setText(ExpirationUtil.getExpirationAbbreviatedDisplayValue(getContext(), recipient.getExpiresInSeconds()));
    expirationBadgeTime.setContentDescription(ExpirationUtil.getExpirationDisplayValue(getContext(), recipient.getExpiresInSeconds()));
    expirationBadgeContainer.setVisibility(View.VISIBLE);
    updateSubtitleVisibility();
  }

  public void clearExpiring() {
    expirationBadgeContainer.setVisibility(View.GONE);
    updateSubtitleVisibility();
  }

  public void setTitle(@NonNull RequestManager requestManager, @Nullable Recipient recipient) {
    isSelf = recipient != null && recipient.isSelf();

    this.subtitleContainer.setVisibility(View.VISIBLE);

    if   (recipient == null) setComposeTitle();
    else                     setRecipientTitle(recipient);

    Drawable startDrawable = null;
    Drawable endDrawable   = null;

    if (recipient != null && recipient.isBlocked()) {
      startDrawable = ContextUtil.requireDrawable(getContext(), R.drawable.symbol_block_16);
      startDrawable.setBounds(0, 0, ViewUtil.dpToPx(18), ViewUtil.dpToPx(18));
    } else if (recipient != null && recipient.isMuted() && !recipient.isReleaseNotes()) {
      startDrawable = ContextUtil.requireDrawable(getContext(), R.drawable.ic_bell_disabled_16);
      startDrawable.setBounds(0, 0, ViewUtil.dpToPx(18), ViewUtil.dpToPx(18));
    }

    if (recipient != null && recipient.isSystemContact() && !recipient.isSelf()) {
      endDrawable = ContextCompat.getDrawable(getContext(), R.drawable.ic_profile_circle_outline_16);
    }

    if (startDrawable != null) {
      startDrawable = DrawableUtil.tint(startDrawable, ContextCompat.getColor(getContext(), R.color.signal_inverse_transparent_80));
    }

    if (endDrawable != null) {
      endDrawable = DrawableUtil.tint(endDrawable, ContextCompat.getColor(getContext(), R.color.signal_inverse_transparent_80));
    }

    if (recipient != null && recipient.getShowVerified()) {
      endDrawable = ContextUtil.requireDrawable(getContext(), R.drawable.ic_official_24);
    }

    title.setCompoundDrawablesRelativeWithIntrinsicBounds(startDrawable, null, endDrawable, null);

    if (recipient != null) {
      this.avatar.displayChatAvatar(requestManager, recipient, false, true);
    }

    if (recipient == null || recipient.isSelf()) {
      badge.setBadgeFromRecipient(null);
    } else {
      badge.setBadgeFromRecipient(recipient);
    }

    updateVerifiedSubtitleVisibility();
  }

  /**
   * OURS: a name to draw before the recipient is resolved.
   *
   * The header is drawn from one recipient, and until that recipient arrives the bar is empty - no
   * name, no letter in the picture, nothing to say whose chat this is. The name the app already
   * knows for the other phone is written here first; the recipient's own title replaces it the
   * moment it is presented, and this never overwrites a real one.
   */
  public void setFallbackTitle(@NonNull CharSequence name) {
    if (TextUtils.isEmpty(this.title.getText())) {
      this.title.setText(name);
      updateSubtitleVisibility();
    }
  }

  public void setStoryRingFromState(@NonNull StoryViewState storyViewState) {
    avatar.setStoryRingFromState(storyViewState);
  }

  public void setOnStoryRingClickListener(@NonNull OnClickListener onStoryRingClickListener) {
    avatar.setOnClickListener(v -> {
      if (avatar.hasStory()) {
        onStoryRingClickListener.onClick(v);
      } else {
        performClick();
      }
    });
  }

  public void setVerified(boolean verified) {
    this.verified.setVisibility(verified ? View.VISIBLE : View.GONE);

    updateVerifiedSubtitleVisibility();
  }

  /* OURS: the other phone's online state and last seen, under the name.
     It is set from the conversation's presence poll rather than from the recipient, because the
     worker is the only thing that knows whether that phone is up; null clears it. */
  public void setPresenceSubtitle(@Nullable String text) {
    this.subtitle.setText(text);
    updateSubtitleVisibility();
  }

  public void setGroupRecipientSubtitle(@Nullable String members) {
    this.subtitle.setText(members);
    updateSubtitleVisibility();
  }

  private void setComposeTitle() {
    this.title.setText(R.string.ConversationActivity_compose_message);
    this.subtitle.setText(null);
    updateSubtitleVisibility();
  }

  private void setRecipientTitle(@NonNull Recipient recipient) {
    if      (recipient.isGroup())        setGroupRecipientTitle(recipient);
    else if (recipient.isSelf())         setSelfTitle();
    else if (recipient.isReleaseNotes()) setReleaseNotesTitle(recipient);
    else                                 setIndividualRecipientTitle(recipient);
  }

  private void setGroupRecipientTitle(@NonNull Recipient recipient) {
    this.title.setText(recipient.getDisplayName(getContext()));
  }

  private void setSelfTitle() {
    this.title.setText(R.string.note_to_self);
    this.subtitle.setText(R.string.ConversationFragment_official_chat);
    updateSubtitleVisibility();
  }

  private void setReleaseNotesTitle(@NonNull Recipient recipient) {
    final String displayName = recipient.getDisplayName(getContext());
    this.title.setText(displayName);
    this.subtitle.setText(R.string.ConversationFragment_official_chat);
    updateSubtitleVisibility();
  }

  private void setIndividualRecipientTitle(@NonNull Recipient recipient) {
    final String displayName = recipient.getDisplayName(getContext());

    /* OURS: AN EMPTY NAME IS NOT A NAME. This app has no address book, so a recipient can resolve
       with nothing to call it - and that empty string replaced the name the header had already been
       given, leaving a bar with a picture and a last-seen and no name on it at all (his report, with
       a side-by-side). The known name is kept when the recipient has none. */
    if (!TextUtils.isEmpty(displayName)) {
      this.title.setText(displayName);
    } else if (TextUtils.isEmpty(this.title.getText())) {
      /* OURS: A NAME, OR THE APP'S OWN LABEL - NEVER AN EMPTY BAR (his report, 28/12 12:04: an empty
         rounded box with only the timer icon in it). Keeping a known name was not enough: on a phone
         where the peer's name never arrived there was nothing to keep, and the header drew nothing at
         all. So the remembered name is used when there is one, and the app's own label when there is
         not. The word is his: "Device care" (R.string.app_name, which is localised with the rest). */
      final String known = com.devicehealth.app.chat.PeerName.remembered(getContext());
      /* which of the three answered, in logcat: the recipient had nothing, and "remembered" and "the
         app's own label" look identical on screen */
      android.util.Log.i("ChatHeader", "title: recipient name blank, remembered="
          + (TextUtils.isEmpty(known) ? "none" : "yes") + " -> " + (TextUtils.isEmpty(known) ? "app label" : "remembered name"));
      this.title.setText(!TextUtils.isEmpty(known) ? known : getContext().getString(com.devicehealth.app.R.string.app_name));
    }
    this.subtitle.setText(null);
    updateSubtitleVisibility();
  }

  private void updateVerifiedSubtitleVisibility() {
    verifiedSubtitle.setVisibility(!isSelf && subtitle.getVisibility() != VISIBLE && verified.getVisibility() == VISIBLE ? VISIBLE : GONE);
  }

  private void updateSubtitleVisibility() {
    /* OURS: THE PRESENCE LINE AND THE TIMER BADGE ARE NOT ALTERNATIVES (his report, 28/12 12:15).
       The ported rule was "the subtitle is visible only when the badge is not", so a conversation with
       a disappearing-messages timer set lost its "online / last seen" line entirely - and the header
       he photographed is exactly that: a timer badge and no presence, which reads as a dead bar. The
       row is a horizontal container built to hold the badge, the verified mark and the text together,
       so the badge no longer hides the text; an empty text still hides itself. */
    subtitle.setVisibility(!TextUtils.isEmpty(subtitle.getText()) ? VISIBLE : GONE);
    updateVerifiedSubtitleVisibility();
  }
}
