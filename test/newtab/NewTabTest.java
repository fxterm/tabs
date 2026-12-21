package fxterm.tabs;

import module java.base;
import com.fasterxml.jackson.databind.JsonNode;

/** PRP 0019: the new-tab popup. A temp home holds a workspace (wsinfo.json) with two orgs and three repos, a default folder,
 *  a folder only History knows, and open tabs; an offscreen Tabs on its own state and socket shows the popup through ctl.
 *  Exit 0: all passed, 1: a check failed, 2: Tabs did not start. Usage: NewTabTest <the jar under test> [folder for pictures] */
public class NewTabTest {

    static int failed = 0;
    static Path home, state, ws, dflt, recent, other;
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

    static String q(Object s) { return Control.JSON.valueToTree(s.toString()).toString(); }

    /** The folder that is in `now` once more than in `before`: where the new tab works, wherever its group put it in the list. */
    static String added(List<String> before, List<String> now) {
        var left = new ArrayList<>(now);
        before.forEach(left::remove);
        return left.size() == 1 ? left.getFirst() : "(" + left.size() + " new rows)";
    }

    static List<String> folders() throws IOException {
        var out = new ArrayList<String>();
        for (var t : ctl("{\"cmd\":\"list\"}").path("windows").get(0).path("tabs")) if (!t.path("separator").asBoolean()) out.add(t.path("folder").asText());
        return out;
    }

    /** The popup's rows once its disk work is done. */
    static JsonNode rows() throws Exception {
        JsonNode r = null;
        for (var i = 0; i < 100; i++) {
            r = ctl("{\"cmd\":\"new-tab-popup-rows\"}");
            if (!r.path("loading").asBoolean(true)) break;
            Thread.sleep(100);
        }
        return r;
    }

    static List<String> paths(JsonNode r) {
        var out = new ArrayList<String>();
        for (var x : r.path("rows")) out.add(x.path("path").asText());
        return out;
    }

    static String names(JsonNode r) {
        var out = new ArrayList<String>();
        for (var x : r.path("rows")) out.add(x.path("source").asText() + ":" + Path.of(x.path("path").asText()).getFileName());
        return String.join(" ", out);
    }

    static void popup(String query) throws Exception {
        ctl("{\"cmd\":\"new-tab-popup\"" + (query == null ? "" : ",\"query\":" + q(query)) + "}");
    }

    static void key(String spec) throws IOException { ctl("{\"cmd\":\"new-tab-popup-key\",\"spec\":\"" + spec + "\"}"); }

    static void dirs(Path... p) throws IOException { for (var d : p) Files.createDirectories(d); }

    static void shot(String name) throws Exception {
        if (pictures != null) Thread.sleep(500);
        if (pictures != null) ctl("{\"cmd\":\"new-tab-popup-shot\",\"file\":" + q(pictures.resolve(name)) + "}");
    }

    /** A project folder with prp/proj.json and a plain coloured square as its icon. */
    static void icon(Path repo, int rgb) throws IOException {
        Files.createDirectories(repo.resolve("prp"));
        var img = new java.awt.image.BufferedImage(32, 32, java.awt.image.BufferedImage.TYPE_INT_RGB);
        for (var x = 0; x < 32; x++) for (var y = 0; y < 32; y++) img.setRGB(x, y, rgb);
        javax.imageio.ImageIO.write(img, "png", repo.resolve("icon.png").toFile());
        Files.writeString(repo.resolve("prp", "000100-x.md"), "x");
        Files.writeString(repo.resolve("prp", "proj.json"), "{\"uuid\":\"00000000-0000-0000-0000-" + String.format("%012x", rgb) + "\",\"name\":\"" + repo.getFileName() + "\",\"icon\":\"icon.png\"}");
    }

    static Path pictures;

