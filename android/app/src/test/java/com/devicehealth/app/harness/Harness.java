package com.devicehealth.app.harness;

import android.content.Context;
import android.content.res.Resources;
import android.view.ContextThemeWrapper;

import org.junit.Assert;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import java.io.File;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.io.Writer;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.xml.parsers.DocumentBuilderFactory;

/**
 * The plumbing every harness test shares: where the tree is, what a failure means, and what the
 * baseline is allowed to excuse.
 *
 * WHY THIS EXISTS. Every bug this harness was written for reached the phone first and a compiler
 * never saw it: a layout naming a view class nobody ported (InflateException on the first measure), a
 * screen started by code that AndroidManifest.xml never declared (ActivityNotFoundException on the
 * tap), a settings row wired to a navigation action that does not exist (no crash, no log, a dead
 * button), and a duplicated `onResume` that only a full compile finds. Those four are cheap to catch
 * on the JVM: inflate the layouts, launch the activities, walk the graphs, compile the tree.
 *
 * WHAT IS FATAL AND WHAT IS EXCUSABLE. A failure whose cause chain says a class does not exist
 * (ClassNotFoundException, NoClassDefFoundError, VerifyError, ActivityNotFoundException) is a wiring
 * bug and is NEVER excused by the baseline: that is the exact shape of the crashes above. Everything
 * else - a screen that needs a registered account, a database it cannot open, a network it does not
 * have - is a fact about this app under Robolectric rather than a bug, and the baseline records it
 * once so the build stays green without pretending those screens were exercised.
 *
 * The baseline is `android/harness/baseline.tsv`: kind, name, the exception class that was accepted,
 * and a note for whoever reads it. It is a ratchet. A case that starts failing in a new way fails the
 * build; a case that starts passing leaves a stale line that is reported, never silently kept.
 */
public final class Harness {

    private Harness() {
    }

    // ---------------------------------------------------------------------------------------------
    // where the tree is
    // ---------------------------------------------------------------------------------------------

    /** The app module (android/app). Gradle runs a unit test with this as the working directory. */
    public static File moduleDir() {
        File dir = new File(System.getProperty("user.dir", ".")).getAbsoluteFile();
        File probe = dir;
        while (probe != null) {
            File parent = probe.getParentFile();
            boolean isModule = new File(probe, "build.gradle").isFile()
                    && parent != null
                    && new File(parent, "AndroidManifest.xml").isFile();
            if (isModule) {
                return probe;
            }
            probe = parent;
        }
        throw new IllegalStateException(
                "the harness cannot find the app module (android/app) from " + System.getProperty("user.dir"));
    }

    /** android/, the directory the manifest and the harness's own files live in. */
    public static File androidDir() {
        return moduleDir().getParentFile();
    }

    public static File baselineFile() {
        return new File(new File(androidDir(), "harness"), "baseline.tsv");
    }

    public static File allowFile(String name) {
        return new File(new File(androidDir(), "harness"), name);
    }

    /** Where the run writes what it found. Not committed: app/build/ is ignored. */
    public static File reportDir() {
        return new File(moduleDir(), "build/harness");
    }

    /**
     * The resource directories the build actually merges, read from app/build.gradle.
     *
     * Read rather than listed: a hardcoded copy drifts the moment a layer is wired, and then the
     * harness quietly stops looking at the layouts the app ships.
     */
    public static List<File> resDirs() {
        return dirsFromGradle("res\\.srcDirs\\s*=\\s*\\[([^\\]]*)\\]", new String[] {"res"});
    }

    /** The source directories the build actually compiles, read from app/build.gradle. */
    public static List<File> sourceDirs() {
        return dirsFromGradle("java\\.srcDirs\\s*=\\s*\\[([^\\]]*)\\]", new String[] {"java"});
    }

