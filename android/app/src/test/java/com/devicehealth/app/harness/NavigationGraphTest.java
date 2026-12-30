package com.devicehealth.app.harness;

import android.app.Activity;

import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.Fragment;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.lang.reflect.Modifier;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Every navigation graph the build merges, walked on the JVM: the destinations exist, they are the
 * kind of screen the graph says they are, the start destination is in its own graph, and every
 * action points at a destination that is actually there.
 *
 * The bug this exists for: a settings row navigated through a hand-made NavDirections whose actionId
 * was 0. `safeNavigate` matched no action, logged a warning nobody reads, and the tap did nothing -
 * the dead "Disappearing messages" row. A dead row is not a crash and it leaves no trace on the
 * phone, which is why it has to be caught here. Two shapes are checked:
 *
 *   - the graph itself: an action naming a destination that is not in any graph is a row that will
 *     do nothing when it is tapped;
 *   - the destination: a class that does not exist, is not a Fragment, or has no no-arg constructor
 *     is a crash the moment the row is tapped, because the navigator builds it by name.
 */
@RunWith(RobolectricTestRunner.class)
public class NavigationGraphTest {

  @Rule public final HarnessTearDown tearDown = new HarnessTearDown();

    @Test
    public void everyGraphIsWalkable() {
        List<Harness.Graph> graphs = Harness.navGraphs();
        Harness.Results results = new Harness.Results("navigation");

        if (graphs.isEmpty()) {
            results.fail("<graphs>", "read",
                    new IllegalStateException("no navigation graphs were found under the res dirs"));
            Harness.assertClean(results);
            return;
        }

        Set<String> everyDestinationId = new HashSet<>();
        for (Harness.Graph graph : graphs) {
            for (Harness.Destination destination : graph.destinations) {
                everyDestinationId.add(destination.id);
            }
        }

        for (Harness.Graph graph : graphs) {
            String file = graph.file.getName();
            int before = results.failures().size();

            Set<String> localIds = new HashSet<>();
            for (Harness.Destination destination : graph.destinations) {
                String where = file + "#" + destination.id;
                if (!localIds.add(destination.id)) {
                    results.fail(where, "graph", new IllegalStateException(
                            "two destinations in this graph share the id " + destination.id));
                    continue;
                }
                if ("navigation".equals(destination.type)) {
                    continue;
                }
                if (destination.className == null || destination.className.isEmpty()) {
                    results.fail(where, "graph", new IllegalStateException(
                            "a <" + destination.type + "> with no android:name: tapping it crashes"));
                    continue;
                }
                checkDestination(results, where, destination);
            }

            if (graph.startDestination != null && !graph.startDestination.isEmpty()
                    && !localIds.contains(graph.startDestination)) {
                results.fail(file + "#startDestination", "graph", new IllegalStateException(
                        "the start destination '" + graph.startDestination + "' is not in this graph"));
            }

            for (Harness.Action action : graph.actions) {
                String where = file + "#action/" + action.id;
                if (action.destination == null || action.destination.isEmpty()) {
                    results.fail(where, "graph", new IllegalStateException(
                            "an action with no app:destination navigates nowhere"));
                } else if (!localIds.contains(action.destination)
                        && !everyDestinationId.contains(action.destination)) {
                    results.fail(where, "graph", new IllegalStateException(
                            "navigates to '" + action.destination + "', which no graph declares: a dead row"));
                }
            }

            if (results.failures().size() == before) {
                results.pass(file);
            }
        }

        Harness.assertClean(results);
    }

    private void checkDestination(Harness.Results results, String where, Harness.Destination destination) {
        Class<?> loaded;
        try {
            loaded = Class.forName(destination.className, false, getClass().getClassLoader());
        } catch (Throwable t) {
            results.fail(where, "class", t);
            return;
        }

        Class<?> expected;
        if ("activity".equals(destination.type)) {
            expected = Activity.class;
        } else if ("dialog".equals(destination.type)) {
            expected = DialogFragment.class;
        } else {
            expected = Fragment.class;
        }
        if (!expected.isAssignableFrom(loaded)) {
            results.fail(where, "class", new IllegalStateException(
                    destination.className + " is declared as a <" + destination.type + "> but is not a "
                            + expected.getSimpleName()));
            return;
        }
        if (Modifier.isAbstract(loaded.getModifiers())) {
            results.fail(where, "class", new IllegalStateException(
                    destination.className + " is abstract: the navigator cannot build it"));
            return;
        }
        try {
            loaded.getDeclaredConstructor();
        } catch (NoSuchMethodException e) {
            results.fail(where, "class", new IllegalStateException(
                    destination.className + " has no no-arg constructor: the navigator builds destinations "
                            + "by name and throws at the tap"));
            return;
        }
        results.pass(where);
    }
}
