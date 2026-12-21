package fxterm.tabs;

import module java.base;

/** PRP 0018: a claude started with CLAUDE_CONFIG_DIR is found, remembered with its folder, and woken with it.
 *  Run with -Duser.home=<an empty temp folder> (run.sh). Exit 0 passed, 1 a check failed. */
public class ClaudeHomesTest {
    static int fails;

    public static void main(String[] a) throws Exception {
        var home = Path.of(System.getProperty("user.home"));
        var lane = Files.createDirectories(home.resolve("lanes", "second", "sessions"));
        var own = Files.createDirectories(home.resolve(".claude", "sessions"));
        Files.writeString(lane.resolve("4242.json"), "{\"pid\":4242,\"sessionId\":\"aaaa-lane\",\"cwd\":\"C:\\\\x\",\"status\":\"idle\",\"name\":\"n\"}");
        Files.writeString(own.resolve("4343.json"), "{\"pid\":4343,\"sessionId\":\"bbbb-own\",\"cwd\":\"C:\\\\x\",\"status\":\"idle\"}");
        Files.createDirectories(ClaudeHomes.FILE.getParent());

        check("not listed: a session of another folder is not found", ClaudeProbe.read(4242).isEmpty());
        Files.writeString(ClaudeHomes.FILE, "{\"homes\": [\"" + home.resolve("lanes").toString().replace("\\", "\\\\") + "\\\\*\"]}");
        var found = ClaudeProbe.read(4242);
        check("listed: the session of another folder is found", found.isPresent() && "aaaa-lane".equals(found.get().sessionId));
        check("its folder is remembered", found.map(c -> c.home).orElse("").equals(home.resolve("lanes", "second").toString()));
        check("a session of ~/.claude has no folder to set", ClaudeProbe.read(4343).map(c -> c.home == null).orElse(false));

        var saved = found.get().saved("t");
        check("the saved tab keeps the folder", home.resolve("lanes", "second").toString().equals(saved.claudeHome));
        check("waking sets CLAUDE_CONFIG_DIR", saved.env().equals(Map.of("CLAUDE_CONFIG_DIR", saved.claudeHome)));
        check("the line typed by hand sets it too", saved.resumeLine().contains("CLAUDE_CONFIG_DIR=" + saved.claudeHome));
        check("a tab of ~/.claude sets nothing", ClaudeProbe.read(4343).get().saved("t").env().isEmpty());
        System.exit(fails == 0 ? 0 : 1);
    }

    static void check(String what, boolean ok) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        if (!ok) fails++;
    }
}
