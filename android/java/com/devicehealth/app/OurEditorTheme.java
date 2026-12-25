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
import android.view.View;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

final class OurEditorTheme {

  /* the width slider only: their colour bar carries their own spectrum and any filter over it
     flattens the gradient into one colour */
  private static final int[] ACCENT_IDS = {
      R.id.image_editor_hud_draw_width_bar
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

    /* Their icons are their own drawables and are legible on the dark bar as they ship - a colour
       filter over them is what emptied the two bottom buttons (their glyph and their circle are one
       drawable, so a SRC_IN tint flattens both). They stay exactly as their layout draws them; only
       the live controls take our accent. */
    for (int id : TEXT_IDS) {
      View v = hud.findViewById(id);
      if (v instanceof TextView) ((TextView) v).setTextColor(ContextCompat.getColor(context, R.color.editor_icon));
    }

    for (int id : ACCENT_IDS) {
      View v = hud.findViewById(id);
      if (v instanceof SeekBar) {
        SeekBar sb = (SeekBar) v;
        if (sb.getProgressDrawable() != null) {
          sb.getProgressDrawable().setColorFilter(accentColor, PorterDuff.Mode.SRC_IN);
        }
        if (sb.getThumb() != null) sb.getThumb().setColorFilter(accentColor, PorterDuff.Mode.SRC_IN);
      } else if (v instanceof ProgressBar && ((ProgressBar) v).getProgressDrawable() != null) {
        ((ProgressBar) v).getProgressDrawable().setColorFilter(accentColor, PorterDuff.Mode.SRC_IN);
      }
    }
  }

}