    public static void main(String[] a) throws Exception {
        jar = Path.of(a[0]).toAbsolutePath().toString();
        if (a.length > 1 && !a[1].isBlank()) pictures = Path.of(a[1]);
        home = System.getenv("NEWTAB_TMP") == null ? Files.createTempDirectory("fxn") : Files.createTempDirectory(Path.of(System.getenv("NEWTAB_TMP")), "fxn");
        state = home.resolve("state.json");
        ws = home.resolve("ws");
        dflt = home.resolve("dflt");
        recent = home.resolve("recent");
        other = home.resolve("other");
        dirs(ws.resolve("orgone", "alpha"), ws.resolve("orgone", "bravo"), ws.resolve("orgone", ".git"), ws.resolve("orgone", "target"), ws.resolve("orgone", "node_modules"),
                ws.resolve("orgtwo", "charlie"), ws.resolve(".hidden"), ws.resolve("build"), dflt, recent, other);
        Files.writeString(ws.resolve("wsinfo.json"), "{\"name\":\"Acme\"}");
        icon(ws.resolve("orgone", "alpha"), 0xC0392B);
        icon(ws.resolve("orgtwo", "charlie"), 0x2E86C1);
        var hist = Path.of(state + ".history");
        dirs(hist);
        Files.writeString(hist.resolve("history.jsonl"),
                "{\"id\":\"1\",\"event\":\"closed\",\"cwd\":" + q(recent) + ",\"at\":2000}\n{\"id\":\"2\",\"event\":\"closed\",\"cwd\":" + q(home.resolve("gone")) + ",\"at\":3000}\n");
        var pb = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-Duser.home=" + home, "-cp", jar, "fxterm.tabs.Main",
                "--offscreen", "true", "--state", state.toString(), "--serve", "true", "--restore", "false", "--cwd", dflt.toString()).directory(home.toFile()).redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD);
        pb.environment().remove("FXTERM_TABS_TAB");
        var app = pb.start();
        try {
            for (var i = 0; i < 300 && !Control.alive(Control.socket(state.toString())); i++) Thread.sleep(200);
            if (!Control.alive(Control.socket(state.toString()))) { System.out.println("HARNESS: Tabs did not start"); System.exit(2); }
            attempt("rows", NewTabTest::rowsAndOrder);
            attempt("filter", NewTabTest::filtering);
            attempt("typed", NewTabTest::typedPath);
            attempt("enter", NewTabTest::opening);
            attempt("setting", NewTabTest::setting);
        } finally {
            app.destroyForcibly();
            app.waitFor(10, TimeUnit.SECONDS);
            try (var s = Files.walk(home)) { s.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete()); } catch (IOException ignored) { }
        }
        System.out.println(failed == 0 ? "ALL PASSED" : failed + " FAILED");
        System.exit(failed == 0 ? 0 : 1);
    }

    interface Scenario { void run() throws Exception; }

    static void attempt(String name, Scenario s) {
        try { s.run(); } catch (Exception e) { check(false, name + " stopped early: " + e); }
    }

    static String tab(Path dir) throws IOException { return ctl("{\"cmd\":\"new\",\"dir\":" + q(dir) + ",\"command\":\"cmd /k rem\"}").path("id").asText(); }

    static void rowsAndOrder() throws Exception {
        var b = ws.resolve("orgone", "bravo");
        tab(b); tab(b); tab(ws.resolve("orgtwo", "charlie"));
        popup(null);
        var r = rows();

        var p = paths(r);
        check(r.path("open").asBoolean(), "the popup is open");
        check(p.size() >= 6 && p.get(0).equals(ws.resolve("orgtwo", "charlie").toString()) && r.path("rows").get(0).path("source").asText().equals("this tab"), "row 1: the shown tab's folder");
        check(r.path("selected").asInt() == 0, "row 1 is chosen: Enter alone opens there");
        check(p.get(1).equals(dflt.toString()) && r.path("rows").get(1).path("default").asBoolean(), "row 2: the default folder");
        check(p.get(2).equals(b.toString()) && r.path("rows").get(2).path("source").asText().equals("open"), "row 3: the folder of the other open tabs, most used first");
        var recentAt = p.indexOf(recent.toString());
        check(recentAt == 3 && r.path("rows").get(3).path("source").asText().equals("recent"), "row 4: a recent folder of History");
        check(!p.contains(home.resolve("gone").toString()), "a recent folder that is gone is not listed");
        var proj = p.stream().skip(4).filter(x -> x.startsWith(ws.toString())).map(x -> Path.of(x).getFileName().toString()).toList();
        check(proj.equals(List.of("orgone", "alpha", "orgtwo")), "then the projects (first two levels of the workspace, bravo and charlie already above): " + proj);
        check(p.stream().filter(x -> x.startsWith(ws.toString())).map(x -> ws.relativize(Path.of(x)).toString()).noneMatch(x -> x.contains(".git") || x.contains("target") || x.contains("node_modules") || x.contains(".hidden") || x.endsWith("build")), "no dot folders, target, node_modules, build");
        check(p.stream().distinct().count() == p.size(), "each folder once");
        check(r.path("workspaces").toString().contains("Acme"), "the workspace is known by its wsinfo name");
        shot("001920-newtab-popup-default.png");
        key("escape");
        check(!rows().path("open").asBoolean(true), "Esc closes the popup");
    }

    static void filtering() throws Exception {
        popup("orgone alpha");
        var r = rows();
        check(paths(r).size() == 1 && paths(r).get(0).endsWith("alpha"), "every word must be in the path: " + names(r) + " query=" + r.path("query").asText());
        key("escape");
        popup("orgone");
        r = rows();
        var p = paths(r);
        check(!p.isEmpty() && Path.of(p.get(0)).getFileName().toString().equals("orgone"), "a folder whose own name starts with the word comes first: " + names(r));
        check(p.stream().allMatch(x -> x.toLowerCase().contains("orgone")), "all rows contain the word");
        shot("001921-newtab-popup-filtered.png");
        key("escape");
        popup("zzzznomatch");
        check(paths(rows()).isEmpty(), "nothing matches: no rows");
        shot("001922-newtab-popup-nothing.png");
        key("escape");
    }

    static void typedPath() throws Exception {
        var one = ws.resolve("orgone");
        popup(one.toString());
        var r = rows();
        check(paths(r).get(0).equals(one.toString()) && r.path("rows").get(0).path("source").asText().equals("typed"), "a typed path that exists is the first row: " + names(r));
        key("escape");
        popup(one + File.separator);
        r = rows();
        var p = paths(r);
        check(p.get(0).equals(one.toString()) && p.get(1).endsWith("alpha") && p.get(2).endsWith("bravo"), "a path ending with a separator lists its sub-folders: " + names(r));
        check(p.stream().noneMatch(x -> x.endsWith(".git") || x.endsWith("target")), "the sub-folders skip .git and target");
        shot("001923-newtab-popup-typed-path.png");
        key("tab");
        Thread.sleep(300);
        check(rows().path("query").asText().equals(one + File.separator), "Tab completes the chosen row into the box: " + rows().path("query").asText());
        key("escape");
        popup(one + File.separator + "br");
        r = rows();
        check(paths(r).get(0).endsWith("bravo"), "a typed beginning is completed from the folder's sub-folders: " + names(r));
        key("escape");
    }

    static void opening() throws Exception {
        var before = folders();
        popup(null);
        rows();
        key("enter");
        Thread.sleep(800);
        var after = folders();
        check(added(before, after).equals(ws.resolve("orgtwo", "charlie").toString()), "Enter alone opens a tab in the shown tab's folder: " + added(before, after));
        check(!rows().path("open").asBoolean(true), "the popup is closed after Enter");

        popup(ws.resolve("orgone", "alpha").toString());
        rows();
        key("enter");
        Thread.sleep(800);
        var now = folders();
        check(added(after, now).equals(ws.resolve("orgone", "alpha").toString()), "a typed path, Enter: a tab opens there: " + added(after, now));

        popup("zzzznomatch");
        rows();
        key("f2");
        Thread.sleep(800);
        var d = folders();
        check(added(now, d).equals(dflt.toString()), "F2 opens the default folder whatever is typed: " + added(now, d));

        popup(null);
        rows();
        key("escape");
        Thread.sleep(500);
        check(folders().size() == d.size(), "Esc opens nothing");
    }

    static void setting() throws Exception {
        var win = "{\"cmd\":\"key\",\"spec\":\"ctrl+shift+t\"}";
        ctl(win);
        Thread.sleep(500);
        check(ctl("{\"cmd\":\"new-tab-popup-rows\"}").path("open").asBoolean(), "Ctrl+Shift+T opens the popup (setting on, the default)");
        key("escape");
        check(ctl("{\"cmd\":\"new-tab-asks\",\"on\":false}").path("on").asBoolean(true) == false, "the setting turns off");
        var n = folders().size();
        ctl(win);
        Thread.sleep(800);
        check(folders().size() == n + 1 && !ctl("{\"cmd\":\"new-tab-popup-rows\"}").path("open").asBoolean(), "setting off: Ctrl+Shift+T opens a tab at once, as before");
        ctl("{\"cmd\":\"new-tab-asks\",\"on\":true}");
    }
}
