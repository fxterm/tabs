package fxterm.tabs;

import module java.base;
import com.fasterxml.jackson.databind.JsonNode;

/** Two levels of groups in a real (offscreen) window through ctl: grouping, folding, hand-made sub-groups, dragging,
 *  undo, and the levels surviving a restart. Own state file, socket and user.home: a running Tabs is never touched.
 *  Exit 0 passed, 1 a check failed, 2 Tabs did not start. Usage: TwoLevelWindowTest <the jar under test> */
public class TwoLevelWindowTest {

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

    static JsonNode tabs(int window) throws IOException { return ctl("{\"cmd\":\"list\"}").path("windows").get(window).path("tabs"); }

    /** The rows in order: a group as "[title]", a sub-group as "<title>", a tab as its title; a folded row ends in "-". */
    static String rows(int window) throws IOException {
        var out = new ArrayList<String>();
        for (var t : tabs(window)) {
            var title = t.path("title").asText();
            var row = !t.path("separator").asBoolean() ? title : t.path("sub").asBoolean() ? "<" + title + ">" : "[" + title + "]";
            out.add(t.path("folded").asBoolean() ? row + "-" : row);
        }
        return String.join(" ", out);
    }

    static String rows() throws IOException { return rows(0); }

    /** The list position of the row with this title (titles may hold spaces: the window's own tab has some). */
    static int row(String title) throws IOException {
        var i = 0;
        for (var t : tabs(0)) { if (t.path("title").asText().equals(title)) return i; i++; }
        throw new IllegalStateException("no row titled " + title);
    }

    static void is(String expected, String got, String what) { check(got.equals(expected), what + (got.equals(expected) ? "" : "   expected [" + expected + "] got [" + got + "]")); }

    static String id(String title) throws IOException {
        for (var w = 0; w < ctl("{\"cmd\":\"list\"}").path("windows").size(); w++)
            for (var t : tabs(w)) if (t.path("title").asText().equals(title)) return t.path("id").asText();
        throw new IllegalStateException("no row titled " + title);
    }

    static JsonNode on(String cmd, String title, String more) throws IOException { return ctl("{\"cmd\":\"" + cmd + "\",\"id\":\"" + id(title) + "\"" + more + "}"); }

    static void tab(String title, String rel) throws IOException {
        var dir = Files.createDirectories(home.resolve(rel));
        ctl("{\"cmd\":\"new\",\"title\":\"" + title + "\",\"dir\":\"" + dir.toString().replace("\\", "\\\\") + "\",\"command\":\"cmd /k rem\"}");
    }

    static void file(String rel, String text) throws IOException {
        var f = home.resolve(rel);
        Files.createDirectories(f.getParent());
        Files.writeString(f, text);
    }

    /** More options for the Java of the Tabs under test. */
    static List<String> jvm = List.of();

    static Process start(boolean restore, String... more) throws Exception {
        var cmd = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-Duser.home=" + home));
        cmd.addAll(jvm);
        cmd.addAll(List.of("-cp", jar, "fxterm.tabs.Main", "--offscreen", "true", "--state", state.toString(), "--serve", "true", "--restore", "" + restore));
        cmd.addAll(List.of(more));
        var app = new ProcessBuilder(cmd).directory(home.toFile()).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        for (var i = 0; i < 300 && !Control.alive(Control.socket(state.toString())); i++) Thread.sleep(200);
        if (!Control.alive(Control.socket(state.toString()))) { System.out.println("HARNESS: Tabs did not start"); app.destroyForcibly(); System.exit(2); }
        return app;
    }

