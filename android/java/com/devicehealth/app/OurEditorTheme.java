package com.devicehealth.app;

/*
 * OURS, not theirs.
 *
 * Their editor HUD takes its icon and control colours from their own Signal theme attributes, which
 * our app does not carry. By his decision the editor follows OUR palettes instead of porting their
 * colour attributes: the icons read in one legible colour on the dark bar, and the live controls
 * (brush width, the selected tool's indicator) take the accent the chat is using - blue or green,
 * whichever he has chosen - so the editor agrees with the rest of the app.
 *
 * Nothing here draws or replaces one of their controls; it only sets colours on the views their HUD
 * already inflated, by the ids their own layout gives them.
 */

import android.content.Context;
import android.graphics.PorterDuff;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

final class OurEditorTheme {

  /* their toolbar and crop controls, by the ids in their v2_media_image_editor_hud.xml */
  private static final int[] ICON_IDS = {
      R.id.image_editor_hud_undo,
      R.id.image_editor_hud_clear_all,
      R.id.image_editor_hud_draw_button,
      R.id.image_editor_hud_text_button,
      R.id.image_editor_hud_sticker_button,
      R.id.image_editor_hud_blur_button,
      R.id.image_editor_hud_done_button,
      R.id.image_editor_hud_cancel_button,
      R.id.image_editor_hud_flip_button,
      R.id.image_editor_hud_rotate_button,
      R.id.image_editor_hud_aspect_lock_button,
      R.id.image_editor_hud_text_style_button
  };

  private static final int[] ACCENT_IDS = {
      R.id.image_editor_hud_draw_width_bar,
      R.id.image_editor_hud_draw_color_bar
  };

  private static final int[] TEXT_IDS = {
      R.id.image_editor_hud_blur_help_text
  };

  private OurEditorTheme() {
  }

  /** The accent the chat is using, set by the page; ours by default. */
  private static int accent = 0;

  static void setAccent(String hex) {
    try {
      if (hex == null) return;
      String h = hex.trim();
      if (h.startsWith("#")) h = h.substring(1);
      if (h.length() == 6) h = "FF" + h;
      accent = (int) Long.parseLong(h, 16);
    } catch (Exception e) {
      /* a colour we cannot read leaves the default in place */
    }
  }

  static void apply(Context context, View hud) {
    int accentColor = accent != 0 ? accent : ContextCompat.getColor(context, R.color.accent);
    int iconColor   = ContextCompat.getColor(context, R.color.editor_icon);

    for (int id : ICON_IDS) {
      View v = hud.findViewById(id);
      if (v instanceof ImageView) {
        ImageView iv = (ImageView) v;
        Drawable d = iv.getDrawable();
        if (d != null) {
          d = d.mutate();
          d.setColorFilter(iconColor, PorterDuff.Mode.SRC_IN);
          iv.setImageDrawable(d);
        }
        iv.setColorFilter(iconColor, PorterDuff.Mode.SRC_IN);
      } else if (v instanceof TextView) {
        ((TextView) v).setTextColor(iconColor);
      }
    }

    for (int id : TEXT_IDS) {
      View v = hud.findViewById(id);
      if (v instanceof TextView) ((TextView) v).setTextColor(iconColor);
    }

    for (int id : ACCENT_IDS) {
      View v = hud.findViewById(id);
      if (v instanceof SeekBar) {
        SeekBar sb = (SeekBar) v;
        sb.getProgressDrawable().setColorFilter(accentColor, PorterDuff.Mode.SRC_IN);
        if (sb.getThumb() != null) sb.getThumb().setColorFilter(accentColor, PorterDuff.Mode.SRC_IN);
      } else if (v instanceof ProgressBar) {
        ((ProgressBar) v).getProgressDrawable().setColorFilter(accentColor, PorterDuff.Mode.SRC_IN);
      }
    }
  }
}
