package fxterm.tabs;

import module java.base;
import static fxterm.tabs.TwoLevelWindowTest.*;

/** Three and more levels of groups in a real (offscreen) window through ctl. Uses TwoLevelWindowTest's helpers.
 *  Exit 0 passed, 1 a check failed, 2 Tabs did not start. Usage: TreeWindowTest <the jar under test> */
public class TreeWindowTest {

    /** The rows in order: labels as [top] <second> {third} {{fourth}}, a tab as its title; the window's first tab is left out. */
    static String tree() throws IOException {
        var out = new ArrayList<String>();
        for (var t : tabs(0)) {
            var title = t.path("title").asText();
            if (t.path("separator").asBoolean()) title = List.of("[%s]", "<%s>", "{%s}", "{{%s}}").get(t.path("level").asInt()).formatted(title);
            else if (title.contains("cmd.exe")) continue;
            out.add(t.path("folded").asBoolean() ? title + "-" : title);
        }
        return String.join(" ", out);
    }

    static String esc(Path p) { return p.toString().replace("\\", "\\\\"); }

    static void open(String title, String rel, String more) throws IOException {
        var dir = Files.createDirectories(home.resolve(rel));
        var r = ctl("{\"cmd\":\"new\",\"title\":\"" + title + "\",\"dir\":\"" + esc(dir) + "\"" + more + (more.contains("command") ? "" : ",\"command\":\"cmd /k rem\"") + "}");
        if (!r.path("ok").asBoolean()) check(false, "new " + title + ": " + r);
    }

    static void soon(String expected, String what) throws Exception {
        for (var i = 0; i < 75 && !tree().equals(expected); i++) Thread.sleep(200);
        is(expected, tree(), what);
    }

