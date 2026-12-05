package fxterm.tabs;

import module java.base;
import com.fasterxml.jackson.databind.JsonNode;

/** PRP 27: the view stays on what the user scrolled to. Starts an offscreen Tabs on its own state and socket, runs a tab that prints 150 lines
 *  and then, when told, flushes 300 lines at once with screen inserts and deletes around it (what Claude Code does when a reply ends), scrolls
 *  the view up, and reads where the view is (`ctl scroll`: top = buffer row at the top of the view, counted from the oldest history line).
 *  Held: the top row does not change while the history grows by about 300. Followed: at the bottom the view follows. Failed on the build before
 *  the anchor (a real Claude Code reply moved the view from row 133 to 118). Usage: ScrollTest <the jar under test>; `emit` is the program in the tab. */
public class ScrollTest {

    static int failed = 0;
    static Path home, state;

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

    static JsonNode scroll(String id, String extra) throws IOException { return ctl("{\"cmd\":\"scroll\",\"id\":\"" + id + "\"" + extra + "}"); }

    static void emit() throws Exception {
        var out = new PrintStream(new FileOutputStream(FileDescriptor.out), true, StandardCharsets.UTF_8);
        var e = "\u001b[";
        for (var i = 1; i <= 150; i++) out.print("early line %d\r\n".formatted(i));
        out.print("READY\r\n");
        var in = new BufferedReader(new InputStreamReader(System.in));
        for (var line = in.readLine(); line != null; line = in.readLine()) {
            out.print(e + "3A" + e + "2M" + e + "3L" + e + "0J");
            for (var i = 1; i <= 300; i++) out.print("flushed line %d\r\n".formatted(i));
            out.print(e + "2L" + e + "2M" + "live area\r\n");
        }
    }

    /** Waits for the flush to arrive and end (history no longer growing), then for a repaint: the view is anchored when the
     *  panel repaints, so a read between a buffer change and the next frame counts the old origin against the new history. */
    static void growsBy250(String id, int before) throws Exception {
        for (var i = 0; i < 100 && scroll(id, "").path("history").asInt() < before + 250; i++) Thread.sleep(100);
        var last = -1;
        for (var i = 0; i < 50; i++) {
            var now = scroll(id, "").path("history").asInt();
            if (now == last) break;
            last = now;
            Thread.sleep(200);
        }
        Thread.sleep(300);
    }

    /** PRP 000Y: output that arrives between the user's scroll and the next frame. The view used to be anchored at that frame, on
     *  whatever line was then at the scrolled-to row, so the flush moved it by the lines that came first (1 run in 10-20 above, at
     *  89 -> ~200). A hidden tab is not painted, so scrolling it, flushing into it and then showing it makes the late frame certain. */
    static void lateFrame(String command) throws Exception {
        var id = ctl(Control.JSON.createObjectNode().put("cmd", "new").put("title", "late").put("command", command).toString()).path("id").asText();
        for (var i = 0; i < 100 && scroll(id, "").path("history").asInt() < 50; i++) Thread.sleep(100);
        Thread.sleep(500);
        var other = ctl("{\"cmd\":\"list\"}").path("windows").get(0).path("tabs").get(0).path("id").asText();
        ctl("{\"cmd\":\"select\",\"id\":\"" + other + "\"}");
        Thread.sleep(300);
        var held = scroll(id, ",\"by\":-15");
        var top = held.path("top").asInt();
        ctl("{\"cmd\":\"send\",\"id\":\"" + id + "\",\"text\":\"flush\",\"enter\":true}");
        growsBy250(id, held.path("history").asInt());
        ctl("{\"cmd\":\"select\",\"id\":\"" + id + "\"}");
        Thread.sleep(600);
        var after = scroll(id, "");
        check(after.path("top").asInt() == top, "scrolled, then output before the next frame: the view stayed on the same line: top " + top + " -> " + after.path("top").asInt());
    }

    public static void main(String[] a) throws Exception {
        if (a[0].equals("emit")) { emit(); return; }
        var jar = Path.of(a[0]).toAbsolutePath().toString();
        home = Files.createTempDirectory("fxs");
        state = home.resolve("state.json");
        var cmd = List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-Duser.home=" + home, "-cp", jar, "fxterm.tabs.Main",
                "--offscreen", "true", "--state", state.toString(), "--serve", "true", "--restore", "false", "--theme", "builtin");
        var pb = new ProcessBuilder(cmd).directory(home.toFile()).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD);
        pb.environment().put("FXTERM_TABS_INSTANCE", home.resolve("instance.json").toString());
        var app = pb.start();
        try {
            for (var i = 0; i < 300 && !Control.alive(Control.socket(state.toString())); i++) Thread.sleep(200);
            if (!Control.alive(Control.socket(state.toString()))) { System.out.println("HARNESS: Tabs did not start"); System.exit(2); }
            var java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
            var command = "\"" + java + "\" -cp \"" + System.getProperty("java.class.path") + "\" fxterm.tabs.ScrollTest emit";
            var id = ctl(Control.JSON.createObjectNode().put("cmd", "new").put("title", "scroll").put("command", command).toString()).path("id").asText();
            for (var i = 0; i < 100 && scroll(id, "").path("history").asInt() < 50; i++) Thread.sleep(100);
            var h0 = scroll(id, "").path("history").asInt();
            check(h0 >= 50, "the tab printed its early lines into history: " + h0);
            var held = scroll(id, ",\"by\":-15");
            var top = held.path("top").asInt();
            check(top < held.path("history").asInt(), "scrolled up: top " + top + " of history " + held.path("history").asInt());
            ctl("{\"cmd\":\"send\",\"id\":\"" + id + "\",\"text\":\"flush\",\"enter\":true}");
            growsBy250(id, h0);
            var after = scroll(id, "");
            check(after.path("history").asInt() >= h0 + 250, "history grew by the flush: " + h0 + " -> " + after.path("history").asInt());
            check(after.path("top").asInt() == top, "the view stayed on the same line: top " + top + " -> " + after.path("top").asInt());
            var bottom = scroll(id, ",\"bottom\":true");
            ctl("{\"cmd\":\"send\",\"id\":\"" + id + "\",\"text\":\"flush\",\"enter\":true}");
            growsBy250(id, bottom.path("history").asInt());
            Thread.sleep(500);
            var follow = scroll(id, "");
            check(follow.path("top").asInt() == follow.path("history").asInt(), "at the bottom the view follows: top " + follow.path("top").asInt() + " history " + follow.path("history").asInt());
            lateFrame(command);
        } finally {
            app.destroyForcibly();
            try (var s = Files.walk(home)) { s.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete()); } catch (IOException ignored) { }
        }
        System.out.println(failed == 0 ? "ALL PASSED" : failed + " FAILED");
        System.exit(failed == 0 ? 0 : 1);
    }
}
