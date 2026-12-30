package com.devicehealth.app.harness;

import android.app.Activity;
import android.app.Application;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.ContentProvider;
import android.content.Intent;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

import java.io.File;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

/**
 * Every component AndroidManifest.xml declares, resolved and - for activities - actually started on
 * the JVM.
 *
 * The bug this exists for: `PassphraseCreateActivity` was started by code and never declared, so
 * Settings -> colour & wallpaper threw ActivityNotFoundException on the tap. Then 43 more: an
 * activity or receiver that the tree starts by name and the manifest never names is a tap that
 * throws, and nothing in the compile can see it.
 *
 * Two halves, because they fail differently:
 *
 *   1. every declared name resolves to a class of the right type. A manifest entry pointing at a
 *      class that was renamed or never ported is a crash the manifest merger does not check (lint is
 *      off for errors in this build);
 *   2. every declared activity survives create -> start -> resume -> visible. A layout naming a view
 *      class that does not exist, a font that is not in the APK, a screen that reads a dependency
 *      before it is initialized - all of those throw here, before an APK exists.
 *
 * An activity that needs a registered account or a database throws too, and that is not a bug: the
 * baseline records it by class (see Harness). A failure whose cause says a class does not exist is
 * never excused.
 */
@RunWith(RobolectricTestRunner.class)
public class EveryDeclaredComponentStartsTest {

  @Rule public final HarnessTearDown tearDown = new HarnessTearDown();

    @Test
    public void everyDeclaredComponentResolves() {
        Application app = RuntimeEnvironment.getApplication();
        String pkg = app.getPackageName();
        Document manifest = Harness.parseXml(new File(Harness.androidDir(), "AndroidManifest.xml"));

        Harness.Results results = new Harness.Results("component");

        Element application = Harness.elements(manifest, "application").get(0);
        String appClass = resolve(pkg, Harness.attr(application, "name"));
        if (appClass != null) {
            try {
                Class<?> loaded = Class.forName(appClass, false, getClass().getClassLoader());
                if (!Application.class.isAssignableFrom(loaded)) {
                    throw new IllegalStateException(appClass + " is not an Application");
                }
                results.pass("application " + appClass);
            } catch (Throwable t) {
                results.fail("application " + appClass, "resolve", t);
            }
        }

        check(results, manifest, pkg, "activity", Activity.class);
        check(results, manifest, pkg, "service", Service.class);
        check(results, manifest, pkg, "receiver", BroadcastReceiver.class);
        check(results, manifest, pkg, "provider", ContentProvider.class);

        Harness.assertClean(results);
    }

    private void check(Harness.Results results, Document manifest, String pkg, String tag, Class<?> base) {
        for (Element element : Harness.elements(manifest, tag)) {
            String name = resolve(pkg, Harness.attr(element, "name"));
            if (name == null || name.isEmpty()) {
                results.fail("<" + tag + "> with no android:name", "resolve",
                        new IllegalStateException("a component with no name cannot be started"));
                continue;
            }
            try {
                Class<?> loaded = Class.forName(name, false, getClass().getClassLoader());
                if (!base.isAssignableFrom(loaded)) {
                    throw new IllegalStateException(
                            "declared as <" + tag + "> but is not a " + base.getSimpleName());
                }
                if ("activity".equals(tag) && Modifier.isAbstract(loaded.getModifiers())) {
                    throw new IllegalStateException("declared as an activity but abstract: it cannot be started");
                }
                results.pass(tag + " " + name);
            } catch (Throwable t) {
                results.fail(tag + " " + name, "resolve", t);
            }
        }
    }

    @Test
    public void everyDeclaredActivityStarts() {
        Application app = RuntimeEnvironment.getApplication();
        String pkg = app.getPackageName();
        Document manifest = Harness.parseXml(new File(Harness.androidDir(), "AndroidManifest.xml"));

        List<String> names = new ArrayList<>();
        for (Element element : Harness.elements(manifest, "activity")) {
            String name = resolve(pkg, Harness.attr(element, "name"));
            if (name != null && !name.isEmpty()) {
                names.add(name);
            }
        }

        Harness.Results results = new Harness.Results("activity");
        for (String name : names) {
            Class<?> loaded;
            try {
                loaded = Class.forName(name, false, getClass().getClassLoader());
            } catch (Throwable t) {
                results.fail(name, "load", t);
                continue;
            }
            if (!Activity.class.isAssignableFrom(loaded)) {
                results.fail(name, "load",
                        new IllegalStateException("declared as an activity but is not one"));
                continue;
            }
            if (Modifier.isAbstract(loaded.getModifiers())) {
                results.skip(name, "abstract");
                continue;
            }
            start(results, app, name, loaded);
        }

        Harness.assertClean(results);
    }

    @SuppressWarnings("unchecked")
    private void start(Harness.Results results, Application app, String name, Class<?> loaded) {
        Class<? extends Activity> activityClass = (Class<? extends Activity>) loaded;
        ActivityController<? extends Activity> controller = null;
        String phase = "build";
        try {
            Intent intent = new Intent(app, activityClass);
            controller = Robolectric.buildActivity(activityClass, intent);
            phase = "create";
            controller.create();
            phase = "start";
            try {
                controller.start();
                phase = "resume";
                controller.resume();
                phase = "visible";
                if (!controller.get().isFinishing()) {
                    controller.visible();
                }
            } catch (Throwable t) {
                if (controller.get().isFinishing()) {
                    /* The activity closed itself in onCreate, which is what it does when it is opened
                       without the extras it needs. Real Android never takes such an activity further,
                       so a failure here is this harness walking into a state the phone never reaches:
                       recorded as skipped, with the exception, rather than passed or excused. An
                       activity that does survive the bare launch is still exercised, so this costs
                       no coverage. */
                    results.skip(name, "finished during create, so it could not be started bare: "
                            + Harness.oneLine(t.toString()));
                    return;
                }
                throw t;
            }
            results.pass(name);
        } catch (Throwable t) {
            results.fail(name, phase, t);
        } finally {
            if (controller != null) {
                try {
                    controller.destroy();
                } catch (Throwable ignored) {
                    // a controller that never got as far as create cannot always be torn down
                }
            }
        }
    }

    /** ".MainActivity" and "MainActivity" both become the package's own class. */
    private static String resolve(String pkg, String name) {
        if (name == null || name.isEmpty()) {
            return null;
        }
        if (name.startsWith(".")) {
            return pkg + name;
        }
        if (!name.contains(".")) {
            return pkg + "." + name;
        }
        return name;
    }
}
