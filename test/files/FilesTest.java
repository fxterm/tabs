package fxterm.tabs;

import module java.base;
import com.fasterxml.jackson.databind.JsonNode;

/** The Files panel in a real (offscreen) window: F5 and open=, the rows (folders first, by name), following the tab's folder, "Show this folder only"
 *  and the refresh button, a missing folder, and F5 left to a full-screen program. Own state file, socket and user.home: a running Tabs is never touched.
 *  Exit 0 passed, 1 a check failed, 2 Tabs did not start. Usage: FilesTest <the jar under test> */
public class FilesTest {

    static int failed = 0;
    static Path home, state, alpha, beta;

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

    /** A request with string fields given as name, value, name, value (so a Windows path is escaped properly). */
    static JsonNode req(String cmd, String... kv) throws IOException {
        var n = Control.JSON.createObjectNode().put("cmd", cmd);
        for (var i = 0; i < kv.length; i += 2) {
            switch (kv[i + 1]) {
                case "true", "false" -> n.put(kv[i], Boolean.parseBoolean(kv[i + 1]));
                default -> n.put(kv[i], kv[i + 1]);
            }
        }
        return ctl(n.toString());
    }

    static String id;

    static JsonNode files(String... kv) throws IOException {
        var a = new String[kv.length + 2];
        a[0] = "id"; a[1] = id;
        System.arraycopy(kv, 0, a, 2, kv.length);
        return req("files", a);
    }

    static List<String> rows(JsonNode f) {
        var out = new ArrayList<String>();
        for (var r : f.path("rows")) out.add(r.path("name").asText());
        return out;
    }

    /** Asks `files` (with the given arguments the first time only) until the check holds, for up to 20 seconds (folders are read off the UI thread, and a moved tab is noticed once a second). */
    static JsonNode until(java.util.function.Predicate<JsonNode> ok, String... kv) throws Exception {
        var f = files(kv);
        for (var i = 0; i < 80 && !ok.test(f); i++) { Thread.sleep(250); f = files(); }
        return f;
    }

    static boolean root(JsonNode f, Path p) { return f.path("root").asText().equals(p.toString()); }

    public static void main(String[] a) throws Exception {
        var jar = Path.of(a[0]).toAbsolutePath().toString();
        home = Files.createTempDirectory("fxfiles");
        state = home.resolve("state.json");
        alpha = Files.createDirectories(home.resolve("tree/alpha"));
        beta = Files.createDirectories(home.resolve("tree/beta"));
        Files.createDirectories(alpha.resolve("zdir"));
        Files.createDirectories(alpha.resolve("adir"));
        Files.createFile(alpha.resolve("b.txt"));
        Files.createFile(alpha.resolve("a.txt"));
        Files.createFile(beta.resolve("only.txt"));
        var cmd = List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-Duser.home=" + home, "-cp", jar, "fxterm.tabs.Main",
                "--offscreen", "true", "--state", state.toString(), "--serve", "true", "--restore", "false", "--shell", "cmd.exe");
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
        req("new", "title", "t", "dir", alpha.toString(), "command", "cmd /k rem");
        JsonNode listed = null;
        for (var i = 0; i < 40 && (listed == null || listed.path("windows").isEmpty()); i++) { Thread.sleep(250); listed = req("list"); }
        for (var t : listed.path("windows").get(0).path("tabs")) if (t.path("title").asText().equals("t")) id = t.path("id").asText();
        req("select", "id", id);
        Thread.sleep(2500);

        check(!files().path("open").asBoolean(), "the panel is closed to begin with");
        req("key", "spec", "f5");
        check(files().path("open").asBoolean(), "F5 opens the panel");
        var f = until(x -> root(x, alpha) && rows(x).size() == 4);
        check(root(f, alpha), "the root is the tab's folder: " + f.path("root").asText());
        check(rows(f).equals(List.of("adir", "zdir", "a.txt", "b.txt")), "rows: folders first, then files, each by name: " + rows(f));
        var dirs = new ArrayList<Boolean>();
        for (var r : f.path("rows")) dirs.add(r.path("dir").asBoolean());
        check(dirs.equals(List.of(true, true, false, false)), "rows: which are folders: " + dirs);
        req("key", "spec", "f5");
        check(!files().path("open").asBoolean(), "F5 again closes it");
        check(files("open", "true").path("open").asBoolean(), "open=true opens it");

        // the tab changes folder: the panel follows
        req("send", "id", id, "enter", "true", "text", "cd /d " + beta);
        f = until(x -> rows(x).equals(List.of("only.txt")));
        check(rows(f).equals(List.of("only.txt")), "the panel follows the tab to beta: " + rows(f) + " root " + f.path("root").asText());

        // pinned: the panel stays where it was put; refresh follows the tab again
        f = until(x -> x.path("pinned").asBoolean() && rows(x).size() == 4, "only", alpha.toString());
        check(f.path("pinned").asBoolean() && rows(f).equals(List.of("adir", "zdir", "a.txt", "b.txt")), "'show this folder only' pins the panel to alpha: " + rows(f));
        Thread.sleep(3000);
        check(rows(files()).equals(List.of("adir", "zdir", "a.txt", "b.txt")), "pinned: it does not follow the tab (which is in beta)");
        f = until(x -> !x.path("pinned").asBoolean() && rows(x).equals(List.of("only.txt")), "refresh", "true");
        check(!f.path("pinned").asBoolean() && rows(f).equals(List.of("only.txt")), "refresh unpins and shows the tab's folder (beta): " + rows(f));

        // a folder that is not there
        f = until(x -> x.path("text").asText().startsWith("folder not found"), "only", alpha.resolve("nowhere").toString());
        check(f.path("text").asText().startsWith("folder not found"), "a missing folder says so: " + f.path("text").asText());
        check(rows(f).isEmpty(), "a missing folder lists nothing");
        files("refresh", "true");
        files("open", "false");
        check(!files().path("open").asBoolean(), "open=false closes it");

        // a full-screen program keeps F5: switch to the alternate screen, then press F5
        req("send", "id", id, "enter", "true", "text", "powershell -NoProfile -Command \"[Console]::Write([char]27+'[?1049h'); Start-Sleep 20\"");
        Thread.sleep(5000);
        req("key", "spec", "f5");
        check(!files().path("open").asBoolean(), "while a full-screen program shows, F5 does not open the panel");
    }
}
