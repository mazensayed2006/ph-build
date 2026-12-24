package com.devicehealth.app.harness;

import android.app.Application;
import android.content.Context;
import android.content.res.Resources;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.FrameLayout;

import com.devicehealth.app.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Every layout under the merged res directories, inflated on the JVM. No device, no emulator.
 *
 * The bug this exists for: `attachment_keyboard_button_item.xml` named a view class nobody ported
 * (`ButtonStripItemView`). Nothing failed until the "+" button was opened on a phone, and then it was
 * an InflateException on the first measure - the button looked dead and the stack named the layout,
 * not the missing class. A second one, `ControllableViewPager`, was referenced from a layout and
 * missing from the tree: the same InflateException.
 *
 * The layouts are not listed here. They are read from the app's own R.layout, so a layout added by
 * any track agent is covered the moment it compiles, and the list cannot drift.
 *
 * Each layout is inflated under both of this app's themes, attached and not attached to a parent: a
 * `<merge>` root only inflates attached, and their ported screens and ours do not share one theme. A
 * layout that fails all four attempts is reported with the file, the line and the class the parser
 * named.
 */
@RunWith(RobolectricTestRunner.class)
public class EveryLayoutInflatesTest {

    @Test
    public void everyLayoutInflates() {
        Application app = RuntimeEnvironment.getApplication();
        Resources res = app.getResources();
        String pkg = app.getPackageName();

        List<String> names = new ArrayList<>();
        for (Field field : R.layout.class.getFields()) {
            names.add(field.getName());
        }
        Collections.sort(names);

        Harness.Results results = new Harness.Results("layout");
        for (String name : names) {
            int id = res.getIdentifier(name, "layout", pkg);
            if (id == 0) {
                results.skip(name, "no resource id in this package");
                continue;
            }
            try {
                inflate(app, res, pkg, id);
                results.pass(name);
            } catch (Throwable t) {
                results.fail(name, "inflate", t);
            }
        }

        Harness.assertClean(results);
    }

    private static void inflate(Application app, Resources res, String pkg, int id) {
        Throwable last = null;
        for (int themeId : Harness.inflateThemes(res, pkg)) {
            Context themed = Harness.themed(app, themeId);
            for (boolean attach : new boolean[] {false, true}) {
                try {
                    LayoutInflater inflater = LayoutInflater.from(themed);
                    View root = inflater.inflate(id, new FrameLayout(themed), attach);
                    if (root == null) {
                        throw new IllegalStateException("inflate returned no view");
                    }
                    return;
                } catch (Throwable t) {
                    last = t;
                }
            }
        }
        Harness.<RuntimeException>rethrow(last == null
                ? new IllegalStateException("the layout inflated to nothing")
                : last);
    }
}
