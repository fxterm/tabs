package fxterm.tabs;

import module java.base;
import static fxterm.tabs.SessionsTest.*;

/** Pictures of the sessions view on invented data (C:\code\org\repo folders, made-up claude ids that are never started).
 *  Usage: Pictures <jar> <folder for the png files>. Not part of the pass/fail suite. */
public class Pictures {

    static String q(String s) { return "\"" + s.replace("\\", "\\\\") + "\""; }

    static void key(String spec) throws Exception {
        ctl("{\"cmd\":\"key\",\"spec\":\"" + spec + "\"}");
        Thread.sleep(700);
    }

    static void shot(Path dir, String name) throws Exception {
        Thread.sleep(500);
        ctl("{\"cmd\":\"shot\",\"file\":" + q(dir.resolve(name).toString()) + "}");
        System.out.println("picture " + dir.resolve(name));
    }

    static String entry(String title, String cwd, String session, long ageH, boolean pinned, boolean selected) {
        return "{\"title\":" + q(title) + ",\"customTitle\":" + q(title) + ",\"cwd\":" + q(cwd) + (session == null ? ",\"shell\":\"cmd.exe\"" : ",\"claudeSessionId\":\"" + session + "\"")
                + ",\"pinned\":" + pinned + ",\"selected\":" + selected + ",\"savedAt\":" + (System.currentTimeMillis() - ageH * 3_600_000L) + "}";
    }

    static String item(String title, String cwd, String session, long ageMin, String... groups) {
        return "{\"tab\":" + entry(title, cwd, session, 0, false, false) + ",\"groups\":[" + Arrays.stream(groups).map(Pictures::q).collect(Collectors.joining(",")) + "],\"lastActive\":"
                + (System.currentTimeMillis() - ageMin * 60_000L) + ",\"asleep\":false}";
    }

    public static void main(String[] a) throws Exception {
        jar = Path.of(a[0]).toAbsolutePath().toString();
        var out = Path.of(a[1]).toAbsolutePath();
        home = Files.createTempDirectory("fxp");
        state = home.resolve("state.json");
        System.setProperty("user.home", home.toString());
        var repo = "C:\\code\\org\\repo";
        try {
            Files.writeString(state, "[" + String.join(",",
                    entry("Parser rewrite", repo, "aaaaaaaa-0000-0000-0000-000000000001", 2, false, true),
                    entry("Release notes", "C:\\code\\org\\docs", "aaaaaaaa-0000-0000-0000-000000000002", 24 * 2, false, false),
                    entry("Old experiment", "C:\\code\\org\\sandbox", "aaaaaaaa-0000-0000-0000-000000000003", 24 * 12, false, false),
                    entry("Ancient spike", "C:\\code\\org\\sandbox", "aaaaaaaa-0000-0000-0000-000000000004", 24 * 33, false, false),
                    entry("Always keep: deploy", "C:\\code\\org\\ops", null, 24 * 40, true, false),
                    entry("scratch", repo, null, 24 * 20, false, false)) + "]");
            var runs = Path.of(state + ".runs");
            Files.createDirectories(runs);
            var started = System.currentTimeMillis() - 5 * 3_600_000L;
            Files.writeString(runs.resolve("2020-01-01T00-00-00-000.json"), "{\"started\":" + started + ",\"lastSeen\":" + (started + 4 * 3_600_000L) + ",\"tabs\":[" + String.join(",",
                    item("Parser rewrite", repo, "aaaaaaaa-0000-0000-0000-000000000001", 250, "Work", "repo"),
                    item("Review the pull request", "C:\\code\\org\\api", "bbbbbbbb-0000-0000-0000-000000000005", 270, "Work", "api"),
                    item("Fix flaky upload test", "C:\\code\\org\\api", "bbbbbbbb-0000-0000-0000-000000000006", 300, "Work", "api"),
                    item("build", home.toString(), null, 310, "Work", "repo"),
                    item("Draft the migration plan", "C:\\code\\org\\docs", "bbbbbbbb-0000-0000-0000-000000000007", 420),
                    item("Release notes", "C:\\code\\org\\docs", "aaaaaaaa-0000-0000-0000-000000000002", 500, "Writing")) + "]}");
            var hist = Path.of(state + ".history");
            Files.createDirectories(hist.resolve("text"));
            var lines = new ArrayList<String>();
            String[][] h = {{"Parser rewrite", repo, "aaaaaaaa-0000-0000-0000-000000000001", "30"}, {"Parser rewrite", repo, "aaaaaaaa-0000-0000-0000-000000000001", "600"},
                    {"Review the pull request", "C:\\code\\org\\api", "bbbbbbbb-0000-0000-0000-000000000005", "280"}, {"Old idea", "C:\\code\\org\\sandbox", "cccccccc-0000-0000-0000-000000000009", "5000"},
                    {"build", home.toString(), null, "320"}, {"Release notes", "C:\\code\\org\\docs", "aaaaaaaa-0000-0000-0000-000000000002", "3000"}};
            for (var i = 0; i < h.length; i++) {
                var id = "h" + i;
                Files.writeString(hist.resolve("text").resolve(id + ".txt"), "saved text of " + h[i][0] + "\n");
                lines.add("{\"id\":\"" + id + "\",\"event\":\"closed\",\"title\":" + q(h[i][0]) + ",\"customTitle\":" + q(h[i][0]) + ",\"cwd\":" + q(h[i][1])
                        + (h[i][2] == null ? ",\"shell\":\"cmd.exe\"" : ",\"claudeSessionId\":\"" + h[i][2] + "\"") + ",\"at\":" + (System.currentTimeMillis() - Long.parseLong(h[i][3]) * 60_000L) + ",\"lines\":42}");
            }
            Files.write(hist.resolve("history.jsonl"), lines);
            startTabs("true");
            tab("build", home.toString());
            key("ctrl+shift+h");
            key("f6");
            shot(out, "001910-last-session.png");
            key("space"); key("space"); key("space");
            shot(out, "001911-last-session-marked.png");
            key("f7");
            shot(out, "001912-asleep-now.png");
            key("space"); key("down"); key("space");
            shot(out, "001913-asleep-now-marked.png");
            key("f8");
            Thread.sleep(1500);
            shot(out, "001914-history-badges.png");
        } finally {
            if (app != null) app.destroyForcibly();
        }
        System.exit(0);
    }
}