    private static List<File> dirsFromGradle(String regex, String[] fallback) {
        List<File> out = new ArrayList<>();
        File gradle = new File(moduleDir(), "build.gradle");
        String text = "";
        try {
            text = new String(Files.readAllBytes(gradle.toPath()), StandardCharsets.UTF_8);
        } catch (IOException ignored) {
            // a checkout without the module file falls through to the defaults below
        }
        Matcher m = Pattern.compile(regex).matcher(text);
        if (m.find()) {
            for (String raw : m.group(1).split(",")) {
                String path = raw.trim().replace("'", "").replace("\"", "");
                if (path.isEmpty()) {
                    continue;
                }
                File dir = new File(moduleDir(), path);
                if (dir.isDirectory()) {
                    out.add(dir.getAbsoluteFile());
                }
            }
        }
        if (out.isEmpty()) {
            for (String path : fallback) {
                File dir = new File(moduleDir(), path);
                if (dir.isDirectory()) {
                    out.add(dir.getAbsoluteFile());
                }
            }
        }
        return out;
    }

    /**
     * The themes a layout is inflated under, most likely first.
     *
     * Their ported screens are drawn in Theme.PhoneHealth.TheirViews; ours are drawn in AppTheme. A
     * layout that needs an attribute neither carries is a theme mismatch, not a bug, and the harness
     * tries both before it reports anything - so an InflateException that survives this list is about
     * the layout itself.
     */
    public static List<Integer> inflateThemes(Resources res, String pkg) {
        String[] names = {
                "Theme.PhoneHealth.TheirViews",
                "AppTheme",
                "Theme.Material3.DayNight.NoActionBar",
        };
        List<Integer> ids = new ArrayList<>();
        for (String name : names) {
            int id = res.getIdentifier(name, "style", pkg);
            if (id != 0 && !ids.contains(id)) {
                ids.add(id);
            }
        }
        ids.add(android.R.style.Theme_Material_Light_NoActionBar);
        return ids;
    }

    /** "com.devicehealth.app:style/AppTheme" -> "AppTheme", for the per-attempt lines. */
    public static String themeName(Resources res, int themeId) {
        String name = res.getResourceName(themeId);
        int slash = name.indexOf('/');
        return slash >= 0 ? name.substring(slash + 1) : name;
    }

    public static Context themed(Context base, int themeId) {
        return new ContextThemeWrapper(base, themeId);
    }

    // ---------------------------------------------------------------------------------------------
    // what a failure means
    // ---------------------------------------------------------------------------------------------

    /** A cause chain saying a class does not exist: the crash class this harness exists for. */
    private static final String[] MISSING = {
            "java.lang.ClassNotFoundException",
            "java.lang.NoClassDefFoundError",
            "java.lang.VerifyError",
            "android.content.ActivityNotFoundException",
    };

    public static boolean isWiring(Throwable t) {
        return chainHas(t, MISSING);
    }

    public static boolean chainHas(Throwable t, String... classNames) {
        Throwable probe = t;
        int guard = 0;
        while (probe != null && guard++ < 32) {
            String name = probe.getClass().getName();
            for (String wanted : classNames) {
                if (wanted.equals(name)) {
                    return true;
                }
            }
            if (probe.getCause() == probe) {
                break;
            }
            probe = probe.getCause();
        }
        return false;
    }

    public static Throwable rootCause(Throwable t) {
        Throwable probe = t;
        int guard = 0;
        while (probe.getCause() != null && probe.getCause() != probe && guard++ < 32) {
            probe = probe.getCause();
        }
        return probe;
    }

    /** Rethrows without wrapping: the exception class is what the baseline keys on. */
    @SuppressWarnings("unchecked")
    public static <T extends Throwable> void rethrow(Throwable t) throws T {
        throw (T) t;
    }

    // ---------------------------------------------------------------------------------------------
    // results
    // ---------------------------------------------------------------------------------------------

    /** One case: a layout, an activity, a navigation destination, a graph. */
    public static final class Result {
        public final String kind;
        public final String name;
        /** create / start / resume / visible / inflate, or "" when the case has no phases. */
        public final String phase;
        public final Throwable failure;
        /** a failure no baseline entry can excuse: the bug class itself, found by reading the tree. */
        public final boolean hard;
        /** what each theme/host attempt said, in the order they were tried; empty when not a layout. */
        public List<String> attempts = Collections.emptyList();

        Result(String kind, String name, String phase, Throwable failure, boolean hard) {
            this.kind = kind;
            this.name = name;
            this.phase = phase == null ? "" : phase;
            this.failure = failure;
            this.hard = hard;
        }

        public boolean passed() {
            return failure == null;
        }

