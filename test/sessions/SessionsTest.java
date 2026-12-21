package fxterm.tabs;

import module java.base;
import com.fasterxml.jackson.databind.JsonNode;

/** PRP 0019: the sessions view. Offscreen Tabs on their own state file and control socket, user.home in a temp folder
 *  (nothing of a running Tabs is touched). Shell tabs only (cmd /k rem): no claude is ever woken.
 *  Exit 0: all passed, 1: a check failed, 2: Tabs did not start. Usage: SessionsTest <the jar under test> */
public class SessionsTest {

    static int failed = 0;
    static Path home, state;
    static String jar;
    static Process app;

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

    /** An offscreen Tabs on the test's state file; the run log is written every half second. */
    static void startTabs(String restore) throws Exception {
        var cmd = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-Duser.home=" + home,
                "-Dfxterm.runlog.ms=500", "-cp", jar, "fxterm.tabs.Main", "--offscreen", "true", "--state", state.toString(), "--serve", "true", "--restore", restore));
        app = new ProcessBuilder(cmd).directory(home.toFile()).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        for (var i = 0; i < 300 && !Control.alive(Control.socket(state.toString())); i++) Thread.sleep(200);
        if (!Control.alive(Control.socket(state.toString()))) { System.out.println("HARNESS: Tabs did not start"); System.exit(2); }
    }

    static void killTabs() throws Exception {
        app.destroyForcibly().waitFor();
    }

    static String tab(String title) throws IOException { return tab(title, null); }

    static String tab(String title, String dir) throws IOException {
        return ctl("{\"cmd\":\"new\",\"title\":\"" + title + "\"" + (dir == null ? "" : ",\"dir\":\"" + dir.replace("\\", "\\\\") + "\"") + ",\"command\":\"cmd /k rem\"}").path("id").asText();
    }

    static JsonNode tabs() throws IOException {
        var w = ctl("{\"cmd\":\"list\"}").path("windows");
        return w.isEmpty() ? w : w.get(0).path("tabs");
    }

    static JsonNode find(String id) throws IOException {
        for (var t : tabs()) if (t.path("id").asText().equals(id)) return t;
        return Control.JSON.missingNode();
    }

    static Path runs() { return Path.of(state + ".runs"); }

    public static void main(String[] a) throws Exception {
        jar = Path.of(a[0]).toAbsolutePath().toString();
        home = Files.createTempDirectory("fxs");
        state = home.resolve("state.json");
        System.setProperty("user.home", home.toString());
        try {
            attempt("runlog", SessionsTest::runLog);
            attempt("last session", SessionsTest::lastSession);
            attempt("stale", SessionsTest::stale);
        } finally {
            if (app != null) app.destroyForcibly();
            try (var s = Files.walk(home)) { s.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete()); } catch (IOException ignored) { }
        }
        System.out.println(failed == 0 ? "ALL PASSED" : failed + " FAILED");
        System.exit(failed == 0 ? 0 : 1);
    }

    interface Scenario { void run() throws Exception; }

    static void attempt(String name, Scenario s) {
        try { s.run(); } catch (Exception e) { check(false, name + " stopped early: " + e); }
    }

    static String idA, idB;

    /** Tabs 1 opens two tabs and is killed (not quit): its run file is on disk with both, and Tabs 2 offers it. */
    static void runLog() throws Exception {
        startTabs("false");
        idA = tab("alpha", home.toString());
        idB = tab("beta");
        JsonNode run = null;
        for (var i = 0; i < 60 && (run == null || !run.toString().contains("\"beta\"")); i++) {
            Thread.sleep(250);
            try (var f = Files.exists(runs()) ? Files.list(runs()) : Stream.<Path>empty()) {
                var p = f.filter(x -> x.toString().endsWith(".json")).findFirst();
                if (p.isPresent()) try { run = Control.JSON.readTree(p.get().toFile()); } catch (IOException ignored) { }
            }
        }
        check(run != null && run.path("tabs").size() >= 3, "the run file has the open tabs (the first one and two more) after about a second: " + (run == null ? "none" : run.path("tabs").size() + " tabs"));
        if (run != null) {
            var names = new ArrayList<String>();
            run.path("tabs").forEach(t -> names.add(t.path("tab").path("customTitle").asText()));
            check(names.contains("alpha") && names.contains("beta"), "both tabs are named in it: " + names);
            check(run.path("started").asLong() > 0 && run.path("lastSeen").asLong() >= run.path("started").asLong(), "started and last seen are set");
            check(run.path("tabs").get(0).path("lastActive").asLong() > 0, "last active is set");
            check(run.path("tabs").get(0).path("tab").path("screen").isNull(), "no screen text in it");
        }
        killTabs();
        check(Files.list(runs()).anyMatch(p -> p.toString().endsWith(".json")), "the file is still there after the kill");
    }

    static JsonNode lastRows() throws IOException {
        return ctl("{\"cmd\":\"last-session\"}").path("tabs");
    }

    static JsonNode row(String name) throws IOException {
        for (var r : lastRows()) if (r.path("name").asText().equals(name)) return r;
        return Control.JSON.missingNode();
    }

    static String selectedId() throws IOException {
        for (var t : tabs()) if (t.path("selected").asBoolean()) return t.path("id").asText();
        return "";
    }

    /** A second Tabs reads the first one's run file: its tabs, newest first, badges, restore one by one without leaving the shown tab. */
    static void lastSession() throws Exception {
        startTabs("false");
        var runs = ctl("{\"cmd\":\"runs\"}").path("runs");
        check(runs.size() >= 1 && !runs.get(runs.size() - 1).path("own").asBoolean(), "ctl runs lists the killed run, not own: " + runs.size() + " run(s)");
        var rows = lastRows();
        check(rows.size() >= 3, "ctl last-session offers the killed run's tabs: " + rows.size());
        var times = new ArrayList<Long>();
        rows.forEach(r -> times.add(r.path("lastActive").asLong()));
        check(times.equals(times.stream().sorted(Comparator.reverseOrder()).toList()), "sorted by last active, newest first");
        check(row("alpha").path("state").asText().equals("not open") && row("beta").path("state").asText().equals("not open"), "alpha and beta are 'not open' in the new Tabs");
        var shown = selectedId();
        var before = tabs().size();
        int at = -1;
        for (var r : rows) if (r.path("name").asText().equals("alpha")) at = r.path("index").asInt();
        var done = ctl("{\"cmd\":\"restore\",\"index\":" + at + "}");
        check(done.path("ok").asBoolean() && done.path("restored").asBoolean() && done.path("state").asText().equals("open"), "restore index=" + at + " opens alpha and it shows as open: " + done);
        check(tabs().size() == before + 1, "one more tab");
        check(selectedId().equals(shown), "the shown tab stayed shown");
        check(row("alpha").path("state").asText().equals("open"), "last-session now says alpha is open");
        var again = ctl("{\"cmd\":\"restore\",\"index\":" + at + "}");
        check(again.path("ok").asBoolean() && !again.path("restored").asBoolean() && tabs().size() == before + 1, "restoring an open one does nothing");
        // beta: opened, put to sleep, restored again where it stands
        int bt = -1;
        for (var r : lastRows()) if (r.path("name").asText().equals("beta")) bt = r.path("index").asInt();
        var beta = ctl("{\"cmd\":\"restore\",\"index\":" + bt + "}").path("id").asText();
        ctl("{\"cmd\":\"hibernate\",\"id\":\"" + beta + "\"}");
        for (var i = 0; i < 100 && find(beta).path("live").asBoolean(); i++) Thread.sleep(200);
        check(!find(beta).path("live").asBoolean() && row("beta").path("state").asText().equals("asleep here"), "beta put to sleep shows asleep here: " + row("beta") + " tab " + find(beta));
        var n = tabs().size();
        var woke = ctl("{\"cmd\":\"restore\",\"index\":" + bt + "}");
        check(woke.path("restored").asBoolean() && find(beta).path("live").asBoolean() && tabs().size() == n && selectedId().equals(shown), "restore starts the asleep tab where it stands, no new tab, shown tab kept: " + woke);
        var bad = ctl("{\"cmd\":\"restore\",\"session\":\"no-such-session\"}");
        check(!bad.path("ok").asBoolean(), "an unknown session is an error");
        killTabs();
    }

    static String saved(String title, long ageDays, boolean pinned, boolean selected) {
        return "{\"title\":\"" + title + "\",\"customTitle\":\"" + title + "\",\"cwd\":\"" + home.toString().replace("\\", "\\\\") + "\",\"shell\":\"cmd.exe\",\"pinned\":" + pinned
                + ",\"selected\":" + selected + ",\"savedAt\":" + (System.currentTimeMillis() - ageDays * 86_400_000L) + "}";
    }

    /** A hand-written state file: stale lists the old sleeping tabs, close-stale dry=true closes nothing, then closes all but the pinned. */
    static void stale() throws Exception {
        state = home.resolve("state2.json");
        Files.writeString(state, "[" + String.join(",", saved("fresh", 1, false, true), saved("old30", 30, false, false),
                saved("pinned40", 40, true, false), saved("old9", 9, false, false)) + "]");
        startTabs("true");
        var names = new ArrayList<String>();
        tabs().forEach(t -> names.add(t.path("title").asText()));
        check(names.containsAll(List.of("fresh", "old30", "pinned40", "old9")), "the state file's tabs are there asleep: " + names);
        var stale = ctl("{\"cmd\":\"stale\",\"days\":7}").path("tabs");
        var order = new ArrayList<String>();
        stale.forEach(t -> order.add(t.path("title").asText()));
        check(order.equals(List.of("pinned40", "old30", "old9")), "stale days=7: longest asleep first, pinned listed, fresh not: " + order);
        var dry = ctl("{\"cmd\":\"close-stale\",\"days\":7,\"dry\":true}");
        check(dry.path("closed").size() == 2 && dry.path("kept").asInt() == 1 && tabs().size() == names.size(), "dry run lists 2, keeps 1 (the pinned one), closes nothing: " + dry);
        var real = ctl("{\"cmd\":\"close-stale\",\"days\":7}");
        var left = new ArrayList<String>();
        tabs().forEach(t -> left.add(t.path("title").asText()));
        check(real.path("closed").size() == 2 && left.contains("pinned40") && left.contains("fresh") && !left.contains("old30") && !left.contains("old9"), "close-stale closes old30 and old9, pinned40 and fresh stay: " + left);
        Thread.sleep(800);
        var hist = Path.of(state + ".history", "history.jsonl");
        var text = Files.exists(hist) ? Files.readString(hist) : "";
        check(text.contains("old30") && text.contains("old9"), "closed tabs went into History");
        check(ctl("{\"cmd\":\"close-stale\"}").path("ok").asBoolean() == false, "close-stale without days= is refused");
    }
}
