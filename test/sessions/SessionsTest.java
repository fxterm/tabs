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
}