    public static void main(String[] a) throws Exception {
        jar = Path.of(a[0]).toAbsolutePath().toString();
        home = Files.createTempDirectory("fx3").toRealPath();
        state = home.resolve("state.json");
        file("code/wsinfo.json", "{\"name\":\"code\",\"kind\":\"coding\"}");
        file("code/org1/prp/proj.json", "{\"name\":\"one\",\"longName\":\"first\"}");
        file("code/org1/beta/prp/proj.json", "{\"name\":\"bet\"}");
        file("code/org1/beta/mods/inner/prp/proj.json", "{\"name\":\"inn\"}");
        jvm = List.of("-Dfxterm.autosave.ms=1000");
        var app = start(false);
        try {
            placing();
            groups();
            organizing();
            empty();
            var kept = tree();
            Thread.sleep(4000);
            // killed, not quit: what is there then was saved while it ran
            app.destroyForcibly();
            app.waitFor();
            Files.deleteIfExists(Control.socket(state.toString()));
            var saved = Files.readString(state);
            check(saved.contains("\"level\" : 2") && saved.contains("\"sub\" : true"), "the saved file holds the levels, and sub for an older Tabs");
            app = start(true);
            is(kept, tree(), "after a crash and a new start the tabs and levels are as they were");
        } catch (Exception e) {
            check(false, "stopped early: " + e);
            e.printStackTrace(System.out);
        } finally {
            app.destroyForcibly();
            Thread.sleep(300);
            try (var s = Files.walk(home)) { s.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete()); } catch (IOException ignored) { }
        }
        System.out.println(failed == 0 ? "ALL PASSED" : failed + " FAILED");
        System.exit(failed == 0 ? 0 : 1);
    }

    static void placing() throws Exception {
        open("a1", "code/org1/alpha", "");
        is("[code] <first> a1", tree(), "a new tab makes the headings of its folder: workspace and org");
        open("b1", "code/org1/beta", "");
        is("[code] <first> a1 {beta} b1", tree(), "a second repo of the org gets a heading");
        open("a2", "code/org1/alpha/src", "");
        is("[code] <first> {beta} b1 {alpha} a1 a2", tree(), "and so does the first, with the tab that was loose");
        open("i1", "code/org1/beta/mods/inner", "");
        is("[code] <first> {beta} b1 {{inner}} i1 {alpha} a1 a2", tree(), "a project nested deeper is a fourth level");
        open("g1", "code/org2/gamma", "");
        is("[code] <first> {beta} b1 {{inner}} i1 {alpha} a1 a2 <org2> g1", tree(), "another org");
        var from = ",\"from\":\"" + id("g1") + "\"";
        open("a3", "code/org1/alpha", from);
        check(tree().contains("{alpha} a1 a2 a3 <org2> g1"), "a launch from another org's tab goes to its own folder's group: " + tree());
        open("w1", "code", from);
        check(tree().endsWith("<org2> g1 w1"), "a launch at the workspace's root goes by the tab it came from: " + tree());
        open("x1", "code/org1/alpha", ",\"group\":\"code/org2\"");
        check(tree().endsWith("<org2> g1 w1 x1"), "group= by its way down wins over the folder: " + tree());
        open("n1", "code/org1", ",\"group\":\"later/this week\"");
        check(tree().endsWith("[later] <this week> n1"), "a way that does not exist is made: " + tree());
        open("c1", "code", ",\"command\":\"cmd /k cd /d " + esc(home.resolve("code/org1/beta")) + "\"");
        for (var i = 0; i < 75 && !tree().contains("b1 c1"); i++) Thread.sleep(200);
        check(tree().contains("{beta} b1 c1 {{inner}}"), "a launch whose script changes folder follows it there: " + tree());
        for (var t : List.of("x1", "w1", "n1", "c1")) on("close", t, "");
        ctl("{\"cmd\":\"close-empty-groups\"}");
        is("[code] <first> {beta} b1 {{inner}} i1 {alpha} a1 a2 a3 <org2> g1", tree(), "empty groups closed, at both levels");
    }

    static void groups() throws Exception {
        on("collapse", "code", ",\"on\":true");
        is("[code] <first>- {beta}- b1- {{inner}}- i1- {alpha}- a1- a2- a3- <org2>- g1-", tree(), "folding the workspace folds everything in it");
        on("collapse", "code", ",\"on\":false");
        ctl("{\"cmd\":\"fold\",\"how\":\"projects\"}");
        is("[code] <first> {beta} b1- {{inner}}- i1- {alpha} a1- a2- a3- <org2> g1", tree(), "headings down to the projects");
        on("fold", "alpha", ",\"how\":\"focus\"");
        is("[code] <first> {beta} b1- {{inner}}- i1- {alpha} a1 a2 a3 <org2> g1-", tree(), "focus on a repo keeps the groups over it open");
        ctl("{\"cmd\":\"fold\",\"how\":\"none\"}");
        on("move", "alpha", ",\"group\":\"code/org2\"");
        is("[code] <first> {beta} b1 {{inner}} i1 <org2> g1 {alpha} a1 a2 a3", tree(), "a repo's group moved into another org");
        on("move", "alpha", ",\"group\":\"code/org1\"");
        is("[code] <first> {beta} b1 {{inner}} i1 {alpha} a1 a2 a3 <org2> g1", tree(), "and back: a label is found by its folder's name too");
        on("level", "first", ",\"by\":-1");
        is("[code] [first] <beta> b1 {inner} i1 <alpha> a1 a2 a3 <org2> g1", tree(), "one level out, the inner groups along");
        on("level", "first", ",\"by\":1");
        is("[code] <first> {beta} b1 {{inner}} i1 {alpha} a1 a2 a3 {org2} g1", tree(), "and in again (what followed stays inside)");
        on("level", "org2", ",\"by\":-1");
        on("close-group", "beta", "");
        is("[code] <first> b1 {inner} i1 {alpha} a1 a2 a3 <org2> g1", tree(), "a label removed: its tabs stay, its inner group comes up a level");
        on("move", "a3", ",\"group\":\"code/org2\"");
        on("place", "a3", "");
        check(tree().contains("{alpha} a1 a2 a3 <org2> g1"), "place puts a tab back in its folder's group: " + tree());
        var who = ctl("{\"cmd\":\"whoami\",\"tab\":\"" + id("i1") + "\"}");
        check(who.path("path").toString().equals("[\"code\",\"first\",\"inner\"]") && who.path("group").asText().equals("code"), "whoami names the whole way: " + who);
        var t = ctl("{\"cmd\":\"tree\"}").path("windows").get(0).path("groups");
        check(t.get(t.size() - 1).path("groups").get(0).path("groups").size() == 2 && t.get(t.size() - 1).path("tabs").asInt() == 6, "tree: the groups inside each other, with counts: " + t);
    }

    static void organizing() throws Exception {
        for (var x : List.of("a1", "g1")) on("move", x, ",\"group\":\"heap\"");
        open("one-7-refunds", ".", ",\"group\":\"heap\"");
        open("lost", ".", ",\"group\":\"heap\"");
        var before = tree();
        var dry = ctl("{\"cmd\":\"organize\",\"dry\":true}");
        check(dry.path("unsure").size() >= 2 && tree().equals(before), "dry: names the tabs it is unsure of and changes nothing: " + dry.path("unsure"));
        ctl("{\"cmd\":\"organize\"}");
        is("[code] <first> one-7-refunds {beta} b1 {{inner}} i1 {alpha} a2 a3 a1 <org2> g1 [heap] lost", tree().replace("  ", " "),
                "organize: by folder, by the project in the title, and one that says nothing stays where it was");
        ctl("{\"cmd\":\"undo-grouping\"}");
        is(before, tree(), "undo gives the list back, levels too");
        ctl("{\"cmd\":\"organize\"}");
    }

    static void empty() throws Exception {
        check(ctl("{\"cmd\":\"close-empty-groups\",\"dry\":true}").path("labels").isEmpty(), "no empty groups after organizing");
        on("close", "lost", "");
        check(tree().endsWith("[heap]"), "asking is the default: the label stays until answered: " + tree());
        ctl("{\"cmd\":\"setting\",\"name\":\"emptyGroups\",\"value\":\"close\"}");
        on("close", "g1", "");
        for (var i = 0; i < 20 && tree().contains("<org2>"); i++) Thread.sleep(100);
        check(!tree().contains("<org2>") && tree().endsWith("[heap]"), "set to close: a group goes with its last tab, others are left: " + tree());
        var gone = ctl("{\"cmd\":\"close-empty-groups\"}").path("labels").toString();
        check(gone.equals("[\"heap\"]") && !tree().contains("heap"), "the bulk command closes the rest: " + gone);
    }
}