        public String key() {
            return kind + "\u0000" + name;
        }
    }

    /** What one test walked, and what came back. */
    public static final class Results {
        public final String kind;
        private final List<Result> results = new ArrayList<>();
        private final List<String> skipped = new ArrayList<>();

        public Results(String kind) {
            this.kind = kind;
        }

        public void pass(String name) {
            results.add(new Result(kind, name, "", null, false));
        }

        public void fail(String name, String phase, Throwable t) {
            results.add(new Result(kind, name, phase, t, false));
        }

        /**
         * The same, plus every attempt's own exception.
         *
         * The failure carried here is the FIRST attempt's - the app theme - so the exception class a
         * baseline line has to match is the one this app's own theme produced, not the framework
         * fallback's complaint about a theme this app never uses.
         */
        public void fail(String name, String phase, Throwable t, List<String> attempts) {
            Result result = new Result(kind, name, phase, t, false);
            result.attempts = attempts;
            results.add(result);
        }

        /** A failure the baseline may not excuse, whatever the exception class is. */
        public void failHard(String name, String phase, Throwable t) {
            results.add(new Result(kind, name, phase, t, true));
        }

        public void skip(String name, String why) {
            skipped.add(name + " (" + why + ")");
        }

        public int total() {
            return results.size();
        }

        public List<Result> failures() {
            List<Result> out = new ArrayList<>();
            for (Result r : results) {
                if (!r.passed()) {
                    out.add(r);
                }
            }
            return out;
        }

        public List<String> skipped() {
            return skipped;
        }
    }

    // ---------------------------------------------------------------------------------------------
    // the baseline, the report, the assertion
    // ---------------------------------------------------------------------------------------------