    public static void main(String[] a) throws Exception {
        jar = Path.of(a[0]).toAbsolutePath().toString();
        home = Files.createTempDirectory("fx2").toRealPath();
        state = home.resolve("state.json");
        file("code/wsinfo.json", "{\"name\":\"code\",\"shortName\":\"code\",\"kind\":\"coding\"}");
        file("code/org1/prp/proj.json", "{\"name\":\"x\",\"longName\":\"first\"}");
        var app = start(false, "--quit-after", "100000");
        try {
            scenario();
            check(app.waitFor(150, TimeUnit.SECONDS), "Tabs quit by itself and saved");
            var saved = Files.readString(state);
            check(saved.contains("\"sub\" : true"), "the saved file holds the levels");
            app = start(true);
            is(kept, rows().replace("-", ""), "after a restart the levels are as they were");
        } catch (Exception e) {
            check(false, "stopped early: " + e);
            e.printStackTrace(System.out);
        } finally {
            app.destroyForcibly();
            try (var s = Files.walk(home)) { s.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete()); } catch (IOException ignored) { }
        }
        System.out.println(failed == 0 ? "ALL PASSED" : failed + " FAILED");
        System.exit(failed == 0 ? 0 : 1);
    }

    static String kept;

    /** Waits until at least this many tabs are asleep. */
    static boolean asleep(int atLeast) throws Exception {
        for (var i = 0; i < 100; i++) {
            var n = 0;
            for (var t : tabs(0)) if (!t.path("separator").asBoolean() && !t.path("live").asBoolean()) n++;
            if (n >= atLeast) return true;
            Thread.sleep(200);
        }
        return false;
    }

    static void scenario() throws Exception {
        // the list as it was typed, not placed by folder: this suite is about sorting it afterwards
        ctl("{\"cmd\":\"setting\",\"name\":\"placeByFolder\",\"value\":false}");
        var own = rows();
        tab("a1", "code/org1/alpha");
        tab("o1", "code/org1");
        tab("b1", "code/org2/gamma");
        tab("a2", "code/org1/beta/src");
        tab("a3", "code/org1/alpha");
        var plain = rows();
        on("select", "b1", "");

        check(ctl("{\"cmd\":\"group-by-folder\",\"levels\":\"org\"}").path("ok").asBoolean(), "levels=org answers ok");
        var g = rows();
        var first = g.substring(0, g.indexOf("[first]"));
        is(first + "[first] o1 <alpha> a1 a3 <beta> a2 [org2] b1", g, "org then repo, the org's proj.json name, direct tabs first");

        on("collapse", "alpha", ",\"on\":true");
        check(rows().contains("<alpha> a1- a3- <beta> a2"), "a folded sub-group hides only its tabs: " + rows());
        on("collapse", "first", ",\"on\":true");
        check(rows().contains("[first] o1- <alpha>- a1- a3- <beta>- a2- [org2] b1"), "a folded group folds its sub-groups: " + rows());
        on("collapse", "first", ",\"on\":false");
        check(rows().contains("[first] o1 <alpha> a1- a3- <beta> a2"), "a sub-group keeps its own fold: " + rows());
        on("collapse", "first", ",\"on\":true");
        on("select", "a1", "");
        check(rows().contains("<alpha> a1 a3 <beta> a2"), "choosing a hidden tab opens both folds: " + rows());
        on("select", "b1", "");

        ctl("{\"cmd\":\"new\",\"title\":\"n1\",\"group\":\"first\",\"command\":\"cmd /k rem\"}");
        check(rows().contains("[first] o1 n1 <alpha>"), "new group= joins the group's own tabs, not its last sub-group: " + rows());
        on("close", "n1", "");

        // drag: a sub-group within its group, a group past another, a sub-group above every group
        var at = row("alpha");
        on("drag", "beta", ",\"row\":" + at);
        check(rows().contains("o1 <beta> a2 <alpha> a1 a3 [org2]"), "a sub-group dragged above its sibling: " + rows());
        on("drag", "org2", ",\"row\":" + (at + 1));
        check(rows().contains("[org2] b1 [first] o1 <beta>"), "a group dropped inside another goes to its edge, with no split: " + rows());
        on("drag", "first", ",\"row\":" + row("org2"));
        check(rows().contains("[first] o1 <beta> a2 <alpha> a1 a3 [org2] b1"), "a group moves with its sub-groups: " + rows());

        // hide asleep: on a sub-group it keeps the heading; on the group, a sub-group with only hibernated tabs goes too
        on("hibernate", "a2", "");
        for (var i = 0; i < 100 && tabs(0).toString().matches("(?s).*\"title\":\"a2\"[^}]*\"live\":true.*"); i++) Thread.sleep(200);
        on("hideasleep", "beta", ",\"on\":true");
        check(rows().contains("<beta> a2- <alpha>"), "a sub-group hiding its hibernated tabs keeps its heading: " + rows());
        on("hideasleep", "beta", ",\"on\":false");
        on("hideasleep", "first", ",\"on\":true");
        check(rows().contains("<beta>- a2- <alpha> a1"), "a group hiding them drops the sub-heading with nothing left: " + rows());
        on("hideasleep", "first", ",\"on\":false");

        // fold many at once
        ctl("{\"cmd\":\"fold\",\"how\":\"all\"}");
        check(rows().contains("[first] o1- <beta>- a2- <alpha>- a1- a3- [org2] b1-"), "collapse all: " + rows());
        ctl("{\"cmd\":\"fold\",\"how\":\"headings\"}");
        check(rows().contains("[first] o1 <beta> a2- <alpha> a1- a3- [org2] b1"), "headings only: " + rows());
        on("fold", "first", ",\"how\":\"open\"");
        check(rows().contains("[first] o1 <beta> a2 <alpha> a1 a3"), "open everything in a group: " + rows());
        on("fold", "first", ",\"how\":\"inside\"");
        check(rows().contains("[first] o1 <beta> a2- <alpha> a1- a3-"), "fold a group's sub-groups: " + rows());
        on("fold", "alpha", ",\"how\":\"focus\"");
        check(rows().contains("[first] o1 <beta> a2- <alpha> a1 a3 [org2] b1-"), "focus on a sub-group: " + rows());
        ctl("{\"cmd\":\"fold\",\"how\":\"none\"}");

        // the filter lists what matches, folded or not
        ctl("{\"cmd\":\"fold\",\"how\":\"all\"}");
        ctl("{\"cmd\":\"filter\",\"text\":\"alpha\"}");
        check(rows().contains("[first] o1- <beta>- a2- <alpha> a1 a3 [org2]- b1-"), "filter: matches in sight, the rest away: " + rows());
        ctl("{\"cmd\":\"filter\",\"text\":\"^a[13] \"}");
        check(rows().contains("o1- <beta>- a2- <alpha> a1 a3 [org2]- b1-"), "filter as a regex: " + rows());
        ctl("{\"cmd\":\"filter\",\"text\":\"(\"}");
        check(rows().contains("<alpha>- a1- a3-"), "half-typed regex lists nothing, no error: " + rows());
        ctl("{\"cmd\":\"filter\",\"text\":\"\"}");
        check(rows().contains("[first] o1- <beta>- a2- <alpha>- a1- a3-"), "filter cleared: the folds are as they were: " + rows());
        ctl("{\"cmd\":\"fold\",\"how\":\"none\"}");

        // hibernate many: a label's tabs, then everything outside a label
        var n = on("hibernate-many", "alpha", "").path("tabs").asInt();
        check(n == 2, "a sub-group's two live tabs are put to sleep: " + n);
        check(asleep(2), "they are asleep");
        n = on("hibernate-many", "first", ",\"others\":true").path("tabs").asInt();
        check(n >= 1, "all others: " + n);

        check(ctl("{\"cmd\":\"undo-grouping\"}").path("ok").asBoolean(), "undo answers ok");
        is(plain, rows(), "undo gives the plain list back");

        check(ctl("{\"cmd\":\"group-by-folder\",\"levels\":\"workspace\"}").path("ok").asBoolean(), "levels=workspace answers ok");
        g = rows();
        check(g.endsWith("[code] <first> a1 o1 a2 a3 <org2> b1"), "workspace then org: " + g);

        // closing a sub-group's label: its tabs join what is above; closing a group's label with none above: subs become groups
        on("close", "org2", "");
        check(rows().endsWith("<first> a1 o1 a2 a3 b1"), "closing a sub-label keeps its tabs: " + rows());
        ctl("{\"cmd\":\"separator\",\"title\":\"mine\",\"sub\":true,\"at\":" + row("a2") + "}");
        check(rows().endsWith("<first> a1 o1 <mine> a2 a3 b1"), "separator sub=true: " + rows());

        // to another window: a sub-group becomes a group there, and a group takes its sub-groups along
        ctl("{\"cmd\":\"window-new\"}");
        on("move", "mine", ",\"window\":1,\"to\":99");
        check(rows(1).endsWith("[mine] a2 a3 b1"), "a sub-group in a window with no group above is a group: " + rows(1));
        check(rows(0).endsWith("<first> a1 o1"), "and left the first window: " + rows(0));
        on("move", "code", ",\"window\":1,\"to\":99");
        check(rows(1).endsWith("[code] <first> a1 o1"), "a group goes with its sub-group: " + rows(1));
        on("move", "code", ",\"window\":0,\"to\":0");
        on("move", "mine", ",\"window\":0,\"to\":99");
        ctl("{\"cmd\":\"undo-grouping\"}");
        ctl("{\"cmd\":\"group-by-folder\",\"levels\":\"org\"}");
        kept = rows();
        check(kept.contains("<alpha>"), "grouped again for the restart: " + kept);
        on("collapse", "beta", ",\"on\":true");
    }
}
