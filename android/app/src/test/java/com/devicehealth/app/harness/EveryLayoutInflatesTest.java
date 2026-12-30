package com.devicehealth.app.harness;

import android.app.Application;
import android.content.Context;
import android.content.res.Resources;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.FrameLayout;

import com.devicehealth.app.R;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import androidx.fragment.app.FragmentActivity;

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

  @Rule public final HarnessTearDown tearDown = new HarnessTearDown();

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
            List<String> attempts = new ArrayList<>();
            try {
                inflate(app, res, pkg, id, attempts);
                results.pass(name);
            } catch (Throwable t) {
                results.fail(name, "inflate", t, attempts);
            }
        }

        Harness.assertClean(results);
    }

    private static void inflate(Application app, Resources res, String pkg, int id, List<String> attempts) {
        Throwable first = null;
        Throwable last = null;
        for (int themeId : Harness.inflateThemes(res, pkg)) {
            String theme = Harness.themeName(res, themeId);
            Context themed = Harness.themed(app, themeId);
            for (boolean attach : new boolean[] {false, true}) {
                try {
                    LayoutInflater inflater = LayoutInflater.from(themed);
                    View root = inflater.inflate(id, new FrameLayout(themed), attach);
                    if (root == null) {
                        throw new IllegalStateException("inflate returned no view");
                    }
                    attempts.add(theme + (attach ? ", attached" : "") + " -> ok");
                    return;
                } catch (Throwable t) {
                    attempts.add(theme + (attach ? ", attached" : "") + " -> " + Harness.oneLine(t.toString()));
                    if (first == null && !shapeOfTheHarness(t)) {
                        /* The headline is this app's own theme, not the framework fallback that was
                           only ever tried because the app theme had already failed - and not an
                           attempt that could never have worked because of how this harness inflates. */
                        first = t;
                    }
                    last = t;
                }
            }
        }
        /* A FragmentContainerView cannot inflate on its own: it looks for a FragmentActivity in its
           context and a bare layout inflate has none. That is this harness's shape, not the layout's,
           so those layouts get a real host before anything is called broken. */
        if (mentions(last, "FragmentContainerView must be within a FragmentActivity")
                && inflatesInHost(id, attempts)) {
            return;
        }
        Harness.<RuntimeException>rethrow(first == null
                ? new IllegalStateException("the layout inflated to nothing")
                : first);
    }

    /** The same layout, inflated with a real FragmentActivity as its context. */
    private static boolean inflatesInHost(int id, List<String> attempts) {
        try {
            FragmentActivity host = Robolectric.buildActivity(FragmentActivity.class).setup().get();
            for (int themeId : Harness.inflateThemes(host.getResources(), host.getPackageName())) {
                Context themed = Harness.themed(host, themeId);
                for (boolean attach : new boolean[] {false, true}) {
                    try {
                        View root = LayoutInflater.from(themed).inflate(id, new FrameLayout(themed), attach);
                        if (root != null) {
                            attempts.add("inside a FragmentActivity host -> ok");
                            return true;
                        }
                    } catch (Throwable t) {
                        attempts.add("inside a FragmentActivity host -> " + Harness.oneLine(t.toString()));
                    }
                }
            }
        } catch (Throwable t) {
            attempts.add("inside a FragmentActivity host -> " + Harness.oneLine(t.toString()));
        }
        return false;
    }

    /**
     * Failures that say something about this harness's inflate, not about the layout.
     *
     * An unattached `<merge />` root cannot inflate anywhere, and a FragmentContainerView cannot
     * inflate outside a FragmentActivity: both are shapes of a bare `inflate(id, parent, false)`, so
     * neither is allowed to become the headline of a failure.
     */
    private static boolean shapeOfTheHarness(Throwable t) {
        return mentions(t, "<merge /> can be used only with a valid ViewGroup root")
                || mentions(t, "FragmentContainerView must be within a FragmentActivity");
    }

    /** True when any link of the cause chain says [text]. */
    private static boolean mentions(Throwable t, String text) {
        Throwable probe = t;
        int guard = 0;
        while (probe != null && guard++ < 16) {
            String message = probe.getMessage();
            if (message != null && message.contains(text)) {
                return true;
            }
            if (probe.getCause() == probe) {
                break;
            }
            probe = probe.getCause();
        }
        return false;
    }
}