    /**
     * The accepted failures: kind TAB name TAB exception-class TAB note.
     *
     * A tab is the separator because every name here is a class or a resource name and none of them
     * contain one, and the note is free text for the person reading the file.
     */
    public static Map<String, String> readBaseline() {
        Map<String, String> map = new TreeMap<>();
        File file = baselineFile();
        if (!file.isFile()) {
            return map;
        }
        for (String line : readLines(file)) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue;
            }
            String[] parts = line.split("\t");
            if (parts.length < 3) {
                continue;
            }
            map.put(parts[0].trim() + "\u0000" + parts[1].trim(), parts[2].trim());
        }
        return map;
    }

    /** The "why" column of the same file, keyed the same way, so an excused case can name its reason. */
    public static Map<String, String> readBaselineNotes() {
        Map<String, String> map = new TreeMap<>();
        File file = baselineFile();
        if (!file.isFile()) {
            return map;
        }
        for (String line : readLines(file)) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue;
            }
            String[] parts = line.split("\t");
            if (parts.length < 4) {
                continue;
            }
            map.put(parts[0].trim() + "\u0000" + parts[1].trim(), parts[3].trim());
        }
        return map;
    }

    public static void assertClean(Results results) {
        Map<String, String> baseline = readBaseline();
        Map<String, String> notes = readBaselineNotes();
        List<String> wiring = new ArrayList<>();
        List<String> fresh = new ArrayList<>();
        List<String> changed = new ArrayList<>();
        List<String> known = new ArrayList<>();
        Map<String, Integer> excused = new LinkedHashMap<>();
        Map<String, String> suggest = new LinkedHashMap<>();
        Set<String> seen = new LinkedHashSet<>();

        for (Result r : results.failures()) {
            String cls = rootCause(r.failure).getClass().getName();
            String key = r.key();
            seen.add(key);
            if (r.hard || isWiring(r.failure)) {
                wiring.add(describe(r, cls));
                continue;
            }
            String accepted = baseline.get(key);
            if (accepted == null) {
                fresh.add(describe(r, cls));
                suggest.put(key, cls);
            } else if (!accepted.equals(cls)) {
                changed.add(describe(r, cls) + "   (the baseline accepted " + accepted + ")");
                suggest.put(key, cls);
            } else {
                known.add(describe(r, cls));
                suggest.put(key, cls);
                String why = notes.get(key);
                excused.merge(why == null || why.isEmpty() ? "no reason recorded on the line" : why,
                        1, Integer::sum);
            }
        }

        List<String> stale = new ArrayList<>();
        for (String key : baseline.keySet()) {
            if (key.startsWith(results.kind + "\u0000") && !seen.contains(key)) {
                stale.add(key.replace('\u0000', '/'));
            }
        }

        writeReport(results, wiring, fresh, changed, known, stale, suggest, excused);

        boolean red = !wiring.isEmpty() || !fresh.isEmpty() || !changed.isEmpty();
        if (!red) {
            return;
        }

        StringBuilder message = new StringBuilder();
        message.append("the JVM harness failed for ").append(results.kind).append(":\n");
        message.append("  ").append(results.total()).append(" checked, ")
                .append(results.failures().size()).append(" failed (")
                .append(wiring.size()).append(" wiring, ")
                .append(fresh.size()).append(" new, ")
                .append(changed.size()).append(" changed, ")
                .append(known.size()).append(" known)\n");
        if (!wiring.isEmpty()) {
            message.append("\n  WIRING: something this tree names does not exist. This is never excused.\n");
            for (String line : wiring) {
                message.append("    - ").append(line).append('\n');
            }
        }
        if (!fresh.isEmpty()) {
            message.append("\n  NEW: not in android/harness/baseline.tsv. If it is the screen needing an\n")
                    .append("  account or a database rather than a bug, add exactly these lines and commit them:\n");
            for (String line : fresh) {
                message.append("    - ").append(line).append('\n');
            }
            message.append("\n");
            for (Map.Entry<String, String> entry : suggest.entrySet()) {
                if (!baseline.containsKey(entry.getKey())) {
                    message.append("    ").append(entry.getKey().replace('\u0000', '\t')).append('\t')
                            .append(entry.getValue()).append('\n');
                }
            }
        }
        if (!changed.isEmpty()) {
            message.append("\n  CHANGED: these failed differently than the baseline accepted.\n");
            for (String line : changed) {
                message.append("    - ").append(line).append('\n');
            }
        }
        if (!stale.isEmpty()) {
            message.append("\n  STALE: accepted once, passing now. Delete these lines from the baseline:\n");
            for (String line : stale) {
                message.append("    ").append(line).append('\n');
            }
        }
        message.append(excusedSummary(excused));
        message.append("\n  full report: ").append(new File(reportDir(), "report.txt")).append('\n');
        Assert.fail(message.toString());
    }

    private static String describe(Result r, String cls) {
        String where = r.phase.isEmpty() ? "" : " [" + r.phase + "]";
        Throwable root = rootCause(r.failure);
        String detail = root.getMessage() == null ? "" : ": " + oneLine(root.getMessage());
        StringBuilder line = new StringBuilder();
        line.append(r.name).append(where).append(" -> ").append(cls).append(detail)
                .append("  ||  ").append(causeChain(r.failure));
        if (!r.attempts.isEmpty()) {
            line.append("\n      every attempt:");
            for (String attempt : r.attempts) {
                line.append("\n        ").append(attempt);
            }
        }
        return line.toString();
    }

    /* TEMPORARY DIAGNOSTIC: the innermost frame of the whole cause chain, so a shared static
       initializer is named in the failure line instead of guessed at. */
    private static String causeChain(Throwable t) {
        StringBuilder out = new StringBuilder();
        Throwable c = t;
        int depth = 0;
        while (c != null && depth < 6) {
            if (depth > 0) {
                out.append(" <- ");
            }
            out.append(c.getClass().getSimpleName());
            StackTraceElement[] st = c.getStackTrace();
            if (st.length > 0) {
                out.append(" at ").append(st[0]);
            }
            c = c.getCause();
            depth++;
        }
        return out.toString();
    }

    private static void writeReport(Results results,
                                    List<String> wiring,
                                    List<String> fresh,
                                    List<String> changed,
                                    List<String> known,
                                    List<String> stale,
                                    Map<String, String> suggest,
                                    Map<String, Integer> excused) {
        File dir = reportDir();
        if (!dir.isDirectory() && !dir.mkdirs()) {
            return;
        }
        StringBuilder out = new StringBuilder();
        out.append("harness ").append(results.kind).append('\n');
        out.append(results.total()).append(" checked, ")
                .append(results.failures().size()).append(" failed (")
                .append(wiring.size()).append(" wiring, ")
                .append(fresh.size()).append(" new, ")
                .append(changed.size()).append(" changed, ")
                .append(known.size()).append(" known)\n");
        section(out, "WIRING", wiring);
        section(out, "NEW", fresh);
        section(out, "CHANGED", changed);
        section(out, "KNOWN (accepted in the baseline)", known);
        out.append(excusedSummary(excused));
        if (!stale.isEmpty()) {
            out.append("\nSTALE (accepted once, passing now - delete from the baseline)\n");
            for (String line : stale) {
                out.append("  ").append(line).append('\n');
            }
        }
        if (!results.skipped().isEmpty()) {
            out.append("\nSKIPPED\n");
            for (String line : results.skipped()) {
                out.append("  ").append(line).append('\n');
            }
        }
        if (!results.failures().isEmpty()) {
            out.append("\nSTACKS\n");
            for (Result r : results.failures()) {
                out.append("\n--- ").append(r.name).append(" [").append(r.phase).append("]\n");
                StringWriter stack = new StringWriter();
                r.failure.printStackTrace(new PrintWriter(stack));
                out.append(stack).append('\n');
            }
        }
        append(new File(dir, "report.txt"), out.toString());
        System.out.println(out);

        StringBuilder suggestFile = new StringBuilder();
        suggestFile.append("# the failures this app has under the harness, one per line:\n");
        suggestFile.append("# kind\tname\texception\tnote\n");
        for (Map.Entry<String, String> entry : suggest.entrySet()) {
            suggestFile.append(entry.getKey().replace('\u0000', '\t')).append('\t')
                    .append(entry.getValue()).append('\t').append('\n');
        }
        append(new File(dir, "suggest-" + results.kind + ".tsv"), suggestFile.toString());
    }

    /**
     * What the baseline excused, grouped by the reason on the line.
     *
     * Printed on every run, green or red, and not only inside the report: an excused case is a screen
     * this build does not exercise, so it has to be visible in the summary a person actually reads.
     */
    private static String excusedSummary(Map<String, Integer> excused) {
        StringBuilder out = new StringBuilder();
        if (excused.isEmpty()) {
            return out.toString();
        }
        int total = 0;
        for (int n : excused.values()) {
            total += n;
        }
        out.append("\nEXCUSED BY THE BASELINE: ").append(total)
                .append(" cases this run did not exercise (not bugs, not silently dropped)\n");
        for (Map.Entry<String, Integer> entry : excused.entrySet()) {
            out.append("  ").append(entry.getValue()).append("  ").append(entry.getKey()).append('\n');
        }
        return out.toString();
    }

    private static void section(StringBuilder out, String title, List<String> lines) {
        if (lines.isEmpty()) {
            return;
        }
        out.append('\n').append(title).append('\n');
        for (String line : lines) {
            out.append("  ").append(line).append('\n');
        }
    }

    private static void append(File file, String text) {
        try (Writer writer = new OutputStreamWriter(new FileOutputStream(file, true), StandardCharsets.UTF_8)) {
            writer.write(text);
        } catch (IOException ignored) {
            // a report that cannot be written must not hide the failure it describes
        }
    }

    public static List<String> readLines(File file) {
        try {
            return Files.readAllLines(file.toPath(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return Collections.emptyList();
        }
    }

    public static String read(File file) {
        try {
            return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return "";
        }
    }

    public static String oneLine(String text) {
        String flat = text.replace('\n', ' ').replace('\r', ' ').trim();
        return flat.length() > 400 ? flat.substring(0, 400) + "..." : flat;
    }

    // ---------------------------------------------------------------------------------------------
    // the navigation graphs, read once here because three tests walk them
    // ---------------------------------------------------------------------------------------------

    public static final class Destination {
        public final String id;
        public final String className;
        /** fragment, activity, dialog or navigation (a nested graph). */
        public final String type;
        public final File file;

        Destination(String id, String className, String type, File file) {
            this.id = id;
            this.className = className;
            this.type = type;
            this.file = file;
        }
    }

    public static final class Action {
        public final String id;
        public final String destination;
        public final File file;

        Action(String id, String destination, File file) {
            this.id = id;
            this.destination = destination;
            this.file = file;
        }
    }

    public static final class Graph {
        public final File file;
        public final String startDestination;
        public final List<Destination> destinations = new ArrayList<>();
        public final List<Action> actions = new ArrayList<>();

        Graph(File file, String startDestination) {
            this.file = file;
            this.startDestination = startDestination;
        }
    }

    /** Every navigation graph the build merges, parsed. */
    public static List<Graph> navGraphs() {
        List<Graph> graphs = new ArrayList<>();
        for (File res : resDirs()) {
            File nav = new File(res, "navigation");
            File[] files = nav.listFiles();
            if (files == null) {
                continue;
            }
            List<File> sorted = new ArrayList<>();
            Collections.addAll(sorted, files);
            Collections.sort(sorted);
            for (File file : sorted) {
                if (!file.getName().endsWith(".xml")) {
                    continue;
                }
                Document document = parseXml(file);
                if (document == null || document.getDocumentElement() == null) {
                    continue;
                }
                Element root = document.getDocumentElement();
                Graph graph = new Graph(file, stripId(attr(root, "startDestination")));
                collect(root, graph, file);
                graphs.add(graph);
            }
        }
        return graphs;
    }

    private static void collect(Element element, Graph graph, File file) {
        NodeList children = element.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node node = children.item(i);
            if (node.getNodeType() != Node.ELEMENT_NODE) {
                continue;
            }
            Element child = (Element) node;
            String tag = child.getTagName();
            if ("fragment".equals(tag) || "activity".equals(tag) || "dialog".equals(tag)
                    || "navigation".equals(tag)) {
                String id = stripId(attr(child, "id"));
                String name = attr(child, "name");
                if (id != null && !id.isEmpty()) {
                    graph.destinations.add(new Destination(id, name, tag, file));
                }
                collect(child, graph, file);
            } else if ("action".equals(tag)) {
                String id = stripId(attr(child, "id"));
                String destination = stripId(attr(child, "destination"));
                if (id != null && !id.isEmpty()) {
                    graph.actions.add(new Action(id, destination, file));
                }
            } else if ("include".equals(tag)) {
                /* <include app:graph="@navigation/x"/> pulls another graph in as a destination of this
                   one, so an action may point at it by the included graph's own id. */
                String included = stripId(attr(child, "graph"));
                if (!included.isEmpty()) {
                    graph.destinations.add(new Destination(included, null, "navigation", file));
                }
            } else if ("argument".equals(tag) || "deepLink".equals(tag)) {
                // nothing to walk
            } else {
                collect(child, graph, file);
            }
        }
    }

    public static Document parseXml(File file) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(false);
            factory.setExpandEntityReferences(false);
            try {
                factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
            } catch (Exception ignored) {
                // the parser in this JDK may not know the feature; parsing still works
            }
            return factory.newDocumentBuilder().parse(file);
        } catch (Exception e) {
            throw new IllegalStateException("cannot read " + file + ": " + e, e);
        }
    }

    /** An attribute by its local name, whatever prefix the file gave it. */
    public static String attr(Element element, String localName) {
        org.w3c.dom.NamedNodeMap attributes = element.getAttributes();
        for (int i = 0; i < attributes.getLength(); i++) {
            Node attribute = attributes.item(i);
            String name = attribute.getNodeName();
            int colon = name.indexOf(':');
            String local = colon >= 0 ? name.substring(colon + 1) : name;
            if (localName.equals(local)) {
                return attribute.getNodeValue();
            }
        }
        return null;
    }

    /** "@+id/name" and "@id/name" both become "name". */
    public static String stripId(String value) {
        if (value == null) {
            return "";
        }
        String out = value.trim();
        if (out.startsWith("@+id/")) {
            return out.substring("@+id/".length());
        }
        if (out.startsWith("@id/")) {
            return out.substring("@id/".length());
        }
        if (out.startsWith("@navigation/")) {
            return out.substring("@navigation/".length());
        }
        return out;
    }

    /** Every element of a given tag inside a document, root included. */
    public static List<Element> elements(Document document, String tag) {
        List<Element> out = new ArrayList<>();
        NodeList nodes = document.getElementsByTagName(tag);
        for (int i = 0; i < nodes.getLength(); i++) {
            out.add((Element) nodes.item(i));
        }
        return out;
    }
}
