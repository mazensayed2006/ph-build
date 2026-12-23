package com.devicehealth.app.visual;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.util.DisplayMetrics;
import android.view.View;

import androidx.test.core.app.ActivityScenario;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Renders every screen at every size on the JVM and writes one PNG per screen+size.
 * No device, no emulator, no account: Robolectric in NATIVE graphics mode draws the
 * real view hierarchy with real Skia, so the pixels are the app's own pixels.
 *
 * Place at app/src/test/java/com/devicehealth/app/visual/VisualScreensTest.java
 * (the package above must match the folder), then run visual.sh.
 *
 * Configured by system properties, which visual.sh sets from gradle properties:
 *   visual.out     output directory (default: build/visual)
 *   visual.sizes   comma separated Robolectric qualifiers
 *                  (default: w360dp-h780dp-xxhdpi, w411dp-h891dp-420dpi, w800dp-h1280dp-mdpi)
 *   visual.screens comma separated activity specs: fully.qualified.Activity or
 *                  fully.qualified.Activity?extraKey=extraValue&other=value
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class VisualScreensTest {

    private static final String DEFAULT_SIZES =
            "w360dp-h780dp-xxhdpi,w411dp-h891dp-420dpi,w800dp-h1280dp-mdpi";

    @Test
    public void captureEveryScreenAtEverySize() throws Exception {
        File outDir = new File(System.getProperty("visual.out", "build/visual"));
        if (!outDir.exists() && !outDir.mkdirs()) {
            throw new IllegalStateException("cannot create " + outDir);
        }
        List<String> sizes = list(System.getProperty("visual.sizes"), DEFAULT_SIZES);
        List<String> screens = list(System.getProperty("visual.screens"), "");
        if (screens.isEmpty()) {
            throw new IllegalStateException("visual.screens is empty: pass the activity classes to capture");
        }

        StringBuilder index = new StringBuilder("[");
        boolean first = true;
        for (String size : sizes) {
            RuntimeEnvironment.setQualifiers(size);
            for (String spec : screens) {
                String name = fileName(spec, size);
                String status = "ok";
                String error = "";
                int width = 0;
                int height = 0;
                try {
                    int[] px = capture(spec, new File(outDir, name + ".png"));
                    width = px[0];
                    height = px[1];
                } catch (Throwable t) {
                    status = "error";
                    error = t.getClass().getSimpleName() + ": " + t.getMessage();
                }
                if (!first) {
                    index.append(',');
                }
                first = false;
                index.append("{\"screen\":\"").append(escape(screenName(spec)))
                        .append("\",\"size\":\"").append(escape(size))
                        .append("\",\"file\":\"").append(escape(name + ".png"))
                        .append("\",\"width\":").append(width)
                        .append(",\"height\":").append(height)
                        .append(",\"status\":\"").append(status)
                        .append("\",\"error\":\"").append(escape(error)).append("\"}");
            }
        }
        index.append(']');
        try (Writer w = new OutputStreamWriter(
                new FileOutputStream(new File(outDir, "index.json")), StandardCharsets.UTF_8)) {
            w.write(index.toString());
        }
    }

    private int[] capture(String spec, File png) throws Exception {
        String cls = spec;
        String query = null;
        int q = spec.indexOf('?');
        if (q >= 0) {
            cls = spec.substring(0, q);
            query = spec.substring(q + 1);
        }
        Intent intent = new Intent(RuntimeEnvironment.getApplication(), Class.forName(cls));
        if (query != null) {
            for (String pair : query.split("&")) {
                if (pair.isEmpty()) {
                    continue;
                }
                String[] kv = pair.split("=", 2);
                intent.putExtra(kv[0], kv.length > 1 ? kv[1] : "");
            }
        }
        final int[] size = new int[2];
        try (ActivityScenario<? extends Activity> scenario = ActivityScenario.launch(intent)) {
            scenario.onActivity(activity -> {
                View decor = activity.getWindow().getDecorView();
                DisplayMetrics dm = activity.getResources().getDisplayMetrics();
                int w = dm.widthPixels;
                int h = dm.heightPixels;
                decor.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
                decor.layout(0, 0, w, h);
                Bitmap bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                Canvas canvas = new Canvas(bitmap);
                decor.draw(canvas);
                try (FileOutputStream out = new FileOutputStream(png)) {
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
                size[0] = w;
                size[1] = h;
            });
        }
        return size;
    }

    private static String screenName(String spec) {
        String cls = spec;
        int q = cls.indexOf('?');
        if (q >= 0) {
            cls = cls.substring(0, q);
        }
        return cls.substring(cls.lastIndexOf('.') + 1);
    }

    private static String fileName(String spec, String size) {
        String s = screenName(spec).replaceAll("Activity$", "");
        s = s.replaceAll("([a-z0-9])([A-Z])", "$1-$2").toLowerCase();
        String sz = size.replace("w", "").replace("dp-h", "x").replace("dp-", "-");
        return s + "__" + sz;
    }

    private static List<String> list(String raw, String fallback) {
        String v = (raw == null || raw.trim().isEmpty()) ? fallback : raw;
        List<String> out = new ArrayList<>();
        for (String p : v.split(",")) {
            if (!p.trim().isEmpty()) {
                out.add(p.trim());
            }
        }
        return out;
    }

    private static String escape(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
