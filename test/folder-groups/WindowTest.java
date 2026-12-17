package fxterm.tabs;

import module java.base;
import com.fasterxml.jackson.databind.JsonNode;

/** Group by folder and Undo grouping in a real (offscreen) window, through `ctl group-by-folder` and `ctl undo-grouping`.
 *  Own state file and control socket, own user.home: a running Tabs is never touched. Exit 0 passed, 1 a check failed, 2 Tabs did not start.
 *  Usage: WindowTest <the jar under test> */
public class WindowTest {

    static int failed = 0;
    static Path home, state;
    static String jar;

    static void check(boolean ok, String what) {
        System.out.println((ok ? "PASS " : "FAIL ") + what);
        if (!ok) failed++;
    }

    static JsonNode ctl(String json) throws IOException {
        try (var ch = SocketChannel.open(UnixDomainSocketAddress.of(Control.socket(state.toString())))) {
            ch.write(ByteBuffer.wrap((json + "\n").getBytes(StandardCharsets.UTF_8)));
            return Control.JSON.readTree(new BufferedReader(new InputStreamReader(Channels.newInputStream(ch), StandardCharsets.UTF_8)).readLine());
        }
    }

    static JsonNode tabs() throws IOException { return ctl("{\"cmd\":\"list\"}").path("windows").get(0).path("tabs"); }

    /** The rows in order, a label as "[title]", a tab as its title. */
    static List<String> rows() throws IOException {
        var out = new ArrayList<String>();
        for (var t : tabs()) out.add(t.path("separator").asBoolean() ? "[" + t.path("title").asText() + "]" : t.path("title").asText());
        return out;
    }

    static String id(String title) throws IOException {
        for (var t : tabs()) if (t.path("title").asText().equals(title)) return t.path("id").asText();
        throw new IllegalStateException("no row titled " + title);
    }

    static String selected() throws IOException {
        for (var t : tabs()) if (t.path("selected").asBoolean()) return t.path("title").asText();
        return "(none)";
    }

    /** A live tab (cmd) that starts in home/<rel>. */
    static void tab(String title, String rel) throws IOException {
        var dir = Files.createDirectories(home.resolve(rel));
        ctl("{\"cmd\":\"new\",\"title\":\"" + title.replace("\\", "\\\\") + "\",\"dir\":\"" + dir.toString().replace("\\", "\\\\") + "\",\"command\":\"cmd /k rem\"}");
    }

    /** Closes every label (the tabs under them stay). */
    static void closeLabels() throws IOException {
        for (var t : tabs()) if (t.path("separator").asBoolean()) ctl("{\"cmd\":\"close\",\"id\":\"" + t.path("id").asText() + "\"}");
    }

    static void sep(String label) throws IOException { ctl("{\"cmd\":\"separator\",\"title\":\"" + label + "\"}"); }

    static boolean ok(String json) throws IOException { return ctl(json).path("ok").asBoolean(); }

