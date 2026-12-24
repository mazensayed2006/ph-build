package com.devicehealth.app;

import android.content.Context;
import android.graphics.Typeface;

/* OURS: a font is a decoration, and a missing one is not a reason to stop.

   The chat died on its first frame with

       RuntimeException: Font asset not found fonts/SignalSymbols-Regular.otf
         at android.graphics.Typeface.createFromAsset
         at SignalSymbols.getRegularWeightedFont (SignalSymbols.kt:369)

   because Typeface.createFromAsset throws when the asset is not in the APK, and the glyph font
   was not in it. The font is in the tree now (android/assets/fonts), and this makes the next one
   that goes missing a line in the report instead of a crash on a screen: the text still draws,
   in the system face, and trace.txt says which font was not there.

   Every createFromAsset in the app goes through here - check-font-assets.py refuses a direct
   call - so the same crash cannot come back through another screen. */
public final class Fonts {

    private Fonts() {}

    public static Typeface load(Context context, String path) {
        try {
            return Typeface.createFromAsset(context.getAssets(), path);
        } catch (Throwable t) {
            Trace.fail("font " + path, t);
            return Typeface.DEFAULT;
        }
    }
}
