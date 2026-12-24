package com.devicehealth.app.harness;

import org.junit.Test;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The dead-button class, read out of the tree: a row that navigates to something that is not there.
 *
 * The bug this exists for is the one that leaves no trace on the phone. "Disappearing messages" was
 * wired to a hand-made NavDirections with `actionId = 0`; `safeNavigate` looked for an action with id
 * 0, found none, logged a warning, and the row did nothing at all - no crash, no report, nothing to
 * read in logcat. A settings screen full of rows like that is the app looking broken without ever
 * failing.
 *
 * Two of the three shapes below are refused outright, the third is a fact to review: a ported
 * screen whose navigation graph was never ported names action ids that exist only as resources
 * (`ported-res/values/ids.xml`), so its rows do nothing. That is a real dead row, but it is not this
 * branch's bug to fix, so it is recorded in the baseline like any other accepted state and a NEW one
 * fails the build.
 *
 * The `glue/` R bridges are skipped: they are a list of resource ids, not navigation.
 *
 * Three shapes, all of them cheap to see in the source:
 *
 *   1. `R.id.action_x` named anywhere must be an `<action>` some navigation graph declares. An id the
 *      graphs dropped is a navigation that silently does nothing.
 *   2. a NavDirections whose actionId is a number is the stub itself. Action ids are resource ids;
 *      anything small and literal is the "make it compile" version that shipped.
 *   3. `safeNavigate(0)` and friends: the same stub written at the call site.
 *
 * No Android runtime here on purpose: this is a fact about the source, so it runs in milliseconds and
 * cannot be excused by the baseline (see Harness.Results.failHard).
 */
public class DeadRowTargetsTest {

    /** R.id.action_xxx in code. */
    private static final Pattern ACTION_REF = Pattern.compile("R\\.id\\.action_([A-Za-z0-9_]+)");

    /** `actionId = 0`, `actionId: Int = 0`, `override val actionId = 0`. */
    private static final Pattern ACTION_LITERAL =
            Pattern.compile("actionId\\s*(?::\\s*Int\\s*)?=\\s*(0|[1-9][0-9]{0,8})\\b");

    /** `getActionId() { return 0; }` and `override fun getActionId(): Int = 0`. */
    private static final Pattern GETTER_LITERAL =
            Pattern.compile("getActionId\\s*\\(\\s*\\)\\s*(?::\\s*Int\\s*)?\\{?\\s*(?:return\\s+)?(0|[1-9][0-9]{0,8})\\b");

    /** `safeNavigate(0)`, `safeNavigate(0, null)`. */
    private static final Pattern NAVIGATE_LITERAL =
            Pattern.compile("safeNavigate\\s*\\(\\s*(0|[1-9][0-9]{0,6})\\s*[,)]");

    @Test
    public void everyRowHasATarget() {
        Set<String> declared = new HashSet<>();
        for (Harness.Graph graph : Harness.navGraphs()) {
            for (Harness.Action action : graph.actions) {
                declared.add(action.id);
            }
        }
        Set<String> allowed = allowList();

        Harness.Results results = new Harness.Results("row");
        int sources = 0;

        for (File dir : Harness.sourceDirs()) {
            for (File file : sourceFiles(dir)) {
                if ("R.kt".equals(file.getName()) || "R.java".equals(file.getName())) {
                    continue; // the R bridge: resource ids, not navigation
                }
                sources++;
                String name = relative(file);
                List<String> lines = Harness.readLines(file);
                boolean mentionsNavDirections = false;
                for (String candidate : lines) {
                    if (candidate.contains("NavDirections")) {
                        mentionsNavDirections = true;
                        break;
                    }
                }
                for (int i = 0; i < lines.size(); i++) {
                    String line = lines.get(i);
                    int lineNumber = i + 1;

                    Matcher reference = ACTION_REF.matcher(line);
                    while (reference.find()) {
                        String action = "action_" + reference.group(1);
                        if (!declared.contains(action) && !allowed.contains(action)) {
                            results.fail(name + "#" + action, "action",
                                    new IllegalStateException(action + " is used at line " + lineNumber
                                            + " but no navigation graph declares it: the row that calls it "
                                            + "navigates nowhere"));
                        }
                    }

                    if (mentionsNavDirections) {
                        checkLiteral(results, name, lineNumber, line, ACTION_LITERAL,
                                "a NavDirections with a literal actionId is the dead-row stub");
                        checkLiteral(results, name, lineNumber, line, GETTER_LITERAL,
                                "getActionId() returns a literal: action ids are resource ids");
                        checkLiteral(results, name, lineNumber, line, NAVIGATE_LITERAL,
                                "safeNavigate with a literal id looks for an action that cannot exist");
                    }
                }
                results.pass(name);
            }
        }

        if (sources == 0) {
            results.failHard("<sources>", "read", new IllegalStateException(
                    "no source files were found: the harness would have checked nothing"));
        }
        Harness.assertClean(results);
    }

    private static void checkLiteral(Harness.Results results, String file, int lineNumber, String line,
                                     Pattern pattern, String why) {
        Matcher matcher = pattern.matcher(line);
        if (matcher.find()) {
            results.failHard(file + ":" + lineNumber, "action",
                    new IllegalStateException(why + " (found: " + Harness.oneLine(line.trim()) + ")"));
        }
    }

    /** `android/harness/action-allow.txt`: one action id per line, with the reason beside it. */
    private static Set<String> allowList() {
        Set<String> allowed = new HashSet<>();
        File file = Harness.allowFile("action-allow.txt");
        if (!file.isFile()) {
            return allowed;
        }
        for (String line : Harness.readLines(file)) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue;
            }
            allowed.add(trimmed.split("\\s+")[0]);
        }
        return allowed;
    }

    private static List<File> sourceFiles(File dir) {
        List<File> out = new ArrayList<>();
        File[] children = dir.listFiles();
        if (children == null) {
            return out;
        }
        java.util.Arrays.sort(children);
        for (File child : children) {
            if (child.isDirectory()) {
                out.addAll(sourceFiles(child));
            } else if (child.getName().endsWith(".kt") || child.getName().endsWith(".java")) {
                out.add(child);
            }
        }
        return out;
    }

    private static String relative(File file) {
        try {
            return Harness.androidDir().toPath().toAbsolutePath()
                    .relativize(file.toPath().toAbsolutePath()).toString();
        } catch (RuntimeException e) {
            return file.getAbsolutePath();
        }
    }
}
