package fxterm.tabs;

import module java.base;
import com.fasterxml.jackson.databind.JsonNode;

/** A bare command PATH holds only as .bat runs in its tab, and a command that cannot start says so in the tab.
 *  Offscreen Tabs on its own state file, socket and user.home. Exit 0 passed, 1 a check failed, 2 Tabs did not start.
 *  Usage: LaunchTest <the jar under test> */
public class LaunchTest {

    static int failed = 0;
    static Path state;

    static void check(boolean ok, String what) {
        System.out.println((ok ? "PASS " : "FAIL ") + what);
        if (!ok) failed++;
    }

    static JsonNode ctl(Map<String, ?> request) throws IOException {
        try (var ch = SocketChannel.open(UnixDomainSocketAddress.of(Control.socket(state.toString())))) {
            ch.write(ByteBuffer.wrap((Control.JSON.writeValueAsString(request) + "\n").getBytes(StandardCharsets.UTF_8)));
            return Control.JSON.readTree(new BufferedReader(new InputStreamReader(Channels.newInputStream(ch), StandardCharsets.UTF_8)).readLine());
        }
    }

    static JsonNode row(String id) throws IOException {
        for (var t : ctl(Map.of("cmd", "list")).path("windows").get(0).path("tabs")) if (t.path("id").asText().equals(id)) return t;
        return Control.JSON.createObjectNode();
    }

    static String launch(Path dir, String command) throws IOException {
        return ctl(Map.of("cmd", "new", "dir", dir.toString(), "command", command)).path("id").asText();
    }

    public static void main(String[] a) throws Exception {
        var home = Files.createTempDirectory("fxl");
        state = home.resolve("state.json");
        var bin = Files.createDirectories(home.resolve("bin"));
        Files.writeString(bin.resolve("hellobat.bat"), "@echo off\r\necho HELLO [%~1] [%2]\r\npause >nul\r\n");
        var builder = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-Duser.home=" + home, "-cp",
                Path.of(a[0]).toAbsolutePath().toString(), "fxterm.tabs.Main", "--offscreen", "true", "--state", state.toString(), "--serve", "true", "--restore", "false")
                .directory(home.toFile()).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD);
        var path = builder.environment().keySet().stream().filter("PATH"::equalsIgnoreCase).findFirst().orElse("PATH");
        builder.environment().put(path, bin + ";" + builder.environment().get(path));
        var app = builder.start();
        try {
            for (var i = 0; i < 300 && !Control.alive(Control.socket(state.toString())); i++) Thread.sleep(200);
            if (!Control.alive(Control.socket(state.toString()))) { System.out.println("HARNESS: Tabs did not start"); System.exit(2); }

            var bat = launch(home, "hellobat one \"two & `three`\"");
            var seen = ctl(Map.of("cmd", "wait", "id", bat, "text", "HELLO [one] [\"two & `three`\"]", "timeout", 20000));
            check(seen.hasNonNull("matched"), "a bare .bat name runs, with its arguments: " + seen);

            for (var command : List.of("no-such-program-xyz", "hellobat a&calc")) {
                var id = launch(home, command);
                Thread.sleep(1000);
                var error = row(id).path("error").asText();
                check(error.contains(command.split(" ")[0]) && !row(id).path("live").asBoolean(), "'" + command + "' says in the tab why it did not start: " + error);
            }
            var quote = ctl(Map.of("cmd", "new", "dir", home.toString(), "argv", List.of("hellobat", "say \" & calc"))).path("id").asText();
            Thread.sleep(1000);
            check(row(quote).has("error"), "an argument whose quote would expose & is refused: " + row(quote));
            check(ctl(Map.of("cmd", "close", "id", quote)).path("ok").asBoolean(), "a tab that did not start closes");
        } catch (Exception e) {
            check(false, "stopped early: " + e);
            e.printStackTrace(System.out);
        } finally {
            app.descendants().forEach(ProcessHandle::destroyForcibly);
            app.destroyForcibly();
        }
        System.out.println(failed == 0 ? "ALL PASSED" : failed + " FAILED");
        System.exit(failed == 0 ? 0 : 1);
    }
}