    public static void main(String[] a) throws Exception {
        jar = Path.of(a[0]).toAbsolutePath().toString();
        home = Files.createTempDirectory("fxf");
        state = home.resolve("state.json");
        var cmd = List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-Duser.home=" + home, "-cp", jar, "fxterm.tabs.Main",
                "--offscreen", "true", "--state", state.toString(), "--serve", "true", "--restore", "false");
        var app = new ProcessBuilder(cmd).directory(home.toFile()).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        try {
            for (var i = 0; i < 300 && !Control.alive(Control.socket(state.toString())); i++) Thread.sleep(200);
            if (!Control.alive(Control.socket(state.toString()))) { System.out.println("HARNESS: Tabs did not start"); System.exit(2); }
            try { scenario(); } catch (Exception e) { check(false, "stopped early: " + e); e.printStackTrace(System.out); }
        } finally {
            app.destroyForcibly();
            try (var s = Files.walk(home)) { s.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete()); } catch (IOException ignored) { }
        }
        System.out.println(failed == 0 ? "ALL PASSED" : failed + " FAILED");
        System.exit(failed == 0 ? 0 : 1);
    }

    static void scenario() throws Exception {
        // the window starts with one tab of its own (it keeps its title); the others start in folders under home
        var own = rows().getFirst();
        tab("a1", "org1/alpha");
        tab("a2", "org1/beta");
        tab("b1", "org2/gamma");
        tab("a3", "org1/alpha");
        var plain = rows();
        check(plain.equals(List.of(own, "a1", "a2", "b1", "a3")), "five tabs, no labels: " + plain);
        ctl("{\"cmd\":\"select\",\"id\":\"" + id("b1") + "\"}");

        // by parent folder: the window's own tab first (its parent is the temp folder), then org1, then org2; the shown tab stays shown
        check(ok("{\"cmd\":\"group-by-folder\",\"parent\":true}"), "group-by-folder parent=true answers ok");
        var g = rows();
        var ownLabel = g.getFirst();
        check(g.equals(List.of(ownLabel, own, "[org1]", "a1", "a2", "a3", "[org2]", "b1")), "by parent folder: one label per folder, tabs in their old order: " + g);
        check(selected().equals("b1"), "the shown tab is still shown: " + selected());

        // undo of a first grouping: the plain rows again, and the shown tab still shown
        check(ok("{\"cmd\":\"undo-grouping\"}"), "undo-grouping answers ok");
        check(rows().equals(plain), "undo of the first grouping gives the plain rows back: " + rows());
        check(selected().equals("b1"), "after undo the shown tab is still shown: " + selected());
        check(!ok("{\"cmd\":\"undo-grouping\"}"), "a second undo has nothing to undo: ok false");

        // by the tab's own folder, then undo to the one before it
        ctl("{\"cmd\":\"group-by-folder\",\"parent\":true}");
        check(ok("{\"cmd\":\"group-by-folder\",\"parent\":false}"), "group-by-folder parent=false answers ok");
        g = rows();
        check(g.stream().filter(x -> x.startsWith("[")).toList().equals(List.of(g.getFirst(), "[alpha]", "[beta]", "[gamma]")) && !g.contains("[org1]"), "by own folder: the labels are the tabs' own folders: " + g);
        check(g.subList(g.indexOf("[alpha]") + 1, g.indexOf("[alpha]") + 3).equals(List.of("a1", "a3")), "alpha holds a1 and a3 in their old order: " + g);
        ctl("{\"cmd\":\"undo-grouping\"}");
        check(rows().equals(plain), "grouped twice, one undo goes back to before the first grouping (no labels): " + rows());
        check(!ok("{\"cmd\":\"undo-grouping\"}"), "and nothing more is left to undo");

        // a hand-made label is replaced, and an undo brings it back with its fold
        sep("work");
        ctl("{\"cmd\":\"collapse\",\"id\":\"" + id("work") + "\",\"on\":true}");
        var withWork = rows();
        check(ok("{\"cmd\":\"group-by-folder\",\"parent\":true}"), "grouping again with a hand-made label ok");
        check(!rows().contains("[work]"), "the hand-made label 'work' was replaced: " + rows());
        ctl("{\"cmd\":\"undo-grouping\"}");
        var back = rows();
        check(back.equals(withWork), "undo brings 'work' back where it was: " + back);
        var work = Stream.of(tabs()).flatMap(n -> StreamSupport.stream(n.spliterator(), false)).filter(n -> n.path("title").asText().equals("work")).findFirst().orElseThrow();
        check(work.path("collapsed").asBoolean(), "'work' is folded again, as it was before: " + work);

        // a hand-made label survives two groupings and one undo
        sep("work");
        ctl("{\"cmd\":\"collapse\",\"id\":\"" + id("work") + "\",\"on\":true}");
        var twice = rows();
        ctl("{\"cmd\":\"group-by-folder\",\"parent\":true}");
        ctl("{\"cmd\":\"group-by-folder\",\"parent\":false}");
        ctl("{\"cmd\":\"undo-grouping\"}");
        check(rows().equals(twice), "'work' then two groupings then one undo: the rows are as before, 'work' included: " + rows());
        closeLabels();

        // a label with the same name as a folder is reused (once); closed afterwards, undo does not bring it back
        closeLabels();
        var plain2 = rows();
        sep("org1");
        ctl("{\"cmd\":\"group-by-folder\",\"parent\":true}");
        check(rows().stream().filter("[org1]"::equals).count() == 1, "the hand-made org1 is reused, so there is one org1 label: " + rows());
        ctl("{\"cmd\":\"close\",\"id\":\"" + id("org1") + "\"}");
        ctl("{\"cmd\":\"undo-grouping\"}");
        check(rows().equals(plain2), "the reused label was closed since: undo does not bring it back, the plain rows return: " + rows());

        // a tab closed since the grouping stays gone after undo
        ctl("{\"cmd\":\"group-by-folder\",\"parent\":true}");
        ctl("{\"cmd\":\"close\",\"id\":\"" + id("a2") + "\"}");
        ctl("{\"cmd\":\"undo-grouping\"}");
        check(!rows().contains("a2") && rows().containsAll(List.of("a1", "a3", "b1")), "a tab closed since stays gone, the others are back: " + rows());

        // a tab opened since goes at the end
        ctl("{\"cmd\":\"group-by-folder\",\"parent\":true}");
        tab("late", "org3/delta");
        ctl("{\"cmd\":\"undo-grouping\"}");
        check(rows().getLast().equals("late"), "a tab opened since goes at the end: " + rows());
    }
}
